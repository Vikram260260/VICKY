package com.vicky.assistant

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.file"
private const val DRIVE_FILE_NAME = "vicky_memory.json"
private const val DRIVE_APP_PROP = "vicky_memory"

class ApiError(val code: Int, val body: String) : Exception(body)

internal fun httpRequest(method: String, url: String, headers: Map<String, String>, body: String?): String {
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.requestMethod = method
    conn.connectTimeout = 30000
    conn.readTimeout = 180000
    for ((k, v) in headers) conn.setRequestProperty(k, v)
    if (body != null) {
        conn.doOutput = true
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
    }
    val code = conn.responseCode
    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
    val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
    if (code !in 200..299) throw ApiError(code, text)
    return text
}

class DriveSync(
    private val ctx: Activity,
    private val memory: MemoryStore,
    private val onChatMessage: (String) -> Unit,
    private val onSyncMerged: () -> Unit // <-- नया कॉलबैक जोड़ा गया
) {
    private val prefs: SharedPreferences = ctx.getSharedPreferences("vicky_prefs", Context.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())

    private val syncLock = Any()
    private var worker: Thread? = null
    private var pending = false
    private var pendingForce = false
    private var pendingManual = false

    @Volatile private var syncInFlight = false
    @Volatile private var lastSuccessAt: Long = 0L
    @Volatile private var lastError: String = ""

    private val debounceRunnable = Runnable { requestSync() }

    fun isConnected(): Boolean = prefs.getBoolean("drive_on", false)

    fun statusLine(): String {
        if (!isConnected()) return "SYNC STATUS: Drive not connected."
        if (syncInFlight) return "SYNC STATUS: syncing right now."
        if (lastError.isNotEmpty()) return "SYNC STATUS: last sync failed (${lastError.take(80)})."
        if (lastSuccessAt == 0L) return "SYNC STATUS: Drive connected, no successful sync yet."
        val w = SimpleDateFormat("HH:mm", Locale.US).format(Date(lastSuccessAt))
        val dirty = if (memory.isDirty()) "pending changes" else "no pending changes"
        return "SYNC STATUS: Drive connected, last success $w, $dirty."
    }

    fun scheduleSync(delayMs: Long = 3000) {
        handler.removeCallbacks(debounceRunnable)
        handler.postDelayed(debounceRunnable, delayMs)
    }

    fun requestSync(force: Boolean = false, manual: Boolean = false) {
        if (!isConnected()) {
            if (manual) onChatMessage("Drive नहीं जुड़ा। Settings में CONNECT GOOGLE DRIVE दबाएँ।")
            return
        }
        val shouldStart = synchronized(syncLock) {
            if (worker != null) {
                pending = true
                pendingForce = pendingForce || force
                pendingManual = pendingManual || manual
                false
            } else {
                worker = Thread {
                    var forceThis = force
                    var manualThis = manual
                    var stop = false
                    while (!stop) {
                        try {
                            doSync(forceThis, manualThis)
                        } catch (e: Exception) {
                            lastError = friendlyError(e)
                            if (manualThis) onChatMessage("⚠ Sync failed: ${lastError.take(80)}")
                        }
                        stop = synchronized(syncLock) {
                            if (!pending) {
                                worker = null
                                true
                            } else {
                                forceThis = pendingForce
                                manualThis = pendingManual
                                pending = false
                                pendingForce = false
                                pendingManual = false
                                false
                            }
                        }
                    }
                }.apply { isDaemon = true }
                true
            }
        }
        if (shouldStart) {
            synchronized(syncLock) { worker?.start() }
        }
    }

    private fun doSync(force: Boolean, manual: Boolean) {
        syncInFlight = true
        try {
            val token = try {
                driveToken()
            } catch (e: Exception) {
                lastError = friendlyError(e)
                if (manual) onChatMessage("⚠ Sync failed: ${lastError.take(80)}")
                return
            }
            if (token == null) {
                lastError = "re-authorize needed"
                if (manual) onChatMessage("⚠ Drive फिर से जोड़ना होगा।")
                return
            }

            val auth = mapOf("Authorization" to "Bearer $token")
            val resolved = resolveRemote(auth)
            val canonicalId = resolved.first
            val extras = resolved.second
            if (canonicalId.isEmpty()) {
                lastError = "cannot access Drive file"
                if (manual) onChatMessage("⚠ Drive फ़ाइल नहीं मिली।")
                return
            }

            var remote = ""
            try {
                remote = httpRequest(
                    "GET",
                    "https://www.googleapis.com/drive/v3/files/$canonicalId?alt=media",
                    auth, null
                )
            } catch (e: Exception) {
                lastError = friendlyError(e)
                if (manual) onChatMessage("⚠ Pull failed: ${lastError.take(80)}")
                return
            }

            var mergedChanged = false
            if (remote.isNotBlank()) mergedChanged = memory.merge(remote)
            
            // सिंक के बाद मेमोरी अपडेट करने के लिए
            if (mergedChanged) onSyncMerged()

            val shouldPush = force || mergedChanged || memory.isDirty() || remote.isBlank()
            if (shouldPush) {
                val (json, countAtSnapshot) = memory.snapshotForPush()
                try {
                    httpRequest(
                        "POST",
                        "https://www.googleapis.com/upload/drive/v3/files/$canonicalId?uploadType=media",
                        auth + mapOf("Content-Type" to "application/json", "X-HTTP-Method-Override" to "PATCH"),
                        json
                    )
                    memory.onPushSuccess(countAtSnapshot)
                } catch (e: Exception) {
                    lastError = friendlyError(e)
                    if (manual) onChatMessage("⚠ Push failed: ${lastError.take(80)}")
                    return
                }
            }

            if (extras.isNotEmpty()) trashExtras(auth, extras)

            lastSuccessAt = System.currentTimeMillis()
            lastError = ""
            if (manual) {
                val w = SimpleDateFormat("HH:mm", Locale.US).format(Date(lastSuccessAt))
                onChatMessage("✓ Synced at $w")
            }
        } finally {
            syncInFlight = false
        }
    }

    private fun driveToken(): String? {
        val req = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(DRIVE_SCOPE))).build()
        val res = Tasks.await(Identity.getAuthorizationClient(ctx).authorize(req), 30, TimeUnit.SECONDS)
        return if (res.hasResolution()) null else res.accessToken
    }

    private fun friendlyError(e: Exception): String = when (e) {
        is ApiException -> "auth ${e.statusCode}"
        is java.util.concurrent.TimeoutException -> "timeout"
        is ApiError -> "HTTP ${e.code}"
        else -> (e.message ?: e.toString()).take(80)
    }

    private fun resolveRemote(auth: Map<String, String>): Pair<String, List<String>> {
        val saved = prefs.getString("drive_file_id", null)
        var found = searchRemote(auth)
        if (saved == null && found.isEmpty()) {
            Thread.sleep(1500)
            found = searchRemote(auth)
        }
        if (saved != null && found.contains(saved)) {
            return Pair(saved, found.filter { it != saved })
        }
        if (found.isNotEmpty()) {
            val id = found[0]
            prefs.edit().putString("drive_file_id", id).apply()
            return Pair(id, found.drop(1))
        }
        val created = createRemote(auth)
        if (created.isNotEmpty()) prefs.edit().putString("drive_file_id", created).apply()
        return Pair(created, emptyList())
    }

    private fun searchRemote(auth: Map<String, String>): List<String> {
        val ids = LinkedHashSet<String>()
        try {
            val q = Uri.encode("appProperties has { key='$DRIVE_APP_PROP' and value='1' } and trashed=false")
            val url = "https://www.googleapis.com/drive/v3/files?spaces=drive&orderBy=modifiedTime%20desc&fields=files(id)&q=$q"
            val arr = JSONObject(httpRequest("GET", url, auth, null)).optJSONArray("files")
            if (arr != null) for (i in 0 until arr.length()) ids.add(arr.getJSONObject(i).optString("id"))
        } catch (e: Exception) { }
        try {
            val q = Uri.encode("name='$DRIVE_FILE_NAME' and trashed=false")
            val url = "https://www.googleapis.com/drive/v3/files?spaces=drive&orderBy=modifiedTime%20desc&fields=files(id)&q=$q"
            val arr = JSONObject(httpRequest("GET", url, auth, null)).optJSONArray("files")
            if (arr != null) for (i in 0 until arr.length()) {
                val id = arr.getJSONObject(i).optString("id")
                if (id.isBlank() || ids.contains(id)) continue
                try {
                    httpRequest(
                        "PATCH", "https://www.googleapis.com/drive/v3/files/$id",
                        auth + mapOf("Content-Type" to "application/json"),
                        "{\"appProperties\":{\"$DRIVE_APP_PROP\":\"1\"}}"
                    )
                } catch (e: Exception) { }
                ids.add(id)
            }
        } catch (e: Exception) { }
        return ids.toList()
    }

    private fun createRemote(auth: Map<String, String>): String {
        val body = "{\"name\":\"$DRIVE_FILE_NAME\",\"mimeType\":\"application/json\",\"appProperties\":{\"$DRIVE_APP_PROP\":\"1\"}}"
        return try {
            JSONObject(httpRequest(
                "POST", "https://www.googleapis.com/drive/v3/files",
                auth + mapOf("Content-Type" to "application/json"), body
            )).optString("id")
        } catch (e: Exception) { "" }
    }

    private fun trashExtras(auth: Map<String, String>, ids: List<String>) {
        for (id in ids) {
            try {
                httpRequest(
                    "PATCH", "https://www.googleapis.com/drive/v3/files/$id",
                    auth + mapOf("Content-Type" to "application/json"),
                    "{\"trashed\":true}"
                )
            } catch (e: Exception) { }
        }
    }
}