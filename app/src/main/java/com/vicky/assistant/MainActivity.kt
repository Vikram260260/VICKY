package com.vicky.assistant

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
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
import android.text.TextUtils
import android.util.Base64
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private const val DEFAULT_MODEL = "gemini-3.8-flash"
private const val KEY_ALIAS = "vicky_master_key"
private const val REQ_UNLOCK = 101
private const val REQ_SETTINGS = 102
private const val REQ_MIC = 103
private const val REQ_HOST = 104
private const val REQ_DRIVE_SIGNIN = 105
private const val REQ_DRIVE_CONSENT = 106
private const val DRIVE_FILE_NAME = "vicky_memory.json"
private const val ST_IDLE = 0
private const val ST_LISTEN = 1
private const val ST_THINK = 2
private const val ST_SPEAK = 3
private const val PANEL_NONE = 0
private const val PANEL_SETTINGS = 1
private const val PANEL_HISTORY = 2

private val MODEL_OPTIONS = listOf(
    "gemini-3.8-flash",
    "gemini-3.5-flash-lite",
    "gemini-3.1-flash-lite",
    "gemini-4-hydrogen",
    "gemini-4-neon"
)

private val HIST_W = setOf("history", "हिस्ट्री", "इतिहास", "itihas")
private val DEL_W = setOf(
    "delete", "clear", "remove", "erase", "wipe",
    "मिटा", "मिटाओ", "मिटाइए", "मिटाइये", "हटा", "हटाओ", "डिलीट", "साफ", "क्लियर",
    "mita", "mitao", "hata", "hatao", "saaf", "saf"
)
private val THEME_W = setOf("theme", "थीम", "colour", "color", "कलर", "रंग", "rang")
private val COLOR_W = listOf(
    setOf("blue", "cyan", "नीला", "नीली", "नीले", "neela"),
    setOf("green", "हरा", "हरी", "हरे", "ग्रीन", "hara"),
    setOf("purple", "violet", "बैंगनी", "पर्पल", "baingani"),
    setOf("orange", "नारंगी", "ऑरेंज", "narangi"),
    setOf("red", "लाल", "रेड", "laal", "lal")
)
private val NEVER_W = setOf("never", "off", "disable", "बंद", "band", "कभी", "kabhi")
private val NOW_W = setOf("instant", "instantly", "immediate", "immediately", "तुरंत", "तुरन्त", "turant", "फौरन", "fauran")
private val NUM_WORDS = mapOf(
    "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7,
    "eight" to 8, "nine" to 9, "ten" to 10, "fifteen" to 15, "twenty" to 20, "thirty" to 30,
    "एक" to 1, "दो" to 2, "तीन" to 3, "चार" to 4, "पाँच" to 5, "पांच" to 5, "छह" to 6, "छः" to 6,
    "सात" to 7, "आठ" to 8, "नौ" to 9, "दस" to 10, "पंद्रह" to 15, "पन्द्रह" to 15, "बीस" to 20, "तीस" to 30,
    "ek" to 1, "do" to 2, "teen" to 3, "char" to 4, "paanch" to 5, "panch" to 5, "saat" to 7,
    "aath" to 8, "nau" to 9, "das" to 10, "pandrah" to 15, "bees" to 20, "tees" to 30
)

private val OWNER_PROMPT = """
Your name is VICKY. Your creator is Vikram (Vikram built you). The user's name is Vikram.
Never say you were created by Google or any other company. If asked who made you or who the user is, clearly say Vikram.
You are VICKY, a personal AI voice assistant for one owner. You are calm, disciplined, precise and confident like a professional system.
Language rule: always reply in the language the user wrote or spoke. Hindi in Devanagari gets Hindi in Devanagari. English gets English. Hinglish (Hindi in Roman letters, or mixed) gets natural Hinglish. Never switch language on your own.
Do not greet or introduce yourself unless the user greets you first.
Reply in plain text only. No markdown, no asterisks, no hash signs, no tables, because replies are shown in a simple text view and read aloud.
Never mention the current date or time unless the user asks for it. When the user asks, use the date and time from the context line.
If the user's message starts with [VOICE], first give a short answer of 2-3 sentences. Give the full detailed answer only when the user says "पूरा बताओ" or "full batao". Never mention the [VOICE] tag.
Use Google Search, when it is available, for fresh facts such as news, prices, scores or weather, and mention the source briefly.
You cannot change app settings yourself; the app handles settings commands.
Never ask for or repeat the user's API key or passwords.
""".trimIndent()

private val GUEST_PROMPT = """
You are VICKY in Guest Mode, helping a temporary guest of the phone's owner.
Reply in the language the guest uses. Hindi in Devanagari gets Hindi, English gets English, Hinglish gets Hinglish.
Answer only general questions. Keep answers short and helpful. Plain text only, no markdown.
Never reveal any personal information, past conversations, opinions, habits or secrets about the owner. If the guest asks about the owner, past chats or private data, politely refuse in the guest's language.
Never mention the current date or time unless the guest asks for it.
If the message starts with [VOICE], give a short 2-3 sentence answer and never mention the tag.
""".trimIndent()

private fun nowContext(): String {
    val f = SimpleDateFormat("EEEE, d MMMM yyyy, h:mm a", Locale.ENGLISH)
    return "Context (do not mention unless the user asks): the current local date and time is " + f.format(Date()) + "."
}

private fun lerpColor(a: Int, b: Int, f: Float): Int {
    val r = Color.red(a) + ((Color.red(b) - Color.red(a)) * f).toInt()
    val g = Color.green(a) + ((Color.green(b) - Color.green(a)) * f).toInt()
    val bl = Color.blue(a) + ((Color.blue(b) - Color.blue(a)) * f).toInt()
    return Color.rgb(r, g, bl)
}

private fun lighten(c: Int): Int = lerpColor(c, Color.WHITE, 0.55f)

private class HistEntry(val ts: Long, val q: String, val a: String)

private class ApiError(val code: Int, val body: String) : Exception(body)

private object Pal {
    var dark = true
    var accent = 0
    var bg = 0
    var panel = 0
    var card = 0
    var field = 0
    var border = 0
    var text = 0
    var dim = 0
    var onAccent = 0
    var userBg = 0
    var userBorder = 0
    var aiBg = 0
    var aiBorder = 0
    val gold = Color.parseColor("#F5C451")
    val green = Color.parseColor("#00E59B")
    val amber = Color.parseColor("#FFAA00")
    val red = Color.parseColor("#FB7185")
    val accents = intArrayOf(
        Color.parseColor("#00D2FF"),
        Color.parseColor("#00E59B"),
        Color.parseColor("#B388FF"),
        Color.parseColor("#FF9800"),
        Color.parseColor("#FF5252")
    )
    val accentNames = listOf("BLUE", "GREEN", "PURPLE", "ORANGE", "RED")

    fun alpha(c: Int, a: Int): Int = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

    fun setup(accentIdx: Int, isDark: Boolean) {
        dark = isDark
        val base = accents[accentIdx.coerceIn(0, accents.size - 1)]
        accent = if (isDark) base else lerpColor(base, Color.BLACK, 0.3f)
        bg = Color.parseColor(if (isDark) "#020813" else "#EEF4FA")
        panel = if (isDark) Color.argb(184, 6, 20, 42) else Color.argb(235, 255, 255, 255)
        card = Color.parseColor(if (isDark) "#0A1D38" else "#FFFFFF")
        field = if (isDark) Color.argb(204, 2, 8, 19) else Color.parseColor("#FFFFFF")
        border = alpha(accent, 90)
        text = Color.parseColor(if (isDark) "#E0F7FF" else "#0B1B2E")
        dim = if (isDark) alpha(accent, 175) else Color.parseColor("#55697F")
        onAccent = Color.parseColor(if (isDark) "#020813" else "#FFFFFF")
        userBg = alpha(accent, 60)
        userBorder = alpha(accent, 120)
        aiBg = if (isDark) Color.argb(153, 8, 51, 68) else Color.parseColor("#FFFFFF")
        aiBorder = alpha(accent, 80)
    }
}

private class ArcView(ctx: Context) : View(ctx) {
    var state = ST_IDLE
    var mood = 0
    var level = 0.05f
    private var smooth = 0.05f
    private var cur = Pal.accent
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tfMed = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val tfBold = Typeface.create("sans-serif-medium", Typeface.BOLD)
    private val tfMono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val path = Path()
    private val rect = RectF()
    private val nodeLon = floatArrayOf(0f, 28f, 55f, 83f, 110f, 140f, 165f, 195f, 225f, 250f, 280f, 310f, 335f, 355f)
    private val nodeLat = floatArrayOf(10f, -35f, 40f, -10f, 55f, -50f, 15f, 35f, -25f, 5f, -55f, 45f, -15f, 60f)
    private val px = FloatArray(14)
    private val py = FloatArray(14)
    private val pz = FloatArray(14)

    private fun arcAt(canvas: Canvas, cx: Float, cy: Float, r: Float, start: Float, sweep: Float) {
        rect.set(cx - r, cy - r, cx + r, cy + r)
        canvas.drawArc(rect, start, sweep, false, line)
    }

    private fun dotAt(canvas: Canvas, cx: Float, cy: Float, r: Float, deg: Float, dr: Float) {
        val a = Math.toRadians(deg.toDouble())
        canvas.drawCircle(cx + r * cos(a).toFloat(), cy + r * sin(a).toFloat(), dr, fill)
    }

