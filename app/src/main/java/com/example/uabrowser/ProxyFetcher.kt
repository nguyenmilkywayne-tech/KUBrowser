package com.example.uabrowser

import java.net.Authenticator
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy
import java.net.URL
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class ProxyResult(val hostPort: String, val latencyMs: Long)

object ProxyFetcher {
    private const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    // Nguồn chính: free-proxy-list.net (có cột Https). Chỉ lấy dòng Https = Yes.
    private val FPL_PAGES = listOf(
        "https://free-proxy-list.net/",
        "https://free-proxy-list.net/ssl-proxy.html"
    )
    // Nguồn bổ sung dạng ip:port mỗi dòng (không có cờ HTTPS, sẽ được kiểm tra thật)
    private val PLAIN = listOf(
        "https://api.proxyscrape.com/v2/?request=getproxies&protocol=http&timeout=5000&country=all&ssl=all&anonymity=all",
        "https://raw.githubusercontent.com/TheSpeedX/PROXY-List/master/http.txt"
    )

    private val ADDR = Regex("""^\d{1,3}(\.\d{1,3}){3}:\d{2,5}$""")
    private val IPPORT = Regex("""^(\d{1,3}(?:\.\d{1,3}){3})(?::(\d{2,5}))?$""")
    private val OPT = setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    private val ROW = Regex("<tr[^>]*>(.*?)</tr>", OPT)
    private val CELL = Regex("<td[^>]*>(.*?)</td>", OPT)
    private val TAG = Regex("<[^>]+>")

    // Tài khoản proxy dùng khi kiểm tra proxy riêng tư (java.net hỏi qua Authenticator)
    private val creds = ConcurrentHashMap<String, ProxyEntry>()

    init {
        Authenticator.setDefault(object : Authenticator() {
            override fun getPasswordAuthentication(): PasswordAuthentication? {
                if (requestorType != RequestorType.PROXY) return null
                val e = creds["${requestingHost.lowercase()}:$requestingPort"] ?: return null
                return PasswordAuthentication(e.user, e.pass.toCharArray())
            }
        })
    }

    private fun get(url: String): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 10000
        c.setRequestProperty("User-Agent", UA)
        c.inputStream.bufferedReader().use { it.readText() }
    } catch (_: Exception) { null }

    /** Đọc bảng HTML của free-proxy-list.net -> (host:port, cờ HTTPS hoặc null nếu không rõ). */
    private fun parseFpl(html: String): List<Pair<String, Boolean?>> {
        val out = ArrayList<Pair<String, Boolean?>>()
        for (row in ROW.findAll(html)) {
            val cells = CELL.findAll(row.groupValues[1])
                .map { TAG.replace(it.groupValues[1], "").replace("&nbsp;", " ").trim() }.toList()
            if (cells.size < 2) continue
            val m = IPPORT.matchEntire(cells[0]) ?: continue
            val hostPort = if (m.groupValues[2].isNotEmpty()) cells[0]
            else if (cells[1].matches(Regex("""\d{2,5}"""))) m.groupValues[1] + ":" + cells[1]
            else continue
            val up = cells.map { it.uppercase() }
            if (up.any { it.startsWith("SOCKS") }) continue
            val https = up.lastOrNull { it == "YES" || it == "NO" }?.let { it == "YES" }
            out.add(hostPort to https)
        }
        return out
    }

    /** Danh sách ứng viên: proxy Https=Yes của free-proxy-list.net trước, rồi các nguồn khác. Đã loại trùng. */
    fun fetchCandidates(): List<String> {
        val priority = LinkedHashSet<String>()
        for (u in FPL_PAGES) {
            get(u)?.let { html -> parseFpl(html).forEach { (hp, https) -> if (https != false) priority.add(hp) } }
        }
        val others = LinkedHashSet<String>()
        for (u in PLAIN) {
            get(u)?.lineSequence()?.map { it.trim() }?.filter { ADDR.matches(it) }?.forEach { others.add(it) }
        }
        others.removeAll(priority)
        return priority.toList() + others.shuffled()
    }

    // Phải qua được CẢ 3 trang HTTPS này (Google, gstatic, Cloudflare), nếu không là proxy yếu
    private val TEST_URLS = listOf(
        "https://www.gstatic.com/generate_204",
        "https://www.google.com/generate_204",
        "https://cp.cloudflare.com/generate_204"
    )

    private fun timeOne(proxy: Proxy, url: String): Long? = try {
        val start = System.currentTimeMillis()
        val c = URL(url).openConnection(proxy) as HttpURLConnection
        c.connectTimeout = 4000; c.readTimeout = 4000
        c.instanceFollowRedirects = false
        val ok = c.responseCode == 204
        c.disconnect()
        if (ok) System.currentTimeMillis() - start else null
    } catch (_: Exception) { null }

    /** Trả về ping trung bình (ms) nếu proxy qua cả 3 trang HTTPS và đủ nhanh, ngược lại null. */
    fun test(e: ProxyEntry): Long? {
        if (e.hasAuth) creds["${e.host.lowercase()}:${e.port}"] = e
        val proxy = try { Proxy(Proxy.Type.HTTP, InetSocketAddress(e.host, e.port)) } catch (_: Exception) { return null }
        var total = 0L
        for (u in TEST_URLS) total += timeOne(proxy, u) ?: return null
        val avg = total / TEST_URLS.size
        return if (avg <= 3000) avg else null
    }

    /** Thử song song một danh sách proxy, trả về những proxy đạt (ping thấp nhất trước). */
    fun testAll(entries: List<ProxyEntry>, onStage: (String) -> Unit = {}): List<ProxyResult> {
        onStage("Đang kiểm tra HTTPS cho ${entries.size} proxy...")
        val found = Collections.synchronizedList(mutableListOf<ProxyResult>())
        val pool = Executors.newFixedThreadPool(40)
        entries.forEach { e -> pool.execute { test(e)?.let { found.add(ProxyResult(e.hostPort, it)) } } }
        pool.shutdown()
        pool.awaitTermination(90, TimeUnit.SECONDS)
        pool.shutdownNow()
        return found.sortedBy { it.latencyMs }
    }

    /** Tải danh sách tự động rồi kiểm tra; trả về tối đa 15 proxy tốt nhất. */
    fun findWorking(maxCandidates: Int = 250, onStage: (String) -> Unit): List<ProxyResult> {
        onStage("Đang tải danh sách từ free-proxy-list.net...")
        val candidates = fetchCandidates().take(maxCandidates)
        if (candidates.isEmpty()) return emptyList()
        return testAll(candidates.map { ProxyEntry(it) }, onStage).take(15)
    }
}
