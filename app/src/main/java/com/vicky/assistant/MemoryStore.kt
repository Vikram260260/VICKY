package com.vicky.assistant

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class HistEntry(val ts: Long, val q: String, val a: String)

class MemoryStore(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("vicky_prefs", Context.MODE_PRIVATE)
    private val lock = Any()

    private val hist = ArrayList<HistEntry>()
    private val notes = ArrayList<String>()
    private val delTs = HashSet<Long>()
    private val delNotes = HashSet<String>()

    private var dirtyVersion = 0L
    private var lastSyncedVersion = 0L
    private var lastSyncTimeMs = 0L
    private var lastSyncStatusText = "DRIVE: NOT CONNECTED"

    init {
        reloadFromPrefs()
    }

    fun reloadFromPrefs() = synchronized(lock) {
        loadTombsLocked()
        loadNotesLocked()
        loadHistLocked()
    }

    fun isDirty(): Boolean = synchronized(lock) {
        dirtyVersion > lastSyncedVersion
    }

    fun currentDirtyVersion(): Long = synchronized(lock) {
        dirtyVersion
    }

    fun markDirty() = synchronized(lock) {
        dirtyVersion++
    }

    fun markSynced(syncedVersion: Long, timestampMs: Long, statusText: String) = synchronized(lock) {
        if (syncedVersion > lastSyncedVersion) {
            lastSyncedVersion = syncedVersion
        }
        lastSyncTimeMs = timestampMs
        lastSyncStatusText = statusText
    }

    fun setSyncStatusOnly(statusText: String) = synchronized(lock) {
        lastSyncStatusText = statusText
    }

    fun syncStatusSummary(): String = synchronized(lock) {
        val pending = if (dirtyVersion > lastSyncedVersion) "YES" else "NO"
        return "$lastSyncStatusText | PENDING_LOCAL_CHANGES: $pending"
    }

    fun getOwnerName(): String = synchronized(lock) {
        prefs.getString("owner", "Vikram") ?: "Vikram"
    }

    fun setOwnerNameIfMissing(owner: String) = synchronized(lock) {
        if (owner.isNotBlank() && !prefs.contains("owner")) {
            prefs.edit().putString("owner", owner).apply()
        }
    }

    fun getNotesSnapshot(): List<String> = synchronized(lock) {
        ArrayList(notes)
    }

    fun getHistorySnapshot(): List<HistEntry> = synchronized(lock) {
        ArrayList(hist)
    }

    fun historyCount(): Int = synchronized(lock) {
        hist.size
    }

    fun addNote(text: String) = synchronized(lock) {
        val s = text.trim()
        if (s.isEmpty()) return@synchronized
        delNotes.remove(noteHash(s))
        if (!notes.contains(s)) {
            notes.add(s)
            dirtyVersion++
            saveNotesLocked()
        }
        saveTombsLocked()
    }

    fun replaceNotesFromEditor(rawLines: String) = synchronized(lock) {
        val newList = ArrayList<String>()
        for (ln in rawLines.split("\n")) {
            val s = ln.trim()
            if (s.isNotEmpty() && !newList.contains(s)) newList.add(s)
        }
        var changed = false
        for (old in notes) {
            if (!newList.contains(old)) {
                delNotes.add(noteHash(old))
                changed = true
            }
        }
        for (s in newList) {
            delNotes.remove(noteHash(s))
            if (!notes.contains(s)) changed = true
        }
        if (notes != newList) {
            notes.clear()
            notes.addAll(newList)
            changed = true
        }
        if (changed) {
            dirtyVersion++
            saveNotesLocked()
        }
        saveTombsLocked()
    }

    fun addHistoryEntry(q: String, a: String) = synchronized(lock) {
        hist.add(HistEntry(System.currentTimeMillis(), q, a))
        while (hist.size > 300) hist.removeAt(0)
        dirtyVersion++
        saveHistLocked()
    }

    fun deleteHistoryEntry(entry: HistEntry) = synchronized(lock) {
        delTs.add(entry.ts)
        val removed = hist.removeAll { it.ts == entry.ts }
        if (removed) {
            dirtyVersion++
            saveHistLocked()
        }
        saveTombsLocked()
    }

    fun deleteAllHistory() = synchronized(lock) {
        for (e in hist) delTs.add(e.ts)
        if (hist.isNotEmpty()) {
            hist.clear()
            dirtyVersion++
            saveHistLocked()
        }
        saveTombsLocked()
    }

    fun toJsonPayload(): String = synchronized(lock) {
        val o = JSONObject()
        o.put("v", 2)
        o.put("owner", prefs.getString("owner", "Vikram") ?: "Vikram")
        o.put("saved", System.currentTimeMillis())

        val na = JSONArray()
        for (n in notes) na.put(n)
        o.put("notes", na)

        val ra = JSONArray()
        for (e in hist.takeLast(200)) {
            ra.put(JSONObject().put("t", e.ts).put("q", e.q).put("a", e.a))
        }
        o.put("recent", ra)

        val da = JSONArray()
        for (v in delTs.sorted().takeLast(1000)) da.put(v)
        o.put("dels", da)

        val nd = JSONArray()
        for (h in delNotes.take(500)) nd.put(h)
        o.put("ndels", nd)

        o.toString()
    }

    fun mergeRemoteJson(remoteText: String): Boolean = synchronized(lock) {
        var changed = false
        try {
            val o = JSONObject(remoteText)
            val rd = o.optJSONArray("dels")
            if (rd != null) {
                for (i in 0 until rd.length()) {
                    val v = rd.optLong(i)
                    if (v != 0L && delTs.add(v)) changed = true
                }
            }
            val rn = o.optJSONArray("ndels")
            if (rn != null) {
                for (i in 0 until rn.length()) {
                    val v = rn.optString(i)
                    if (v.isNotBlank() && delNotes.add(v)) changed = true
                }
            }
            if (hist.removeAll { delTs.contains(it.ts) }) changed = true
            if (notes.removeAll { delNotes.contains(noteHash(it)) }) changed = true

            val n = o.optJSONArray("notes")
            if (n != null) {
                for (i in 0 until n.length()) {
                    val s = n.optString(i).trim()
                    if (s.isNotEmpty() && !notes.contains(s) && !delNotes.contains(noteHash(s))) {
                        notes.add(s)
                        changed = true
                    }
                }
            }

            val r = o.optJSONArray("recent")
            if (r != null) {
                val have = HashSet<Long>()
                for (e in hist) have.add(e.ts)
                for (i in 0 until r.length()) {
                    val x = r.optJSONObject(i) ?: continue
                    val ts = x.optLong("t")
                    if (ts != 0L && !have.contains(ts) && !delTs.contains(ts)) {
                        hist.add(HistEntry(ts, x.optString("q"), x.optString("a")))
                        have.add(ts)
                        changed = true
                    }
                }
                hist.sortBy { it.ts }
                while (hist.size > 300) hist.removeAt(0)
            }

            val ow = o.optString("owner")
            if (ow.isNotBlank() && !prefs.contains("owner")) {
                prefs.edit().putString("owner", ow).apply()
            }

            if (changed) {
                dirtyVersion++
                saveNotesLocked()
                saveHistLocked()
                saveTombsLocked()
            }
        } catch (_: Exception) {
        }
        changed
    }

    fun noteHash(s: String): String {
        val d = MessageDigest.getInstance("SHA-1").digest(s.trim().toByteArray(Charsets.UTF_8))
        return d.joinToString("") { String.format("%02x", it) }.take(16)
    }

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore")
        ks.load(null)
        val existing = ks.getKey("vicky_master_key", null)
        if (existing is SecretKey) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                "vicky_master_key",
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, secretKey())
        val enc = c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(enc, Base64.NO_WRAP)
    }

    fun decrypt(s: String): String? {
        return try {
            val b = Base64.decode(s, Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, b.copyOfRange(0, 12)))
            String(c.doFinal(b, 12, b.size - 12), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private fun loadHistLocked() {
        hist.clear()
        val s = prefs.getString("hist", null) ?: return
        val plain = decrypt(s) ?: return
        try {
            val arr = JSONArray(plain)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                hist.add(HistEntry(o.optLong("t"), o.optString("q"), o.optString("a")))
            }
        } catch (_: Exception) {
        }
    }

    private fun saveHistLocked() {
        val arr = JSONArray()
        for (e in hist) {
            arr.put(JSONObject().put("t", e.ts).put("q", e.q).put("a", e.a))
        }
        try {
            prefs.edit().putString("hist", encrypt(arr.toString())).apply()
        } catch (_: Exception) {
        }
    }

    private fun loadNotesLocked() {
        notes.clear()
        val s = prefs.getString("notes", null) ?: return
        val plain = decrypt(s) ?: return
        try {
            val arr = JSONArray(plain)
            for (i in 0 until arr.length()) notes.add(arr.optString(i))
        } catch (_: Exception) {
        }
    }

    private fun saveNotesLocked() {
        val arr = JSONArray()
        for (n in notes) arr.put(n)
        try {
            prefs.edit().putString("notes", encrypt(arr.toString())).apply()
        } catch (_: Exception) {
        }
    }

    private fun loadTombsLocked() {
        delTs.clear()
        delNotes.clear()
        for (p in (prefs.getString("dels", "") ?: "").split(",")) {
            val v = p.trim().toLongOrNull()
            if (v != null) delTs.add(v)
        }
        for (p in (prefs.getString("ndels", "") ?: "").split(",")) {
            if (p.isNotBlank()) delNotes.add(p.trim())
        }
    }

    private fun saveTombsLocked() {
        val d = delTs.sorted().takeLast(1000)
        delTs.clear()
        delTs.addAll(d)
        prefs.edit()
            .putString("dels", d.joinToString(","))
            .putString("ndels", delNotes.take(500).joinToString(","))
            .apply()
    }
}