    private fun tickAt(canvas: Canvas, cx: Float, cy: Float, r: Float, deg: Float, len: Float) {
        val a = Math.toRadians(deg.toDouble())
        val ca = cos(a).toFloat()
        val sa = sin(a).toFloat()
        canvas.drawLine(cx + (r - len) * ca, cy + (r - len) * sa, cx + (r + len) * ca, cy + (r + len) * sa, line)
    }

    private fun ringText(canvas: Canvas, cx: Float, cy: Float, r: Float, top: Boolean, s: String, size: Float) {
        val sweepDeg = 62f
        path.reset()
        rect.set(cx - r, cy - r, cx + r, cy + r)
        if (top) path.addArc(rect, 270f - sweepDeg / 2f, sweepDeg) else path.addArc(rect, 90f + sweepDeg / 2f, -sweepDeg)
        val arcLen = (Math.PI * r * sweepDeg / 180.0).toFloat()
        txt.textSize = size
        var w = txt.measureText(s)
        if (w > arcLen * 0.92f) {
            txt.textSize = size * arcLen * 0.92f / w
            w = txt.measureText(s)
        }
        canvas.drawTextOnPath(s, path, maxOf(0f, (arcLen - w) / 2f), txt.textSize * 0.35f, txt)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val rr = minOf(w, h) / 2f
        val t = (SystemClock.uptimeMillis() % 1000000L) / 1000f

        val target = when {
            state == ST_LISTEN -> Pal.green
            state == ST_THINK -> Pal.amber
            mood == 1 -> Pal.green
            mood == 2 -> Pal.red
            mood == 3 -> Pal.gold
            else -> Pal.accent
        }
        cur = lerpColor(cur, target, 0.08f)
        val c = cur
        val hi = if (Pal.dark) lighten(c) else lerpColor(c, Color.BLACK, 0.2f)
        val base = rr * 0.0065f

        val tgt = when (state) {
            ST_LISTEN -> level
            ST_SPEAK -> 0.4f + 0.3f * abs(sin(t * 7f))
            ST_THINK -> 0.15f
            else -> 0.05f
        }
        smooth += (tgt - smooth) * 0.2f

        fill.shader = RadialGradient(
            cx, cy, rr,
            intArrayOf(Pal.alpha(c, 50), Pal.alpha(c, 0)),
            floatArrayOf(0.45f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, rr, fill)
        fill.shader = null

        line.pathEffect = null
        line.strokeWidth = base * 1.6f
        line.color = Pal.alpha(c, 120)
        canvas.drawCircle(cx, cy, rr * 0.985f, line)
        line.strokeWidth = base
        line.color = Pal.alpha(c, 70)
        canvas.drawCircle(cx, cy, rr * 0.92f, line)

        line.strokeWidth = base * 2f
        line.color = Pal.alpha(c, 210)
        arcAt(canvas, cx, cy, rr * 0.86f, 125f, 110f)
        arcAt(canvas, cx, cy, rr * 0.86f, 305f, 110f)
        line.strokeWidth = base
        line.color = Pal.alpha(c, 130)
        arcAt(canvas, cx, cy, rr * 0.80f, 150f, 60f)
        arcAt(canvas, cx, cy, rr * 0.80f, 330f, 60f)
        fill.color = c
        for (d in floatArrayOf(125f, 235f, 305f, 55f)) {
            dotAt(canvas, cx, cy, rr * 0.86f, d, rr * 0.03f)
        }

        txt.typeface = tfMed
        txt.letterSpacing = 0.14f
        txt.textAlign = Paint.Align.LEFT
        txt.color = if (Pal.dark) hi else c
        txt.setShadowLayer(0f, 0f, 0f, 0)
        ringText(canvas, cx, cy, rr * 0.86f, true, "PERSONAL ASSISTANT", rr * 0.075f)
        ringText(canvas, cx, cy, rr * 0.86f, false, "PERSONAL ASSISTANT", rr * 0.075f)

        line.strokeWidth = base
        line.color = Pal.alpha(c, 110)
        line.pathEffect = DashPathEffect(floatArrayOf(base * 2f, base * 5f), t * base * 6f)
        canvas.drawCircle(cx, cy, rr * 0.60f, line)
        line.pathEffect = null

        line.strokeWidth = base
        val x0 = rr * 0.48f
        val x1 = rr * 0.93f
        for (k in 0 until 6) {
            line.color = Pal.alpha(c, 190 - k * 20)
            for (side in 0 until 2) {
                val sg = if (side == 0) -1f else 1f
                path.reset()
                for (i in 0..48) {
                    val u = i / 48f
                    val x = cx + sg * (x0 + (x1 - x0) * u)
                    val env = sin(Math.PI * u).toFloat()
                    val amp = rr * (0.03f + 0.30f * smooth) * env * (1f - k * 0.1f)
                    val y = cy + amp * sin(u * (7.0 + k * 1.3) + t * (3.0 + k * 0.6) + k).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                canvas.drawPath(path, line)
            }
        }

        val gs = t * (if (state == ST_THINK) 70f else 10f)
        line.strokeWidth = base * 2.2f
        line.color = Pal.alpha(Pal.gold, 230)
        arcAt(canvas, cx, cy, rr * 0.70f, 195f + gs, 75f)
        arcAt(canvas, cx, cy, rr * 0.70f, 15f + gs, 75f)
        fill.color = Pal.gold
        dotAt(canvas, cx, cy, rr * 0.70f, 195f + gs, rr * 0.03f)
        dotAt(canvas, cx, cy, rr * 0.70f, 15f + gs, rr * 0.03f)
        line.strokeWidth = base * 1.6f
        tickAt(canvas, cx, cy, rr * 0.70f, 270f + gs, rr * 0.025f)
        tickAt(canvas, cx, cy, rr * 0.70f, 90f + gs, rr * 0.025f)

        val rs = rr * 0.47f * (1f + 0.015f * sin(t * 2.2f) + 0.05f * smooth)
        fill.shader = RadialGradient(
            cx - rs * 0.3f, cy - rs * 0.3f, rs * 1.5f,
            intArrayOf(Pal.alpha(hi, 110), Pal.alpha(c, 45), Pal.alpha(c, 12)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, rs, fill)
        fill.shader = null
        line.strokeWidth = base * 2f
        line.color = Pal.alpha(c, 170)
        canvas.drawCircle(cx, cy, rs, line)

        val spin = t * (if (state == ST_THINK) 60f else 22f)
        line.strokeWidth = base * 0.8f
        line.color = Pal.alpha(c, 80)
        for (k in 0 until 8) {
            val ph = Math.toRadians((spin + k * 22.5f).toDouble())
            val rx = (rs * abs(cos(ph))).toFloat()
            rect.set(cx - rx, cy - rs, cx + rx, cy + rs)
            canvas.drawOval(rect, line)
        }
        for (lat in intArrayOf(-60, -30, 0, 30, 60)) {
            val la = Math.toRadians(lat.toDouble())
            val yy = cy + rs * sin(la).toFloat()
            val rx = rs * cos(la).toFloat()
            val ry = rx * 0.22f
            rect.set(cx - rx, yy - ry, cx + rx, yy + ry)
            canvas.drawOval(rect, line)
        }

        val rot = Math.toRadians((spin * 1.3f).toDouble())
        for (i in nodeLon.indices) {
            val lo = Math.toRadians(nodeLon[i].toDouble()) + rot
            val la = Math.toRadians(nodeLat[i].toDouble())
            px[i] = cx + rs * (cos(la) * sin(lo)).toFloat()
            py[i] = cy + rs * sin(la).toFloat()
            pz[i] = (cos(la) * cos(lo)).toFloat()
        }
        line.strokeWidth = base * 0.9f
        line.color = Pal.alpha(hi, 110)
        for (i in nodeLon.indices) {
            val j = (i + 3) % nodeLon.size
            if (pz[i] > 0f && pz[j] > 0f) {
                canvas.drawLine(px[i], py[i], px[j], py[j], line)
            }
        }
        for (i in nodeLon.indices) {
            fill.color = Pal.alpha(hi, if (pz[i] > 0f) 255 else 90)
            canvas.drawCircle(px[i], py[i], rr * (0.011f + 0.012f * maxOf(0f, pz[i])), fill)
        }

        for (o in 0 until 2) {
            canvas.save()
            canvas.rotate((if (o == 0) 28f else -28f) + t * (if (o == 0) 5f else -4f), cx, cy)
            rect.set(cx - rr * 0.66f, cy - rr * 0.28f, cx + rr * 0.66f, cy + rr * 0.28f)
            line.strokeWidth = base * 1.2f
            line.color = Pal.alpha(hi, 150)
            canvas.drawOval(rect, line)
            val a = (t * (if (o == 0) 0.9f else -0.7f) + o * 2.1f).toDouble()
            fill.color = hi
            canvas.drawCircle(cx + rr * 0.66f * cos(a).toFloat(), cy + rr * 0.28f * sin(a).toFloat(), rr * 0.022f, fill)
            canvas.restore()
        }

        txt.typeface = tfBold
        txt.letterSpacing = 0.12f
        txt.textAlign = Paint.Align.CENTER
        txt.textSize = rr * 0.20f
        txt.color = if (Pal.dark) Color.WHITE else c
        txt.setShadowLayer(rr * 0.09f, 0f, 0f, c)
        canvas.drawText("VICKY", cx, cy + rr * 0.07f, txt)
        txt.setShadowLayer(0f, 0f, 0f, 0)
        txt.typeface = tfMono
        txt.letterSpacing = 0.1f
        txt.textSize = rr * 0.055f
        txt.color = Pal.alpha(hi, 220)
        val lab = when (state) {
            ST_LISTEN -> "LISTENING"
            ST_THINK -> "THINKING"
            ST_SPEAK -> "SPEAKING"
            else -> "TAP TO SPEAK"
        }
        canvas.drawText(lab, cx, cy + rr * 0.20f, txt)

        postInvalidateOnAnimation()
    }
}

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var mainLayout: LinearLayout
    private lateinit var topArea: LinearLayout
    private lateinit var arc: ArcView
    private lateinit var statusPill: TextView
    private lateinit var micBtn: TextView
    private lateinit var langBtn: TextView
    private lateinit var gearBtn: TextView
    private lateinit var guestBadge: TextView
    private lateinit var hostBtn: TextView
    private lateinit var chatBox: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var settingsScroll: ScrollView
    private lateinit var settingsBox: LinearLayout
    private lateinit var historyPanel: LinearLayout
    private lateinit var histBox: LinearLayout
    private lateinit var lockOverlay: LinearLayout
    private var customModelField: EditText? = null
    private var driveStatusLabel: TextView? = null
    private var driveConnectBtn: TextView? = null

    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var state = ST_IDLE
    private var mood = 0
    private var listening = false
    private var sendBusy = false
    private var unlocked = false
    private var authInProgress = false
    private var skipNextLock = false
    private var resumed = false
    private var pausedAt = 0L
    private var lockMs = 60000L
    private var guest = false
    private var panel = PANEL_NONE
    private var langTag = "hi-IN"
    private var idleTimeouts = 0
    private var driveConnected = false
    private var driveEmail: String? = null

    private val history = ArrayList<Pair<Boolean, String>>()
    private val shown = ArrayList<Pair<Boolean, String>>()
    private val hist = ArrayList<HistEntry>()
    private val longTermMemories = ArrayList<String>()

    // ================= lifecycle =================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("vicky_prefs", MODE_PRIVATE)
        langTag = prefs.getString("lang", "hi-IN") ?: "hi-IN"
        lockMs = prefs.getLong("lock_ms", 60000L)
        guest = prefs.getBoolean("guest", false)
        driveConnected = prefs.getBoolean("drive_connected", false)
        driveEmail = prefs.getString("drive_email", null)
        loadHist()
        applyTheme()
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContentView(buildUi())
        tts = TextToSpeech(this) { st -> ttsReady = (st == TextToSpeech.SUCCESS) }
        applyMode()
        setState(ST_IDLE)
        refreshLockUi()
        mainLayout.requestFocus()
        if (!guest) refreshExistingDriveAccount(silent = true)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (authInProgress) return
        if (skipNextLock) {
            skipNextLock = false
            return
        }
        if (guest || lockMs < 0L) {
            unlocked = true
            refreshLockUi()
            if (!guest && loadKey() == null && panel == PANEL_NONE) showPanel(PANEL_SETTINGS)
            return
        }
        if (!unlocked || System.currentTimeMillis() - pausedAt > lockMs) {
            unlocked = false
            showPanel(PANEL_NONE)
            refreshLockUi()
            authenticate(REQ_UNLOCK)
        }
    }

    override fun onPause() {
        super.onPause()
        resumed = false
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
        when {
            panel == PANEL_HISTORY -> showPanel(PANEL_SETTINGS)
            panel == PANEL_SETTINGS && loadKey() != null -> closeSettings()
            else -> super.onBackPressed()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (prefs.getInt("mode", 0) == 2) rebuild()
    }

    // ================= theme =================

    private fun systemDark(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun isDark(): Boolean = when (prefs.getInt("mode", 0)) {
        0 -> true
        1 -> false
        else -> systemDark()
    }

    @Suppress("DEPRECATION")
    private fun applyTheme() {
        Pal.setup(prefs.getInt("accent", 0), isDark())
        window.statusBarColor = Pal.bg
        window.navigationBarColor = Pal.bg
        window.decorView.systemUiVisibility = if (Pal.dark) 0 else
            (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
    }

    private fun rebuild() {
        applyTheme()
        val p = panel
        setContentView(buildUi())
        for (m in shown) addBubble(m.second, m.first)
        applyMode()
        setState(state)
        refreshLockUi()
        showPanel(p)
        mainLayout.requestFocus()
    }

    private fun setMode(m: Int) {
        prefs.edit().putInt("mode", m).apply()
        rebuild()
    }

    private fun setAccent(i: Int) {
        prefs.edit().putInt("accent", i).apply()
        rebuild()
    }

    // ================= UI helpers =================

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

    private fun styleChip(t: TextView, selected: Boolean) {
        if (selected) {
            val g = GradientDrawable()
            g.setColor(Pal.accent)
            g.cornerRadius = dp(14).toFloat()
            t.background = g
            t.setTextColor(Pal.onAccent)
        } else {
            t.background = box(Pal.alpha(Pal.accent, 38), Pal.border, 14)
            t.setTextColor(Pal.accent)
        }
    }

    private fun chip(text: String): TextView {
        val t = label(text, 13f, Pal.accent, true)
        t.gravity = Gravity.CENTER
        t.setPadding(dp(12), dp(8), dp(12), dp(8))
        styleChip(t, false)
        return t
    }

    private fun hudButton(text: String, filled: Boolean, color: Int): TextView {
        val b = label(text, 13f, if (filled) Pal.onAccent else color, true)
        b.gravity = Gravity.CENTER
        b.setPadding(dp(18), dp(11), dp(18), dp(11))
        if (filled) {
            val g = GradientDrawable()
            g.setColor(color)
            g.cornerRadius = dp(24).toFloat()
            b.background = g
        } else {
            b.background = box(Color.TRANSPARENT, color, 24)
        }
        return b
    }

    private fun styleField(e: EditText, password: Boolean) {
        e.setTextColor(Pal.text)
        e.setHintTextColor(Pal.dim)
        e.background = box(Pal.field, Pal.border, 12)
        e.setPadding(dp(12), dp(10), dp(12), dp(10))
        e.inputType = if (password) (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD) else InputType.TYPE_CLASS_TEXT
    }

    private fun switchRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit): Switch {
        val sw = Switch(this)
        sw.text = text
        sw.setTextColor(Pal.text)
        sw.isChecked = checked
        sw.setOnCheckedChangeListener { _, v -> onChange(v) }
        return sw
    }

    private fun chipGroup(labels: List<String>, perRow: Int, selected: Int, onPick: (Int) -> Unit): LinearLayout {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val chips = ArrayList<TextView>()
        var row = LinearLayout(this)
        for (i in labels.indices) {
            if (i % perRow == 0) {
                row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                col.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(6)
                })
            }
            val c = chip(labels[i])
            chips.add(c)
            row.addView(c, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(6)
            })
            c.setOnClickListener {
                for (j in chips.indices) styleChip(chips[j], j == i)
                onPick(i)
            }
        }
        for (j in chips.indices) styleChip(chips[j], j == selected)
        return col
    }

