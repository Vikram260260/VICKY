package com.vicky.assistant

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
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
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.InputType
import android.text.TextUtils
import android.util.Base64
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private const val DEFAULT_MODEL = "gemini-3.8-flash"
private const val TTS_MODEL = "gemini-3.8-flash-lite-tts"
private const val REQ_UNLOCK = 101
private const val REQ_SETTINGS = 102
private const val REQ_MIC = 103
private const val REQ_HOST = 104
private const val REQ_DRIVE = 105
private const val REQ_HISTORY = 106
private const val REQ_NOTES = 107
private const val REQ_CONTACTS = 108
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

private val VOICE_LABELS = listOf(
    "Male Voice 1", "Male Voice 2", "Male Voice 3",
    "Male Indian 1", "Male Indian 2", "Male Indian 3",
    "Female 1", "Female 2", "Female 3",
    "Phone voice (offline)"
)
private val VOICE_NAMES = listOf("Orus", "Iapetus", "Puck", "Umbriel", "Algieba", "Charon", "Kore", "Aoede", "Sulafat", "")
private val VOICE_STYLES = listOf(
    "a calm, natural male voice",
    "a clear, steady male voice",
    "a friendly, relaxed male voice",
    "a very soft, gentle, calm Indian male voice with a natural Indian accent",
    "a smooth, warm, soft Indian male voice with a natural Indian accent",
    "a deep, soft, composed Indian male voice with a natural Indian accent",
    "a calm, natural female voice",
    "a soft, gentle female voice",
    "a warm, soft female voice",
    ""
)

private val HIST_W = setOf("history", "हिस्ट्री", "इतिहास", "itihas")
private val DEL_W = setOf(
    "delete", "clear", "remove", "erase", "wipe",
    "मिटा", "मिटाओ", "मिटाइए", "मिटाइये", "मिटाने", "मिटादो", "हटा", "हटाओ", "हटाने", "हटादो",
    "डिलीट", "डिलिट", "रिमूव", "रिमुव", "साफ", "क्लियर",
    "mita", "mitao", "hata", "hatao", "saaf", "saf"
)
private val GUEST_W = setOf("guest", "गेस्ट", "जेस्ट", "गेस्ट्स")
private val MODE_W = setOf("mode", "मोड", "मूड", "mod")
private val MAIN_W = setOf("main", "मेन", "मैन", "owner", "host", "होस्ट", "ओनर")
private val NEVER_W = setOf("never", "off", "disable", "बंद", "band", "कभी", "kabhi")
private val NOW_W = setOf("instant", "instantly", "immediate", "immediately", "तुरंत", "तुरन्त", "turant", "फौरन", "fauran")
private val SYNC_W = setOf(
    "sync", "सिंक", "सिंक करो", "सिंक कर", "sync karo", "sync kar", "sink karo", "sink kar",
    "drive me save", "drive में सेव", "driveme save", "ड्राइव में सेव", "ड्राइव में सेव करो",
    "backup", "बैकअप", "upload", "अपलोड"
)
private val NUM_WORDS = mapOf(
    "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7,
    "eight" to 8, "nine" to 9, "ten" to 10, "fifteen" to 15, "twenty" to 20, "thirty" to 30,
    "एक" to 1, "दो" to 2, "तीन" to 3, "चार" to 4, "पाँच" to 5, "पांच" to 5, "छह" to 6, "छः" to 6,
    "सात" to 7, "आठ" to 8, "नौ" to 9, "दस" to 10, "पंद्रह" to 15, "पन्द्रह" to 15, "बीस" to 20, "तीस" to 30,
    "ek" to 1, "do" to 2, "teen" to 3, "char" to 4, "paanch" to 5, "panch" to 5, "saat" to 7,
    "aath" to 8, "nau" to 9, "das" to 10, "pandrah" to 15, "bees" to 20, "tees" to 30
)

private val ACTION_RE = Regex("\\[\\[ACTION\\s*(\\{.*?\\})\\s*\\]\\]", RegexOption.DOT_MATCHES_ALL)
private val WIDGET_RE = Regex("\\[\\[WIDGET\\s*(\\{.*?\\})\\s*\\]\\]", RegexOption.DOT_MATCHES_ALL)

