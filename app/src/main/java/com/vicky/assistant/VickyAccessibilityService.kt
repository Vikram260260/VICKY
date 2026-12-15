package com.vicky.assistant

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.ArrayDeque

class VickyAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg == packageName) return
        if (isSensitiveApp(pkg)) return
        val text = readScreenInternal()
        if (text.isNotBlank()) lastScreenText = text
    }

    private fun isSensitiveApp(pkg: String): Boolean {
        val p = pkg.lowercase()
        val blocked = listOf(
            "bank", "pay", "upi", "wallet", "finance",
            "password", "bitwarden", "lastpass", "1password",
            "com.android.settings", "com.google.android.settings",
            "com.vicky.assistant"
        )
        return blocked.any { p.contains(it) }
    }

    private fun readScreenInternal(): String {
        val root = rootInActiveWindow ?: return ""
        val sb = StringBuilder()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        val seen = HashSet<String>()
        var nodes = 0
        while (queue.isNotEmpty() && nodes < 350 && sb.length < 2500) {
            val node = queue.poll() ?: continue
            nodes++

            if (node.isPassword || node.isEditable) {
                // पासवर्ड और टाइपिंग बॉक्स कभी न पढ़ें
            } else {
                val cls = node.className?.toString() ?: ""
                val t = node.text?.toString()?.trim().orEmpty()
                val d = node.contentDescription?.toString()?.trim().orEmpty()

                // WebView/Chromium/Compose जैसे कस्टम व्यूज़ के लिए अलग हैंडलिंग
                if (cls.contains("WebView") || cls.contains("Chromium") || cls.contains("Compose")) {
                    val web = if (t.isNotEmpty()) t else d
                    if (web.isNotEmpty() && seen.add(web)) {
                        sb.append(web).append(". ")
                    }
                }

                if (t.isNotEmpty() && seen.add(t)) sb.append(t).append(". ")
                if (d.isNotEmpty() && d != t && seen.add(d)) sb.append(d).append(". ")
            }

            for (i in 0 until node.childCount) {
                val ch = node.getChild(i)
                if (ch != null) queue.add(ch)
            }
        }
        return sb.toString().trim()
    }

    companion object {
        @Volatile
        var instance: VickyAccessibilityService? = null

        @Volatile
        var lastScreenText: String = ""

        fun currentScreenText(): String {
            val svc = instance ?: return lastScreenText
            val fresh = try {
                svc.readScreenInternal()
            } catch (e: Exception) {
                ""
            }
            if (fresh.isNotBlank()) {
                lastScreenText = fresh
                return fresh
            }
            return lastScreenText
        }
    }
}
