package com.vicky.assistant

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class HistEntry(
    val id: String,
    val ts: Long,
    val q: String,
    val a: String,
    val updatedAt: Long = ts,
    val deleted: Boolean = false
)

class MemoryStore(private val prefs: SharedPreferences) {

    companion object {
        private const val KEY_ALIAS = "vicky_master_aes_key"
        private const val PREF_NOTES = "mem_notes_v2"
        private const val PREF_HISTORY = "mem_history_v2"
        private const val PREF_DELETED_NOTES = "mem_deleted_notes_v2"
        private const val PREF_DIRTY = "mem_dirty_v2"
        private const val PREF_LAST_SYNC = "mem_last_sync_v2"
        private const val MAX_HISTORY = 250
    }

    private val lock = Any()
    private val notes = ArrayList<String>()
    private val deletedNotes = LinkedHashSet<String>()
    private val history = ArrayList<HistEntry>()

    init {
        loadFromPrefs()
    }

    // ================= Encryption =================

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore")
        ks.load(null)
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        kg.init(spec)
        return kg.generateKey()
    }

    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val enc = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(enc, Base64.NO_WRAP)
    }

    fun decrypt(stored: String): String? {
        return try {
            val parts = stored.split(":", limit = 2)
            if (parts.size != 2) return stored
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val enc = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(enc), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    // ================= Owner & Sync Meta =================

    fun getOwnerName(): String {
        val n = prefs.getString("owner", "Vicky")?.trim()
        return if (n.isNullOrEmpty()) "Vicky" else n
    }

    fun isDirty(): Boolean = prefs.getBoolean(PREF_DIRTY, false)

    fun markDirty() {
        prefs.edit().putBoolean(PREF_DIRTY, true).apply()
    }

    fun markSynced(ts: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putBoolean(PREF_DIRTY, false)
            .putLong(PREF_LAST_SYNC, ts)
            .apply()
    }

    fun syncStatusSummary(): String {
        val last = prefs.getLong(PREF_LAST_SYNC, 0L)
        val dirty = isDirty()
        if (last == 0L) {
            return if (dirty) "Pending initial Drive sync" else "Not synced yet"
        }
        val fmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(last))
        return if (dirty) "Unsynced changes (last synced $fmt)" else "Synced at $fmt"
    }

    // ================= Notes =================

    fun getNotesSnapshot(): List<String> = synchronized(lock) {
        ArrayList(notes)
    }

    fun addNote(raw: String) {
        val clean = raw.trim()
        if (clean.isEmpty()) return
        synchronized(lock) {
            deletedNotes.remove(clean)
            if (!notes.contains(clean)) {
                notes.add(clean)
            }
            saveNotesLocked()
        }
        markDirty()
    }

    fun replaceNotesFromEditor(multiLineText: String) {
        val updated = multiLineText.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        synchronized(lock) {
            for (old in notes) {
                if (!updated.contains(old)) {
                    deletedNotes.add(old)
                }
            }
            for (item in updated) {
                deletedNotes.remove(item)
            }
            notes.clear()
            notes.addAll(updated)
            saveNotesLocked()
        }
        markDirty()
    }

    // ================= History =================

    fun historyCount(): Int = synchronized(lock) {
        history.count { !it.deleted }
    }

    fun getHistorySnapshot(): List<HistEntry> = synchronized(lock) {
        history.filter { !it.deleted }.sortedBy { it.ts }
    }

    fun addHistoryEntry(q: String, a: String) {
        val now = System.currentTimeMillis()
        val id = now.toString() + "_" + (q.hashCode() and 0xFFFF)
        synchronized(lock) {
            history.add(HistEntry(id = id, ts = now, q = q, a = a, updatedAt = now, deleted = false))
            trimHistoryLocked()
            saveHistoryLocked()
        }
        markDirty()
    }

    fun deleteHistoryEntry(entry: HistEntry) {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val idx = history.indexOfFirst { it.id == entry.id || (it.ts == entry.ts && it.q == entry.q) }
            if (idx >= 0) {
                val old = history[idx]
                history[idx] = old.copy(deleted = true, updatedAt = now)
                saveHistoryLocked()
            }
        }
        markDirty()
    }

    fun deleteAllHistory() {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            for (i in history.indices) {
                if (!history[i].deleted) {
                    history[i] = history[i].copy(deleted = true, updatedAt = now)
                }
            }
            saveHistoryLocked()
        }
        markDirty()
    }

    // ================= Drive JSON Serialization & Merge =================

    fun exportToJson(): String = synchronized(lock) {
        val root = JSONObject()
        root.put("version", 2)
        root.put("owner", getOwnerName())
        root.put("exportedAt", System.currentTimeMillis())

        val notesArr = JSONArray()
        for (n in notes) notesArr.put(n)
        root.put("notes", notesArr)

        val delNotesArr = JSONArray()
        for (dn in deletedNotes) delNotesArr.put(dn)
        root.put("deletedNotes", delNotesArr)

        val histArr = JSONArray()
        for (h in history) {
            val obj = JSONObject()
            obj.put("id", h.id)
            obj.put("ts", h.ts)
            obj.put("q", h.q)
            obj.put("a", h.a)
            obj.put("updatedAt", h.updatedAt)
            obj.put("deleted", h.deleted)
            histArr.put(obj)
        }
        root.put("history", histArr)
        root.toString()
    }

    fun mergeFromJson(rawJson: String): Boolean {
        return try {
            val root = JSONObject(rawJson)
            var changed = false
            synchronized(lock) {
                val remoteDeleted = root.optJSONArray("deletedNotes")
                if (remoteDeleted != null) {
                    for (i in 0 until remoteDeleted.length()) {
                        val dn = remoteDeleted.optString(i).trim()
                        if (dn.isNotEmpty() && deletedNotes.add(dn)) {
                            if (notes.remove(dn)) changed = true
                        }
                    }
                }
                val remoteNotes = root.optJSONArray("notes")
                if (remoteNotes != null) {
                    for (i in 0 until remoteNotes.length()) {
                        val rn = remoteNotes.optString(i).trim()
                        if (rn.isNotEmpty() && !deletedNotes.contains(rn) && !notes.contains(rn)) {
                            notes.add(rn)
                            changed = true
                        }
                    }
                }

                val remoteHist = root.optJSONArray("history")
                if (remoteHist != null) {
                    val byId = LinkedHashMap<String, HistEntry>()
                    for (local in history) byId[local.id] = local

                    for (i in 0 until remoteHist.length()) {
                        val o = remoteHist.optJSONObject(i) ?: continue
                        val ts = o.optLong("ts", 0L)
                        val q = o.optString("q", "")
                        val a = o.optString("a", "")
                        val id = o.optString("id", ts.toString() + "_" + (q.hashCode() and 0xFFFF))
                        val updatedAt = o.optLong("updatedAt", ts)
                        val deleted = o.optBoolean("deleted", false)
                        val remoteEntry = HistEntry(id, ts, q, a, updatedAt, deleted)

                        val existing = byId[id]
                        if (existing == null) {
                            byId[id] = remoteEntry
                            changed = true
                        } else if (remoteEntry.updatedAt > existing.updatedAt) {
                            byId[id] = remoteEntry
                            changed = true
                        }
                    }

                    history.clear()
                    history.addAll(byId.values.sortedBy { it.ts })
                    trimHistoryLocked()
                }

                saveNotesLocked()
                saveHistoryLocked()
            }
            changed
        } catch (_: Exception) {
            false
        }
    }

    // ================= Persistence =================

    private fun loadFromPrefs() = synchronized(lock) {
        notes.clear()
        val rawN = prefs.getString(PREF_NOTES, null)
        if (!rawN.isNullOrEmpty()) {
            try {
                val arr = JSONArray(rawN)
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim()
                    if (s.isNotEmpty()) notes.add(s)
                }
            } catch (_: Exception) {
            }
        }

        deletedNotes.clear()
        val rawDn = prefs.getString(PREF_DELETED_NOTES, null)
        if (!rawDn.isNullOrEmpty()) {
            try {
                val arr = JSONArray(rawDn)
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim()
                    if (s.isNotEmpty()) deletedNotes.add(s)
                }
            } catch (_: Exception) {
            }
        }

        history.clear()
        val rawH = prefs.getString(PREF_HISTORY, null)
        if (!rawH.isNullOrEmpty()) {
            try {
                val arr = JSONArray(rawH)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val ts = o.optLong("ts", 0L)
                    val q = o.optString("q", "")
                    val a = o.optString("a", "")
                    val id = o.optString("id", ts.toString() + "_" + (q.hashCode() and 0xFFFF))
                    val updatedAt = o.optLong("updatedAt", ts)
                    val deleted = o.optBoolean("deleted", false)
                    history.add(HistEntry(id, ts, q, a, updatedAt, deleted))
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun saveNotesLocked() {
        val nArr = JSONArray()
        for (n in notes) nArr.put(n)
        val dArr = JSONArray()
        for (d in deletedNotes) dArr.put(d)
        prefs.edit()
            .putString(PREF_NOTES, nArr.toString())
            .putString(PREF_DELETED_NOTES, dArr.toString())
            .apply()
    }

    private fun trimHistoryLocked() {
        if (history.size > MAX_HISTORY) {
            val sorted = history.sortedBy { it.ts }
            history.clear()
            history.addAll(sorted.takeLast(MAX_HISTORY))
        }
    }

    private fun saveHistoryLocked() {
        val arr = JSONArray()
        for (h in history) {
            val o = JSONObject()
            o.put("id", h.id)
            o.put("ts", h.ts)
            o.put("q", h.q)
            o.put("a", h.a)
            o.put("updatedAt", h.updatedAt)
            o.put("deleted", h.deleted)
            arr.put(o)
        }
        prefs.edit().putString(PREF_HISTORY, arr.toString()).apply()
    }
}
