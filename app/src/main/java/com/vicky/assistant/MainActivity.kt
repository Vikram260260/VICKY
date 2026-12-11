package com.vicky.assistant

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.math.sin

private const val DEFAULT_MODEL = "gemini-4-hydrogen"
private const val KEY_ALIAS = "vicky_master_key"
private const val REQ_UNLOCK = 101
private const val REQ_SETTINGS = 102
private const val REQ_MIC = 103
private const val ST_IDLE = 0
private const val ST_LISTEN = 1
private const val ST_THINK = 2
private const val ST_SPEAK = 3

private val C_BG = Color.parseColor("#020813")
private val C_PANEL = Color.parseColor("#B806142A")
private val C_BORDER = Color.parseColor("#4700F0FF")
private val C_CYAN = Color.parseColor("#00F0FF")
private val C_CYAN_DIM = Color.parseColor("#9900F0FF")
private val C_TEXT = Color.parseColor("#E0F7FF")
private val C_USER_BG = Color.parseColor("#4038BDF8")
private val C_USER_BORDER = Color.parseColor("#6638BDF8")
private val C_AI_BG = Color.parseColor("#99083344")
private val C_AI_BORDER = Color.parseColor("#4D22D3EE")
private val C_GREEN = Color.parseColor("#00E59B")
private val C_AMBER = Color.parseColor("#FF9900")
private val C_RED = Color.parseColor("#FB7185")
private val ORB_C1 = Color.parseColor("#7CEEFF")
private val ORB_C2 = Color.parseColor("#00B8FF")
private val ORB_G1 = Color.parseColor("#6EFFD8")
private val ORB_G2 = Color.parseColor("#00E59B")
private val ORB_A1 = Color.parseColor("#FFD27D")
private val ORB_A2 = Color.parseColor("#FF9900")

private val SYSTEM_PROMPT = """
You are VICKY, a personal AI voice assistant for one owner. You are confident, relaxed and empathetic.
Language rule: always reply in the language the user wrote or spoke. Hindi in Devanagari gets Hindi in Devanagari. English gets English. Hinglish (Hindi in Roman letters, or mixed) gets natural Hinglish. Never switch language on your own.
Do not greet or introduce yourself unless the user greets you first.
Reply in plain text only. No markdown, no asterisks, no hash signs, no tables, because replies are shown in a simple text view and read aloud.
If the user's message starts with [VOICE], first give a short answer of 2-3 sentences. Give the full detailed answer only when the user says "पूरा बताओ" or "full batao". Never mention the [VOICE] tag.
Use Google Search, when it is available, for fresh facts such as news, prices, scores or weather, and mention the source briefly.
Never ask for or repeat the user's API key or passwords.
""".trimIndent()

private class ApiError(val code: Int, val body: String) : Exception(body)

