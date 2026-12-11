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
import android.speech.tts.Voice
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.text.SimpleDateFormat
import java.util.*
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.math.sin

private const val DEFAULT_MODEL = "gemini-3.8-flash"
private const val KEY_ALIAS = "vicky_master_key"
private const val REQ_UNLOCK = 101
private const val REQ_SETTINGS = 102
private const val REQ_MIC = 103
private const val REQ_EXIT_GUEST = 104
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

private val MODEL_OPTIONS = arrayOf(
    "gemini-3.8-flash",
    "gemini-3.5-flash-lite",
    "gemini-3.1-flash-lite",
    "gemini-4-hydrogen",
    "gemini-4-neon"
)

private class ApiError(val code: Int, val body: String) : Exception(body)

private class ArcView(ctx: Context) : View(ctx) {
    var state = ST_IDLE
    var mood = 0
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
        when {
            state == ST_LISTEN -> { c1 = ORB_G1; c2 = ORB_G2; glow = C_GREEN }
            state == ST_THINK -> { c1 = ORB_A1; c2 = ORB_A2; glow = C_AMBER }
            mood == 2 -> { c1 = Color.parseColor("#FF8A80"); c2 = C_RED; glow = C_RED }
            mood == 1 -> { c1 = ORB_G1; c2 = C_GREEN; glow = C_GREEN }
            else -> { c1 = ORB_C1; c2 = ORB_C2; glow = C_CYAN }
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
    private lateinit var modelSpinner: Spinner
    private lateinit var searchSwitch: Switch
    private lateinit var continuousSwitch: Switch
    private lateinit var guestSwitch: Switch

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
    private var isGuestMode = false
    private var continuousMode = false

    private val ownerHistory = ArrayList<Pair<Boolean, String>>()
    private val guestHistory = ArrayList<Pair<Boolean, String>>()

    private val history: ArrayList<Pair<Boolean, String>>
        get() = if (isGuestMode) guestHistory else ownerHistory

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = C_BG
        window.navigationBarColor = C_BG
        prefs = getSharedPreferences("vicky_prefs", MODE_PRIVATE)
        langTag = prefs.getString("lang", "hi-IN") ?: "hi-IN"
        continuousMode = prefs.getBoolean("continuous", false)
        isGuestMode = prefs.getBoolean("guest", false)
        setContentView(buildUi())
        initTts()
        setState(ST_IDLE)
        updateGuestUi()
        mainLayout.requestFocus()
    }

    private fun initTts() {
        tts = TextToSpeech(this) { st ->
            ttsReady = (st == TextToSpeech.SUCCESS)
            if (ttsReady) {
                // Male, calm, controlled voice settings
                tts?.setPitch(0.85f)          // थोड़ा कम pitch = पुरुष आवाज़
                tts?.setSpeechRate(0.92f)     // शांत और अनुशासित
                trySelectMaleVoice()
            }
        }
    }

    private fun trySelectMaleVoice() {
        val engine = tts ?: return
        val voices = engine.voices ?: return
        // Prefer male Hindi or English voice
        val preferred = voices.firstOrNull {
            it.locale.language == "hi" && it.name.contains("male", true)
        } ?: voices.firstOrNull {
            it.locale.language == "en" && it.name.contains("male", true)
        } ?: voices.firstOrNull {
            it.locale.language == "hi"
        }
        if (preferred != null) {
            engine.voice = preferred
        }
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
        main.setPadding(dp(14), dp(8), dp(14), dp(8))
        mainLayout = main

        // Header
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

        // Status
        statusPill = label("ONLINE • STANDBY", 11f, C_CYAN, true)
        statusPill.gravity = Gravity.CENTER
        statusPill.setPadding(dp(14), dp(5), dp(14), dp(5))
        statusPill.background = box(Color.argb(38, 0, 240, 255), C_BORDER, 14)
        main.addView(statusPill, LinearLayout.LayoutParams(wc, wc).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(8)
        })