private val BASE_PROMPT = """
You are VICKY, a personal AI voice assistant for one owner. You are calm, disciplined, precise and confident like a professional system.
Language rule: always reply in the language the user wrote or spoke. Hindi in Devanagari gets Hindi in Devanagari. English gets English. Hinglish (Hindi in Roman letters, or mixed) gets natural Hinglish. Never switch language on your own.
Do not greet or introduce yourself unless the user greets you first.
Reply in plain text only. No markdown, no asterisks, no hash signs, no tables, because replies are shown in a simple text view and read aloud.
Never mention the current date or time unless the user asks for it. When the user asks, use the date and time from the context line.
If the user's message starts with [VOICE], first give a short answer of 2-3 sentences. Give the full detailed answer only when the user says "पूरा बताओ" or "full batao". Never mention the [VOICE] tag.
Use Google Search, when it is available, for fresh facts such as news, prices, scores or weather, and mention the source briefly.
Never ask for or repeat the user's API key or passwords.
DRIVE RULE: You cannot read or write Google Drive. Do not name any folder or file. Never say "synced", "uploaded", "backed up" or any equivalent. The app prints the real SYNC STATUS line itself. When the user asks to sync, save to Drive, upload or back up, output only {"a":"sync"} as an ACTION tag with one short confirmation sentence in the user's language, and let the app report the result.
NO FALSE CLAIMS: Apart from the ACTION tags listed below, you cannot change anything on the phone or in memory. Never say or imply that you deleted, cleared, removed, saved or synced anything unless you output the matching ACTION tag. If the user asks to delete history, tell them to say "हिस्ट्री मिटाओ", and for sensitive items "संवेदनशील बातचीत मिटाओ"; the app then asks for confirmation and reports the real result.
PHONE ACTIONS: You CAN control this phone through the app. Never say you lack permission or ability for the actions below. When the user asks for one, begin your reply with one tag per action, each on its own line, exactly in this format: [[ACTION {json}]] and then one short confirmation sentence in the user's language.
- Alarm or reminder within the next 24 hours: {"a":"alarm","h":17,"m":30,"label":"short text"}
- Reminder at a later date and time: {"a":"reminder","title":"short text","iso":"2026-12-25T09:00"}
- Timer: {"a":"timer","sec":300,"label":"short text"}
- Play or open something on YouTube: {"a":"youtube","q":"hanuman chalisa","play":true}
- Open an app: {"a":"open_app","name":"WhatsApp"} (use the English app name)
- Open the phone dialer: {"a":"call","number":"+911234567890"}
- Maps or place search: {"a":"maps","q":"nearest pharmacy"}
- Web search: {"a":"web","q":"text"}
- Sync or save to Drive: {"a":"sync"}
- Guest mode on: {"a":"guest"}. Dark mode: {"a":"dark","on":true}. Auto-lock time: {"a":"lock","sec":300}
- Remember or save a fact for the future. Use this whenever the user asks you to remember, save or keep something, for example "याद रखो", "सुरक्षित कर लो", "save this": {"a":"remember","text":"the fact written clearly"}
- Draft an email (opens email app compose, does NOT send): {"a":"email_draft","to":"someone@example.com","subject":"short subject","body":"message text"}
- Open WhatsApp chat with text pre-filled (does NOT send): {"a":"whatsapp","number":"+919876543210","text":"message text"}
- Look up a contact's phone number: {"a":"contact","name":"Vikram"}
- Show a checklist card: [[WIDGET {"type":"checklist","title":"title","items":["item 1","item 2"]}]]
- Show a budget card: [[WIDGET {"type":"budget","title":"title","rows":[["label",1000],["label",2000]],"total":3000}]]
When showing a checklist or budget, always include one short sentence in the user's language before the WIDGET tag.
Use the current local date and time from the context line to compute times. Use 24-hour hours. If a time is missing, ask for it in one short question. Use an action only when the user clearly asks for it.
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

    fun alpha(c: Int, a: Int): Int = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

    fun setup(isDark: Boolean) {
        dark = isDark
        val base = Color.parseColor("#00D2FF")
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

        // 🔋 बैटरी: आइडल में सिर्फ़ 3-4 fps
        if (state == ST_IDLE && mood == 0) {
            postInvalidateDelayed(300)
        } else {
            postInvalidateOnAnimation()
        }
    }
}

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var memory: MemoryStore
    private lateinit var drive: DriveSync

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

    private var modelField: EditText? = null
    private var nameField: EditText? = null
    private var notesField: EditText? = null
    private var driveLabelView: TextView? = null

    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var ttsBlocked = false
    private var audioTrack: AudioTrack? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var speakToken = 0
    private var typeToken = 0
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
    private var lastVoiceAt = System.currentTimeMillis()
    private var pendingContactName: String? = null

    private val history = ArrayList<Pair<Boolean, String>>()
    private val shown = ArrayList<Pair<Boolean, String>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("vicky_prefs", MODE_PRIVATE)
        memory = MemoryStore(prefs)

        drive = DriveSync(this, memory, { text ->
            runOnUiThread { addMsg(false, text) }
        }, {
            runOnUiThread {
                restoreContext()
                if (panel == PANEL_HISTORY) populateHistory()
                if (panel == PANEL_SETTINGS) populateSettings()
            }
        })

        langTag = prefs.getString("lang", "hi-IN") ?: "hi-IN"
        lockMs = prefs.getLong("lock_ms", 60000L)
        guest = prefs.getBoolean("guest", false)
        if (!guest) restoreContext()
        applyTheme()
        setContentView(buildUi())
        tts = TextToSpeech(this) { st -> ttsReady = (st == TextToSpeech.SUCCESS) }
        applyMode()
        setState(ST_IDLE)
        refreshLockUi()

        if (prefs.getBoolean("bubble_on", false)) {
            try {
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(Intent(this, BubbleService::class.java))
                else startService(Intent(this, BubbleService::class.java))
            } catch (e: Exception) { }
        }

        mainLayout.requestFocus()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (prefs.getBoolean("bubble_dirty", false)) {
            prefs.edit().putBoolean("bubble_dirty", false).apply()
            if (!guest) restoreContext()
            drive.scheduleSync()
        }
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
        typeToken++
        recognizer?.cancel()
        listening = false
        if (state == ST_LISTEN) setState(ST_IDLE)
    }

    override fun onDestroy() {
        super.onDestroy()
        stopSpeakingQuiet()
        releaseWakeLock()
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

    private fun systemDark(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun isDark(): Boolean = when (prefs.getInt("mode", 0)) {
        0 -> true
        1 -> false
        else -> systemDark()
    }

    @Suppress("DEPRECATION")
    private fun applyTheme() {
        Pal.setup(isDark())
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
    val t = label(text, 13f, Pal.accent, true)
    t.gravity = Gravity.CENTER
    t.setPadding(dp(12), dp(8), dp(12), dp(8))
    t.background = box(Pal.alpha(Pal.accent, 38), Pal.border, 14)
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

private fun dropdown(labels: List<String>, selected: Int, onPick: (Int) -> Unit): TextView {
    val t = label((if (selected in labels.indices) labels[selected] else "—") + "  ▾", 14f, Pal.text, true)
    t.setPadding(dp(14), dp(12), dp(14), dp(12))
    t.background = box(Pal.field, Pal.border, 12)
    t.setOnClickListener {
        AlertDialog.Builder(this)
            .setItems(labels.toTypedArray()) { _, which ->
                t.text = labels[which] + "  ▾"
                onPick(which)
            }
            .show()
    }
    return t
}

private fun lockLabel(ms: Long): String = when {
    ms < 0L -> "Never"
    ms == 0L -> "Instant"
    ms < 60000L -> (ms / 1000L).toString() + " sec"
    ms < 3600000L -> (ms / 60000L).toString() + " min"
    else -> (ms / 3600000L).toString() + " hr"
}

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

    statusPill = label("ONLINE • STANDBY", 11f, Pal.accent, true)
    statusPill.gravity = Gravity.CENTER
    statusPill.setPadding(dp(14), dp(5), dp(14), dp(5))
    statusPill.background = box(Pal.alpha(Pal.accent, 38), Pal.border, 14)
    main.addView(statusPill, LinearLayout.LayoutParams(wc, wc).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        topMargin = dp(8)
    })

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

    settingsScroll = ScrollView(this)
    settingsScroll.setBackgroundColor(Pal.bg)
    settingsScroll.visibility = View.GONE
    settingsBox = LinearLayout(this)
    settingsBox.orientation = LinearLayout.VERTICAL
    settingsBox.setPadding(dp(18), dp(22), dp(18), dp(28))
    settingsScroll.addView(settingsBox, ViewGroup.LayoutParams(mp, wc))
    rootFrame.addView(settingsScroll, FrameLayout.LayoutParams(mp, mp))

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
        val n = memory.historyCount()
        if (n == 0) {
            toast("हिस्ट्री पहले से ख़ाली है")
            return@setOnClickListener
        }
        AlertDialog.Builder(this)
            .setTitle("पूरी हिस्ट्री मिटाएँ?")
            .setMessage("$n बातचीत मिटेंगी और Drive से भी हट जाएँगी।")
            .setPositiveButton("मिटाओ") { _, _ ->
                memory.deleteAllHistory()
                populateHistory()
                drive.requestSync(force = true, manual = true)
                toast("✓ हिस्ट्री मिटा दी। Drive की पुष्टि चैट में आएगी।")
            }
            .setNegativeButton("रद्द", null)
            .show()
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

private fun saveFields() {
    val mf = modelField
    if (mf != null) {
        val m = mf.text.toString().trim()
        if (m.isNotEmpty()) prefs.edit().putString("model", m).commit()
    }
    val nf = nameField
    if (nf != null) {
        val n = nf.text.toString().trim()
        if (n.isNotEmpty()) prefs.edit().putString("owner", n).apply()
    }
    val tf = notesField
    if (tf != null) {
        val lines = ArrayList<String>()
        for (ln in tf.text.toString().split("\n")) {
            val s = ln.trim()
            if (s.isNotEmpty() && !lines.contains(s)) lines.add(s)
        }
        memory.setNotes(lines)
    }
}

private fun closeSettings() {
    if (loadKey() == null) {
        toast("पहले API key सेव करें")
        return
    }
    saveFields()
    modelField = null
    nameField = null
    notesField = null
    driveLabelView = null
    drive.requestSync(force = true)
    showPanel(PANEL_NONE)
}
private fun populateSettings() {
    saveFields()
    settingsBox.removeAllViews()
    val mp = ViewGroup.LayoutParams.MATCH_PARENT
    val wc = ViewGroup.LayoutParams.WRAP_CONTENT

    fun add(v: View, top: Int) {
        settingsBox.addView(v, LinearLayout.LayoutParams(mp, wc).apply { topMargin = dp(top) })
    }
    fun sec(s: String) {
        add(label(s, 11f, Pal.dim, true), 22)
    }

    val head = LinearLayout(this)
    head.orientation = LinearLayout.HORIZONTAL
    head.gravity = Gravity.CENTER_VERTICAL
    head.addView(label("SYSTEM CONFIG", 18f, Pal.accent, true), LinearLayout.LayoutParams(0, wc, 1f))
    val closeX = chip("✕")
    closeX.setOnClickListener { closeSettings() }
    head.addView(closeX)
    add(head, 0)

    sec("GEMINI API KEY")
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
            toast("key पूरी चिपकाएँ")
            return@setOnClickListener
        }
        try {
            prefs.edit().putString("k", MemoryStore.encrypt(k)).apply()
        } catch (e: Exception) {
            toast("सेव नहीं हुई: " + e.message)
            return@setOnClickListener
        }
        ttsBlocked = false
        keyIn.setText("")
        refreshKey()
        toast("Key सेव हो गई")
    }
    val delB = hudButton("DELETE KEY", false, Pal.red)
    delB.setOnClickListener {
        prefs.edit().remove("k").apply()
        refreshKey()
        toast("Key मिटा दी गई")
    }
    keyRow.addView(saveB, LinearLayout.LayoutParams(0, wc, 1f))
    keyRow.addView(delB, LinearLayout.LayoutParams(0, wc, 1f).apply { leftMargin = dp(10) })
    add(keyRow, 10)

    sec("MODEL")
    val curModel = prefs.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL
    val ml = if (MODEL_OPTIONS.contains(curModel)) MODEL_OPTIONS else MODEL_OPTIONS + curModel
    add(dropdown(ml, ml.indexOf(curModel)) {
        val chosen = ml[it]
        prefs.edit().putString("model", chosen).commit()
        modelField?.setText(chosen)
        populateSettings()
    }, 6)
    val cm = EditText(this)
    cm.hint = "or type a custom model name"
    styleField(cm, false)
    cm.setText(curModel)
    modelField = cm
    add(cm, 8)
    add(switchRow("Google Search (paid key चाहिए)", prefs.getBoolean("search", false)) { v ->
        prefs.edit().putBoolean("search", v).apply()
    }, 12)

    sec("OWNER NAME")
    val nm = EditText(this)
    styleField(nm, false)
    nm.setText(memory.ownerName())
    nameField = nm
    add(nm, 6)

    sec("MEMORY NOTES")
    val noteCount = memory.notesSnapshot().size
    val notesBtn = hudButton("MEMORY NOTES ($noteCount) — EDIT / VIEW", false, Pal.accent)
    notesBtn.setOnClickListener { authenticate(REQ_NOTES) }
    notesField = null
    add(notesBtn, 6)
    add(label("Say: “याद रखो कि …” / “remember that …”", 10f, Pal.dim, false), 6)

    sec("THEME")
    add(dropdown(listOf("Dark", "Light", "System"), prefs.getInt("mode", 0)) { setMode(it) }, 6)
    sec("AUTO-LOCK AFTER")
    val lockOpts = longArrayOf(0L, 30000L, 60000L, 300000L, 900000L, -1L)
    var lockSel = -1
    for (i in lockOpts.indices) {
        if (lockOpts[i] == lockMs) lockSel = i
    }
    add(dropdown(listOf("Instant", "30 sec", "1 min", "5 min", "15 min", "Never"), lockSel) {
        setLock(lockOpts[it])
    }, 6)
    add(label("Voice: “lock 5 minute” / “लॉक 10 मिनट कर दो”", 10f, Pal.dim, false), 6)

    sec("VOICE INPUT LANGUAGE")
    add(dropdown(listOf("Hindi (hi-IN)", "English (en-IN)"), if (langTag == "hi-IN") 0 else 1) {
        langTag = if (it == 0) "hi-IN" else "en-IN"
        prefs.edit().putString("lang", langTag).apply()
        langBtn.text = if (it == 0) "HI" else "EN"
    }, 6)
    sec("VOICE (reply)")
    add(dropdown(VOICE_LABELS, prefs.getInt("voice", 3)) {
        prefs.edit().putInt("voice", it).apply()
        ttsBlocked = false
        speak(if (langTag == "hi-IN") "नमस्ते, मैं विकी हूँ। आपकी सेवा में हाज़िर।" else "Hello, I am Vicky, at your service.")
    }, 6)
    sec("SPEAKING SPEED")
    val rateVals = floatArrayOf(0.8f, 0.92f, 1.0f, 1.2f)
    var rateSel = 1
    for (i in rateVals.indices) {
        if (abs(rateVals[i] - prefs.getFloat("tts_rate", 0.92f)) < 0.02f) rateSel = i
    }
    add(dropdown(listOf("Slow", "Calm", "Normal", "Fast"), rateSel) {
        prefs.edit().putFloat("tts_rate", rateVals[it]).apply()
    }, 6)
    sec("PHONE VOICE TONE")
    val pitchVals = floatArrayOf(0.75f, 0.85f, 1.0f, 1.2f)
    var pitchSel = 1
    for (i in pitchVals.indices) {
        if (abs(pitchVals[i] - prefs.getFloat("tts_pitch", 0.85f)) < 0.02f) pitchSel = i
    }
    add(dropdown(listOf("Deep", "Male", "Normal", "High"), pitchSel) {
        prefs.edit().putFloat("tts_pitch", pitchVals[it]).apply()
    }, 6)
    add(switchRow("Continuous voice (always listen)", prefs.getBoolean("conv", false)) { v ->
        prefs.edit().putBoolean("conv", v).apply()
        if (v) lastVoiceAt = System.currentTimeMillis()
    }, 16)
    add(label("Continuous Voice 3 मिनट idle पर अपने आप बंद हो जाएगा (बैटरी बचाने के लिए)", 10f, Pal.dim, false), 6)
    add(switchRow("Speak typed replies too", prefs.getBoolean("speak_typed", false)) { v ->
        prefs.edit().putBoolean("speak_typed", v).apply()
    }, 6)

    sec("YOUTUBE API KEY (optional, for auto-play)")
    val ytIn = EditText(this)
    ytIn.hint = "Paste YouTube Data API key"
    styleField(ytIn, true)
    add(ytIn, 6)
    val ytStatus = label("", 11f, Pal.green, false)
    fun refreshYt() {
        val k = loadYtKey()
        ytStatus.text = if (k == null) "YOUTUBE KEY: NOT SET" else "YOUTUBE KEY: ••••" + k.takeLast(4)
    }
    refreshYt()
    add(ytStatus, 6)
    val ytSave = hudButton("SAVE YOUTUBE KEY", false, Pal.accent)
    ytSave.setOnClickListener {
        val k = ytIn.text.toString().trim()
        if (k.length < 20) {
            toast("key पूरी चिपकाएँ")
            return@setOnClickListener
        }
        prefs.edit().putString("yt", MemoryStore.encrypt(k)).apply()
        ytIn.setText("")
        refreshYt()
    }
    add(ytSave, 8)

    sec("GOOGLE DRIVE MEMORY")
    val connected = drive.isConnected()
    val dl = label(drive.statusLine(), 11f, if (connected) Pal.green else Pal.amber, true)
    driveLabelView = dl
    add(dl, 6)
    if (connected) {
        val syncB = hudButton("SYNC NOW", false, Pal.accent)
        syncB.setOnClickListener {
            drive.requestSync(force = true, manual = true)
            addMsg(false, "⏳ Drive sync शुरू…")
        }
        add(syncB, 8)
        val offB = hudButton("DISCONNECT DRIVE", false, Pal.red)
        offB.setOnClickListener {
            prefs.edit().putBoolean("drive_on", false).apply()
            populateSettings()
        }
        add(offB, 8)
    } else {
        val conB = hudButton("CONNECT GOOGLE DRIVE", false, Pal.accent)
        conB.setOnClickListener { connectDrive() }
        add(conB, 8)
    }
    val diag = label("APP: " + packageName + "\nSHA-1: " + signatureSha1(), 10f, Pal.dim, false)
    diag.setTextIsSelectable(true)
    add(diag, 8)

    sec("FLOATING BUBBLE (MINI ARC)")
    add(switchRow("Floating Bubble दिखाएँ", prefs.getBoolean("bubble_on", false)) { v ->
        if (v) {
            if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
                toast("अन्य ऐप्स के ऊपर दिखाने की अनुमति दें")
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                } catch (e: Exception) { }
                prefs.edit().putBoolean("bubble_on", false).apply()
                populateSettings()
                return@switchRow
            }
            prefs.edit().putBoolean("bubble_on", true).apply()
            try {
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(Intent(this, BubbleService::class.java))
                else startService(Intent(this, BubbleService::class.java))
            } catch (e: Exception) { }
        } else {
            prefs.edit().putBoolean("bubble_on", false).apply()
            stopService(Intent(this, BubbleService::class.java))
        }
    }, 6)
    val accB = hudButton(
        if (VickyAccessibilityService.instance != null) "SCREEN READING: ON" else "SCREEN READING चालू करें",
        false, Pal.accent
    )
    accB.setOnClickListener {
        try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (e: Exception) { }
    }
    add(accB, 8)
    add(label("बबल: 1 टैप = बोलकर पूछें, 2 टैप = VICKY खोलें, लंबा दबाकर = हटाएँ", 10f, Pal.dim, false), 6)

    sec("PRIVACY")
    val hb = hudButton("VIEW HISTORY (" + memory.historyCount() + ")", false, Pal.accent)
    hb.setOnClickListener { authenticate(REQ_HISTORY) }
    add(hb, 6)
    val gb = hudButton("ENTER GUEST MODE", false, Pal.gold)
    gb.setOnClickListener { enterGuest() }
    add(gb, 10)
    val done = hudButton("DONE", true, Pal.accent)
    done.setOnClickListener { closeSettings() }
    add(done, 26)
}

private fun showNotesDialog() {
    val dialogBox = LinearLayout(this)
    dialogBox.orientation = LinearLayout.VERTICAL
    dialogBox.setPadding(dp(16), dp(8), dp(16), dp(8))
    val edit = EditText(this)
    styleField(edit, false)
    edit.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
    edit.minLines = 6
    edit.maxLines = 12
    edit.gravity = Gravity.TOP
    edit.setText(memory.notesSnapshot().joinToString("\n"))
    dialogBox.addView(edit, LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, dp(220)
    ))
    val hint = label("हर लाइन एक नोट है। \"याद रखो...\" बोलने पर अपने आप जुड़ता है।", 10f, Pal.dim, false)
    dialogBox.addView(hint, LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(6) })
    AlertDialog.Builder(this)
        .setTitle("Memory Notes")
        .setView(dialogBox)
        .setPositiveButton("SAVE") { _, _ ->
            val lines = ArrayList<String>()
            for (ln in edit.text.toString().split("\n")) {
                val s = ln.trim()
                if (s.isNotEmpty() && !lines.contains(s)) lines.add(s)
            }
            memory.setNotes(lines)
            drive.scheduleSync()
            populateSettings()
        }
        .setNegativeButton("CANCEL", null)
        .show()
}

private fun populateHistory() {
    histBox.removeAllViews()
    val list = memory.historySnapshot()
    if (list.isEmpty()) {
        histBox.addView(label("NO HISTORY", 12f, Pal.dim, false), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(20) })
        return
    }
    for (e in list.reversed()) {
        histBox.addView(historyRow(e), LinearLayout.LayoutParams(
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
        memory.deleteHistory(e.ts)
        drive.scheduleSync()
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
        if (req == REQ_UNLOCK) toast("फ़ोन में PIN/फ़िंगरप्रिंट लगाएँ, वरना VICKY लॉक नहीं होगा")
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
    if (requestCode == REQ_UNLOCK || requestCode == REQ_SETTINGS || requestCode == REQ_HOST || requestCode == REQ_HISTORY || requestCode == REQ_NOTES) {
        authInProgress = false
        skipNextLock = true
        if (resultCode == RESULT_OK) onAuthOk(requestCode)
    } else if (requestCode == REQ_DRIVE) {
        skipNextLock = true
        if (resultCode == RESULT_OK) {
            try {
                Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data)
                driveConnected()
            } catch (e: Exception) {
                driveFailed(e)
            }
        } else {
            toast("Drive की अनुमति नहीं दी गई")
        }
    }
}

private fun onAuthOk(req: Int) {
    if (req == REQ_UNLOCK) {
        unlocked = true
        refreshLockUi()
        if (!guest && loadKey() == null) showPanel(PANEL_SETTINGS) else drive.requestSync()
    } else if (req == REQ_SETTINGS) {
        showPanel(PANEL_SETTINGS)
    } else if (req == REQ_HOST) {
        leaveGuest()
    } else if (req == REQ_HISTORY) {
        showPanel(PANEL_HISTORY)
    } else if (req == REQ_NOTES) {
        showNotesDialog()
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
    restoreContext()
    applyMode()
    refreshLockUi()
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
    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Vicky:voice")
                wakeLock?.setReferenceCounted(false)
            }
            wakeLock?.acquire(180 * 1000L)
        } catch (e: Exception) { }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (e: Exception) { }
    }

    private fun stopSpeakingQuiet() {
        speakToken++
        tts?.stop()
        val t = audioTrack
        if (t != null) {
            try { t.pause() } catch (e: Exception) {}
            try { t.flush() } catch (e: Exception) {}
            try { t.stop() } catch (e: Exception) {}
        }
        releaseWakeLock()
    }

    private fun stopEverything() {
        typeToken++
        recognizer?.cancel()
        listening = false
        stopSpeakingQuiet()
        if (sendBusy) setState(ST_THINK) else setState(ST_IDLE)
    }

    private fun stopSpeaking() {
        stopSpeakingQuiet()
        if (state == ST_SPEAK) setState(ST_IDLE)
    }

    private fun moodOf(s: String): Int {
        val t = s.lowercase(Locale.ROOT)
        if (t.startsWith("⚠")) return 2
        if (listOf("sorry", "unable", "cannot", "can't", "खेद", "माफ़", "असमर्थ").any { t.contains(it) }) return 3
        if (listOf("congrat", "great", "excellent", "बधाई", "शानदार", "बढ़िया", "बहुत अच्छा").any { t.contains(it) }) return 1
        return 0
    }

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

    private fun typeInto(tv: TextView, full: String) {
        val tk = ++typeToken
        val step = maxOf(1, full.length / 300)
        var idx = 0
        val r = object : Runnable {
            override fun run() {
                if (tk != typeToken) {
                    tv.text = full
                    return
                }
                idx = minOf(full.length, idx + step)
                tv.text = full.substring(0, idx)
                scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
                if (idx < full.length) tv.postDelayed(this, 18)
            }
        }
        tv.post(r)
    }

    private fun clearChat() {
        if (sendBusy) return
        typeToken++
        chatBox.removeAllViews()
        shown.clear()
        history.clear()
    }

    private fun restoreContext() {
        history.clear()
        val list = memory.historySnapshot()
        val from = maxOf(0, list.size - 30)
        for (i in from until list.size) {
            history.add(Pair(true, list[i].q))
            history.add(Pair(false, list[i].a))
        }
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
            runOnUiThread { finishReply(waiting, q, reply, failed, fromVoice) }
        }.start()
    }

    private fun finishReply(waiting: TextView, q: String, reply: String, failed: Boolean, fromVoice: Boolean) {
        sendBusy = false
        var shownText: String
        var actions: List<JSONObject> = emptyList()
        var widgets: List<JSONObject> = emptyList()
        if (failed) {
            shownText = reply
            history.removeAt(history.size - 1)
        } else {
            val ex = extractActions(reply)
            val wex = extractWidgets(ex.first)
            actions = ex.second
            widgets = wex.second
            shownText = clean(wex.first)
            if (shownText.isEmpty() && widgets.isEmpty()) shownText = "✓"
            history.add(Pair(false, wex.first))
            if (!guest) {
                memory.addHistory(System.currentTimeMillis(), q, shownText)
                drive.scheduleSync()
            }
        }
        shown.add(Pair(false, shownText))
        mood = moodOf(shownText)
        if (shownText.isNotEmpty()) {
            typeInto(waiting, shownText)
        } else {
            (waiting.parent as? ViewGroup)?.visibility = View.GONE
        }
        for (w in widgets) addWidget(w)
        val speakIt = !failed && shownText != "✓" && shownText.isNotEmpty() && (fromVoice || prefs.getBoolean("speak_typed", false))
        if (speakIt) speak(shownText) else setState(ST_IDLE)
        if (!guest) {
            for (a in actions) runAction(a)
        }
    }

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

    private fun isSyncRequest(t: String, raw: String): Boolean {
        if (raw.contains("सिंक") || raw.contains("ड्राइव") || raw.contains("बैकअप")) return true
        val tokens = t.split(Regex("[\\s,.।!?\"“”']+")).filter { it.isNotEmpty() }
        return tokens.any { it in SYNC_W } && (
            t.contains("sync") || t.contains("सिंक") || t.contains("drive") || t.contains("ड्राइव") ||
            t.contains("backup") || t.contains("बैकअप") || t.contains("upload") || t.contains("अपलोड")
        )
    }

    private var pendingConfirm: String? = null

    private fun isSensitiveEntry(e: HistEntry): Boolean {
        val all = e.q + " " + e.a
        return PrivacyFirewall.mask(all) != all ||
            Regex("\\[(PAN|PHONE|AADHAAR|EMAIL|ACCOUNT)\\]").containsMatchIn(all)
    }

    private fun localCommand(raw: String): String? {
        val t = normalize(raw).trim()
        val hi = raw.any { it in '\u0900'..'\u097F' }
        fun r(h: String, e: String): String = if (hi) h else e

        val pc = pendingConfirm
        if (pc != null) {
            pendingConfirm = null
            val tt = t.replace(Regex("[,.।!?\"“”']"), "").trim()
            val saysYes = listOf("हाँ", "हां", "haan", "yes", "जी").any { tt.startsWith(it) }
            val saysDel = listOf("मिटा", "हटा", "डिलीट", "डिलिट", "रिमूव", "delete", "mita", "hata", "remove").any { tt.contains(it) }
            val yes = saysYes && saysDel
            if (pc == "del_history") {
                if (yes) {
                    val before = memory.historyCount()
                    memory.deleteAllHistory()
                    clearChat()
                    drive.requestSync(force = true, manual = true)
                    val left = memory.historyCount()
                    return r(
                        "✓ $before बातचीत फ़ोन से मिटा दी गईं (अब $left बची हैं)। Drive अपडेट हो रहा है, उसकी पुष्टि नीचे आएगी।",
                        "✓ $before conversations deleted from the phone ($left left). Drive is updating, confirmation will follow below."
                    )
                }
                return r("ठीक है, कुछ नहीं मिटाया।", "Okay, nothing was deleted.")
            }
            if (pc == "del_sensitive") {
                if (yes) {
                    var c = 0
                    for (e in memory.historySnapshot()) {
                        if (isSensitiveEntry(e)) {
                            memory.deleteHistory(e.ts)
                            c++
                        }
                    }
                    clearChat()
                    drive.requestSync(force = true, manual = true)
                    return r(
                        "✓ $c संवेदनशील बातचीत फ़ोन से मिटा दी गईं। Drive अपडेट हो रहा है, उसकी पुष्टि नीचे आएगी।",
                        "✓ $c sensitive conversations deleted from the phone. Drive is updating, confirmation will follow below."
                    )
                }
                return r("ठीक है, कुछ नहीं मिटाया।", "Okay, nothing was deleted.")
            }
        }

        if (!guest) {
            val starts = listOf("remember that ", "remember ", "याद रखो कि ", "याद रखो ", "yaad rakho ")
            for (p in starts) {
                if (t.startsWith(p) && t.length > p.length + 2) {
                    memory.addNote(raw.trim().substring(p.length).trim())
                    drive.scheduleSync()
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
                    memory.addNote(raw.trim().substring(0, raw.trim().length - p.length).trim().trimEnd('।', '.', ',', ' '))
                    drive.scheduleSync()
                    return r("ठीक है, याद रख लिया।", "Noted. I will remember that.")
                }
            }
        }

        val tokens = t.split(Regex("[\\s,.।!?\"“”']+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty() || tokens.size > 10) return null

        if (isTimeQuery(t)) {
            val now = Date()
            val loc = if (hi) Locale("hi", "IN") else Locale.ENGLISH
            val dateS = SimpleDateFormat("EEEE, d MMMM yyyy", loc).format(now)
            val timeS = SimpleDateFormat("h:mm a", loc).format(now)
            return r("अभी समय " + timeS + " है। आज " + dateS + " है।", "It is " + timeS + ", " + dateS + ".")
        }

        if (!guest) {
            val numberKw = setOf("नंबर", "नम्बर", "number", "फ़ोन", "phone", "संपर्क", "contact")
            if (tokens.any { it in numberKw } && tokens.size <= 8) {
                val stop = setOf(
                    "का", "की", "के", "को", "कि", "निकालो", "निकाल", "निकालकर", "दो", "दे", "बताओ", "बता", "बतादो",
                    "नंबर", "नम्बर", "number", "संपर्क", "contact", "फ़ोन", "phone",
                    "ka", "ki", "ke", "ko", "nikalo", "nikal", "nikalkar", "do", "de", "batao", "bata", "batado",
                    "get", "find", "show", "dikhao", "dikha", "करो", "कर", "karo", "kar",
                    "what", "is", "the", "of", "मुझे", "mujhe", "me", "and", "or", "please", "कृपया"
                )
                val nameTokens = tokens.filter { it !in stop && it.length >= 2 }
                if (nameTokens.isNotEmpty() && nameTokens.size <= 4) {
                    val nameStr = nameTokens.joinToString(" ")
                    val digitsOnly = nameStr.replace(Regex("[\\s\\-+()]"), "").matches(Regex("\\d+"))
                    if (!digitsOnly) return findNumber(nameStr)
                }
            }
        }

        if (guest) {
            if (tokens.any { it in MAIN_W } && tokens.any { it in MODE_W }) {
                authenticate(REQ_HOST)
                return r("मुख्य मोड के लिए PIN/फ़िंगरप्रिंट लगाइए।", "Please verify with PIN or fingerprint for main mode.")
            }
            return null
        }

        if (isSyncRequest(t, raw)) {
            if (!drive.isConnected()) {
                return r("Drive नहीं जुड़ा। Settings में CONNECT GOOGLE DRIVE दबाएँ।",
                    "Drive is not connected. Open Settings and press CONNECT GOOGLE DRIVE.")
            }
            drive.requestSync(force = true, manual = true)
            return r("Drive सिंक शुरू हो गया, नतीजा नीचे दिखेगा।",
                "Drive sync started, the result will appear below.")
        }

        if (tokens.any { it in listOf("संवेदनशील", "सेंसिटिव", "sensitive") } && tokens.any { it in DEL_W }) {
            val n = memory.historySnapshot().count { isSensitiveEntry(it) }
            if (n == 0) return r("कोई संवेदनशील बातचीत नहीं मिली।", "No sensitive conversations found.")
            pendingConfirm = "del_sensitive"
            return r(
                "⚠️ $n संवेदनशील बातचीत मिटेंगी (PAN, फ़ोन, आधार, ईमेल, खाता नंबर वाली), Drive से भी हटेंगी। पक्का मिटाना है तो बोलें: हाँ मिटाओ।",
                "⚠️ $n sensitive conversations will be deleted, also from Drive. To confirm, say: yes delete."
            )
        }
        if (tokens.any { it in HIST_W } && tokens.any { it in DEL_W }) {
            val n = memory.historyCount()
            if (n == 0) return r("हिस्ट्री पहले से ख़ाली है।", "History is already empty.")
            pendingConfirm = "del_history"
            return r(
                "⚠️ $n बातचीत मिटेंगी और Drive से भी हट जाएँगी। पक्का मिटाना है तो बोलें: हाँ मिटाओ। कुछ और बोलेंगे तो कुछ नहीं मिटेगा।",
                "⚠️ $n conversations will be deleted, also from Drive. To confirm, say: yes delete. Anything else cancels."
            )
        }
        if (tokens.any { it in GUEST_W } && tokens.any { it in MODE_W }) {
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

    private fun extractActions(reply: String): Pair<String, List<JSONObject>> {
        val acts = ArrayList<JSONObject>()
        val cleaned = ACTION_RE.replace(reply) { m ->
            try {
                acts.add(JSONObject(m.groupValues[1]))
            } catch (e: Exception) {
            }
            ""
        }
        return Pair(cleaned.trim(), acts)
    }

    private fun extractWidgets(reply: String): Pair<String, List<JSONObject>> {
        val ws = ArrayList<JSONObject>()
        val cleaned = WIDGET_RE.replace(reply) { m ->
            try { ws.add(JSONObject(m.groupValues[1])) } catch (e: Exception) { }
            ""
        }
        return Pair(cleaned.trim(), ws)
    }

    private fun addWidget(spec: JSONObject) {
        val mp = ViewGroup.LayoutParams.MATCH_PARENT
        val wc = ViewGroup.LayoutParams.WRAP_CONTENT
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = box(Pal.card, Pal.border, 16)
        card.setPadding(dp(14), dp(12), dp(14), dp(12))
        val title = spec.optString("title", "")
        if (title.isNotEmpty()) {
            card.addView(label(title, 13f, Pal.accent, true),
                LinearLayout.LayoutParams(wc, wc).apply { bottomMargin = dp(8) })
        }
        when (spec.optString("type", "")) {
            "checklist" -> {
                val items = spec.optJSONArray("items") ?: JSONArray()
                for (i in 0 until items.length()) {
                    val item = items.optString(i, "").trim()
                    if (item.isEmpty()) continue
                    val row = LinearLayout(this)
                    row.orientation = LinearLayout.HORIZONTAL
                    row.gravity = Gravity.TOP
                    row.addView(label("☐", 16f, Pal.accent, true),
                        LinearLayout.LayoutParams(wc, wc).apply { rightMargin = dp(8) })
                    row.addView(label(item, 14f, Pal.text, false),
                        LinearLayout.LayoutParams(0, wc, 1f))
                    card.addView(row, LinearLayout.LayoutParams(mp, wc).apply { topMargin = dp(6) })
                }
            }
            "budget" -> {
                val rows = spec.optJSONArray("rows") ?: JSONArray()
                var computed = 0L
                for (i in 0 until rows.length()) {
                    val r = rows.optJSONArray(i) ?: continue
                    val lbl = r.optString(0, "")
                    val amt = r.optLong(1, 0L)
                    computed += amt
                    val row = LinearLayout(this)
                    row.orientation = LinearLayout.HORIZONTAL
                    row.addView(label(lbl, 14f, Pal.text, false),
                        LinearLayout.LayoutParams(0, wc, 1f))
                    row.addView(label("₹" + String.format(Locale.US, "%,d", amt), 14f, Pal.text, true))
                    card.addView(row, LinearLayout.LayoutParams(mp, wc).apply { topMargin = dp(6) })
                }
                if (rows.length() > 0) {
                    card.addView(label("────────────", 10f, Pal.dim, false),
                        LinearLayout.LayoutParams(mp, wc).apply { topMargin = dp(6) })
                }
                val total = spec.optLong("total", computed)
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.addView(label("कुल", 14f, Pal.gold, true),
                    LinearLayout.LayoutParams(0, wc, 1f))
                row.addView(label("₹" + String.format(Locale.US, "%,d", total), 14f, Pal.gold, true))
                card.addView(row, LinearLayout.LayoutParams(mp, wc).apply { topMargin = dp(6) })
            }
        }
        chatBox.addView(card, LinearLayout.LayoutParams(mp, wc).apply { topMargin = dp(6) })
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun findNumber(name: String): String {
        val notes = memory.notesSnapshot()
        val found = notes.filter { it.contains(name, ignoreCase = true) }
        if (found.isNotEmpty()) return found.take(5).joinToString("\n")
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            pendingContactName = name
            skipNextLock = true
            requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), REQ_CONTACTS)
            return "संपर्क की अनुमति दे रहा हूँ। अनुमति मिलने पर खुद नंबर बता दूँगा।"
        }
        return doContactLookup(name)
    }

    private fun doContactLookup(name: String): String {
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val proj = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val sel = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("%$name%")
        val results = ArrayList<Pair<String, String>>()
        try {
            contentResolver.query(uri, proj, sel, args, null)?.use { c ->
                while (c.moveToNext()) {
                    val n = c.getString(0) ?: ""
                    val p = c.getString(1) ?: ""
                    if (p.isNotBlank()) results.add(Pair(n, p))
                }
            }
        } catch (e: Exception) { }
        if (results.isEmpty()) return "संपर्क में '$name' नहीं मिला।"
        if (results.size == 1) {
            val (n, p) = results[0]
            return "$n का नंबर $p"
        }
        val sb = StringBuilder()
        sb.append("$name के ${results.size} नंबर मिले:\n")
        for ((n, p) in results.take(5)) sb.append("• $n — $p\n")
        return sb.toString().trim()
    }

    private fun startSafe(i: Intent): Boolean {
        return try {
            startActivity(i)
            true
        } catch (e: Exception) {
            toast("यह काम इस फ़ोन पर नहीं हो पाया")
            false
        }
    }

    private fun armSkip() {
        skipNextLock = true
        window.decorView.postDelayed({ skipNextLock = false }, 3000)
    }

    private fun runAction(o: JSONObject) {
        when (o.optString("a")) {
            "alarm" -> setAlarm(o.optInt("h", -1), o.optInt("m", 0), o.optString("label", "VICKY"))
            "timer" -> setTimer(o.optInt("sec", 0), o.optString("label", "VICKY"))
            "reminder" -> setReminder(o.optString("title", "Reminder"), o.optString("iso", ""))
            "youtube" -> openYoutube(o.optString("q", ""), o.optBoolean("play", true))
            "open_app" -> {
                if (!openApp(o.optString("name", ""))) toast("ऐप नहीं मिला: " + o.optString("name", ""))
            }
            "call" -> startSafe(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(o.optString("number", "")))))
            "maps" -> startSafe(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(o.optString("q", "")))))
            "web" -> startSafe(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(o.optString("q", "")))))
            "guest" -> {
                if (!guest) enterGuest()
            }
            "dark" -> setMode(if (o.optBoolean("on", true)) 0 else 1)
            "lock" -> {
                val s = o.optLong("sec", 60L)
                if (s in 0L..86400L) setLock(s * 1000L)
            }
            "remember" -> {
                memory.addNote(o.optString("text", ""))
                drive.scheduleSync()
            }
            "sync" -> {
                if (drive.isConnected()) {
                    drive.requestSync(force = true, manual = true)
                    addMsg(false, "⏳ Drive sync शुरू…")
                } else {
                    addMsg(false, "Drive नहीं जुड़ा। Settings → CONNECT GOOGLE DRIVE दबाएँ।")
                }
            }
            "email_draft" -> {
                val to = o.optString("to", "")
                val subject = o.optString("subject", "")
                val body = o.optString("body", "")
                val i = Intent(Intent.ACTION_SENDTO)
                i.data = Uri.parse("mailto:")
                if (to.isNotEmpty()) i.putExtra(Intent.EXTRA_EMAIL, arrayOf(to))
                if (subject.isNotEmpty()) i.putExtra(Intent.EXTRA_SUBJECT, subject)
                if (body.isNotEmpty()) i.putExtra(Intent.EXTRA_TEXT, body)
                if (!startSafe(i)) toast("कोई email ऐप नहीं मिला")
            }
            "whatsapp" -> {
                val num = o.optString("number", "").replace(Regex("[^0-9]"), "")
                val text = o.optString("text", "")
                val url = if (num.isNotEmpty()) "https://wa.me/$num?text=" + Uri.encode(text)
                          else "https://wa.me/?text=" + Uri.encode(text)
                val pkgs = listOf("com.whatsapp", "com.whatsapp.w4b")
                var opened = false
                for (pkg in pkgs) {
                    try {
                        val i = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        i.setPackage(pkg)
                        startActivity(i)
                        opened = true
                        break
                    } catch (e: Exception) { }
                }
                if (!opened) {
                    if (!startSafe(Intent(Intent.ACTION_VIEW, Uri.parse(url)))) {
                        toast("WhatsApp नहीं मिला")
                    }
                }
            }
            "contact" -> {
                val nm = o.optString("name", "").trim()
                if (nm.isNotEmpty()) {
                    val res = findNumber(nm)
                    addMsg(false, res)
                    speak(res)
                }
            }
        }
    }

    private fun setAlarm(h: Int, m: Int, label: String) {
        if (h < 0 || h > 23 || m < 0 || m > 59) {
            toast("अलार्म का समय समझ नहीं आया")
            return
        }
        val i = Intent(AlarmClock.ACTION_SET_ALARM)
        i.putExtra(AlarmClock.EXTRA_HOUR, h)
        i.putExtra(AlarmClock.EXTRA_MINUTES, m)
        i.putExtra(AlarmClock.EXTRA_MESSAGE, label)
        i.putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        armSkip()
        if (startSafe(i)) toast("⏰ " + String.format(Locale.US, "%02d:%02d", h, m) + " — " + label)
    }

    private fun setTimer(sec: Int, label: String) {
        if (sec <= 0) {
            toast("टाइमर का समय समझ नहीं आया")
            return
        }
        val i = Intent(AlarmClock.ACTION_SET_TIMER)
        i.putExtra(AlarmClock.EXTRA_LENGTH, sec)
        i.putExtra(AlarmClock.EXTRA_MESSAGE, label)
        i.putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        armSkip()
        if (startSafe(i)) toast("⏳ " + (sec / 60) + " min " + (sec % 60) + " sec — " + label)
    }

    private fun setReminder(title: String, iso: String) {
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US)
        val d = try {
            f.parse(iso)
        } catch (e: Exception) {
            null
        }
        if (d == null) {
            toast("रिमाइंडर का समय समझ नहीं आया")
            return
        }
        val diff = d.time - System.currentTimeMillis()
        if (diff <= 0L) {
            toast("यह समय बीत चुका है")
            return
        }
        if (diff < 23L * 3600000L) {
            val cal = Calendar.getInstance()
            cal.time = d
            setAlarm(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), title)
        } else {
            val i = Intent(Intent.ACTION_INSERT)
            i.data = CalendarContract.Events.CONTENT_URI
            i.putExtra(CalendarContract.Events.TITLE, title)
            i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, d.time)
            i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, d.time + 1800000L)
            startSafe(i)
        }
    }

    private fun openYoutube(q: String, play: Boolean) {
        if (q.isBlank()) {
            openApp("youtube")
            return
        }
        val yt = loadYtKey()
        if (play && yt != null) {
            Thread {
                val id = try {
                    ytFirstVideo(yt, q)
                } catch (e: Exception) {
                    null
                }
                runOnUiThread {
                    if (id != null && id.isNotEmpty()) {
                        startSafe(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + id)))
                    } else {
                        ytSearch(q)
                    }
                }
            }.start()
        } else {
            ytSearch(q)
        }
    }

    private fun ytSearch(q: String) {
        val i = Intent(Intent.ACTION_SEARCH)
        i.setPackage("com.google.android.youtube")
        i.putExtra("query", q)
        try {
            startActivity(i)
        } catch (e: Exception) {
            startSafe(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(q))))
        }
    }

    private fun ytFirstVideo(key: String, q: String): String? {
        val url = "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&maxResults=1&regionCode=IN&q=" +
            Uri.encode(q) + "&key=" + Uri.encode(key)
        val items = JSONObject(httpRequest("GET", url, emptyMap(), null)).optJSONArray("items") ?: return null
        if (items.length() == 0) return null
        return items.getJSONObject(0).getJSONObject("id").optString("videoId")
    }

    private fun openApp(name: String): Boolean {
        val n = name.trim().lowercase(Locale.ROOT)
        if (n.isEmpty()) return false
        val pm = packageManager
        val main = Intent(Intent.ACTION_MAIN)
        main.addCategory(Intent.CATEGORY_LAUNCHER)
        for (ri in pm.queryIntentActivities(main, 0)) {
            val lab = ri.loadLabel(pm).toString().lowercase(Locale.ROOT)
            if (lab == n || lab.contains(n) || (lab.length >= 3 && n.contains(lab))) {
                val li = pm.getLaunchIntentForPackage(ri.activityInfo.packageName)
                if (li != null) return startSafe(li)
            }
        }
        return false
    }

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
                        toast("Continuous voice रुक गया")
                    }
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> {}
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> toast("Mic की अनुमति दें")
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> toast("Voice के लिए internet चाहिए")
                else -> toast("Voice error " + error)
            }
        }
        override fun onResults(results: Bundle?) {
            listening = false
            idleTimeouts = 0
            lastVoiceAt = System.currentTimeMillis()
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
        if (System.currentTimeMillis() - lastVoiceAt > 3 * 60 * 1000L) {
            prefs.edit().putBoolean("conv", false).apply()
            toast("Continuous voice 3 मिनट idle रहने पर बंद हो गया")
            if (panel == PANEL_SETTINGS) populateSettings()
            return
        }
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
            toast("इस फ़ोन में speech recognition नहीं मिला")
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
        lastVoiceAt = System.currentTimeMillis()
        setState(ST_LISTEN)
        recognizer!!.startListening(i)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                toggleVoice()
            } else {
                toast("Mic की अनुमति चाहिए")
            }
        } else if (requestCode == REQ_CONTACTS) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                val n = pendingContactName
                pendingContactName = null
                if (n != null) {
                    val result = doContactLookup(n)
                    addMsg(false, result)
                    speak(result)
                }
            } else {
                pendingContactName = null
                toast("संपर्क की अनुमति नहीं दी गई")
            }
        }
    }

    private fun chunkText(text: String, minLen: Int, maxLen: Int): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        for (ch in text) {
            sb.append(ch)
            val end = ch == '.' || ch == '।' || ch == '?' || ch == '!' || ch == '\n'
            if ((end && sb.length > minLen) || sb.length > maxLen) {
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
        stopSpeakingQuiet()
        val vi = prefs.getInt("voice", 3)
        val key = loadKey()
        if (vi in 0 until VOICE_NAMES.size - 1 && key != null && !ttsBlocked) {
            speakGemini(text, vi, key)
        } else {
            speakPhone(text)
        }
    }

    private fun speakPhone(text: String) {
        val engine = tts
        if (engine == null || !ttsReady) {
            setState(ST_IDLE)
            return
        }
        val chunks = chunkText(text.replace("•", ", "), 120, 400)
        if (chunks.isEmpty()) {
            setState(ST_IDLE)
            return
        }
        val hindi = text.any { it in '\u0900'..'\u097F' }
        engine.setLanguage(if (hindi) Locale("hi", "IN") else Locale("en", "IN"))
        engine.setPitch(prefs.getFloat("tts_pitch", 0.85f).coerceIn(0.82f, 1.15f))
        engine.setSpeechRate(prefs.getFloat("tts_rate", 0.92f).coerceIn(0.82f, 1.15f))
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                if (utteranceId == "last") {
                    releaseWakeLock()
                    runOnUiThread {
                        setState(ST_IDLE)
                        restartListeningSoon()
                    }
                }
            }
            override fun onError(utteranceId: String?) {
                releaseWakeLock()
                runOnUiThread { setState(ST_IDLE) }
            }
        })
        acquireWakeLock()
        setState(ST_SPEAK)
        for (i in chunks.indices) {
            val id = if (i == chunks.size - 1) "last" else "c" + i
            val mode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(chunks[i], mode, null, id)
        }
    }

    private fun speakGemini(text: String, vi: Int, apiKey: String) {
        val chunks = chunkText(text.replace("•", ", "), 100, 280)
        if (chunks.isEmpty()) {
            setState(ST_IDLE)
            return
        }
        val token = ++speakToken
        val rate = prefs.getFloat("tts_rate", 0.92f)
        val pace = if (rate <= 0.85f) "slow" else if (rate <= 0.95f) "calm" else if (rate <= 1.05f) "normal" else "fast"
        val style = VOICE_STYLES[vi] + ", speaking at a " + pace + " pace"
        acquireWakeLock()
        setState(ST_SPEAK)
        Thread {
            var played = false
            var err = ""
            for (c in chunks) {
                if (token != speakToken) return@Thread
                val pcm = try {
                    geminiSpeech(apiKey, c, VOICE_NAMES[vi], style)
                } catch (e: Exception) {
                    err = if (e is ApiError) "HTTP " + e.code else (e.message ?: "error").take(60)
                    null
                }
                if (pcm == null) break
                if (token != speakToken) return@Thread
                played = true
                playPcm(pcm.first, pcm.second, token)
            }
            runOnUiThread {
                if (token == speakToken) {
                    releaseWakeLock()
                    if (!played && err.isNotEmpty()) {
                        ttsBlocked = true
                        toast("Gemini आवाज़ नहीं चली (" + err + "), फ़ोन की आवाज़ इस्तेमाल हो रही है")
                        speakPhone(text)
                    } else {
                        setState(ST_IDLE)
                        restartListeningSoon()
                    }
                }
            }
        }.start()
    }

    private fun geminiSpeech(apiKey: String, text: String, voice: String, style: String): Pair<ByteArray, Int> {
        val part = JSONObject().put("text", text).put("speechMetadata", JSONObject().put("style", style))
        val body = JSONObject()
        body.put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(part))))
        body.put(
            "generationConfig",
            JSONObject()
                .put("responseModalities", JSONArray().put("AUDIO"))
                .put("speechConfig", JSONObject().put("voiceConfig", JSONObject().put("voice", voice)))
        )
        val res = httpRequest(
            "POST",
            "https://generativelanguage.googleapis.com/v1beta/models/" + TTS_MODEL + ":generateContent",
            mapOf("x-goog-api-key" to apiKey, "Content-Type" to "application/json"),
            body.toString()
        )
        val parts = JSONObject(res).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
        for (i in 0 until parts.length()) {
            val inl = parts.getJSONObject(i).optJSONObject("inlineData") ?: continue
            var data = Base64.decode(inl.optString("data"), Base64.DEFAULT)
            var rate = 24000
            val m = Regex("rate=(\\d+)").find(inl.optString("mimeType"))
            if (m != null) rate = m.groupValues[1].toInt()
            if (data.size > 44 && data[0] == 'R'.code.toByte() && data[1] == 'I'.code.toByte()) {
                rate = (data[24].toInt() and 0xFF) or ((data[25].toInt() and 0xFF) shl 8) or ((data[26].toInt() and 0xFF) shl 16)
                data = data.copyOfRange(44, data.size)
            }
            return Pair(data, rate)
        }
        throw Exception("no audio in reply")
    }

    private fun playPcm(pcm: ByteArray, rate: Int, token: Int) {
        val minBuf = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBuf, 8192))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        audioTrack = track
        track.play()
        var off = 0
        while (off < pcm.size && token == speakToken) {
            val n = track.write(pcm, off, minOf(4096, pcm.size - off))
            if (n <= 0) break
            off += n
        }
        val totalFrames = pcm.size / 2
        var guard = 0
        val audioMs = (pcm.size.toLong() * 1000L / (2L * rate)).toInt()
        val maxGuard = (audioMs / 50) + 100
        while (token == speakToken && track.playbackHeadPosition < totalFrames && guard < maxGuard) {
            Thread.sleep(50)
            guard++
        }
        try { track.pause() } catch (e: Exception) {}
        try { track.flush() } catch (e: Exception) {}
        try { track.stop() } catch (e: Exception) {}
        track.release()
        if (audioTrack === track) audioTrack = null
    }

    private fun friendly(e: Exception): String {
        if (e is ApiError) {
            val m = try {
                JSONObject(e.body).getJSONObject("error").optString("message")
            } catch (x: Exception) {
                e.body
            }
            return when (e.code) {
                429 -> "Error 429: quota/limit पूरी हो गई। थोड़ी देर रुकें या Settings में दूसरा मॉडल चुनें।"
                503 -> "Error 503: मॉडल अभी व्यस्त है। थोड़ी देर बाद try करें या दूसरा मॉडल चुनें।"
                404 -> "Error 404: मॉडल नहीं मिला। Settings में मॉडल बदलें।"
                else -> "Error " + e.code + ": " + m.take(200)
            }
        }
        return e.message ?: e.toString()
    }

    private fun buildSystemPrompt(): String {
        if (guest) return GUEST_PROMPT + "\n" + nowContext() + "\n" + drive.statusLine()
        val name = memory.ownerName()
        val sb = StringBuilder()
        sb.append("IDENTITY: The owner's name is ").append(name).append(". VICKY was designed and built by ").append(name)
        sb.append(", the owner, and you must always say so when asked who made you or who your creator is. ")
        sb.append("Underneath, you run on a Google Gemini language model; mention this only if the user asks which AI model powers you. ")
        sb.append("Never say Google created VICKY. Always address and remember the owner as ").append(name).append(".\n")
        sb.append(BASE_PROMPT)
        val notes = memory.notesSnapshot()
        if (notes.isNotEmpty()) {
            sb.append("\nFacts remembered about the owner:")
            for (n in notes.takeLast(40)) sb.append("\n- ").append(n)
        }
        sb.append("\n").append(nowContext())
        sb.append("\n").append(drive.statusLine())
        return sb.toString()
    }

    private fun askGemini(apiKey: String): String {
        val model = prefs.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL
        val search = prefs.getBoolean("search", false)
        return try {
            callApi(apiKey, model, search)
        } catch (e: ApiError) {
            if (e.code == 429 && search) {
                prefs.edit().putBoolean("search", false).apply()
                runOnUiThread { toast("इस key पर Google Search नहीं चल रहा, बंद कर दिया") }
                callApi(apiKey, model, false)
            } else {
                throw e
            }
        }
    }

    private fun callApi(apiKey: String, model: String, search: Boolean): String {
        var h: List<Pair<Boolean, String>> = history.takeLast(50)
        if (h.isNotEmpty() && !h[0].first) h = h.drop(1)

        val reqSteps = JSONArray()
        for (m in h) {
            val step = JSONObject()
            step.put("type", if (m.first) "user_input" else "model_output")
            step.put(
                "content",
                JSONArray().put(JSONObject().put("type", "text").put("text", PrivacyFirewall.mask(m.second)))
            )
            reqSteps.put(step)
        }

        val body = JSONObject()
        body.put("model", model)
        body.put("input", reqSteps)
        body.put("system_instruction", buildSystemPrompt())
        if (search) {
            body.put("tools", JSONArray().put(JSONObject().put("type", "google_search")))
        }
        body.put(
            "generation_config",
            JSONObject().put("max_output_tokens", 65536).put("thinking_level", "low")
        )

        val text = httpRequest(
            "POST",
            "https://generativelanguage.googleapis.com/v1beta/interactions",
            mapOf("x-goog-api-key" to apiKey, "Content-Type" to "application/json"),
            body.toString()
        )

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

    private fun connectDrive() {
        val req = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file"))).build()
        Identity.getAuthorizationClient(this).authorize(req)
            .addOnSuccessListener { res ->
                if (res.hasResolution()) {
                    try {
                        skipNextLock = true
                        startIntentSenderForResult(res.pendingIntent!!.intentSender, REQ_DRIVE, null, 0, 0, 0)
                    } catch (e: Exception) {
                        driveFailed(e)
                    }
                } else {
                    driveConnected()
                }
            }
            .addOnFailureListener { e -> driveFailed(e) }
    }

    private fun driveConnected() {
        prefs.edit().putBoolean("drive_on", true).apply()
        toast("Google Drive जुड़ गया")
        if (panel == PANEL_SETTINGS) populateSettings()
        drive.requestSync(force = true, manual = true)
    }

    private fun driveFailed(e: Exception) {
        val code = if (e is ApiException) e.statusCode else -1
        var msg = "code " + code + "\n" + (e.message ?: e.toString())
        if (code == 10) {
            msg += "\n\nइसका मतलब: Google को यह ऐप पहचान में नहीं आया। Settings में दिखे SHA-1 और package को Google Cloud के Android client से मिलाइए।"
        }
        msg += "\n\nAPP: " + packageName + "\nSHA-1: " + signatureSha1()
        AlertDialog.Builder(this)
            .setTitle("Google Drive error")
            .setMessage(msg)
            .setPositiveButton("OK", null)
            .show()
    }

    @Suppress("DEPRECATION")
    private fun signatureSha1(): String {
        return try {
            val sig: ByteArray = if (Build.VERSION.SDK_INT >= 28) {
                packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                    .signingInfo.apkContentsSigners[0].toByteArray()
            } else {
                packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES).signatures[0].toByteArray()
            }
            MessageDigest.getInstance("SHA-1").digest(sig).joinToString(":") { String.format("%02X", it) }
        } catch (e: Exception) {
            "unknown"
        }
    }

    private fun loadKey(): String? {
        val s = prefs.getString("k", null) ?: return null
        return MemoryStore.decrypt(s)
    }

    private fun loadYtKey(): String? {
        val s = prefs.getString("yt", null) ?: return null
        return MemoryStore.decrypt(s)
    }
}
