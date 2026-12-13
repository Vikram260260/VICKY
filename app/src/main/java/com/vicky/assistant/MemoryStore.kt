package com.vicky.assistant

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

private const val KEY_ALIAS = "vicky_master_key"
private const val MEM_MAX_HIST = 300
private const val MEM_MAX_DELS = 1000
private const val MEM_MAX_NDELS = 500

data class HistEntry(val ts: Long, val q: String, val a: String)

/**
 * Thread-safe store for notes, history and tombstones.
 * Lock is held only while reading/writing in-memory state.
 * Network / Drive work is outside this class.
 */
class MemoryStore(private val prefs: SharedPreferences) {

    private val lock = Any()

    private val hist = ArrayList<HistEntry>()
    private val notes = ArrayList<String>()
    private val delTs = HashSet<Long>()
    private val delNotes = HashSet<String>()

    // Change counter that persists across launches.
    // isDirty() == changeCount != lastPushedCount.
    private var changeCount: Long = 0L
    private var lastPushedCount: Long = 0L

    init {
        changeCount = prefs.getLong("mc", 0L)
        lastPushedCount = prefs.getLong("mp", 0L)
        loadAll()
    }

    // ================= read-only accessors =================

    fun historySnapshot(): List<HistEntry> = synchronized(lock) { ArrayList(hist) }
    fun notesSnapshot(): List<String> = synchronized(lock) { ArrayList(notes) }
    fun historyCount(): Int = synchronized(lock) { hist.size }
    fun isDirty(): Boolean = synchronized(lock) { changeCount != lastPushedCount }

    fun ownerName(): String = prefs.getString("owner", "Vikram") ?: "Vikram"

    // ================= mutations =================

    fun addNote(text: String) {
        val s = text.trim()
        if (s.isEmpty()) return
        synchronized(lock) {
            val h = noteHash(s)
            delNotes.remove(h)
            if (!notes.contains(s)) notes.add(s)
            persistLocked(bump = true)
        }
    }

    fun deleteHistory(ts: Long) {
        synchronized(lock) {
            if (delTs.add(ts)) {
                hist.removeAll { it.ts == ts }
                persistLocked(bump = true)
            }
        }
    }

    fun deleteAllHistory() {
        synchronized(lock) {
            if (hist.isEmpty()) return
            for (e in hist) delTs.add(e.ts)
            hist.clear()
            persistLocked(bump = true)
        }
    }

    fun setNotes(list: List<String>) {
        synchronized(lock) {
            val newList = ArrayList<String>()
            for (s in list) {
                val t = s.trim()
                if (t.isNotEmpty() && !newList.contains(t)) newList.add(t)
            }
            for (old in notes) if (!newList.contains(old)) delNotes.add(noteHash(old))
            for (s in newList) delNotes.remove(noteHash(s))
            notes.clear()
            notes.addAll(newList)
            persistLocked(bump = true)
        }
    }

    fun addHistory(ts: Long, q: String, a: String) {
        synchronized(lock) {
            hist.add(HistEntry(ts, q, a))
            while (hist.size > MEM_MAX_HIST) hist.removeAt(0)
            persistLocked(bump = true)
        }
    }

    // ================= sync integration =================

    /**
     * Freezes the current state as JSON while holding the lock, and returns
     * the changeCount at the moment the snapshot was taken. The caller passes
     * that count back into [onPushSuccess] when the upload finishes.
     */
    fun snapshotForPush(): Pair<String, Long> = synchronized(lock) {
        Pair(toJsonLocked(), changeCount)
    }

    /**
     * If no new changes arrived during the upload (changeCount is unchanged),
     * mark the store clean. If new changes arrived, stay dirty so the next
     * sync uploads them.
     */
    fun onPushSuccess(countAtSnapshot: Long) {
        synchronized(lock) {
            if (changeCount == countAtSnapshot) {
                lastPushedCount = countAtSnapshot
                prefs.edit().putLong("mp", lastPushedCount).apply()
            }
        }
    }

