package com.example.uabrowser

import java.net.URLDecoder
import java.net.URLEncoder

/** Một proxy: host:port, kèm tài khoản nếu là proxy riêng tư. */
data class ProxyEntry(val hostPort: String, val user: String = "", val pass: String = "") {
    val host: String get() = hostPort.substringBeforeLast(":")
    val port: Int get() = hostPort.substringAfterLast(":").toInt()
    val hasAuth: Boolean get() = user.isNotEmpty()
    val key: String get() = hostPort.lowercase()
    fun display(): String = if (hasAuth) "$hostPort  (có tài khoản)" else hostPort

    fun encode(): String = listOf(
        hostPort, URLEncoder.encode(user, "UTF-8"), URLEncoder.encode(pass, "UTF-8")
    ).joinToString("\t")

    companion object {
        private val HP = Regex("""^[A-Za-z0-9.\-]+:\d{2,5}$""")

        fun decode(line: String): ProxyEntry? {
            val p = line.split("\t")
            if (p.isEmpty() || !HP.matches(p[0].trim())) return null
            fun dec(s: String?) = if (s == null) "" else URLDecoder.decode(s, "UTF-8")
            return ProxyEntry(p[0].trim(), dec(p.getOrNull(1)), dec(p.getOrNull(2)))
        }

        private val IP_PORT = Regex("""(\d{1,3}(?:\.\d{1,3}){3})\s*[:\t ]\s*(\d{2,5})""")

        /** Đọc cả danh sách (mỗi dòng một proxy, hoặc bảng ip<tab>port). Tự loại trùng. */
        fun parseList(text: String): List<ProxyEntry> {
            val out = LinkedHashMap<String, ProxyEntry>()
            text.split(Regex("""[\s,;]+""")).forEach { tok -> parse(tok)?.let { out.putIfAbsent(it.key, it) } }
            if (out.isEmpty()) {
                IP_PORT.findAll(text).forEach { m ->
                    val e = ProxyEntry(m.groupValues[1] + ":" + m.groupValues[2])
                    out.putIfAbsent(e.key, e)
                }
            }
            return out.values.toList()
        }

        /** Hỗ trợ: host:port | host:port:user:pass | user:pass@host:port */
        fun parse(text: String): ProxyEntry? {
            val t = text.trim()
            if (t.contains("@")) {
                val hp = t.substringAfterLast("@")
                val cred = t.substringBeforeLast("@")
                if (!HP.matches(hp)) return null
                return ProxyEntry(hp, cred.substringBefore(":"), cred.substringAfter(":", ""))
            }
            val parts = t.split(":")
            return when (parts.size) {
                2 -> if (HP.matches(t)) ProxyEntry(t) else null
                4 -> {
                    val hp = parts[0] + ":" + parts[1]
                    if (HP.matches(hp)) ProxyEntry(hp, parts[2], parts[3]) else null
                }
                else -> null
            }
        }
    }
}