        // Reactor
        topArea = LinearLayout(this)
        topArea.orientation = LinearLayout.VERTICAL
        topArea.gravity = Gravity.CENTER_HORIZONTAL

        arc = ArcView(this)
        arc.setOnClickListener { toggleVoice() }
        topArea.addView(arc, LinearLayout.LayoutParams(mp, dp(170)))

        wave = WaveView(this)
        val waveBox = FrameLayout(this)
        waveBox.background = box(C_PANEL, C_BORDER, 16)
        waveBox.addView(wave, FrameLayout.LayoutParams(mp, mp))
        topArea.addView(waveBox, LinearLayout.LayoutParams(mp, dp(40)))

        val controls = LinearLayout(this)
        controls.orientation = LinearLayout.HORIZONTAL
        controls.gravity = Gravity.CENTER
        micBtn = hudButton("ACTIVATE VOICE", true, C_CYAN)
        micBtn.setOnClickListener { toggleVoice() }
        val stopBtn = hudButton("■", false, C_CYAN)
        stopBtn.setOnClickListener { stopEverything() }
        controls.addView(micBtn, LinearLayout.LayoutParams(wc, wc))
        controls.addView(stopBtn, LinearLayout.LayoutParams(wc, wc).apply { leftMargin = dp(10) })
        topArea.addView(controls, LinearLayout.LayoutParams(mp, wc).apply { topMargin = dp(8) })
        main.addView(topArea, LinearLayout.LayoutParams(mp, wc))

        // Chat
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
        main.addView(chatPanel, LinearLayout.LayoutParams(mp, 0, 1f).apply { topMargin = dp(8) })
        rootFrame.addView(main, FrameLayout.LayoutParams(mp, mp))

        // ---------- Settings ----------
        settingsPanel = ScrollView(this)
        settingsPanel.setBackgroundColor(C_BG)
        settingsPanel.visibility = View.GONE
        val sp = LinearLayout(this)
        sp.orientation = LinearLayout.VERTICAL
        sp.setPadding(dp(18), dp(24), dp(18), dp(24))

        sp.addView(label("SYSTEM CONFIG", 18f, C_CYAN, true))

        // API Key
        sp.addView(label("GEMINI API KEY", 11f, C_CYAN_DIM, false), LinearLayout.LayoutParams(wc, wc).apply { topMargin = dp(18) })
        keyInput = EditText(this)
        keyInput.hint = "Paste API key"
        keyInput.setHintTextColor(C_CYAN_DIM)
        keyInput.setTextColor(C_TEXT)
        keyInput.background = box(Color.argb(204, 2, 8, 19), C_BORDER, 12)
        keyInput.setPadding(dp(12), dp(10), dp(12), dp(10))
        keyInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        sp.addView(keyInput, LinearLayout.LayoutParams(mp, wc).apply { topMargin = dp(6) })
        keyStatus = label("", 11f, C_GREEN, false)
        sp.addView(keyStatus, LinearLayout.LayoutParams(wc, wc).apply { topMargin = dp(6) })

        val keyRow = LinearLayout(this)
        keyRow.orientation = LinearLayout.HORIZONTAL
        val saveKeyBtn = hudButton("SAVE KEY", true, C_CYAN)
        saveKeyBtn.setOnClickListener { onSaveKey() }
        val delKeyBtn = hudButton("DELETE KEY", false, C_RED)
        delKeyBtn.setOnClickListener { onDeleteKey() }
        keyRow.addView(saveKeyBtn)
        keyRow.addView(delKeyBtn, LinearLayout.LayoutParams(wc, wc).apply { leftMargin = dp(10) })
        sp.addView(keyRow, LinearLayout.LayoutParams(wc, wc).apply { topMargin = dp(10) })