    /**
     * Merges remote JSON into local state. Returns true if local changed
     * (which also bumps changeCount, so the next push will upload the merged result).
     */
    fun merge(remoteJson: String): Boolean = synchronized(lock) {
        var changed = false
        try {
            val o = JSONObject(remoteJson)

            val rd = o.optJSONArray("dels")
            if (rd != null) for (i in 0 until rd.length()) {
                val v = rd.optLong(i)
                if (v != 0L && delTs.add(v)) changed = true
            }
            val rn = o.optJSONArray("ndels")
            if (rn != null) for (i in 0 until rn.length()) {
                val v = rn.optString(i)
                if (v.isNotBlank() && delNotes.add(v)) changed = true
            }
            if (hist.removeAll { delTs.contains(it.ts) }) changed = true
            if (notes.removeAll { delNotes.contains(noteHash(it)) }) changed = true

            val n = o.optJSONArray("notes")
            if (n != null) for (i in 0 until n.length()) {
                val s = n.optString(i).trim()
                if (s.isNotEmpty() && !notes.contains(s) && !delNotes.contains(noteHash(s))) {
                    notes.add(s); changed = true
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
                        have.add(ts); changed = true
                    }
                }
                hist.sortBy { it.ts }
                while (hist.size > MEM_MAX_HIST) hist.removeAt(0)
            }

            val ow = o.optString("owner")
            if (ow.isNotBlank() && !prefs.contains("owner")) {
                prefs.edit().putString("owner", ow).apply()
            }

            if (changed) persistLocked(bump = true)
        } catch (e: Exception) {
            // Malformed remote — treat as no change.
        }
        changed
    }

    // ================= internals (lock already held) =================

    private fun persistLocked(bump: Boolean) {
        val e = prefs.edit()
        if (bump) {
            changeCount++
            e.putLong("mc", changeCount)
        }
        // history
        val harr = JSONArray()
        for (h in hist) harr.put(JSONObject().put("t", h.ts).put("q", h.q).put("a", h.a))
        try { e.putString("hist", encrypt(harr.toString())) } catch (ex: Exception) { }
        // notes
        val narr = JSONArray()
        for (x in notes) narr.put(x)
        try { e.putString("notes", encrypt(narr.toString())) } catch (ex: Exception) { }
        // tombstones (trim)
        val d = delTs.sorted().takeLast(MEM_MAX_DELS)
        delTs.clear(); delTs.addAll(d)
        e.putString("dels", d.joinToString(","))
        e.putString("ndels", delNotes.take(MEM_MAX_NDELS).joinToString(","))
        e.apply()
    }

    private fun toJsonLocked(): String {
        val o = JSONObject()
        o.put("v", 2)
        o.put("owner", ownerName())
        o.put("saved", System.currentTimeMillis())
        val na = JSONArray(); for (x in notes) na.put(x); o.put("notes", na)
        val ra = JSONArray()
        for (h in hist.takeLast(200)) ra.put(JSONObject().put("t", h.ts).put("q", h.q).put("a", h.a))
        o.put("recent", ra)
        val da = JSONArray(); for (v in delTs.sorted().takeLast(MEM_MAX_DELS)) da.put(v); o.put("dels", da)
        val nd = JSONArray(); for (h in delNotes.take(MEM_MAX_NDELS)) nd.put(h); o.put("ndels", nd)
        return o.toString()
    }

    private fun loadAll() {
        hist.clear()
        prefs.getString("hist", null)?.let { s ->
            decrypt(s)?.let { plain ->
                try {
                    val arr = JSONArray(plain)
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        hist.add(HistEntry(o.optLong("t"), o.optString("q"), o.optString("a")))
                    }
                } catch (e: Exception) { }
            }
        }
        notes.clear()
        prefs.getString("notes", null)?.let { s ->
            decrypt(s)?.let { plain ->
                try {
                    val arr = JSONArray(plain)
                    for (i in 0 until arr.length()) notes.add(arr.optString(i))
                } catch (e: Exception) { }
            }
        }
        delTs.clear(); delNotes.clear()
        for (p in (prefs.getString("dels", "") ?: "").split(",")) p.trim().toLongOrNull()?.let { delTs.add(it) }
        for (p in (prefs.getString("ndels", "") ?: "").split(",")) if (p.isNotBlank()) delNotes.add(p.trim())
    }

    private fun noteHash(s: String): String {
        val d = MessageDigest.getInstance("SHA-1").digest(s.trim().toByteArray(Charsets.UTF_8))
        return d.joinToString("") { String.format("%02x", it) }.take(16)
    }

    companion object {
        @Volatile private var cachedKey: SecretKey? = null

        fun encrypt(plain: String): String {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, secretKey())
            val enc = c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8))
            return Base64.encodeToString(enc, Base64.NO_WRAP)
        }

        fun decrypt(s: String): String? = try {
            val b = Base64.decode(s, Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, b.copyOfRange(0, 12)))
            String(c.doFinal(b, 12, b.size - 12), Charsets.UTF_8)
        } catch (e: Exception) { null }

        private fun secretKey(): SecretKey {
            cachedKey?.let { return it }
            synchronized(this) {
                cachedKey?.let { return it }
                val ks = KeyStore.getInstance("AndroidKeyStore")
                ks.load(null)
                val existing = ks.getKey(KEY_ALIAS, null)
                val k = if (existing is SecretKey) existing else {
                    val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                    gen.init(
                        KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                            .setKeySize(256)
                            .build()
                    )
                    gen.generateKey()
                }
                cachedKey = k
                return k
            }
        }
    }
}