private class ArcView(ctx: Context) : View(ctx) {
    var state = ST_IDLE
    private var s = 1f
    private var dOuterA: DashPathEffect? = null
    private var dOuterB: DashPathEffect? = null
    private var dMidA: DashPathEffect? = null
    private var dMidB: DashPathEffect? = null
    private var dInner: DashPathEffect? = null
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val orb = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = C_BG
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        s = minOf(w, h) / 300f
        dOuterA = DashPathEffect(floatArrayOf(4f * s, 6f * s), 0f)
        dOuterB = DashPathEffect(floatArrayOf(45f * s, 20f * s, 12f * s, 20f * s), 0f)
        dMidA = DashPathEffect(floatArrayOf(70f * s, 35f * s, 15f * s, 35f * s), 0f)
        dMidB = DashPathEffect(floatArrayOf(2f * s, 8f * s), 0f)
        dInner = DashPathEffect(floatArrayOf(30f * s, 25f * s), 0f)
    }

    private fun ringAt(canvas: Canvas, cx: Float, cy: Float, r: Float, width: Float, color: Int, fx: DashPathEffect?) {
        ring.strokeWidth = width * s
        ring.color = color
        ring.pathEffect = fx
        canvas.drawCircle(cx, cy, r * s, ring)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val now = SystemClock.uptimeMillis()

        val a1 = (now % 28000L) / 28000f * 360f
        val a2 = 360f - (now % 18000L) / 18000f * 360f
        val fast = if (state == ST_THINK) 2500L else 9000L
        val a3 = (now % fast) / fast.toFloat() * 360f

        canvas.save()
        canvas.rotate(a1, cx, cy)
        ringAt(canvas, cx, cy, 138f, 1f, Color.argb(56, 0, 240, 255), dOuterA)
        ringAt(canvas, cx, cy, 130f, 2f, Color.argb(115, 0, 240, 255), dOuterB)
        canvas.restore()

        canvas.save()
        canvas.rotate(a2, cx, cy)
        ringAt(canvas, cx, cy, 108f, 3f, Color.argb(140, 56, 189, 248), dMidA)
        ringAt(canvas, cx, cy, 98f, 1f, Color.argb(64, 0, 240, 255), dMidB)
        canvas.restore()

        canvas.save()
        canvas.rotate(a3, cx, cy)
        ringAt(canvas, cx, cy, 76f, 2.5f, Color.argb(178, 125, 211, 252), dInner)
        canvas.restore()

        ring.pathEffect = null
        ring.color = C_CYAN
        ring.strokeWidth = 2f * s
        canvas.drawLine(cx, cy - 144f * s, cx, cy - 128f * s, ring)
        canvas.drawLine(cx, cy + 128f * s, cx, cy + 144f * s, ring)
        canvas.drawLine(cx - 144f * s, cy, cx - 128f * s, cy, ring)
        canvas.drawLine(cx + 128f * s, cy, cx + 144f * s, cy, ring)

        val period = when (state) {
            ST_SPEAK -> 650.0
            ST_LISTEN -> 1100.0
            else -> 3500.0
        }
        val amp = if (state == ST_SPEAK || state == ST_LISTEN) 0.12 else 0.05
        val pulse = (1.0 + amp * sin((now % 100000L).toDouble() / period * 6.2831853)).toFloat()
        val r = 56f * s * pulse

        val c1: Int
        val c2: Int
        val glow: Int
        when (state) {
            ST_LISTEN -> {
                c1 = ORB_G1
                c2 = ORB_G2
                glow = C_GREEN
            }
            ST_THINK -> {
                c1 = ORB_A1
                c2 = ORB_A2
                glow = C_AMBER
            }
            else -> {
                c1 = ORB_C1
                c2 = ORB_C2
                glow = C_CYAN
            }
        }

        orb.shader = RadialGradient(
            cx, cy, r * 2.2f,
            intArrayOf((glow and 0x00FFFFFF) or 0x55000000, Color.TRANSPARENT),
            floatArrayOf(0.3f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r * 2.2f, orb)
        orb.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(Color.WHITE, c1, c2, Color.TRANSPARENT),
            floatArrayOf(0f, 0.28f, 0.6f, 0.95f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, orb)

        txt.textSize = 15f * s
        canvas.drawText("VICKY", cx, cy - 2f * s, txt)
        txt.textSize = 9f * s
        val lab = when (state) {
            ST_LISTEN -> "LISTENING"
            ST_THINK -> "THINKING"
            ST_SPEAK -> "SPEAKING"
            else -> "TAP MIC"
        }
        canvas.drawText(lab, cx, cy + 14f * s, txt)

        postInvalidateOnAnimation()
    }
}

