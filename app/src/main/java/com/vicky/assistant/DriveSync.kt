package com.vicky.assistant

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.file"
private const val DRIVE_FILE_NAME = "vicky_memory.json"
private const val DRIVE_BACKUP_NAME = "vicky_memory_backup.json"
private const val PREF_FILE_ID = "drive_memory_file_id"
private const val PREF_BACKUP_ID = "drive_backup_file_id"
private const val PREF_LAST_BACKUP_DAY = "last_backup_day"

class DriveSync(
    private val activity: Activity,
    private val store: MemoryStore,
    private val isGuest: () -> Boolean,
    private val onMergedUi: () -> Unit,
    private val onStatusChanged: (String) -> Unit,
    private val onAuthResolutionNeeded: (Intent) -> Unit,
    private val onAuthFailedDialog: (String) -> Unit,
    private val sha1Provider: () -> String
) {

    private val prefs: SharedPreferences =
        activity.getSharedPreferences("vicky_prefs", Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val workerLock = Any()

    @Volatile
    private var running = false
    private var queuedPush = false
    private var debounceRunnable: Runnable? = null

    fun isConnected(): Boolean = prefs.getBoolean("drive_on", false)

    fun setConnected(connected: Boolean) {
        prefs.edit().putBoolean("drive_on", connected).apply()
        val st = if (connected) "DRIVE: CONNECTED" else "DRIVE: NOT CONNECTED"
        store.setSyncStatusOnly(st)
        onStatusChanged(st)
    }

    fun requestConnect() {
        val req = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_SCOPE)))
            .build()
        Identity.getAuthorizationClient(activity).authorize(req)
            .addOnSuccessListener { res ->
                if (res.hasResolution() && res.pendingIntent != null) {
                    onAuthResolutionNeeded(Intent().apply {
                        putExtra("pending_intent", res.pendingIntent)
                    })
                } else {
                    completeConnect()
                }
            }
            .addOnFailureListener { e -> showAuthError(e) }
    }

    fun handleAuthActivityResult(data: Intent?) {
        try {
            Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)
            completeConnect()
        } catch (e: Exception) {
            showAuthError(e)
        }
    }

    private fun completeConnect() {
        setConnected(true)
        syncNow(pushIfNeeded = true)
    }

    private fun showAuthError(e: Exception) {
        val code = if (e is ApiException) e.statusCode else -1
        var msg = "code $code\n${e.message ?: e.toString()}"
        if (code == 10) {
            msg += "\n\nइसका मतलब: Google को यह ऐप पहचान में नहीं आया। Settings में दिखे SHA-1 और package को Google Cloud के Android client से मिलाइए।"
        }
        msg += "\n\nAPP: ${activity.packageName}\nSHA-1: ${sha1Provider()}"
        onAuthFailedDialog(msg)
    }

    fun scheduleDebouncedPush(delayMs: Long = 2000L) {
        if (isGuest() || !isConnected()) return
        store.markDirty()
        debounceRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable { syncNow(pushIfNeeded = true) }
        debounceRunnable = r
        mainHandler.postDelayed(r, delayMs)
    }

    fun syncNow(pushIfNeeded: Boolean) {
        if (isGuest() || !isConnected()) return
        synchronized(workerLock) {
            if (running) {
                if (pushIfNeeded) queuedPush = true
                return
            }
            running = true
        }

        Thread {
            var statusMsg = store.syncStatusSummary()
            var mergedAny = false
            try {
                val token = fetchAccessToken()
                if (token == null) {
                    statusMsg = "DRIVE: permission needed - press CONNECT"
                    store.setSyncStatusOnly(statusMsg)
                } else {
                    val auth = mapOf("Authorization" to "Bearer $token")
                    val targetVersionAtStart = store.currentDirtyVersion()

                    // 1) PULL: Saved fileId first; fallback to name search only if missing or 404
                    val ids = resolveFileIds(auth, DRIVE_FILE_NAME, PREF_FILE_ID)
                    var primaryId = ids.firstOrNull().orEmpty()

                    for (id in ids) {
                        val remote = downloadFileContent(auth, id)
                        if (remote.isBlank()) continue
                        val changedHere = store.mergeRemoteJson(remote)
                        if (changedHere) {
                            mergedAny = true
                        }
                    }

                    // 2) PUSH: Only if requested, dirty, or file doesn't exist yet
                    val needsUpload = pushIfNeeded || store.isDirty() || primaryId.isEmpty()
                    if (needsUpload) {
                        if (primaryId.isEmpty()) {
                            primaryId = createJsonFile(auth, DRIVE_FILE_NAME)
                            if (primaryId.isNotEmpty()) {
                                prefs.edit().putString(PREF_FILE_ID, primaryId).apply()
                            }
                        }
                        if (primaryId.isNotEmpty()) {
                            val payload = store.toJsonPayload()
                            uploadJsonContent(auth, primaryId, payload)
                            updateDailySingleBackup(auth, payload)

                            // Heal duplicate files only AFTER successful merge + upload
                            if (ids.size > 1) {
                                for (extraId in ids.drop(1)) {
                                    trashFileQuietly(auth, extraId)
                                }
                            }

                            val nowStr = SimpleDateFormat("HH:mm", Locale.US).format(Date())
                            val currentVer = store.currentDirtyVersion()
                            if (currentVer == targetVersionAtStart) {
                                store.markSynced(currentVer, System.currentTimeMillis(), "DRIVE: synced $nowStr")
                            } else {
                                store.setSyncStatusOnly("DRIVE: synced $nowStr (new local edits queued)")
                            }
                        }
                    } else {
                        val nowStr = SimpleDateFormat("HH:mm", Locale.US).format(Date())
                        store.setSyncStatusOnly("DRIVE: checked $nowStr")
                    }
                    statusMsg = store.syncStatusSummary()
                }
            } catch (e: Exception) {
                statusMsg = "DRIVE error: ${(e.message ?: e.toString()).take(160)}"
                store.setSyncStatusOnly(statusMsg)
            } finally {
                var runAgain = false
                synchronized(workerLock) {
                    running = false
                    if (queuedPush) {
                        queuedPush = false
                        runAgain = true
                    }
                }
                mainHandler.post {
                    if (mergedAny) {
                        onMergedUi()
                    }
                    onStatusChanged(statusMsg)
                    if (runAgain) {
                        syncNow(pushIfNeeded = true)
                    }
                }
            }
        }.start()
    }

    private fun fetchAccessToken(): String? {
        val req = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_SCOPE)))
            .build()
        val res = Tasks.await(Identity.getAuthorizationClient(activity).authorize(req))
        return if (res.hasResolution()) null else res.accessToken
    }

    private fun resolveFileIds(
        auth: Map<String, String>,
        fileName: String,
        prefKey: String
    ): List<String> {
        val result = ArrayList<String>()
        val savedId = prefs.getString(prefKey, "") ?: ""
        if (savedId.isNotBlank()) {
            val metaUrl = "https://www.googleapis.com/drive/v3/files/$savedId?fields=id,trashed"
            try {
                val metaObj = JSONObject(http("GET", metaUrl, auth, null))
                if (!metaObj.optBoolean("trashed", false)) {
                    result.add(savedId)
                }
            } catch (e: ApiError) {
                if (e.code != 404) throw e
            }
        }

        val encodedQ = Uri.encode("name='$fileName' and trashed=false")
        val listUrl =
            "https://www.googleapis.com/drive/v3/files?spaces=drive&orderBy=modifiedTime%20desc&fields=files(id)&q=$encodedQ"
        val found = JSONObject(http("GET", listUrl, auth, null)).optJSONArray("files")
        if (found != null) {
            for (i in 0 until minOf(found.length(), 5)) {
                val id = found.getJSONObject(i).optString("id")
                if (id.isNotBlank() && !result.contains(id)) {
                    result.add(id)
                }
            }
        }
        if (result.isNotEmpty()) {
            prefs.edit().putString(prefKey, result[0]).apply()
        }
        return result
    }

    private fun downloadFileContent(auth: Map<String, String>, fileId: String): String {
        return http("GET", "https://www.googleapis.com/drive/v3/files/$fileId?alt=media", auth, null)
    }

    private fun createJsonFile(auth: Map<String, String>, fileName: String): String {
        val created = http(
            "POST",
            "https://www.googleapis.com/drive/v3/files",
            auth + mapOf("Content-Type" to "application/json"),
            """{"name":"$fileName","mimeType":"application/json"}"""
        )
        return JSONObject(created).optString("id")
    }

    private fun uploadJsonContent(auth: Map<String, String>, fileId: String, jsonPayload: String) {
        http(
            "POST",
            "https://www.googleapis.com/upload/drive/v3/files/$fileId?uploadType=media",
            auth + mapOf("Content-Type" to "application/json", "X-HTTP-Method-Override" to "PATCH"),
            jsonPayload
        )
    }

    // Single rolling backup file updated at most once per day (avoids creating daily dated files)
    private fun updateDailySingleBackup(auth: Map<String, String>, payload: String) {
        try {
            val day = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
            if (prefs.getString(PREF_LAST_BACKUP_DAY, "") == day) return
            val backupIds = resolveFileIds(auth, DRIVE_BACKUP_NAME, PREF_BACKUP_ID)
            var backupId = backupIds.firstOrNull().orEmpty()
            if (backupId.isEmpty()) {
                backupId = createJsonFile(auth, DRIVE_BACKUP_NAME)
                if (backupId.isNotEmpty()) {
                    prefs.edit().putString(PREF_BACKUP_ID, backupId).apply()
                }
            }
            if (backupId.isNotEmpty()) {
                uploadJsonContent(auth, backupId, payload)
                prefs.edit().putString(PREF_LAST_BACKUP_DAY, day).apply()
            }
        } catch (_: Exception) {
        }
    }

    private fun trashFileQuietly(auth: Map<String, String>, fileId: String) {
        try {
            http(
                "PATCH",
                "https://www.googleapis.com/drive/v3/files/$fileId",
                auth + mapOf("Content-Type" to "application/json"),
                """{"trashed":true}"""
            )
        } catch (_: Exception) {
        }
    }

    private fun http(method: String, url: String, headers: Map<String, String>, body: String?): String {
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

    fun showErrorAlert(msg: String) {
        AlertDialog.Builder(activity)
            .setTitle("Google Drive error")
            .setMessage(msg)
            .setPositiveButton("OK", null)
            .show()
    }
}
