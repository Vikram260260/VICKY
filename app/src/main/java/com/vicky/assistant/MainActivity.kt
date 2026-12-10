package com.vicky.assistant

import android.app.Activity
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val MODEL = "gemini-4-hydrogen"
private const val KEY_ALIAS = "vicky_master_key"

private val SYSTEM_PROMPT = """
You are VICKY, a personal AI voice assistant for one owner. You are confident, relaxed and empathetic.
Language rule: reply in the same language the user writes in. Hindi in Devanagari gets Hindi in Devanagari. English gets English. Hinglish (Hindi in Roman letters, or mixed) gets natural Hinglish.
Use Google Search whenever the question needs fresh or factual information such as news, prices, scores or weather, and mention the source briefly.
If the user's message starts with [VOICE], first give a short answer of 2-3 sentences. Give the full detailed answer only when the user says "पूरा बताओ" or "full batao".
Never ask for or repeat the user's API key or passwords.
""".trimIndent()

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var keyPanel: LinearLayout
    private lateinit var chatPanel: LinearLayout
    private lateinit var keyInput: EditText
    private lateinit var chatBox: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var sendBtn: Button
    private val history = ArrayList<Pair<Boolean, String>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("vicky_prefs", MODE_PRIVATE)
        setContentView(buildUi())
        showPanels(loadKey() != null)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun buildUi(): View {
        val mp = ViewGroup.LayoutParams.MATCH_PARENT
        val wc = ViewGroup.LayoutParams.WRAP_CONTENT

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.WHITE)
        root.setPadding(dp(12), dp(12), dp(12), dp(12))

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val title = TextView(this)
        title.text = "VICKY"
        title.textSize = 24f
        title.setTextColor(Color.BLACK)
        title.layoutParams = LinearLayout.LayoutParams(0, wc, 1f)
        val keyBtn = Button(this)
        keyBtn.text = "🔑 Key बदलें"
        keyBtn.setOnClickListener { showPanels(false) }
        top.addView(title)
        top.addView(keyBtn)
        root.addView(top, LinearLayout.LayoutParams(mp, wc))

        keyPanel = LinearLayout(this)
        keyPanel.orientation = LinearLayout.VERTICAL
        val hint = TextView(this)
        hint.text = "अपनी Gemini API key यहाँ चिपकाएँ। यह सिर्फ़ इस फ़ोन में लॉक होकर रहेगी।"
        hint.textSize = 16f
        hint.setTextColor(Color.BLACK)
        keyInput = EditText(this)
        keyInput.hint = "API key"
        keyInput.setTextColor(Color.BLACK)
        keyInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val saveBtn = Button(this)
        saveBtn.text = "Key सेव करें"
        saveBtn.setOnClickListener { onSaveKey() }
        val backBtn = Button(this)
        backBtn.text = "वापस चैट में जाएँ"
        backBtn.setOnClickListener {
            if (loadKey() != null) showPanels(true)
            else Toast.makeText(this, "पहले key सेव करें", Toast.LENGTH_SHORT).show()
        }
        keyPanel.addView(hint)
        keyPanel.addView(keyInput)
        keyPanel.addView(saveBtn)
        keyPanel.addView(backBtn)
        root.addView(keyPanel, LinearLayout.LayoutParams(mp, wc))

        chatPanel = LinearLayout(this)
        chatPanel.orientation = LinearLayout.VERTICAL
        scroll = ScrollView(this)
        chatBox = LinearLayout(this)
        chatBox.orientation = LinearLayout.VERTICAL
        scroll.addView(chatBox, ViewGroup.LayoutParams(mp, wc))
        chatPanel.addView(scroll, LinearLayout.LayoutParams(mp, 0, 1f))

        val bottom = LinearLayout(this)
        bottom.orientation = LinearLayout.HORIZONTAL
        bottom.gravity = Gravity.CENTER_VERTICAL
        input = EditText(this)
        input.hint = "यहाँ लिखें…"
        input.setTextColor(Color.BLACK)
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        input.maxLines = 4
        input.layoutParams = LinearLayout.LayoutParams(0, wc, 1f)
        sendBtn = Button(this)
        sendBtn.text = "भेजें"
        sendBtn.setOnClickListener { send() }
        bottom.addView(input)
        bottom.addView(sendBtn)
        chatPanel.addView(bottom, LinearLayout.LayoutParams(mp, wc))
        root.addView(chatPanel, LinearLayout.LayoutParams(mp, 0, 1f))

        addBubble("नमस्ते! मैं VICKY हूँ। कुछ भी पूछिए।", false)
        return root
    }

    private fun showPanels(chat: Boolean) {
        keyPanel.visibility = if (chat) View.GONE else View.VISIBLE
        chatPanel.visibility = if (chat) View.VISIBLE else View.GONE
    }

    private fun addBubble(text: String, isUser: Boolean): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 16f
        tv.setTextColor(Color.BLACK)
        tv.setTextIsSelectable(true)
        val bg = GradientDrawable()
        bg.cornerRadius = dp(14).toFloat()
        bg.setColor(Color.parseColor(if (isUser) "#DCF8C6" else "#ECECEC"))
        tv.background = bg
        tv.setPadding(dp(12), dp(8), dp(12), dp(8))
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(dp(4), dp(4), dp(4), dp(4))
        lp.gravity = if (isUser) Gravity.END else Gravity.START
        tv.layoutParams = lp
        chatBox.addView(tv)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        return tv
    }

    private fun onSaveKey() {
        val k = keyInput.text.toString().trim()
        if (k.length < 20) {
            Toast.makeText(this, "key पूरी चिपकाएँ", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            saveKey(k)
        } catch (e: Exception) {
            Toast.makeText(this, "सेव नहीं हुई: " + e.message, Toast.LENGTH_LONG).show()
            return
        }
        keyInput.setText("")
        showPanels(true)
    }

    private fun send() {
        val q = input.text.toString().trim()
        if (q.isEmpty()) return
        val key = loadKey()
        if (key == null) {
            showPanels(false)
            return
        }
        input.setText("")
        addBubble(q, true)
        history.add(Pair(true, q))
        val waiting = addBubble("सोच रहा हूँ…", false)
        sendBtn.isEnabled = false
        Thread {
            var failed = false
            val reply = try {
                askGemini(key)
            } catch (e: Exception) {
                failed = true
                "⚠️ " + (e.message ?: e.toString())
            }
            runOnUiThread {
                waiting.text = reply
                if (failed) {
                    history.removeAt(history.size - 1)
                } else {
                    history.add(Pair(false, reply))
                }
                sendBtn.isEnabled = true
                scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
            }
        }.start()
    }

    private fun askGemini(apiKey: String): String {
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
        body.put("model", MODEL)
        body.put("input", reqSteps)
        body.put("system_instruction", SYSTEM_PROMPT)
        body.put("tools", JSONArray().put(JSONObject().put("type", "google_search")))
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
        if (code !in 200..299) throw Exception("Error " + code + ": " + text)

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
            return "(कोई जवाब नहीं आया। status: " + root.optString("status") + ")"
        }
        return parts.joinToString("\n\n")
    }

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