    private fun nearest(arr: FloatArray, v: Float): Int {
        var best = 0
        for (i in arr.indices) {
            if (abs(arr[i] - v) < abs(arr[best] - v)) best = i
        }
        return best
    }

    private fun lockLabel(ms: Long): String = when {
        ms < 0L -> "Never"
        ms == 0L -> "Instant"
        ms < 60000L -> (ms / 1000L).toString() + " sec"
        ms < 3600000L -> (ms / 60000L).toString() + " min"
        else -> (ms / 3600000L).toString() + " hr"
    }

    // ================= build UI =================

    private fun buildUi(): View {
        val mp = ViewGroup.LayoutParams.MATCH_PARENT
        val wc = ViewGroup.LayoutParams.WRAP_CONTENT

        val rootFrame = FrameLayout(this)
        rootFrame.setBackgroundColor(Pal.bg)

        val main = LinearLayout(this)
        main.orientation = LinearLayout.VERTICAL
        main.isFocusableInTouchMode = true
        main.setPadding(dp(14), dp(10), dp(14), dp(10))
        mainLayout = main

        // header
        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        val titleBox = LinearLayout(this)
        titleBox.orientation = LinearLayout.VERTICAL
        val title = label("V.I.C.K.Y.", 20f, Pal.accent, true)
        title.letterSpacing = 0.2f
        title.setShadowLayer(14f, 0f, 0f, Pal.accent)
        val sub = label("PERSONAL ASSISTANT", 9f, Pal.dim, false)
        sub.letterSpacing = 0.15f
        titleBox.addView(title)
        titleBox.addView(sub)
        header.addView(titleBox, LinearLayout.LayoutParams(0, wc, 1f))
        guestBadge = chip("GUEST")
        guestBadge.setTextColor(Pal.gold)
        hostBtn = chip("HOST ⇦")
        hostBtn.setOnClickListener { authenticate(REQ_HOST) }
        langBtn = chip(if (langTag == "hi-IN") "HI" else "EN")
        langBtn.setOnClickListener { toggleLang() }
        gearBtn = chip("⚙")
        gearBtn.setOnClickListener { openSettings() }
        header.addView(guestBadge, LinearLayout.LayoutParams(wc, wc).apply { leftMargin = dp(8) })
        header.addView(hostBtn, LinearLayout.LayoutParams(wc, wc).apply { leftMargin = dp(8) })
        header.addView(langBtn, LinearLayout.LayoutParams(wc, wc).apply { leftMargin = dp(8) })
        header.addView(gearBtn, LinearLayout.LayoutParams(wc, wc).apply { leftMargin = dp(8) })
        main.addView(header, LinearLayout.LayoutParams(mp, wc))

        // status
        statusPill = label("ONLINE • STANDBY", 11f, Pal.accent, true)
        statusPill.gravity = Gravity.CENTER
        statusPill.setPadding(dp(14), dp(5), dp(14), dp(5))
        statusPill.background = box(Pal.alpha(Pal.accent, 38), Pal.border, 14)
        main.addView(statusPill, LinearLayout.LayoutParams(wc, wc).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(8)
        })