        // Model Dropdown
        sp.addView(label("MODEL", 11f, C_CYAN_DIM, false), LinearLayout.LayoutParams(wc, wc).apply { topMargin = dp(22) })
        modelSpinner = Spinner(this)
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, MODEL_OPTIONS)
        modelSpinner.adapter = adapter
        modelSpinner.setBackgroundColor(Color.argb(204, 2, 8, 19))
        sp.addView(modelSpinner, LinearLayout.LayoutParams(mp, wc).apply { topMargin = dp(6) })

        // Switches
        continuousSwitch = Switch(this)
        continuousSwitch.text = "Continuous Voice (Always Listen)"
        continuousSwitch.setTextColor(C_TEXT)
        continuousSwitch.isChecked = continuousMode
        sp.addView(continuousSwitch, LinearLayout.LayoutParams(mp, wc).apply { topMargin = dp(18) })

        guestSwitch = Switch(this)
        guestSwitch.text = "Guest Mode"
        guestSwitch.setTextColor(C_TEXT)
        guestSwitch.isChecked = isGuestMode
        sp.addView(guestSwitch, LinearLayout.LayoutParams(mp, wc).apply { topMargin = dp(12) })

        searchSwitch = Switch(this)
        searchSwitch.text = "Google Search (paid key चाहिए)"
        searchSwitch.setTextColor(C_TEXT)
        sp.addView(searchSwitch, LinearLayout.LayoutParams(mp, wc).apply { topMargin = dp(12) })

        val doneBtn = hudButton("DONE", true, C_CYAN)
        doneBtn.setOnClickListener { closeSettings() }
        sp.addView(doneBtn, LinearLayout.LayoutParams(wc, wc).apply { topMargin = dp(24) })

        sp.addView(
            label("Guest Mode में owner की memory बंद रहती है।\nMain में वापस आने के लिए PIN/Fingerprint लगेगा।", 10f, C_CYAN_DIM, false),
            LinearLayout.LayoutParams(wc, wc).apply { topMargin = dp(14) }
        )

        settingsPanel.addView(sp, ViewGroup.LayoutParams(mp, wc))
        rootFrame.addView(settingsPanel, FrameLayout.LayoutParams(mp, mp))

        // Lock overlay
        lockOverlay = LinearLayout(this)
        lockOverlay.orientation = LinearLayout.VERTICAL
        lockOverlay.gravity = Gravity.CENTER
        lockOverlay.setBackgroundColor(C_BG)
        lockOverlay.isClickable = true
        val lockTitle = label("V.I.C.K.Y.", 28f, C_CYAN, true)
        lockTitle.letterSpacing = 0.2f
        lockTitle.setShadowLayer(16f, 0f, 0f, C_CYAN)
        lockOverlay.addView(lockTitle)
        lockOverlay.addView(label("LOCKED", 12f, C_CYAN_DIM, false), LinearLayout.LayoutParams(wc, wc).apply { topMargin = dp(6) })
        val unlockBtn = hudButton("UNLOCK", true, C_CYAN)
        unlockBtn.setOnClickListener { if (!authInProgress) authenticate(REQ_UNLOCK) }
        lockOverlay.addView(unlockBtn, LinearLayout.LayoutParams(wc, wc).apply { topMargin = dp(26) })
        rootFrame.addView(lockOverlay, FrameLayout.LayoutParams(mp, mp))

        return rootFrame
    }

    // ---------- lock / settings ----------

    private fun authenticate(req: Int) {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (!km.isDeviceSecure) {
            if (req == REQ_UNLOCK) toast("फ़ोन में PIN/फ़िंगरप्रिंट लगाएँ")
            onAuthOk(req)
            return
        }
        val i = km.createConfirmDeviceCredentialIntent("VICKY", "पहचान की पुष्टि करें")
        if (i == null) {
            onAuthOk(req)
            return
        }
        authInProgress = true
        startActivityForResult(i, req)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        authInProgress = false
        if (resultCode == RESULT_OK) {
            pausedAt = System.currentTimeMillis()
            onAuthOk(requestCode)
        }
    }

    private fun onAuthOk(req: Int) {
        when (req) {
            REQ_UNLOCK -> {
                unlocked = true
                lockOverlay.visibility = View.GONE
                if (loadKey() == null) showSettings()
            }
            REQ_SETTINGS -> showSettings()
            REQ_EXIT_GUEST -> {
                isGuestMode = false
                prefs.edit().putBoolean("guest", false).apply()
                guestSwitch.isChecked = false
                updateGuestUi()
                toast("Owner Mode सक्रिय")
            }
        }
    }

    private fun openSettings() {
        if (loadKey() == null) showSettings() else authenticate(REQ_SETTINGS)
    }

    private fun showSettings() {
        val savedModel = prefs.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL
        val idx = MODEL_OPTIONS.indexOf(savedModel).coerceAtLeast(0)
        modelSpinner.setSelection(idx)
        searchSwitch.isChecked = prefs.getBoolean("search", false)
        continuousSwitch.isChecked = continuousMode
        guestSwitch.isChecked = isGuestMode
        refreshKeyStatus()
        settingsPanel.visibility = View.VISIBLE
    }

    private fun closeSettings() {
        if (loadKey() == null) {
            toast("पहले API key सेव करें")
            return
        }
        val selectedModel = MODEL_OPTIONS.getOrElse(modelSpinner.selectedItemPosition) { DEFAULT_MODEL }
        continuousMode = continuousSwitch.isChecked
        val newGuest = guestSwitch.isChecked

        if (isGuestMode && !newGuest) {
            authenticate(REQ_EXIT_GUEST)
            settingsPanel.visibility = View.GONE
            return
        }

        isGuestMode = newGuest
        prefs.edit()
            .putString("model", selectedModel)
            .putBoolean("search", searchSwitch.isChecked)
            .putBoolean("continuous", continuousMode)
            .putBoolean("guest", isGuestMode)
            .apply()
        settingsPanel.visibility = View.GONE
        updateGuestUi()
    }

    private fun updateGuestUi() {
        if (isGuestMode) {
            statusPill.text = "GUEST MODE"
            statusPill.setTextColor(C_AMBER)
        } else {
            setState(state)
        }
    }

    private fun refreshKeyStatus() {
        val k = loadKey()
        keyStatus.text = if (k == null) "KEY: NOT SET" else "KEY: ••••" + k.takeLast(4)
    }

    private fun onSaveKey() {
        val k = keyInput.text.toString().trim()
        if (k.length < 20) {
            toast("key पूरी चिपकाएँ")
            return
        }
        try {
            saveKey(k)
        } catch (e: Exception) {
            toast("सेव नहीं हुई: " + e.message)
            return
        }
        keyInput.setText("")
        refreshKeyStatus()
        toast("Key सेव हो गई")
    }

    private fun onDeleteKey() {
        prefs.edit().remove("k").apply()
        refreshKeyStatus()
        toast("Key मिटा दी गई")
    }

    private fun toggleLang() {
        langTag = if (langTag == "hi-IN") "en-IN" else "hi-IN"
        prefs.edit().putString("lang", langTag).apply()
        langBtn.text = if (langTag == "hi-IN") "HI" else "EN"
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(input.windowToken, 0)
        input.clearFocus()
        mainLayout.requestFocus()
    }

    // ---------- state ----------

    private fun setState(s: Int) {
        state = s
        arc.state = s
        if (isGuestMode) {
            statusPill.text = "GUEST MODE"
            statusPill.setTextColor(C_AMBER)
        } else {
            when (s) {
                ST_LISTEN -> {
                    statusPill.text = "LISTENING"
                    statusPill.setTextColor(C_GREEN)
                    micBtn.text = "STOP LISTENING"
                    wave.level = 0.2f
                }
                ST_THINK -> {
                    statusPill.text = "PROCESSING"
                    statusPill.setTextColor(C_AMBER)
                    micBtn.text = "ACTIVATE VOICE"
                    wave.level = 0.3f
                }
                ST_SPEAK -> {
                    statusPill.text = "SPEAKING"
                    statusPill.setTextColor(C_CYAN)
                    micBtn.text = "ACTIVATE VOICE"
                    wave.level = 0.7f
                }
                else -> {
                    statusPill.text = "ONLINE • STANDBY"
                    statusPill.setTextColor(C_CYAN)
                    micBtn.text = "ACTIVATE VOICE"
                    wave.level = 0.05f
                }
            }
        }
    }

    private fun stopEverything() {
        recognizer?.cancel()
        listening = false
        tts?.stop()
        if (sendBusy) setState(ST_THINK) else setState(ST_IDLE)
    }

    private fun stopSpeaking() {
        tts?.stop()
        if (state == ST_SPEAK) setState(ST_IDLE)
    }

    // ---------- chat ----------

    private fun addBubble(text: String, isUser: Boolean): TextView {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        val tag = label(if (isUser) "YOU" else "VICKY // AI", 9f, C_CYAN_DIM, false)
        val bubble = TextView(this)
        bubble.text = text
        bubble.textSize = 15f
        bubble.setTextColor(C_TEXT)
        bubble.setTextIsSelectable(true)
        bubble.setPadding(dp(12), dp(8), dp(12), dp(8))
        bubble.background = if (isUser) box(C_USER_BG, C_USER_BORDER, 16) else box(C_AI_BG, C_AI_BORDER, 16)
        val side = if (isUser) Gravity.END else Gravity.START
        wrap.addView(tag, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = side
            bottomMargin = dp(2)
        })
        wrap.addView(bubble, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = side
        })
        chatBox.addView(wrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(6)
        })
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        return bubble
    }

    private fun clearChat() {
        if (sendBusy) return
        chatBox.removeAllViews()
        history.clear()
    }

    private fun sendTyped() {
        val t = input.text.toString()
        if (t.isBlank()) return
        input.setText("")
        submit(t, false)
    }

    private fun clean(s: String): String {
        var t = s.replace("**", "").replace("__", "").replace("`", "")
        t = t.replace(Regex("(?m)^\\s*[*-]\\s+"), "• ")
        t = t.replace(Regex("(?m)^#+\\s*"), "")
        return t.trim()
    }

    private fun detectMood(text: String) {
        val lower = text.lowercase()
        arc.mood = when {
            lower.contains("angry") || lower.contains("गुस्सा") || lower.contains("नाराज") ||
            lower.contains("hate") || lower.contains("परेशान") -> 2
            lower.contains("happy") || lower.contains("खुश") || lower.contains("अच्छा") ||
            lower.contains("love") || lower.contains("प्यार") || lower.contains("thanks") -> 1
            else -> 0
        }
    }

    private fun submit(text: String, fromVoice: Boolean) {
        val q = text.trim()
        if (q.isEmpty() || sendBusy) return
        val key = loadKey()
        if (key == null) {
            showSettings()
            return
        }

        if (isGuestMode && (q.contains("main mode", true) || q.contains("owner mode", true) ||
                    q.contains("guest mode बंद", true) || q.contains("main में आ जाओ", true))) {
            authenticate(REQ_EXIT_GUEST)
            return
        }

        stopSpeaking()
        detectMood(q)
        addBubble(q, true)
        history.add(Pair(true, if (fromVoice) "[VOICE] $q" else q))
        val waiting = addBubble("…", false)
        sendBusy = true
        setState(ST_THINK)

        Thread {
            var failed = false
            val reply = try {
                askGemini(key)
            } catch (e: Exception) {
                failed = true
                "⚠️ " + friendly(e)
            }
            runOnUiThread {
                val shown = clean(reply)
                waiting.text = shown
                if (failed) {
                    history.removeAt(history.size - 1)
                } else {
                    history.add(Pair(false, reply))
                    detectMood(shown)
                }
                sendBusy = false
                scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
                if (!failed && fromVoice) speak(shown) else setState(ST_IDLE)
            }
        }.start()
    }

    // ---------- voice ----------

    private val recListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {
            wave.level = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1f)
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onError(error: Int) {
            listening = false
            setState(ST_IDLE)
            val msg: String? = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> null
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mic की अनुमति दें"
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Internet चाहिए"
                else -> "Voice error $error"
            }
            if (msg != null) toast(msg)
        }
        override fun onResults(results: Bundle?) {
            listening = false
            val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = if (list != null && list.isNotEmpty()) list[0] else ""
            if (text.isBlank()) setState(ST_IDLE) else submit(text, true)
        }
        override fun onPartialResults(partialResults: Bundle?) {
            val list = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            if (list != null && list.isNotEmpty()) {
                statusPill.text = "● " + list[0].takeLast(36)
            }
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun toggleVoice() {
        if (sendBusy) return
        if (listening) {
            recognizer?.stopListening()
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            toast("Speech recognition उपलब्ध नहीं")
            return
        }
        stopSpeaking()
        hideKeyboard()
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer!!.setRecognitionListener(recListener)
        }
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        listening = true
        setState(ST_LISTEN)
        recognizer!!.startListening(i)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            toggleVoice()
        }
    }

    private fun chunkText(text: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        for (ch in text) {
            sb.append(ch)
            val end = ch == '.' || ch == '।' || ch == '?' || ch == '!' || ch == '\n'
            if ((end && sb.length > 120) || sb.length > 400) {
                val part = sb.toString().trim()
                if (part.isNotEmpty()) out.add(part)
                sb.setLength(0)
            }
        }
        val rest = sb.toString().trim()
        if (rest.isNotEmpty()) out.add(rest)
        return out
    }

    private fun speak(text: String) {
        val engine = tts
        if (engine == null || !ttsReady) {
            setState(ST_IDLE)
            return
        }
        val chunks = chunkText(text)
        if (chunks.isEmpty()) {
            setState(ST_IDLE)
            return
        }
        val hindi = text.any { it in '\u0900'..'\u097F' }
        engine.setLanguage(if (hindi) Locale("hi", "IN") else Locale("en", "IN"))
        engine.setPitch(0.85f)
        engine.setSpeechRate(0.92f)

        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                if (utteranceId == "last") {
                    runOnUiThread {
                        setState(ST_IDLE)
                        if (continuousMode && !isGuestMode) {
                            toggleVoice()
                        }
                    }
                }
            }
            override fun onError(utteranceId: String?) {
                runOnUiThread { setState(ST_IDLE) }
            }
        })
        setState(ST_SPEAK)
        for (i in chunks.indices) {
            val id = if (i == chunks.size - 1) "last" else "c$i"
            val mode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(chunks[i], mode, null, id)
        }
    }

    // ---------- Gemini ----------

    private fun nowString(): String {
        val sdf = SimpleDateFormat("EEEE, d MMMM yyyy, h:mm a", Locale("en", "IN"))
        return sdf.format(Date())
    }

    private fun buildSystemPrompt(): String {
        val timeLine = "Current real date and time is: ${nowString()}. You always know the exact current time and date. Never say you don't know the time. Never tell the user to check their phone."
        return if (isGuestMode) {
            """
            You are VICKY in Guest Mode. You are helping a temporary guest.
            $timeLine
            Rules:
            - Reply in the same language the user is using.
            - Answer only general questions.
            - NEVER reveal any personal information, past conversations, opinions, habits or secrets about the owner.
            - If the guest asks about the owner, past chats, what the owner thinks, or private data, politely refuse in the guest's language.
            - Keep answers short and helpful.
            - No markdown.
            """.trimIndent()
        } else {
            """
            You are VICKY, a personal AI voice assistant. You are calm, disciplined, precise and confident like a professional system.
            $timeLine
            Language rule: always reply in the language the user wrote or spoke. Hindi in Devanagari gets Hindi in Devanagari. English gets English. Hinglish gets natural Hinglish.
            Important:
            - Always answer every question directly. Never refuse, never say "I don't have permission", never say "look at your phone".
            - For time and date questions, give the exact current time from the system message above.
            - Do not greet unless the user greets first.
            - Reply in plain text only. No markdown, no asterisks, no tables.
            - If the message starts with [VOICE], give a short 2-3 sentence answer first.
            - Never ask for or repeat the user's API key or passwords.
            """.trimIndent()
        }
    }

    private fun friendly(e: Exception): String {
        if (e is ApiError) {
            val m = try {
                JSONObject(e.body).getJSONObject("error").optString("message")
            } catch (x: Exception) {
                e.body
            }
            return when (e.code) {
                429 -> "Error 429: quota/limit पूरी हो गई।"
                404 -> "Error 404: मॉडल नहीं मिला। Settings में मॉडल बदलें।"
                503 -> "Error 503: मॉडल अभी व्यस्त है। थोड़ी देर बाद try करें या Settings में दूसरा मॉडल चुनें।"
                else -> "Error ${e.code}: ${m.take(200)}"
            }
        }
        return e.message ?: e.toString()
    }

    private fun askGemini(apiKey: String): String {
        val model = prefs.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL
        val search = prefs.getBoolean("search", false) && !isGuestMode
        return try {
            callApi(apiKey, model, search)
        } catch (e: ApiError) {
            if (e.code == 429 && search) {
                prefs.edit().putBoolean("search", false).apply()
                runOnUiThread { toast("Google Search बंद कर दिया") }
                callApi(apiKey, model, false)
            } else throw e
        }
    }

    private fun callApi(apiKey: String, model: String, search: Boolean): String {
        var h: List<Pair<Boolean, String>> = history.takeLast(12)
        if (h.isNotEmpty() && !h[0].first) h = h.drop(1)

        val reqSteps = JSONArray()
        for (m in h) {
            val step = JSONObject()
            step.put("type", if (m.first) "user_input" else "model_output")
            step.put("content", JSONArray().put(JSONObject().put("type", "text").put("text", m.second)))
            reqSteps.put(step)
        }

        val body = JSONObject()
        body.put("model", model)
        body.put("input", reqSteps)
        body.put("system_instruction", buildSystemPrompt())
        if (search) {
            body.put("tools", JSONArray().put(JSONObject().put("type", "google_search")))
        }
        body.put("generation_config", JSONObject()
            .put("max_output_tokens", 2048)
            .put("thinking_level", "low"))

        val conn = URL("https://generativelanguage.googleapis.com/v1beta/interactions")
            .openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 20000
        conn.readTimeout = 60000
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("x-goog-api-key", apiKey)
        conn.doOutput = true
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        if (code !in 200..299) throw ApiError(code, text)

        return parseReply(text)
    }

    private fun parseReply(json: String): String {
        val root = JSONObject(json)
        val outputText = root.optString("output_text", "").trim()
        if (outputText.isNotEmpty()) return outputText

        val parts = ArrayList<String>()
        val respSteps = root.optJSONArray("steps")
        if (respSteps != null) {
            for (i in 0 until respSteps.length()) {
                val st = respSteps.getJSONObject(i)
                if (st.optString("type") == "model_output") {
                    val content = st.optJSONArray("content") ?: continue
                    val sb = StringBuilder()
                    for (j in 0 until content.length()) {
                        val c = content.getJSONObject(j)
                        if (c.optString("type") == "text") sb.append(c.optString("text"))
                    }
                    if (sb.isNotBlank()) parts.add(sb.toString().trim())
                }
            }
        }
        if (parts.isEmpty()) {
            val outputs = root.optJSONArray("outputs")
            if (outputs != null) {
                for (i in 0 until outputs.length()) {
                    val o = outputs.getJSONObject(i)
                    if (o.optString("type") == "text") {
                        val t = o.optString("text").trim()
                        if (t.isNotEmpty()) parts.add(t)
                    }
                }
            }
        }
        return if (parts.isEmpty()) "(no reply)" else parts.joinToString("\n\n")
    }

    // ---------- key storage ----------

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore")
        ks.load(null)
        val existing = ks.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun saveKey(plain: String) {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, secretKey())
        val enc = c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8))
        prefs.edit().putString("k", Base64.encodeToString(enc, Base64.NO_WRAP)).apply()
    }

    private fun loadKey(): String? {
        val s = prefs.getString("k", null) ?: return null
        return try {
            val b = Base64.decode(s, Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, b.copyOfRange(0, 12)))
            String(c.doFinal(b, 12, b.size - 12), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }
}