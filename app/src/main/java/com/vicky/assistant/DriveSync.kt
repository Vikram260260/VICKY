package com.vicky.assistant

import android.app.Activity
import android.content.Intent
import android.content.IntentSender
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

class DriveSync(
    private val activity: Activity,
    private val prefs: SharedPreferences,
    private val memory: MemoryStore,
    private val authRequestCode: Int,
    private val onStatus: (String) -> Unit,
    private val onMerged: () -> Unit
) {
    companion object {
        private const val DRIVE_APPDATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
        private const val MEMORY_FILE_NAME = "vicky_memory_v2.json"
        private const val PREF_CONNECTED = "drive_connected_v2"
        private const val PREF_FILE_ID = "drive_file_id_v2"
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var debouncedRunnable: Runnable? = null

    fun isConnected(): Boolean = prefs.getBoolean(PREF_CONNECTED, false)

    fun setConnected(connected: Boolean) {
        prefs.edit().putBoolean(PREF_CONNECTED, connected).apply()
        if (!connected) {
            prefs.edit().remove(PREF_FILE_ID).apply()
        }
    }

    fun requestConnect() {
        onStatus("DRIVE: CONNECTING…")
        val req = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_APPDATA_SCOPE)))
            .build()
        Identity.getAuthorizationClient(activity)
            .authorize(req)
            .addOnSuccessListener { result ->
                if (result.hasResolution()) {
                    val pi = result.pendingIntent
                    if (pi != null) {
                        try {
                            activity.startIntentSenderForResult(
                                pi.intentSender,
                                authRequestCode,
                                null,
                                0,
                                0,
                                0
                            )
                        } catch (e: IntentSender.SendIntentException) {
                            onStatus("DRIVE: AUTH LAUNCH FAILED")
                        }
                    } else {
                        onStatus("DRIVE: NO RESOLUTION INTENT")
                    }
                } else {
                    val token = result.accessToken
                    if (!token.isNullOrEmpty()) {
                        setConnected(true)
                        onStatus("DRIVE: CONNECTED • SYNCING…")
                        runSyncWithToken(token, pushIfNeeded = true)
                    } else {
                        onStatus("DRIVE: TOKEN MISSING")
                    }
                }
            }
            .addOnFailureListener { e ->
                onStatus("DRIVE ERROR: " + (e.message ?: "AUTH FAILED").take(48))
            }
    }

    fun handleAuthActivityResult(data: Intent?) {
        if (data == null) {
            onStatus("DRIVE: CANCELLED")
            return
        }
        try {
            val result = Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            if (!token.isNullOrEmpty()) {
                setConnected(true)
                onStatus("DRIVE: CONNECTED • SYNCING…")
                runSyncWithToken(token, pushIfNeeded = true)
            } else {
                onStatus("DRIVE: NO ACCESS TOKEN")
            }
        } catch (e: Exception) {
            onStatus("DRIVE ERROR: " + (e.message ?: "RESULT FAILED").take(48))
        }
    }

    fun scheduleDebouncedPush(delayMs: Long) {
        if (!isConnected()) return
        debouncedRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable { syncNow(pushIfNeeded = true) }
        debouncedRunnable = r
        mainHandler.postDelayed(r, delayMs)
    }

    fun syncNow(pushIfNeeded: Boolean) {
        if (!isConnected()) return
        onStatus("DRIVE: SYNCING…")
        val req = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_APPDATA_SCOPE)))
            .build()
        Identity.getAuthorizationClient(activity)
            .authorize(req)
            .addOnSuccessListener { result ->
                if (result.hasResolution()) {
                    onStatus("DRIVE: RE-AUTH REQUIRED")
                } else {
                    val token = result.accessToken
                    if (!token.isNullOrEmpty()) {
                        runSyncWithToken(token, pushIfNeeded)
                    } else {
                        onStatus("DRIVE: TOKEN UNAVAILABLE")
                    }
                }
            }
            .addOnFailureListener { e ->
                onStatus("DRIVE OFFLINE: " + (e.message ?: "SYNC SKIPPED").take(40))
            }
    }

    private fun runSyncWithToken(accessToken: String, pushIfNeeded: Boolean) {
        executor.execute {
            try {
                var fileId = prefs.getString(PREF_FILE_ID, null)
                if (fileId.isNullOrEmpty()) {
                    fileId = findAppDataFileId(accessToken)
                    if (!fileId.isNullOrEmpty()) {
                        prefs.edit().putString(PREF_FILE_ID, fileId).apply()
                    }
                }

                var mergedChanged = false
                if (!fileId.isNullOrEmpty()) {
                    val remoteJson = downloadFile(accessToken, fileId)
                    if (!remoteJson.isNullOrBlank()) {
                        mergedChanged = memory.mergeFromJson(remoteJson)
                    }
                }

                if (pushIfNeeded || memory.isDirty() || fileId.isNullOrEmpty()) {
                    val payload = memory.exportToJson()
                    if (fileId.isNullOrEmpty()) {
                        val createdId = createAppDataFile(accessToken, payload)
                        prefs.edit().putString(PREF_FILE_ID, createdId).apply()
                    } else {
                        updateAppDataFile(accessToken, fileId, payload)
                    }
                    memory.markSynced()
                } else {
                    memory.markSynced()
                }

                mainHandler.post {
                    onStatus("DRIVE: SYNCED • " + memory.syncStatusSummary())
                    if (mergedChanged) onMerged()
                }
            } catch (e: ApiError) {
                if (e.code == 404) {
                    prefs.edit().remove(PREF_FILE_ID).apply()
                }
                mainHandler.post {
                    onStatus("DRIVE API ERROR (" + e.code + ")")
                }
            } catch (e: Exception) {
                mainHandler.post {
                    onStatus("DRIVE SYNC ERROR: " + (e.message ?: "UNKNOWN").take(42))
                }
            }
        }
    }

    private fun findAppDataFileId(token: String): String? {
        val q = URLEncoder.encode("name = '$MEMORY_FILE_NAME' and trashed = false", "UTF-8")
        val url = "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&fields=files(id,name)&q=$q"
        val res = httpCall("GET", url, token, null, null)
        val files = JSONObject(res).optJSONArray("files") ?: JSONArray()
        if (files.length() == 0) return null
        return files.getJSONObject(0).optString("id", null)
    }

    private fun downloadFile(token: String, fileId: String): String? {
        val url = "https://www.googleapis.com/drive/v3/files/$fileId?alt=media"
        return httpCall("GET", url, token, null, null)
    }

    private fun createAppDataFile(token: String, jsonContent: String): String {
        val boundary = "vicky_boundary_" + System.currentTimeMillis()
        val meta = JSONObject()
            .put("name", MEMORY_FILE_NAME)
            .put("parents", JSONArray().put("appDataFolder"))
            .toString()

        val body = buildString {
            append("--").append(boundary).append("
")
            append("Content-Type: application/json; charset=UTF-8

")
            append(meta).append("
")
            append("--").append(boundary).append("
")
            append("Content-Type: application/json; charset=UTF-8

")
            append(jsonContent).append("
")
            append("--").append(boundary).append("--")
        }

        val url = "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id"
        val res = httpCall("POST", url, token, "multipart/related; boundary=$boundary", body)
        return JSONObject(res).getString("id")
    }

    private fun updateAppDataFile(token: String, fileId: String, jsonContent: String) {
        val url = "https://www.googleapis.com/upload/drive/v3/files/$fileId?uploadType=media"
        httpCall("PATCH", url, token, "application/json; charset=UTF-8", jsonContent)
    }

    private fun httpCall(
        method: String,
        url: String,
        token: String,
        contentType: String?,
        body: String?
    ): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 25000
        conn.readTimeout = 45000
        conn.setRequestProperty("Authorization", "Bearer $token")
        if (contentType != null) {
            conn.setRequestProperty("Content-Type", contentType)
        }
        if (body != null) {
            conn.doOutput = true
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        if (code !in 200..299) {
            throw ApiError(code, text)
        }
        return text
    }
}
