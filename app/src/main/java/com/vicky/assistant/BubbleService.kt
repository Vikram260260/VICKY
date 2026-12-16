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
import android.os.PowerManager
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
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

        if (state == BST_IDLE) postInvalidateDelayed(200) else postInvalidateOnAnimation()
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
    private lateinit var memory: MemoryStore
    private var arcView: MiniArcView? = null
    private val handler = Handler(Looper.getMainLooper())

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null

    private var isAsking = false
    private var isSpeaking = false
    private var bubbleVisible = false
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        prefs = getSharedPreferences("vicky_prefs", MODE_PRIVATE)
        memory = MemoryStore(prefs)
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        tts = TextToSpeech(this) { st -> ttsReady = (st == TextToSpeech.SUCCESS) }
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundSafe()
        if (prefs.getBoolean("bubble_on", false)) showBubble() else hideBubble()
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
            val type = if (Build.VERSION.SDK_INT >= 34) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else if (Build.VERSION.SDK_INT >= 29) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                0
            }
            if (Build.VERSION.SDK_INT >= 29 && type != 0) {
                startForeground(9001, notif, type)
            } else {
                startForeground(9001, notif)
            }
        } catch (e: Exception) {
            try { startForeground(9001, notif) } catch (x: Exception) { }
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VickyBubble:voice")
                wakeLock?.setReferenceCounted(false)
            }
            wakeLock?.acquire(5 * 60 * 1000L)
        } catch (e: Exception) { }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (e: Exception) { }
    }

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
        var dragging = false; var lastTap = 0L; var longPressed = false
        val singleTap = Runnable { askFromBubble() }

        val metrics = resources.displayMetrics
        val screenH = metrics.heightPixels

        val longPressRunnable = Runnable {
            longPressed = true
            prefs.edit().putBoolean("bubble_on", false).apply()
            hideBubble()
            Toast.makeText(this, "बबल हटा दिया (Settings से फिर चालू करें)", Toast.LENGTH_SHORT).show()
        }

        v.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY
                    startX = params.x; startY = params.y
                    dragging = false
                    longPressed = false
                    handler.postDelayed(longPressRunnable, 600L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (abs(dx) > dp(8) || abs(dy) > dp(8)) {
                        dragging = true
                        handler.removeCallbacks(longPressRunnable)
                    }
                    if (dragging) {
                        params.x = startX + dx.toInt()
                        params.y = startY + dy.toInt()
                        wm.updateViewLayout(v, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(longPressRunnable)
                    if (!longPressed) {
                        if (dragging) {
                            val nearBottom = params.y + size >= screenH - dp(80)
                            if (nearBottom) {
                                prefs.edit().putBoolean("bubble_on", false).apply()
                                hideBubble()
                                Toast.makeText(this, "बबल हटा दिया", Toast.LENGTH_SHORT).show()
                            } else {
                                prefs.edit().putInt("bubble_x", params.x).putInt("bubble_y", params.y).apply()
                            }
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
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPressRunnable)
                    true
                }
                else -> false
            }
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
                if (prefs.getBoolean("conv", false)) {
                    handler.postDelayed({ askFromBubble() }, 1000)
                }
            }
            override fun onResults(r: Bundle?) {
                val list = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val q = if (!list.isNullOrEmpty()) list[0] else ""
                if (q.isBlank()) {
                    isAsking = false
                    arcView?.state = BST_IDLE
                    if (prefs.getBoolean("conv", false)) {
                        handler.postDelayed({ askFromBubble() }, 1000)
                    }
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

    private fun askNow(qIn: String) {
        val q = qIn.trim()
        val handledLocal = tryLocalCommand(q)
        if (handledLocal != null) {
            isAsking = false
            answerOut(handledLocal, saveReply = false)
            return
        }
        arcView?.state = BST_THINK
        val screen = VickyAccessibilityService.currentScreenText()
        Thread {
            val ans = try {
                askGeminiQuick(q, screen)
            } catch (e: Exception) {
                "क्षमा करें, अभी जवाब नहीं मिल पाया।"
            }
            handler.post { onModelReply(q, ans) }
        }.start()
    }

    private fun tryLocalCommand(raw: String): String? {
        val t = raw.lowercase(Locale.ROOT).trim()
        val hi = raw.any { it in '\u0900'..'\u097F' }
        fun r(h: String, e: String): String = if (hi) h else e

        val timePats = listOf(
            "what time", "current time", "what is the date", "today's date", "what day is it",
            "kitne baje", "kitna baja", "time kya", "samay kya",
            "aaj ki tarikh", "aaj ki date", "date kya", "aaj kaun sa din",
            "कितने बजे", "कितना बजा", "टाइम क्या", "समय क्या", "अभी का समय",
            "समय बताओ", "टाइम बताओ", "समय बता", "आज की तारीख", "आज की डेट",
            "डेट क्या", "तारीख क्या", "आज कौन सा दिन", "आज क्या दिन", "कौन सा दिन है"
        )
        if (timePats.any { t.contains(it) }) {
            val now = Date()
            val loc = if (hi) Locale("hi", "IN") else Locale.ENGLISH
            val dateS = SimpleDateFormat("EEEE, d MMMM yyyy", loc).format(now)
            val timeS = SimpleDateFormat("h:mm a", loc).format(now)
            return r("अभी समय $timeS है। आज $dateS है।", "It is $timeS, $dateS.")
        }

        val starts = listOf("remember that ", "remember ", "याद रखो कि ", "याद रखो ", "yaad rakho ")
        for (p in starts) {
            if (t.startsWith(p) && t.length > p.length + 2) {
                val text = raw.trim().substring(p.length).trim()
                memory.addNote(text)
                notifyChanged()
                return r("ठीक है, याद रख लिया।", "Noted. I will remember that.")
            }
        }
        val ends = listOf(
            "याद रखो", "याद रखना", "याद रखिए", "याद कर लो", "सुरक्षित कर लो", "सुरक्षित रखो",
            "सेव कर लो", "सेव कर दो", "नोट कर लो", "yaad rakho", "yaad rakhna", "save kar lo",
            "note kar lo", "remember this", "save this", "note this"
        )
        for (p in ends) {
            if (t.endsWith(p) && t.length > p.length + 4) {
                val text = raw.trim().substring(0, raw.trim().length - p.length).trim().trimEnd('।', '.', ',', ' ')
                if (text.isNotEmpty()) {
                    memory.addNote(text)
                    notifyChanged()
                    return r("ठीक है, याद रख लिया।", "Noted. I will remember that.")
                }
            }
        }
        return null
    }

    private fun notifyChanged() {
        prefs.edit().putBoolean("bubble_dirty", true).apply()
    }

    private fun askGeminiQuick(question: String, screenText: String): String {
        val enc = prefs.getString("k", null) ?: return "API key सेट नहीं है।"
        val apiKey = MemoryStore.decrypt(enc) ?: return "API key नहीं पढ़ी जा सकी।"
        val model = prefs.getString("model", "gemini-3.8-flash") ?: "gemini-3.8-flash"
        val notes = memory.notesSnapshot()
        val notesBlock = if (notes.isNotEmpty()) {
            "\nFacts remembered about the owner:\n" + notes.takeLast(40).joinToString("\n") { "- $it" }
        } else ""
        val owner = memory.ownerName()

        val nowEn = SimpleDateFormat("EEEE, d MMMM yyyy, h:mm a", Locale.ENGLISH).format(Date())
        val nowHi = SimpleDateFormat("EEEE, d MMMM yyyy, h:mm a", Locale("hi", "IN")).format(Date())
        val timeContext = "\nCURRENT DEVICE DATE AND TIME (exact local time—ALWAYS use this for any time/date question): $nowEn | $nowHi."

        val sys = "You are VICKY, a personal assistant for $owner. Reply in the user's language, 1-2 short sentences, plain text, no markdown, no actions.$notesBlock$timeContext\nIf screen text is provided, use it to answer about what is on screen. Screen text (may be empty): $screenText"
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

    private fun onModelReply(q: String, ans: String) {
        val clean = ans.replace("**", "").replace("__", "").replace("`", "").trim()
        try {
            memory.addHistory(System.currentTimeMillis(), q, clean)
            notifyChanged()
        } catch (e: Exception) { }
        answerOut(clean, saveReply = false)
    }

    private fun answerOut(text: String, saveReply: Boolean) {
        val clean = text.replace("**", "").replace("__", "").replace("`", "").trim()
        isAsking = false
        isSpeaking = true
        arcView?.state = BST_SPEAK
        val engine = tts
        if (engine == null || !ttsReady) {
            isSpeaking = false
            arcView?.state = BST_IDLE
            if (prefs.getBoolean("conv", false)) {
                handler.postDelayed({ askFromBubble() }, 1000)
            }
            return
        }
        acquireWakeLock()
        val hindi = clean.any { it in '\u0900'..'\u097F' }
        engine.language = if (hindi) Locale("hi", "IN") else Locale("en", "IN")
        engine.setPitch(0.85f)
        engine.setSpeechRate(0.92f)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) {
                handler.post {
                    isSpeaking = false
                    releaseWakeLock()
                    arcView?.state = BST_IDLE
                    if (prefs.getBoolean("conv", false)) {
                        handler.postDelayed({ askFromBubble() }, 800)
                    }
                }
            }
            override fun onError(id: String?) {
                handler.post {
                    isSpeaking = false
                    releaseWakeLock()
                    arcView?.state = BST_IDLE
                    if (prefs.getBoolean("conv", false)) {
                        handler.postDelayed({ askFromBubble() }, 800)
                    }
                }
            }
        })
        engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "bubble_reply")
    }

    override fun onDestroy() {
        releaseWakeLock()
        recognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        hideBubble()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
