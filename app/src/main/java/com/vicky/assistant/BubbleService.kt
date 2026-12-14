package com.vicky.assistant

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private const val BST_IDLE = 0
private const val BST_LISTEN = 1
private const val BST_THINK = 2
private const val BST_SPEAK = 3

private class MiniArcView(ctx: Context) : View(ctx) {
    var state = BST_IDLE
    private var smooth = 0.05f
    private var cur = Color.parseColor("#00D2FF")
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()
    private val dotLon = floatArrayOf(0f, 45f, 90f, 135f, 180f, 225f, 270f, 315f)
    private val dotLat = floatArrayOf(20f, -30f, 40f, -15f, 25f, -40f, 10f, 35f)

    private fun arcAt(c: Canvas, cx: Float, cy: Float, r: Float, start: Float, sweep: Float) {
        rect.set(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(rect, start, sweep, false, line)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val rr = minOf(width, height) / 2f - 1f
        val t = (SystemClock.uptimeMillis() % 1000000L) / 1000f

        val target = when (state) {
            BST_LISTEN -> Color.parseColor("#00E59B")
            BST_THINK -> Color.parseColor("#FFAA00")
            BST_SPEAK -> Color.parseColor("#00D2FF")
            else -> Color.parseColor("#00D2FF")
        }
        cur = lerpColor(cur, target, 0.12f)
        val c = cur
        val base = rr * 0.055f
        val tgt = when (state) {
            BST_LISTEN -> 0.75f
            BST_THINK -> 0.35f
            BST_SPEAK -> 0.55f + 0.35f * abs(sin(t * 7f))
            else -> 0.15f
        }
        smooth += (tgt - smooth) * 0.2f

        fill.shader = RadialGradient(
            cx, cy, rr,
            intArrayOf(Color.argb(45, Color.red(c), Color.green(c), Color.blue(c)), Color.TRANSPARENT),
            floatArrayOf(0.55f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, rr, fill)
        fill.shader = null

        line.pathEffect = null
        line.strokeWidth = base * 0.7f
        line.color = Color.argb(110, Color.red(c), Color.green(c), Color.blue(c))
        canvas.drawCircle(cx, cy, rr * 0.94f, line)

        line.strokeWidth = base * 1.3f
        line.color = Color.argb(220, Color.red(c), Color.green(c), Color.blue(c))
        arcAt(canvas, cx, cy, rr * 0.84f, 130f, 100f)
        arcAt(canvas, cx, cy, rr * 0.84f, 310f, 100f)

        fill.color = Color.parseColor("#F5C451")
        val ga = 200f + t * 25f
        line.strokeWidth = base * 1.2f
        line.color = Color.parseColor("#F5C451")
        arcAt(canvas, cx, cy, rr * 0.72f, ga, 55f)
        arcAt(canvas, cx, cy, rr * 0.72f, ga + 180f, 55f)

        val rs = rr * 0.45f * (1f + 0.04f * smooth + 0.02f * sin(t * 3f))
        fill.shader = RadialGradient(
            cx - rs * 0.25f, cy - rs * 0.25f, rs * 1.4f,
            intArrayOf(
                Color.argb(150, 180, 240, 255),
                Color.argb(70, Color.red(c), Color.green(c), Color.blue(c)),
                Color.argb(20, Color.red(c), Color.green(c), Color.blue(c))
            ),
            floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, rs, fill)
        fill.shader = null

        line.strokeWidth = base * 0.8f
        line.color = Color.argb(190, Color.red(c), Color.green(c), Color.blue(c))
        canvas.drawCircle(cx, cy, rs, line)

        val spin = t * (if (state == BST_THINK) 50f else 18f)
        line.strokeWidth = base * 0.45f
        line.color = Color.argb(70, Color.red(c), Color.green(c), Color.blue(c))
        for (k in 0 until 4) {
            val ph = Math.toRadians((spin + k * 45f).toDouble())
            val rx = (rs * abs(cos(ph))).toFloat()
            rect.set(cx - rx, cy - rs, cx + rx, cy + rs)
            canvas.drawOval(rect, line)
        }
        val rot = Math.toRadians((spin * 1.2f).toDouble())
        for (i in dotLon.indices) {
            val lo = Math.toRadians(dotLon[i].toDouble()) + rot
            val la = Math.toRadians(dotLat[i].toDouble())
            val px = cx + rs * (cos(la) * sin(lo)).toFloat()
            val py = cy + rs * sin(la).toFloat()
            val pz = (cos(la) * cos(lo)).toFloat()
            fill.color = Color.argb(if (pz > 0f) 230 else 80, 190, 245, 255)
            canvas.drawCircle(px, py, rr * 0.035f, fill)
        }

        line.strokeWidth = base * 0.9f
        line.color = Color.argb(170, Color.red(c), Color.green(c), Color.blue(c))
        for (side in -1..1 step 2) {
            path.reset()
            for (i in 0..24) {
                val u = i / 24f
                val x = cx + side * (rr * 0.45f + rr * 0.5f * u)
                val env = sin(Math.PI * u).toFloat()
                val y = cy + rr * (0.04f + 0.16f * smooth) * env * sin(u * 10.0 + t * 5.0).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, line)
        }

        postInvalidateOnAnimation()
    }

    private fun lerpColor(a: Int, b: Int, f: Float): Int {
        val r = Color.red(a) + ((Color.red(b) - Color.red(a)) * f).toInt()
        val g = Color.green(a) + ((Color.green(b) - Color.green(a)) * f).toInt()
        val bl = Color.blue(a) + ((Color.blue(b) - Color.blue(a)) * f).toInt()
        return Color.rgb(r, g, bl)
    }
}

class BubbleService : Service() {

    private lateinit var prefs: SharedPreferences
    private lateinit var wm: WindowManager
    private var arcView: MiniArcView? = null
    private val handler = Handler(Looper.getMainLooper())

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null
    private var wakeRecognizer: SpeechRecognizer? = null

    private var isAsking = false
    private var isSpeaking = false
    private var bubbleVisible = false
    private var wakeRunning = false

    private val wakeRunnable = object : Runnable {
        override fun run() {
            wakeRunning = false
            if (!prefs.getBoolean("bubble_wake", false)) return
            if (isAsking || isSpeaking) {
                handler.postDelayed(this, 1000)
                return
            }
            startWakeListening()
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = getSharedPreferences("vicky_prefs", MODE_PRIVATE)
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        tts = TextToSpeech(this) { st -> ttsReady = (st == TextToSpeech.SUCCESS) }
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundSafe()
        if (prefs.getBoolean("bubble_on", false)) showBubble() else hideBubble()
        if (prefs.getBoolean("bubble_wake", false)) {
            scheduleWake(600)
        } else {
            stopWake()
        }
        return START_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel("vicky_bubble", "VICKY Bubble", NotificationManager.IMPORTANCE_LOW)
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        }
    }

    private fun startForegroundSafe() {
        val notif: Notification = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, "vicky_bubble")
                .setContentTitle("VICKY")
                .setContentText("Floating assistant सक्रिय है")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("VICKY")
                .setContentText("Floating assistant सक्रिय है")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .build()
        }
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val type = if (Build.VERSION.SDK_INT >= 34) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                }
                startForeground(9001, notif, type)
            } else {
                startForeground(9001, notif)
            }
        } catch (e: Exception) {
            try {
                startForeground(9001, notif)
            } catch (x: Exception) { }
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun showBubble() {
        if (bubbleVisible || arcView != null) return
        if (Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.canDrawOverlays(this)) return
        val v = MiniArcView(this)
        val size = dp(58)
        val params = WindowManager.LayoutParams(
            size, size,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("bubble_x", dp(16))
            y = prefs.getInt("bubble_y", dp(220))
        }
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0
        var dragging = false; var lastTap = 0L
        val singleTap = Runnable { askFromBubble() }

        v.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY
                    startX = params.x; startY = params.y
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (abs(dx) > dp(6) || abs(dy) > dp(6)) dragging = true
                    if (dragging) {
                        params.x = startX + dx.toInt()
                        params.y = startY + dy.toInt()
                        wm.updateViewLayout(v, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        prefs.edit().putInt("bubble_x", params.x).putInt("bubble_y", params.y).apply()
                    } else {
                        val now = SystemClock.uptimeMillis()
                        if (now - lastTap < 320L) {
                            handler.removeCallbacks(singleTap)
                            lastTap = 0L
                            openMainApp()
                        } else {
                            lastTap = now
                            handler.postDelayed(singleTap, 320L)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }
        v.setOnLongClickListener {
            prefs.edit().putBoolean("bubble_on", false).apply()
            hideBubble()
            Toast.makeText(this, "बबल हटा दिया (Settings से फिर चालू करें)", Toast.LENGTH_SHORT).show()
            true
        }
        try {
            wm.addView(v, params)
            arcView = v
            bubbleVisible = true
        } catch (e: Exception) { }
    }

    private fun hideBubble() {
        val v = arcView
        if (v != null) {
            try { wm.removeView(v) } catch (e: Exception) { }
        }
        arcView = null
        bubbleVisible = false
    }

    private fun openMainApp() {
        val i = Intent(this, MainActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        try { startActivity(i) } catch (e: Exception) { }
    }

    private fun askFromBubble() {
        if (isAsking || isSpeaking) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "पहले VICKY ऐप में Mic की अनुमति दें", Toast.LENGTH_SHORT).show()
            openMainApp()
            return
        }
        stopWake()
        isAsking = true
        arcView?.state = BST_LISTEN
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        }
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(r: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(e: Int) {
                isAsking = false
                arcView?.state = BST_IDLE
                scheduleWake(900)
            }
            override fun onResults(r: Bundle?) {
                val list = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val q = if (!list.isNullOrEmpty()) list[0] else ""
                if (q.isBlank()) {
                    isAsking = false
                    arcView?.state = BST_IDLE
                    scheduleWake(900)
                    return
                }
                askNow(q)
            }
            override fun onPartialResults(p: Bundle?) {}
            override fun onEvent(e: Int, p: Bundle?) {}
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.getString("lang", "hi-IN") ?: "hi-IN")
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        recognizer?.startListening(i)
    }

    private fun askNow(q: String) {
        arcView?.state = BST_THINK
        val screen = VickyAccessibilityService.currentScreenText()
        Thread {
            val ans = try {
                askGeminiQuick(q, screen)
            } catch (e: Exception) {
                "क्षमा करें, अभी जवाब नहीं मिल पाया।"
            }
            handler.post { answerOut(ans) }
        }.start()
    }

    private fun askGeminiQuick(question: String, screenText: String): String {
        val enc = prefs.getString("k", null) ?: return "API key सेट नहीं है।"
        val apiKey = MemoryStore.decrypt(enc) ?: return "API key नहीं पढ़ी जा सकी।"
        val model = prefs.getString("model", "gemini-3.8-flash") ?: "gemini-3.8-flash"
        val sys = "You are VICKY, a personal assistant. Reply in the user's language, 1-2 short sentences, plain text, no markdown, no actions. If screen text is provided, use it to answer about what is on screen. Screen text (may be empty): $screenText"
        val steps = JSONArray().put(
            JSONObject().put("type", "user_input").put(
                "content", JSONArray().put(JSONObject().put("type", "text").put("text", question))
            )
        )
        val body = JSONObject()
            .put("model", model)
            .put("input", steps)
            .put("system_instruction", sys)
            .put("generation_config", JSONObject().put("max_output_tokens", 512).put("thinking_level", "low"))
        val raw = httpRequest(
            "POST",
            "https://generativelanguage.googleapis.com/v1beta/interactions",
            mapOf("x-goog-api-key" to apiKey, "Content-Type" to "application/json"),
            body.toString()
        )
        val root = JSONObject(raw)
        val out = StringBuilder()
        val arr = root.optJSONArray("steps")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val st = arr.getJSONObject(i)
                if (st.optString("type") == "model_output") {
                    val content = st.optJSONArray("content") ?: continue
                    for (j in 0 until content.length()) {
                        val c = content.getJSONObject(j)
                        if (c.optString("type") == "text") out.append(c.optString("text"))
                    }
                }
            }
        }
        return out.toString().trim().ifEmpty { "जवाब खाली आया।" }
    }

    private fun answerOut(text: String) {
        val clean = text.replace("**", "").replace("__", "").replace("`", "").trim()
        isAsking = false
        isSpeaking = true
        arcView?.state = BST_SPEAK
        val engine = tts
        if (engine == null || !ttsReady) {
            isSpeaking = false
            arcView?.state = BST_IDLE
            scheduleWake(900)
            return
        }
        val hindi = clean.any { it in '\u0900'..'\u097F' }
        engine.language = if (hindi) Locale("hi", "IN") else Locale("en", "IN")
        engine.setPitch(0.85f)
        engine.setSpeechRate(0.92f)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) {
                handler.post {
                    isSpeaking = false
                    arcView?.state = BST_IDLE
                    scheduleWake(900)
                }
            }
            override fun onError(id: String?) {
                handler.post {
                    isSpeaking = false
                    arcView?.state = BST_IDLE
                    scheduleWake(900)
                }
            }
        })
        engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "bubble_reply")
    }

    private fun scheduleWake(delay: Long) {
        if (!prefs.getBoolean("bubble_wake", false)) return
        handler.removeCallbacks(wakeRunnable)
        handler.postDelayed(wakeRunnable, delay)
    }

    private fun startWakeListening() {
        if (wakeRunning) return
        if (isAsking || isSpeaking) {
            scheduleWake(900)
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            scheduleWake(2000)
            return
        }
        wakeRunning = true
        if (wakeRecognizer == null) {
            wakeRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        }
        wakeRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(r: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(e: Int) {
                wakeRunning = false
                scheduleWake(1200)
            }
            override fun onResults(r: Bundle?) {
                wakeRunning = false
                val list = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val raw = if (!list.isNullOrEmpty()) list[0] else ""
                if (handleWakeText(raw)) {
                    // handled; wait for next cycle
                }
                scheduleWake(700)
            }
            override fun onPartialResults(p: Bundle?) {
                val list = p?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val raw = if (!list.isNullOrEmpty()) list[0] else ""
                if (looksLikeQuestion(raw)) {
                    try { wakeRecognizer?.cancel() } catch (e: Exception) { }
                    wakeRunning = false
                    handler.removeCallbacks(wakeRunnable)
                    askNow(raw.trim())
                }
            }
            override fun onEvent(e: Int, p: Bundle?) {}
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.getString("lang", "hi-IN") ?: "hi-IN")
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        try { wakeRecognizer?.startListening(i) } catch (e: Exception) { wakeRunning = false }
    }

    private fun looksLikeQuestion(raw: String): Boolean {
        val t = raw.lowercase(Locale.ROOT).trim()
        if (t.isEmpty()) return false
        val wake = listOf("vicky", "विकी", "विकि", "viki", "vicky,")
        return wake.any { t.startsWith(it) || t.contains(" $it ") } && t.length > 6
    }

    private fun handleWakeText(rawIn: String): Boolean {
        val raw = rawIn.lowercase(Locale.ROOT).trim()
        if (raw.isEmpty()) return false
        val hideWords = listOf(
            "vicky jao", "vicky jaao", "leave from here", "vicky leave",
            "vicky hato", "vicky hat jao", "विकी जाओ", "विकी हटो",
            "विकी हट जाओ", "vicky band karo", "vicky chup"
        )
        val showWords = listOf(
            "vicky aao", "vicky aa jao", "vicky yahan aao", "vicky yahaan aao",
            "vicky wapas aao", "विकी आओ", "विकी आ जाओ",
            "विकी यहाँ आओ", "विकी यहां आओ", "vicky yaha aao"
        )
        if (hideWords.any { raw.contains(it) }) {
            if (bubbleVisible) {
                prefs.edit().putBoolean("bubble_on", false).apply()
                hideBubble()
                Toast.makeText(this, "VICKY हट गया", Toast.LENGTH_SHORT).show()
            }
            return true
        }
        if (showWords.any { raw.contains(it) }) {
            if (!bubbleVisible) {
                prefs.edit().putBoolean("bubble_on", true).apply()
                showBubble()
            }
            return true
        }
        if (looksLikeQuestion(raw)) {
            try { wakeRecognizer?.cancel() } catch (e: Exception) { }
            wakeRunning = false
            handler.removeCallbacks(wakeRunnable)
            askNow(rawIn.trim())
            return true
        }
        return false
    }

    private fun stopWake() {
        handler.removeCallbacks(wakeRunnable)
        wakeRunning = false
        try { wakeRecognizer?.cancel() } catch (e: Exception) { }
    }

    override fun onDestroy() {
        stopWake()
        recognizer?.destroy()
        wakeRecognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        hideBubble()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