private class WaveView(ctx: Context) : View(ctx) {
    var level = 0.05f
    private var smooth = 0.05f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = C_CYAN
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        smooth += (level - smooth) * 0.15f
        val n = 36
        val w = width.toFloat()
        val h = height.toFloat()
        val gap = w / n
        val tt = (SystemClock.uptimeMillis() % 100000L) / 1000.0
        p.strokeWidth = gap * 0.45f
        for (i in 0 until n) {
            val wave = 0.5 + 0.5 * sin(tt * 7.0 + i * 0.55) * sin(tt * 3.1 + i * 0.21)
            val bh = (h * 0.8f * (0.08f + smooth * wave.toFloat())).coerceAtMost(h * 0.9f)
            val x = gap * i + gap / 2f
            canvas.drawLine(x, h / 2f - bh / 2f, x, h / 2f + bh / 2f, p)
        }
        postInvalidateOnAnimation()
    }
}

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var mainLayout: LinearLayout
    private lateinit var topArea: LinearLayout
    private lateinit var arc: ArcView
    private lateinit var wave: WaveView
    private lateinit var statusPill: TextView
    private lateinit var micBtn: Button
    private lateinit var langBtn: TextView
    private lateinit var chatBox: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var settingsPanel: ScrollView
    private lateinit var lockOverlay: LinearLayout
    private lateinit var keyInput: EditText
    private lateinit var keyStatus: TextView
    private lateinit var modelInput: EditText
    private lateinit var searchSwitch: Switch

    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var state = ST_IDLE
    private var listening = false
    private var sendBusy = false
    private var unlocked = false
    private var authInProgress = false
    private var pausedAt = 0L
    private var langTag = "hi-IN"
    private val history = ArrayList<Pair<Boolean, String>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = C_BG
        window.navigationBarColor = C_BG
        prefs = getSharedPreferences("vicky_prefs", MODE_PRIVATE)
        langTag = prefs.getString("lang", "hi-IN") ?: "hi-IN"
        setContentView(buildUi())
        tts = TextToSpeech(this) { st -> ttsReady = (st == TextToSpeech.SUCCESS) }
        setState(ST_IDLE)
        mainLayout.requestFocus()
    }

    override fun onResume() {
        super.onResume()
        if (authInProgress) return
        if (!unlocked || System.currentTimeMillis() - pausedAt > 60000L) {
            unlocked = false
            lockOverlay.visibility = View.VISIBLE
            authenticate(REQ_UNLOCK)
        }
    }

    override fun onPause() {
        super.onPause()
        pausedAt = System.currentTimeMillis()
        stopEverything()
    }

    override fun onDestroy() {
        super.onDestroy()
        recognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (settingsPanel.visibility == View.VISIBLE) closeSettings() else super.onBackPressed()
    }

    // ---------- UI helpers ----------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()

    private fun box(fill: Int, stroke: Int, radiusDp: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(fill)
        g.cornerRadius = dp(radiusDp).toFloat()
        g.setStroke(dp(1), stroke)
        return g
    }

    private fun label(text: String, sizeSp: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = sizeSp
        t.setTextColor(color)
        t.typeface = Typeface.create(Typeface.MONOSPACE, if (bold) Typeface.BOLD else Typeface.NORMAL)
        return t
    }

    private fun chip(text: String): TextView {
        val t = label(text, 13f, C_CYAN, true)
        t.gravity = Gravity.CENTER
        t.setPadding(dp(12), dp(8), dp(12), dp(8))
        t.background = box(Color.argb(38, 0, 240, 255), C_BORDER, 14)
        return t
    }

    private fun hudButton(text: String, filled: Boolean, color: Int): Button {
        val b = Button(this)
        b.text = text
        b.isAllCaps = false
        b.textSize = 13f
        b.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        b.setTextColor(if (filled) C_BG else color)
        b.minHeight = 0
        b.minimumHeight = 0
        b.setPadding(dp(18), dp(10), dp(18), dp(10))
        if (filled) {
            val g = GradientDrawable()
            g.setColor(color)
            g.cornerRadius = dp(24).toFloat()
            b.background = g
        } else {
            b.background = box(Color.TRANSPARENT, color, 24)
        }
        b.stateListAnimator = null
        return b
    }

    private fun buildUi(): View {
        val mp = ViewGroup.LayoutParams.MATCH_PARENT
        val wc = ViewGroup.LayoutParams.WRAP_CONTENT

        val rootFrame = FrameLayout(this)
        rootFrame.setBackgroundColor(C_BG)

        val main = LinearLayout(this)
        main.orientation = LinearLayout.VERTICAL
        main.isFocusableInTouchMode = true
        main.setPadding(dp(14), dp(10), dp(14), dp(10))
        mainLayout = main

        // ----- header -----
        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        val titleBox = LinearLayout(this)
        titleBox.orientation = LinearLayout.VERTICAL
        val title = label("V.I.C.K.Y.", 20f, C_CYAN, true)
        title.letterSpacing = 0.2f
        title.setShadowLayer(14f, 0f, 0f, C_CYAN)
        val sub = label("PERSONAL AI SYSTEM", 9f, C_CYAN_DIM, false)
        sub.letterSpacing = 0.15f
        titleBox.addView(title)
        titleBox.addView(sub)
        header.addView(titleBox, LinearLayout.LayoutParams(0, wc, 1f))
        langBtn = chip(if (langTag == "hi-IN") "HI" else "EN")
        langBtn.setOnClickListener { toggleLang() }
        val gear = chip("⚙")
        gear.setOnClickListener { openSettings() }
        header.addView(langBtn, LinearLayout.LayoutParams(wc, wc).apply { leftMargin = dp(8) })
        header.addView(gear, LinearLayout.LayoutParams(wc, wc).apply { leftMargin = dp(8) })
        main.addView(header, LinearLayout.LayoutParams(mp, wc))

        // ----- status pill -----
        statusPill = label("ONLINE • STANDBY", 11f, C_CYAN, true)
        statusPill.gravity = Gravity.CENTER
        statusPill.setPadding(dp(14), dp(5), dp(14), dp(5))
        statusPill.background = box(Color.argb(38, 0, 240, 255), C_BORDER, 14)
        main.addView(statusPill, LinearLayout.LayoutParams(wc, wc).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(10)
        })

        // ----- reactor + wave + controls -----
        topArea = LinearLayout(this)
        topArea.orientation = LinearLayout.VERTICAL
        topArea.gravity = Gravity.CENTER_HORIZONTAL

        arc = ArcView(this)
        arc.setOnClickListener { toggleVoice() }
        topArea.addView(arc, LinearLayout.LayoutParams(mp, dp(230)))

        wave = WaveView(this)
        val waveBox = FrameLayout(this)
        waveBox.background = box(C_PANEL, C_BORDER, 16)
        waveBox.addView(wave, FrameLayout.LayoutParams(mp, mp))
        topArea.addView(waveBox, LinearLayout.LayoutParams(mp, dp(46)))

        val controls = LinearLayout(this)
        controls.orientation = LinearLayout.HORIZONTAL
        controls.gravity = Gravity.CENTER
        micBtn = hudButton("ACTIVATE VOICE", true, C_CYAN)
        micBtn.setOnClickListener { toggleVoice() }
        val stopBtn = hudButton("■", false, C_CYAN)
        stopBtn.setOnClickListener { stopEverything() }
        controls.addView(micBtn, LinearLayout.LayoutParams(wc, wc))
        controls.addView(stopBtn, LinearLayout.LayoutParams(wc, wc).apply { leftMargin = dp(10) })
        topArea.addView(controls, LinearLayout.LayoutParams(mp, wc).apply { topMargin = dp(10) })
        main.addView(topArea, LinearLayout.LayoutParams(mp, wc))

        // ----- chat terminal -----
        val chatPanel = LinearLayout(this)
        chatPanel.orientation = LinearLayout.VERTICAL
        chatPanel.background = box(C_PANEL, C_BORDER, 20)
        chatPanel.setPadding(dp(12), dp(10), dp(12), dp(10))

        val chatHead = LinearLayout(this)
        chatHead.orientation = LinearLayout.HORIZONTAL
        chatHead.gravity = Gravity.CENTER_VERTICAL
        val chatTitle = label("● COMM TERMINAL", 11f, C_CYAN, true)
        val clear = label("CLEAR LOG", 10f, C_CYAN_DIM, false)
        clear.setPadding(dp(8), dp(4), dp(0), dp(4))
        clear.setOnClickListener { clearChat() }
        chatHead.addView(chatTitle, LinearLayout.LayoutParams(0, wc, 1f))
        chatHead.addView(clear)
        chatPanel.addView(chatHead, LinearLayout.LayoutParams(mp, wc))

        scroll = ScrollView(this)
        chatBox = LinearLayout(this)
        chatBox.orientation = LinearLayout.VERTICAL
        scroll.addView(chatBox, ViewGroup.LayoutParams(mp, wc))
        chatPanel.addView(scroll, LinearLayout.LayoutParams(mp, 0, 1f).apply {
            topMargin = dp(6)
            bottomMargin = dp(6)
        })

        val inputRow = LinearLayout(this)
        inputRow.orientation = LinearLayout.HORIZONTAL
        inputRow.gravity = Gravity.CENTER_VERTICAL
        input = EditText(this)
        input.hint = "Type a command…"
        input.setHintTextColor(C_CYAN_DIM)
        input.setTextColor(C_TEXT)
        input.textSize = 15f
        input.background = box(Color.argb(204, 2, 8, 19), C_BORDER, 14)
        input.setPadding(dp(12), dp(8), dp(12), dp(8))
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        input.maxLines = 3
        input.setOnFocusChangeListener { _, has ->
            topArea.visibility = if (has) View.GONE else View.VISIBLE
        }
        val micSmall = chip("🎤")
        micSmall.setOnClickListener { toggleVoice() }
        val sendBtn = hudButton("➤", true, C_CYAN)
        sendBtn.setOnClickListener { sendTyped() }
        inputRow.addView(input, LinearLayout.LayoutParams(0, wc, 1f))
        inputRow.addView(micSmall, LinearLayout.LayoutParams(wc, wc).apply { leftMargin = dp(6) })
        inputRow.addView(sendBtn, LinearLayout.LayoutParams(wc, wc).apply { leftMargin = dp(6) })
        chatPanel.addView(inputRow, LinearLayout.LayoutParams(mp, wc))
        main.addView(chatPanel, LinearLayout.LayoutParams(mp, 0, 1f).apply { topMargin = dp(10) })
        rootFrame.addView(main, FrameLayout.LayoutParams(mp, mp))

        // ----- settings panel (hidden) -----
        settingsPanel = ScrollView(this)
        settingsPanel.setBackgroundColor(C_BG)
        settingsPanel.visibility = View.GONE
        val sp = LinearLayout(this)
        sp.orientation = LinearLayout.VERTICAL
        sp.setPadding(dp(18), dp(24), dp(18), dp(24))
        sp.addView(label("SYSTEM CO