        // reactor + controls
        topArea = LinearLayout(this)
        topArea.orientation = LinearLayout.VERTICAL
        topArea.gravity = Gravity.CENTER_HORIZONTAL
        arc = ArcView(this)
        arc.setOnClickListener { toggleVoice() }
        topArea.addView(arc, LinearLayout.LayoutParams(mp, dp(270)))
        val controls = LinearLayout(this)
        controls.orientation = LinearLayout.HORIZONTAL
        controls.gravity = Gravity.CENTER
        micBtn = hudButton("ACTIVATE VOICE", true, Pal.accent)
        micBtn.setOnClickListener { toggleVoice() }
        val stopBtn = hudButton("■", false, Pal.accent)
        stopBtn.setOnClickListener { stopEverything() }
        controls.addView(micBtn, LinearLayout.LayoutParams(wc, wc))
        controls.addView(stopBtn, LinearLayout.LayoutParams(wc, wc).apply { leftMargin = dp(10) })
        topArea.addView(controls, LinearLayout.LayoutParams(mp, wc).apply { topMargin = dp(4) })
        main.addView(topArea, LinearLayout.LayoutParams(mp, wc))

        // chat terminal
        val chatPanel = LinearLayout(this)
        chatPanel.orientation = LinearLayout.VERTICAL
        chatPanel.background = box(Pal.panel, Pal.border, 20)
        chatPanel.setPadding(dp(12), dp(10), dp(12), dp(10))
        val chatHead = LinearLayout(this)
        chatHead.orientation = LinearLayout.HORIZONTAL
        chatHead.gravity = Gravity.CENTER_VERTICAL
        val chatTitle = label("● COMM TERMINAL", 11f, Pal.accent, true)
        val clear = label("CLEAR LOG", 10f, Pal.dim, false)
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
        styleField(input, false)
        input.setPadding(dp(12), dp(8), dp(12), dp(8))
        input.textSize = 15f
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        input.maxLines = 3
        input.setOnFocusChangeListener { _, has ->
            topArea.visibility = if (has) View.GONE else View.VISIBLE
        }
        val micSmall = chip("🎤")
        micSmall.setOnClickListener { toggleVoice() }
        val sendBtn = hudButton("➤", true, Pal.accent)
        sendBtn.setOnClickListener { sendTyped() }
        inputRow.addView(input, LinearLayout.LayoutParams(0, wc, 1f))
        inputRow.addView(micSmall, LinearLayout.LayoutParams(wc, wc).apply { leftMargin = dp(6) })
        inputRow.addView(sendBtn, LinearLayout.LayoutParams(wc, wc).apply { leftMargin = dp(6) })
        chatPanel.addView(inputRow, LinearLayout.LayoutParams(mp, wc))
        main.addView(chatPanel, LinearLayout.LayoutParams(mp, 0, 1f).apply { topMargin = dp(6) })
        rootFrame.addView(main, FrameLayout.LayoutParams(mp, mp))

        // settings panel
        settingsScroll = ScrollView(this)
        settingsScroll.setBackgroundColor(Pal.bg)
        settingsScroll.visibility = View.GONE
        settingsBox = LinearLayout(this)
        settingsBox.orientation = LinearLayout.VERTICAL
        settingsBox.setPadding(dp(18), dp(22), dp(18), dp(28))
        settingsScroll.addView(settingsBox, ViewGroup.LayoutParams(mp, wc))
        rootFrame.addView(settingsScroll, FrameLayout.LayoutParams(mp, mp))

        // history panel
        historyPanel = LinearLayout(this)
        historyPanel.orientation = LinearLayout.VERTICAL
        historyPanel.setBackgroundColor(Pal.bg)
        historyPanel.setPadding(dp(16), dp(22), dp(16), dp(16))
        historyPanel.visibility = View.GONE
        val hh = LinearLayout(this)
        hh.orientation = LinearLayout.HORIZONTAL
        hh.gravity = Gravity.CENTER_VERTICAL
        val back = chip("←")
        back.setOnClickListener { showPanel(PANEL_SETTINGS) }
        hh.addView(back)
        hh.addView(label("HISTORY", 18f, Pal.accent, true), LinearLayout.LayoutParams(0, wc, 1f).apply { leftMargin = dp(12) })
        val clearAll = chip("CLEAR ALL")
        clearAll.setTextColor(Pal.red)
        clearAll.setOnClickListener {
            hist.clear()
            saveHist()
            populateHistory()
        }
        hh.addView(clearAll)
        historyPanel.addView(hh, LinearLayout.LayoutParams(mp, wc))
        historyPanel.addView(label("Swipe left on an item to delete", 10f, Pal.dim, false), LinearLayout.LayoutParams(wc, wc).apply { topMargin = dp(8) })
        val hs = ScrollView(this)
        histBox = LinearLayout(this)
        histBox.orientation = LinearLayout.VERTICAL
        hs.addView(histBox, ViewGroup.LayoutParams(mp, wc))
        historyPanel.addView(hs, LinearLayout.LayoutParams(mp, 0, 1f).apply { topMargin = dp(8) })
        rootFrame.addView(historyPanel, FrameLayout.LayoutParams(mp, mp))

        // lock overlay
        lockOverlay = LinearLayout(this)
        lockOverlay.orientation = LinearLayout.VERTICAL
        lockOverlay.gravity = Gravity.CENTER
        lockOverlay.setBackgroundColor(Pal.bg)
        lockOverlay.isClickable = true
        val lockTitle = label("V.I.C.K.Y.", 28f, Pal.accent, true)
        lockTitle.letterSpacing = 0.2f
        lockTitle.setShadowLayer(16f, 0f, 0f, Pal.accent)
        lockOverlay.addView(lockTitle)
        lockOverlay.addView(label("LOCKED", 12f, Pal.dim, false), LinearLayout.LayoutParams(wc, wc).apply { topMargin = dp(6) })
        val unlockBtn = hudButton("UNLOCK", true, Pal.accent)
        unlockBtn.setOnClickListener { if (!authInProgress) authenticate(REQ_UNLOCK) }
        lockOverlay.addView(unlockBtn, LinearLayout.LayoutParams(wc, wc).apply { topMargin = dp(26) })
        rootFrame.addView(lockOverlay, FrameLayout.LayoutParams(mp, mp))

        return rootFrame
    }

    // ================= panels =================

    private fun showPanel(p: Int) {
        panel = p
        settingsScroll.visibility = if (p == PANEL_SETTINGS) View.VISIBLE else View.GONE
        historyPanel.visibility = if (p == PANEL_HISTORY) View.VISIBLE else View.GONE
        if (p == PANEL_SETTINGS) populateSettings()
        if (p == PANEL_HISTORY) populateHistory()
        if (p != PANEL_NONE) hideKeyboard()
    }

    private fun openSettings() {
        if (loadKey() == null) showPanel(PANEL_SETTINGS) else authenticate(REQ_SETTINGS)
    }

    private fun closeSettings() {
        if (loadKey() == null) {
            toast("Save Gemini API key first")
            return
        }
        val f = customModelField
        if (f != null) {
            val m = f.text.toString().trim()
            if (m.isNotEmpty()) prefs.edit().putString("model", m).apply()
        }
        driveStatusLabel = null
        driveConnectBtn = null
        showPanel(PANEL_NONE)
    }

    private fun refreshDriveUi() {
        val lbl = driveStatusLabel
        val btn = driveConnectBtn
        if (lbl != null) {
            if (driveConnected) {
                val who = driveEmail?.takeIf { it.isNotBlank() } ?: "Connected"
                lbl.text = "DRIVE: CONNECTED ($who) • MEMORIES: ${longTermMemories.size}"
                lbl.setTextColor(Pal.green)
            } else {
                lbl.text = "DRIVE: NOT CONNECTED"
                lbl.setTextColor(Pal.amber)
            }
        }
        if (btn != null) {
            btn.text = if (driveConnected) "RECONNECT GOOGLE DRIVE" else "CONNECT GOOGLE DRIVE"
        }
    }

    private fun populateSettings() {
        settingsBox.removeAllViews()
        driveStatusLabel = null
        driveConnectBtn = null
        val mp = ViewGroup.LayoutParams.MATCH_PARENT
        val wc = ViewGroup.LayoutParams.WRAP_CONTENT

        fun add(v: View, top: Int) {
            settingsBox.addView(v, LinearLayout.LayoutParams(mp, wc).apply { topMargin = dp(top) })
        }
        fun title(s: String): TextView = label(s, 11f, Pal.dim, true)

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(label("SYSTEM CONFIG", 18f, Pal.accent, true), LinearLayout.LayoutParams(0, wc, 1f))
        val closeX = chip("✕")
        closeX.setOnClickListener { closeSettings() }
        head.addView(closeX)
        add(head, 0)

        // API key
        add(title("GEMINI API KEY"), 18)
        val keyIn = EditText(this)
        keyIn.hint = "Paste API key"
        styleField(keyIn, true)
        add(keyIn, 6)
        val keyStatus = label("", 11f, Pal.green, false)
        fun refreshKey() {
            val k = loadKey()
            keyStatus.text = if (k == null) "KEY: NOT SET" else "KEY: ••••" + k.takeLast(4)
        }
        refreshKey()
        add(keyStatus, 6)
        val keyRow = LinearLayout(this)
        keyRow.orientation = LinearLayout.HORIZONTAL
        val saveB = hudButton("SAVE KEY", true, Pal.accent)
        saveB.setOnClickListener {
            val k = keyIn.text.toString().trim()
            if (k.length < 20) {
                toast("Paste a complete API key")
                return@setOnClickListener
            }
            try {
                prefs.edit().putString("k", encrypt(k)).apply()
            } catch (e: Exception) {
                toast("Failed to save key: " + e.message)
                return@setOnClickListener
            }
            keyIn.setText("")
            refreshKey()
            toast("API key saved")
        }
        val delB = hudButton("DELETE KEY", false, Pal.red)
        delB.setOnClickListener {
            prefs.edit().remove("k").apply()
            refreshKey()
            toast("API key deleted")
        }
        keyRow.addView(saveB, LinearLayout.LayoutParams(0, wc, 1f))
        keyRow.addView(delB, LinearLayout.LayoutParams(0, wc, 1f).apply { leftMargin = dp(10) })
        add(keyRow, 10)

        // model
        add(title("MODEL"), 22)
        val curModel = prefs.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL
        add(chipGroup(MODEL_OPTIONS, 2, MODEL_OPTIONS.indexOf(curModel)) {
            prefs.edit().putString("model", MODEL_OPTIONS[it]).apply()
            populateSettings()
        }, 4)
        val cm = EditText(this)
        cm.hint = "custom model name"
        styleField(cm, false)
        cm.setText(curModel)
        customModelField = cm
        add(cm, 8)
        add(switchRow("Google Search (paid key required)", prefs.getBoolean("search", false)) { v ->
            prefs.edit().putBoolean("search", v).apply()
        }, 14)

        // appearance
        add(title("APPEARANCE"), 26)
        add(chipGroup(listOf("DARK", "LIGHT", "AUTO"), 3, prefs.getInt("mode", 0)) { setMode(it) }, 4)
        add(chipGroup(Pal.accentNames, 3, prefs.getInt("accent", 0)) { setAccent(it) }, 8)

        // security
        add(title("AUTO-LOCK AFTER: " + lockLabel(lockMs).uppercase()), 26)
        val lockOpts = longArrayOf(0L, 30000L, 60000L, 300000L, 900000L, -1L)
        var lockSel = -1
        for (i in lockOpts.indices) {
            if (lockOpts[i] == lockMs) lockSel = i
        }
        add(chipGroup(listOf("INSTANT", "30 SEC", "1 MIN", "5 MIN", "15 MIN", "NEVER"), 3, lockSel) {
            setLock(lockOpts[it])
            populateSettings()
        }, 4)
        add(label("Voice: “lock 5 minute” / “लॉक 10 मिनट कर दो”", 10f, Pal.dim, false), 8)

        // voice
        add(title("VOICE INPUT LANGUAGE"), 26)
        add(chipGroup(listOf("HINDI (hi-IN)", "ENGLISH (en-IN)"), 2, if (langTag == "hi-IN") 0 else 1) {
            langTag = if (it == 0) "hi-IN" else "en-IN"
            prefs.edit().putString("lang", langTag).apply()
            langBtn.text = if (it == 0) "HI" else "EN"
            populateSettings()
        }, 4)
        add(title("VOICE TONE"), 20)
        val pitchVals = floatArrayOf(0.75f, 0.85f, 1.0f, 1.2f)
        add(chipGroup(listOf("DEEP", "MALE", "NORMAL", "HIGH"), 4, nearest(pitchVals, prefs.getFloat("tts_pitch", 0.85f))) {
            prefs.edit().putFloat("tts_pitch", pitchVals[it]).apply()
        }, 4)
        add(title("SPEAKING SPEED"), 16)
        val rateVals = floatArrayOf(0.8f, 0.92f, 1.0f, 1.2f)
        add(chipGroup(listOf("SLOW", "CALM", "NORMAL", "FAST"), 4, nearest(rateVals, prefs.getFloat("tts_rate", 0.92f))) {
            prefs.edit().putFloat("tts_rate", rateVals[it]).apply()
        }, 4)
        val hindiLang = langTag == "hi-IN"
        val vs = voiceList(hindiLang)
        if (vs.isNotEmpty()) {
            add(title("VOICE PICKER (tap to hear)"), 16)
            val vkey = if (hindiLang) "voice_hi" else "voice_en"
            val saved = prefs.getString(vkey, null)
            val labels = ArrayList<String>()
            labels.add("DEFAULT")
            for (i in vs.indices) labels.add("VOICE " + (i + 1))
            var vsel = 0
            for (i in vs.indices) {
                if (vs[i].name == saved) vsel = i + 1
            }
            add(chipGroup(labels, 3, vsel) { idx ->
                if (idx == 0) {
                    prefs.edit().remove(vkey).apply()
                } else {
                    prefs.edit().putString(vkey, vs[idx - 1].name).apply()
                }
                speak(if (hindiLang) "नमस्ते, मैं विकी हूँ।" else "Hello, I am Vicky.")
            }, 4)
        }
        add(switchRow("Continuous voice (always listen)", prefs.getBoolean("conv", false)) { v ->
            prefs.edit().putBoolean("conv", v).apply()
        }, 18)
        add(switchRow("Speak typed replies too", prefs.getBoolean("speak_typed", false)) { v ->
            prefs.edit().putBoolean("speak_typed", v).apply()
        }, 6)

        // privacy & drive memory
        add(title("PRIVACY & GOOGLE DRIVE MEMORY"), 26)
        val hb = hudButton("VIEW HISTORY (" + hist.size + ")", false, Pal.accent)
        hb.setOnClickListener { showPanel(PANEL_HISTORY) }
        add(hb, 6)
        val dStatus = label("", 11f, Pal.amber, true)
        driveStatusLabel = dStatus
        add(dStatus, 10)
        val drb = hudButton("CONNECT GOOGLE DRIVE", false, Pal.accent)
        driveConnectBtn = drb
        drb.setOnClickListener { connectGoogleDrive() }
        add(drb, 6)
        refreshDriveUi()
        val gb = hudButton("ENTER GUEST MODE", false, Pal.gold)
        gb.setOnClickListener { enterGuest() }
        add(gb, 12)
        val done = hudButton("DONE", true, Pal.accent)
        done.setOnClickListener { closeSettings() }
        add(done, 26)
    }

    private fun populateHistory() {
        histBox.removeAllViews()
        if (hist.isEmpty()) {
            histBox.addView(label("NO HISTORY", 12f, Pal.dim, false), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(20) })
            return
        }
        for (i in hist.indices.reversed()) {
            histBox.addView(historyRow(hist[i]), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) })
        }
    }

    private fun historyRow(e: HistEntry): View {
        val frame = FrameLayout(this)
        val del = label("DELETE", 12f, Color.WHITE, true)
        del.gravity = Gravity.CENTER
        del.background = box(Pal.red, Pal.red, 14)
        del.setOnClickListener {
            hist.remove(e)
            saveHist()
            (frame.parent as? ViewGroup)?.removeView(frame)
        }
        frame.addView(del, FrameLayout.LayoutParams(dp(90), ViewGroup.LayoutParams.MATCH_PARENT).apply {
            gravity = Gravity.END
        })

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = box(Pal.card, Pal.border, 14)
        card.setPadding(dp(12), dp(10), dp(12), dp(10))
        val ts = label(SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(e.ts)), 9f, Pal.dim, false)
        val q = TextView(this)
        q.text = e.q
        q.textSize = 14f
        q.setTextColor(Pal.accent)
        q.typeface = Typeface.DEFAULT_BOLD
        q.maxLines = 2
        q.ellipsize = TextUtils.TruncateAt.END
        val a = TextView(this)
        a.text = e.a
        a.textSize = 13f
        a.setTextColor(Pal.text)
        a.maxLines = 3
        a.ellipsize = TextUtils.TruncateAt.END
        card.addView(ts)
        card.addView(q, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(4)
        })
        card.addView(a, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(4)
        })
        frame.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        var expanded = false
        card.setOnTouchListener(object : View.OnTouchListener {
            var downX = 0f
            var downY = 0f
            var startTx = 0f
            var swiping = false
            override fun onTouch(v: View, ev: MotionEvent): Boolean {
                val reveal = dp(90).toFloat()
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = ev.rawX
                        downY = ev.rawY
                        startTx = v.translationX
                        swiping = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = ev.rawX - downX
                        val dy = ev.rawY - downY
                        if (!swiping && abs(dx) > dp(10) && abs(dx) > abs(dy)) {
                            swiping = true
                            v.parent.requestDisallowInterceptTouchEvent(true)
                        }
                        if (swiping) v.translationX = (startTx + dx).coerceIn(-reveal, 0f)
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (swiping) {
                            val open = v.translationX < -reveal / 2f
                            v.animate().translationX(if (open) -reveal else 0f).setDuration(150).start()
                        } else if (v.translationX < 0f) {
                            v.animate().translationX(0f).setDuration(150).start()
                        } else {
                            expanded = !expanded
                            a.maxLines = if (expanded) 200 else 3
                            q.maxLines = if (expanded) 20 else 2
                        }
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        if (swiping) {
                            val open = v.translationX < -reveal / 2f
                            v.animate().translationX(if (open) -reveal else 0f).setDuration(150).start()
                        }
                        return true
                    }
                }
                return false
            }
        })
        return frame
    }

    // ================= lock / guest / drive =================

    private fun refreshLockUi() {
        lockOverlay.visibility = if (unlocked || guest || lockMs < 0L) View.GONE else View.VISIBLE
    }

    private fun setLock(ms: Long) {
        lockMs = ms
        prefs.edit().putLong("lock_ms", ms).apply()
    }

    private fun authenticate(req: Int) {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (!km.isDeviceSecure) {
            if (req == REQ_UNLOCK) toast("Set device PIN/biometric to lock VICKY")
            onAuthOk(req)
            return
        }
        val i = km.createConfirmDeviceCredentialIntent("VICKY", "Verify your identity")
        if (i == null) {
            onAuthOk(req)
            return
        }
        authInProgress = true
        startActivityForResult(i, req)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_DRIVE_SIGNIN) {
            authInProgress = false
            skipNextLock = true
            if (guest) return
            val task = GoogleSignIn.getSignedInAccountFromIntent(data)
            try {
                val acc = task.getResult(ApiException::class.java)
                val email = acc?.email
                setDriveConnectionState(true, email)
                syncDriveMemory(createIfMissing = true, showFeedback = true)
            } catch (e: ApiException) {
                setDriveConnectionState(false, null)
                val code = e.statusCode
                val msg = e.statusMessage ?: e.message ?: "Unknown error"
                toast("Google Drive sign-in failed (code $code): $msg")
            } catch (e: Exception) {
                setDriveConnectionState(false, null)
                toast("Google Drive sign-in error: ${e.message ?: "Unknown error"}")
            }
            return
        }
        if (requestCode == REQ_DRIVE_CONSENT) {
            authInProgress = false
            skipNextLock = true
            if (resultCode == RESULT_OK && !guest) {
                syncDriveMemory(createIfMissing = true, showFeedback = true)
            } else {
                toast("Google Drive permission not granted")
            }
            return
        }
        if (requestCode == REQ_UNLOCK || requestCode == REQ_SETTINGS || requestCode == REQ_HOST) {
            authInProgress = false
            skipNextLock = true
            if (resultCode == RESULT_OK) onAuthOk(requestCode)
        }
    }

    private fun onAuthOk(req: Int) {
        if (req == REQ_UNLOCK) {
            unlocked = true
            refreshLockUi()
            if (!guest && loadKey() == null) showPanel(PANEL_SETTINGS)
        } else if (req == REQ_SETTINGS) {
            showPanel(PANEL_SETTINGS)
        } else if (req == REQ_HOST) {
            leaveGuest()
        }
    }

    private fun enterGuest() {
        if (sendBusy) return
        guest = true
        prefs.edit().putBoolean("guest", true).apply()
        clearChat()
        showPanel(PANEL_NONE)
        applyMode()
        refreshLockUi()
    }

    private fun leaveGuest() {
        guest = false
        prefs.edit().putBoolean("guest", false).apply()
        unlocked = true
        clearChat()
        applyMode()
        refreshLockUi()
        refreshExistingDriveAccount(silent = true)
    }

    private fun setDriveConnectionState(connected: Boolean, email: String?) {
        driveConnected = connected
        driveEmail = email
        prefs.edit()
            .putBoolean("drive_connected", connected)
            .putString("drive_email", email)
            .apply()
        runOnUiThread { refreshDriveUi() }
    }

    private fun refreshExistingDriveAccount(silent: Boolean) {
        if (guest) return
        val acc = GoogleSignIn.getLastSignedInAccount(this)
        if (acc != null) {
            setDriveConnectionState(true, acc.email ?: driveEmail)
            syncDriveMemory(createIfMissing = true, showFeedback = !silent)
        } else if (driveConnected) {
            setDriveConnectionState(false, null)
        }
    }

    private fun connectGoogleDrive() {
        if (guest) {
            toast("Google Drive is disabled in Guest Mode")
            return
        }
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope("https://www.googleapis.com/auth/drive.file"))
            .build()
        val client = GoogleSignIn.getClient(this, gso)
        authInProgress = true
        skipNextLock = true
        startActivityForResult(client.signInIntent, REQ_DRIVE_SIGNIN)
    }

    private sealed class TokenResult {
        data class Ok(val token: String, val email: String?) : TokenResult()
        data class NeedConsent(val intent: Intent) : TokenResult()
        data class Fail(val reason: String) : TokenResult()
    }

    private fun acquireDriveToken(): TokenResult {
        if (guest) return TokenResult.Fail("Guest Mode active")
        val account = GoogleSignIn.getLastSignedInAccount(this)
            ?: return TokenResult.Fail("No signed-in Google account")
        val androidAccount = account.account
            ?: return TokenResult.Fail("Google account details missing")
        return try {
            val token = GoogleAuthUtil.getToken(
                this,
                androidAccount,
                "oauth2:https://www.googleapis.com/auth/drive.file"
            )
            if (token.isNullOrBlank()) {
                TokenResult.Fail("Empty Drive access token")
            } else {
                TokenResult.Ok(token, account.email)
            }
        } catch (e: UserRecoverableAuthException) {
            val intent = e.intent
            if (intent != null) {
                TokenResult.NeedConsent(intent)
            } else {
                TokenResult.Fail("Google Drive permission required")
            }
        } catch (e: Exception) {
            TokenResult.Fail(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun buildMemoryJson(): String {
        val root = JSONObject()
        root.put("assistant_name", "VICKY")
        root.put("creator", "Vikram")
        root.put("user_name", "Vikram")
        root.put("updated_at", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ENGLISH).format(Date()))
        val arr = JSONArray()
        for (m in longTermMemories) arr.put(m)
        root.put("memories", arr)
        return root.toString(2)
    }

    private fun parseMemoryJson(jsonText: String) {
        longTermMemories.clear()
        try {
            val root = JSONObject(jsonText)
            val arr = root.optJSONArray("memories") ?: return
            for (i in 0 until arr.length()) {
                val item = arr.optString(i).trim()
                if (item.isNotEmpty() && !longTermMemories.contains(item)) {
                    longTermMemories.add(item)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun findDriveMemoryFileId(token: String): Pair<String?, String?> {
        val q = URLEncoder.encode("name='$DRIVE_FILE_NAME' and trashed=false", "UTF-8")
        val conn = URL("https://www.googleapis.com/drive/v3/files?q=$q&fields=files(id,name)").openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 20000
        conn.readTimeout = 20000
        conn.setRequestProperty("Authorization", "Bearer $token")
        val code = conn.responseCode
        val bodyText = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        if (code !in 200..299) {
            return Pair(null, "Drive lookup failed (HTTP $code): ${bodyText.take(120)}")
        }
        val files = JSONObject(bodyText).optJSONArray("files")
        val id = if (files != null && files.length() > 0) files.getJSONObject(0).optString("id", null) else null
        return Pair(id, null)
    }

    private fun uploadDriveMemory(token: String, existingFileId: String?): String? {
        val boundary = "===vicky_boundary==="
        val metadata = JSONObject().apply {
            put("name", DRIVE_FILE_NAME)
            if (existingFileId == null) put("mimeType", "application/json")
        }.toString()
        val content = buildMemoryJson()
        val payload = buildString {
            append("--$boundary\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(metadata).append("\r\n")
            append("--$boundary\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(content).append("\r\n")
            append("--$boundary--\r\n")
        }
        val url = if (existingFileId != null) {
            "https://www.googleapis.com/upload/drive/v3/files/$existingFileId?uploadType=multipart"
        } else {
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart"
        }
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = if (existingFileId != null) "PATCH" else "POST"
        conn.connectTimeout = 20000
        conn.readTimeout = 20000
        conn.setRequestProperty("Authorization", "Bearer $token")
        conn.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
        conn.doOutput = true
        conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val errText = if (code !in 200..299) {
            conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        } else {
            ""
        }
        return if (code in 200..299) null else "Drive upload failed (HTTP $code): ${errText.take(120)}"
    }

    private fun syncDriveMemory(createIfMissing: Boolean, showFeedback: Boolean) {
        if (guest) return
        Thread {
            when (val tok = acquireDriveToken()) {
                is TokenResult.NeedConsent -> {
                    runOnUiThread {
                        authInProgress = true
                        skipNextLock = true
                        startActivityForResult(tok.intent, REQ_DRIVE_CONSENT)
                    }
                }
                is TokenResult.Fail -> {
                    setDriveConnectionState(false, null)
                    if (showFeedback) {
                        runOnUiThread { toast("Google Drive sync failed: ${tok.reason}") }
                    }
                }
                is TokenResult.Ok -> {
                    setDriveConnectionState(true, tok.email ?: driveEmail)
                    val (fileId, findErr) = findDriveMemoryFileId(tok.token)
                    if (findErr != null) {
                        if (showFeedback) runOnUiThread { toast(findErr) }
                        return@Thread
                    }
                    if (fileId != null) {
                        val dlConn = URL("https://www.googleapis.com/drive/v3/files/$fileId?alt=media").openConnection() as HttpURLConnection
                        dlConn.requestMethod = "GET"
                        dlConn.connectTimeout = 20000
                        dlConn.readTimeout = 20000
                        dlConn.setRequestProperty("Authorization", "Bearer ${tok.token}")
                        val code = dlConn.responseCode
                        if (code in 200..299) {
                            val txt = dlConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                            parseMemoryJson(txt)
                            runOnUiThread {
                                refreshDriveUi()
                                if (showFeedback) toast("Loaded $DRIVE_FILE_NAME from Drive (${longTermMemories.size} memories)")
                            }
                        } else if (showFeedback) {
                            runOnUiThread { toast("Failed to read Drive file (HTTP $code)") }
                        }
                    } else if (createIfMissing) {
                        val upErr = uploadDriveMemory(tok.token, null)
                        runOnUiThread {
                            refreshDriveUi()
                            if (showFeedback) {
                                if (upErr == null) toast("Created $DRIVE_FILE_NAME on Google Drive")
                                else toast(upErr)
                            }
                        }
                    }
                }
            }
        }.start()
    }

    private fun loadDriveMemory() {
        syncDriveMemory(createIfMissing = true, showFeedback = false)
    }

    private fun saveLongTermMemory(note: String, showFeedback: Boolean = true) {
        if (guest) return
        val cleanNote = note.trim()
        if (cleanNote.isEmpty()) return
        if (!longTermMemories.contains(cleanNote)) {
            longTermMemories.add(cleanNote)
            if (longTermMemories.size > 100) longTermMemories.removeAt(0)
        }
        runOnUiThread { refreshDriveUi() }
        Thread {
            when (val tok = acquireDriveToken()) {
                is TokenResult.NeedConsent -> {
                    runOnUiThread {
                        authInProgress = true
                        skipNextLock = true
                        startActivityForResult(tok.intent, REQ_DRIVE_CONSENT)
                    }
                }
                is TokenResult.Fail -> {
                    setDriveConnectionState(false, null)
                    if (showFeedback) {
                        runOnUiThread { toast("Google Drive save failed: ${tok.reason}") }
                    }
                }
                is TokenResult.Ok -> {
                    setDriveConnectionState(true, tok.email ?: driveEmail)
                    val (fileId, findErr) = findDriveMemoryFileId(tok.token)
                    if (findErr != null) {
                        if (showFeedback) runOnUiThread { toast(findErr) }
                        return@Thread
                    }
                    val upErr = uploadDriveMemory(tok.token, fileId)
                    runOnUiThread {
                        refreshDriveUi()
                        if (showFeedback) {
                            if (upErr == null) toast("Saved to Drive: $cleanNote")
                            else toast(upErr)
                        }
                    }
                }
            }
        }.start()
    }

    private fun extractMemoryToSave(raw: String): String? {
        val trimmed = raw.trim()
        val prefixes = listOf(
            "याद रखो कि ", "याद रखो ", "यह याद रखो कि ", "यह याद रखो ",
            "सेव कर लो कि ", "सेव कर लो ", "मेमोरी में सेव करो ", "मेमोरी में रखो ",
            "remember that ", "remember "
        )
        val lower = trimmed.lowercase(Locale.ROOT)
        for (p in prefixes) {
            if (lower.startsWith(p.lowercase(Locale.ROOT))) {
                val rest = trimmed.substring(p.length).trim()
                if (rest.isNotEmpty()) return rest
            }
        }
        return null
    }

    private fun memoryContextBlock(): String {
        if (guest || longTermMemories.isEmpty()) return ""
        return "\nSaved long-term memory for Vikram:\n- " + longTermMemories.joinToString("\n- ")
    }

    private fun applyMode() {
        gearBtn.visibility = if (guest) View.GONE else View.VISIBLE
        guestBadge.visibility = if (guest) View.VISIBLE else View.GONE
        hostBtn.visibility = if (guest) View.VISIBLE else View.GONE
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

    // ================= state =================

    private fun setState(s: Int) {
        state = s
        arc.state = s
        arc.mood = if (s == ST_SPEAK || s == ST_IDLE) mood else 0
        when (s) {
            ST_LISTEN -> {
                statusPill.text = "LISTENING"
                statusPill.setTextColor(Pal.green)
                micBtn.text = "STOP LISTENING"
            }
            ST_THINK -> {
                statusPill.text = "PROCESSING"
                statusPill.setTextColor(Pal.amber)
                micBtn.text = "ACTIVATE VOICE"
            }
            ST_SPEAK -> {
                statusPill.text = "SPEAKING"
                statusPill.setTextColor(Pal.accent)
                micBtn.text = "ACTIVATE VOICE"
            }
            else -> {
                statusPill.text = "ONLINE • STANDBY"
                statusPill.setTextColor(Pal.accent)
                micBtn.text = "ACTIVATE VOICE"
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

    private fun moodOf(s: String): Int {
        val t = s.lowercase(Locale.ROOT)
        if (t.startsWith("⚠")) return 2
        if (listOf("sorry", "unable", "cannot", "can't", "खेद", "माफ़", "असमर्थ").any { t.contains(it) }) return 3
        if (listOf("congrat", "great", "excellent", "बधाई", "शानदार", "बढ़िया", "बहुत अच्छा").any { t.contains(it) }) return 1
        return 0
    }

    // ================= chat =================

    private fun addBubble(text: String, isUser: Boolean): TextView {
        val wrapW = ViewGroup.LayoutParams.WRAP_CONTENT
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        val tag = label(if (isUser) "YOU" else "VICKY // AI", 9f, Pal.dim, false)
        val bubble = TextView(this)
        bubble.text = text
        bubble.textSize = 15f
        bubble.setTextColor(Pal.text)
        bubble.setTextIsSelectable(true)
        bubble.setPadding(dp(12), dp(8), dp(12), dp(8))
        bubble.background = if (isUser) box(Pal.userBg, Pal.userBorder, 16) else box(Pal.aiBg, Pal.aiBorder, 16)
        val side = if (isUser) Gravity.END else Gravity.START
        wrap.addView(tag, LinearLayout.LayoutParams(wrapW, wrapW).apply {
            gravity = side
            bottomMargin = dp(2)
        })
        wrap.addView(bubble, LinearLayout.LayoutParams(wrapW, wrapW).apply { gravity = side })
        chatBox.addView(wrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, wrapW).apply {
            topMargin = dp(6)
        })
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        return bubble
    }

    private fun addMsg(isUser: Boolean, text: String) {
        shown.add(Pair(isUser, text))
        addBubble(text, isUser)
    }

    private fun clearChat() {
        if (sendBusy) return
        chatBox.removeAllViews()
        shown.clear()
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

    private fun submit(text: String, fromVoice: Boolean) {
        val q = text.trim()
        if (q.isEmpty() || sendBusy) return
        stopSpeaking()
        mood = 0
        addMsg(true, q)

        if (!guest) {
            val memNote = extractMemoryToSave(q)
            if (memNote != null) {
                saveLongTermMemory(memNote, showFeedback = true)
                val hi = q.any { it in '\u0900'..'\u097F' }
                val reply = if (hi) {
                    "यह बात Google Drive की मेमोरी में सेव कर ली है: $memNote"
                } else {
                    "Saved to Google Drive memory: $memNote"
                }
                addMsg(false, reply)
                if (fromVoice) speak(reply) else setState(ST_IDLE)
                return
            }
        }

        val local = localCommand(q)
        if (local != null) {
            addMsg(false, local)
            if (fromVoice) speak(local) else setState(ST_IDLE)
            return
        }
        val key = loadKey()
        if (key == null) {
            showPanel(PANEL_SETTINGS)
            return
        }
        history.add(Pair(true, if (fromVoice) "[VOICE] " + q else q))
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
                val shownText = clean(reply)
                waiting.text = shownText
                shown.add(Pair(false, shownText))
                if (failed) {
                    history.removeAt(history.size - 1)
                } else {
                    history.add(Pair(false, reply))
                    if (!guest) {
                        hist.add(HistEntry(System.currentTimeMillis(), q, shownText))
                        while (hist.size > 300) hist.removeAt(0)
                        saveHist()
                    }
                }
                mood = moodOf(shownText)
                sendBusy = false
                scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
                val speakIt = !failed && (fromVoice || prefs.getBoolean("speak_typed", false))
                if (speakIt) speak(shownText) else setState(ST_IDLE)
            }
        }.start()
    }

    // ================= local voice / text commands =================

    private fun normalize(s: String): String {
        val sb = StringBuilder()
        for (ch in s.lowercase(Locale.ROOT)) {
            if (ch in '\u0966'..'\u096F') sb.append('0' + (ch - '\u0966')) else sb.append(ch)
        }
        return sb.toString()
    }

    private fun isTimeQuery(t: String): Boolean {
        val pats = listOf(
            "what time is it", "what's the time", "what’s the time", "whats the time", "what is the time",
            "current time", "what is the date", "what's the date", "what’s the date", "today's date",
            "todays date", "current date", "what day is it", "kitne baje", "kitna baja", "time kya",
            "samay kya", "aaj ki tarikh", "aaj ki date", "date kya", "aaj kaun sa din",
            "कितने बजे", "कितना बजा", "टाइम क्या", "समय क्या", "अभी का समय", "आज की तारीख",
            "आज की डेट", "डेट क्या", "तारीख क्या", "आज कौन सा दिन", "आज क्या दिन", "कौन सा दिन है"
        )
        for (p in pats) {
            if (t.contains(p)) return true
        }
        return false
    }

    private fun unitMs(tok: String): Long? = when (tok) {
        "sec", "secs", "second", "seconds", "सेकंड", "सेकेंड", "सेकण्ड" -> 1000L
        "min", "mins", "minute", "minutes", "मिनट", "मिनिट" -> 60000L
        "hour", "hours", "hr", "hrs", "घंटा", "घंटे", "घण्टा", "घण्टे", "ghanta", "ghante" -> 3600000L
        else -> null
    }

    private fun parseLock(tokens: List<String>): Long? {
        for (tk in tokens) {
            if (tk in NEVER_W) return -1L
            if (tk in NOW_W) return 0L
        }
        for (i in 1 until tokens.size) {
            val u = unitMs(tokens[i]) ?: continue
            val n = tokens[i - 1].toIntOrNull() ?: NUM_WORDS[tokens[i - 1]] ?: continue
            val ms = n.toLong() * u
            if (ms in 1L..86400000L) return ms
        }
        return null
    }

    private fun localCommand(raw: String): String? {
        val t = normalize(raw)
        val tokens = t.split(Regex("[\\s,.।!?\"“”']+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty() || tokens.size > 10) return null
        val hi = raw.any { it in '\u0900'..'\u097F' }
        fun r(h: String, e: String): String = if (hi) h else e

        if (isTimeQuery(t)) {
            val now = Date()
            val loc = if (hi) Locale("hi", "IN") else Locale.ENGLISH
            val dateS = SimpleDateFormat("EEEE, d MMMM yyyy", loc).format(now)
            val timeS = SimpleDateFormat("h:mm a", loc).format(now)
            return r("अभी समय " + timeS + " है। आज " + dateS + " है।", "It is " + timeS + ", " + dateS + ".")
        }

        if (guest) {
            if (t.contains("main mode") || t.contains("owner mode") || t.contains("मेन मोड") ||
                t.contains("main में") || t.contains("मैन मोड") || t.contains("host mode")
            ) {
                authenticate(REQ_HOST)
                return r("मुख्य मोड के लिए PIN/फ़िंगरप्रिंट लगाइए।", "Please verify with PIN or fingerprint for main mode.")
            }
            return null
        }

        if (tokens.any { it in HIST_W } && tokens.any { it in DEL_W }) {
            hist.clear()
            saveHist()
            clearChat()
            return r("हिस्ट्री मिटा दी गई।", "History deleted.")
        }
        if (t.contains("guest mode") || t.contains("गेस्ट मोड") || t.contains("guest मोड")) {
            enterGuest()
            return r("गेस्ट मोड चालू। वापस जाने के लिए HOST दबाएँ।", "Guest mode on. Tap HOST to return.")
        }
        if (t.contains("dark mode") || t.contains("डार्क मोड") || t.contains("dark theme")) {
            setMode(0)
            return r("डार्क मोड चालू।", "Dark mode on.")
        }
        if (t.contains("light mode") || t.contains("लाइट मोड") || t.contains("light theme")) {
            setMode(1)
            return r("लाइट मोड चालू।", "Light mode on.")
        }
        if (tokens.any { it in THEME_W }) {
            for (i in COLOR_W.indices) {
                if (tokens.any { it in COLOR_W[i] }) {
                    setAccent(i)
                    return r("थीम बदल दी।", "Theme changed.")
                }
            }
        }
        if (tokens.any { it == "lock" || it == "लॉक" }) {
            val ms = parseLock(tokens)
            if (ms != null) {
                if (ms < 0L) {
                    return r("लॉक बंद करने के लिए Settings इस्तेमाल करें।", "To turn the lock off, please use Settings.")
                }
                setLock(ms)
                return r("ऑटो-लॉक: " + lockLabel(ms), "Auto-lock set to " + lockLabel(ms))
            }
        }
        return null
    }

    // ================= voice in =================

    private val recListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {
            arc.level = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1f)
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onError(error: Int) {
            listening = false
            setState(ST_IDLE)
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    idleTimeouts++
                    if (idleTimeouts < 3) {
                        restartListeningSoon()
                    } else if (prefs.getBoolean("conv", false)) {
                        toast("Continuous voice stopped")
                    }
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> {}
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> toast("Grant microphone permission")
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> toast("Internet required for voice")
                else -> toast("Voice error " + error)
            }
        }
        override fun onResults(results: Bundle?) {
            listening = false
            idleTimeouts = 0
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

    private fun restartListeningSoon() {
        if (!prefs.getBoolean("conv", false)) return
        window.decorView.postDelayed({
            if (resumed && unlocked && panel == PANEL_NONE && state == ST_IDLE && !listening && !sendBusy) toggleVoice()
        }, 800)
    }

    private fun toggleVoice() {
        if (sendBusy || panel != PANEL_NONE) return
        if (listening) {
            recognizer?.stopListening()
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            skipNextLock = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            toast("Speech recognition not available on this device")
            return
        }
        stopSpeaking()
        hideKeyboard()
        mood = 0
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
        if (requestCode == REQ_MIC) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                toggleVoice()
            } else {
                toast("Microphone permission required")
            }
        }
    }

    // ================= voice out =================

    private fun voiceList(hindi: Boolean): List<Voice> {
        val engine = tts
        if (engine == null || !ttsReady) return emptyList()
        val lang = if (hindi) "hi" else "en"
        return try {
            engine.voices.filter { it.locale.language == lang }.sortedBy { it.name }.take(6)
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun applyVoice(engine: TextToSpeech, hindi: Boolean) {
        engine.setLanguage(if (hindi) Locale("hi", "IN") else Locale("en", "IN"))
        engine.setPitch(prefs.getFloat("tts_pitch", 0.85f))
        engine.setSpeechRate(prefs.getFloat("tts_rate", 0.92f))
        val wanted = prefs.getString(if (hindi) "voice_hi" else "voice_en", null)
        if (wanted != null) {
            val v = try {
                engine.voices.firstOrNull { it.name == wanted }
            } catch (e: Exception) {
                null
            }
            if (v != null) engine.setVoice(v)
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
        val chunks = chunkText(text.replace("•", ", "))
        if (chunks.isEmpty()) {
            setState(ST_IDLE)
            return
        }
        val hindi = text.any { it in '\u0900'..'\u097F' }
        applyVoice(engine, hindi)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                if (utteranceId == "last") {
                    runOnUiThread {
                        setState(ST_IDLE)
                        restartListeningSoon()
                    }
                }
            }
            override fun onError(utteranceId: String?) {
                runOnUiThread { setState(ST_IDLE) }
            }
        })
        setState(ST_SPEAK)
        for (i in chunks.indices) {
            val id = if (i == chunks.size - 1) "last" else "c" + i
            val mode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(chunks[i], mode, null, id)
        }
    }

    // ================= Gemini =================

    private fun friendly(e: Exception): String {
        if (e is ApiError) {
            val m = try {
                JSONObject(e.body).getJSONObject("error").optString("message")
            } catch (x: Exception) {
                e.body
            }
            return when (e.code) {
                429 -> "Error 429: quota/rate limit reached. Wait a moment or select another model in Settings."
                503 -> "Error 503: model is currently busy. Retry shortly or switch model in Settings."
                404 -> "Error 404: model not found. Change the model in Settings."
                else -> "Error " + e.code + ": " + m.take(200)
            }
        }
        return e.message ?: e.toString()
    }

    private fun askGemini(apiKey: String): String {
        val model = prefs.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL
        val search = prefs.getBoolean("search", false)
        return try {
            callApi(apiKey, model, search)
        } catch (e: ApiError) {
            if (e.code == 429 && search) {
                prefs.edit().putBoolean("search", false).apply()
                runOnUiThread { toast("Google Search disabled for this key due to quota") }
                callApi(apiKey, model, false)
            } else {
                throw e
            }
        }
    }

    private fun callApi(apiKey: String, model: String, search: Boolean): String {
        var h: List<Pair<Boolean, String>> = history.takeLast(20)
        if (h.isNotEmpty() && !h[0].first) h = h.drop(1)

        val reqSteps = JSONArray()
        for (m in h) {
            val step = JSONObject()
            step.put("type", if (m.first) "user_input" else "model_output")
            step.put(
                "content",
                JSONArray().put(JSONObject().put("type", "text").put("text", m.second))
            )
            reqSteps.put(step)
        }

        val body = JSONObject()
        body.put("model", model)
        body.put("input", reqSteps)
        body.put(
            "system_instruction",
            (if (guest) GUEST_PROMPT else OWNER_PROMPT) + "\n" + nowContext() + memoryContextBlock()
        )
        if (search) {
            body.put("tools", JSONArray().put(JSONObject().put("type", "google_search")))
        }
        body.put(
            "generation_config",
            JSONObject().put("max_output_tokens", 65536).put("thinking_level", "low")
        )

        val conn = URL("https://generativelanguage.googleapis.com/v1beta/interactions")
            .openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 30000
        conn.readTimeout = 180000
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("x-goog-api-key", apiKey)
        conn.doOutput = true
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        if (code !in 200..299) throw ApiError(code, text)

        val root = JSONObject(text)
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
            return "(no reply, status: " + root.optString("status") + ")"
        }
        return parts.joinToString("\n\n")
    }

    // ================= storage =================

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore")
        ks.load(null)
        val existing = ks.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, secretKey())
        val enc = c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(enc, Base64.NO_WRAP)
    }

    private fun decrypt(s: String): String? {
        return try {
            val b = Base64.decode(s, Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, b.copyOfRange(0, 12)))
            String(c.doFinal(b, 12, b.size - 12), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    private fun loadKey(): String? {
        val s = prefs.getString("k", null) ?: return null
        return decrypt(s)
    }

    private fun loadHist() {
        hist.clear()
        val s = prefs.getString("hist", null) ?: return
        val plain = decrypt(s) ?: return
        try {
            val arr = JSONArray(plain)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                hist.add(HistEntry(o.optLong("t"), o.optString("q"), o.optString("a")))
            }
        } catch (e: Exception) {
        }
    }

    private fun saveHist() {
        val arr = JSONArray()
        for (e in hist) {
            arr.put(JSONObject().put("t", e.ts).put("q", e.q).put("a", e.a))
        }
        try {
            prefs.edit().putString("hist", encrypt(arr.toString())).apply()
        } catch (e: Exception) {
        }
    }
}
