package com.example.uabrowser

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.HttpAuthHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.ScriptHandler
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject
import java.util.concurrent.Executor

class MainActivity : AppCompatActivity() {
    private lateinit var container: FrameLayout
    private lateinit var urlBar: EditText
    private lateinit var progress: ProgressBar
    private lateinit var tabCount: TextView
    private lateinit var prefs: SharedPreferences
    private lateinit var overlays: Overlays
    private val pickOverlay = registerForActivityResult(ActivityResultContracts.OpenDocument()) { overlays.setImage(it) }

    private val tabs = mutableListOf<WebView>()
    private val scripts = HashMap<WebView, ScriptHandler>()
    private var cur = 0
    private val web: WebView get() = tabs[cur]

    private var profile: UaProfile = UaProfiles.all[0]
    private var currentProxy: ProxyEntry? = null
    private var autoFailover = false
    private var saveData = true
    private var failingOver = false
    private var failAttempts = 0
    private var authTries = 0
    private val direct = Executor { it.run() }

    // ---- nhật ký lỗi để chẩn đoán (đã bỏ phần sau dấu ? của địa chỉ) ----
    private val debugLog = ArrayDeque<String>()
    private fun log(s: String) = synchronized(debugLog) {
        debugLog.addFirst(s)
        while (debugLog.size > 80) debugLog.removeLast()
    }
    private fun short(u: String) = u.substringBefore("?").take(120)

    // ---- tự nhận proxy khi bạn bấm Copy trên trang danh sách proxy ----
    private var lastClip = ""
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { importFromClipboard(false) }

    // ---- chọn ảnh / tệp để tải lên web ----
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var pendingParams: WebChromeClient.FileChooserParams? = null
    private fun deliver(uris: List<Uri>) {
        log("Kết quả chọn tệp: ${uris.size} tệp")
        filePathCallback?.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
        filePathCallback = null
    }
    // Trình chọn ảnh có sẵn của Android (không cần quyền), và các cách dự phòng
    private val pickMulti = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { deliver(it) }
    private val pickOne = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { deliver(listOfNotNull(it)) }
    private val getImages = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { deliver(it) }
    private val openDocs = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { deliver(it) }
    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) toast("Chưa cấp quyền ảnh, dùng trình chọn của hệ thống")
        pendingParams?.let { launchChooser(it) }
        pendingParams = null
    }

    private val proxyErrors = setOf(
        WebViewClient.ERROR_HOST_LOOKUP, WebViewClient.ERROR_CONNECT,
        WebViewClient.ERROR_TIMEOUT, WebViewClient.ERROR_PROXY_AUTHENTICATION, WebViewClient.ERROR_IO
    )

    private val startPage = """
        <html><head><meta name="viewport" content="width=device-width,initial-scale=1">
        <style>body{font-family:sans-serif;text-align:center;padding:56px 16px;color:#202124}
        a{display:block;margin:16px;color:#1a73e8;text-decoration:none;font-size:18px}
        p{color:#5f6368}</style></head><body>
        <h2>UA Browser</h2><p>Nhập địa chỉ hoặc từ khóa ở thanh phía trên</p>
        <a href="https://www.google.com">Google</a>
        <a href="https://www.whatismybrowser.com/">Kiểm tra trình duyệt</a>
        <a href="https://ipinfo.io">Kiểm tra IP</a></body></html>
    """.trimIndent()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = getSharedPreferences("ua_browser", MODE_PRIVATE)
        autoFailover = prefs.getBoolean("failover", false)
        saveData = prefs.getBoolean("save_data", true)
        if (!saveData) clearAllData()   // chế độ không lưu: dọn dữ liệu còn sót từ lần trước

        container = findViewById(R.id.container)
        urlBar = findViewById(R.id.urlBar)
        progress = findViewById(R.id.progress)
        tabCount = findViewById(R.id.tabCount)
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).addPrimaryClipChangedListener(clipListener)

        urlBar.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_GO) { go(); true } else false
        }
        tabCount.setOnClickListener { showTabs() }
        findViewById<View>(R.id.menuBtn).setOnClickListener { showMenu(it) }

        // lớp phủ nằm trên vùng trang web, không che thanh địa chỉ
        val parent = container.parent as LinearLayout
        val at = parent.indexOfChild(container)
        val params = container.layoutParams
        parent.removeView(container)
        val stage = FrameLayout(this)
        val layer = FrameLayout(this)
        stage.addView(container, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        stage.addView(layer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        parent.addView(stage, at, params)
        overlays = Overlays(this, layer, Runnable { pickOverlay.launch(arrayOf("image/*")) })

        newTab(null)
        Updater.check(this, BuildConfig.REPO, BuildConfig.VERSION_CODE, false)
    }

    override fun onPause() {
        overlays.persist()
        super.onPause()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun go() {
        val t = urlBar.text.toString().trim()
        if (t.isEmpty()) return
        failAttempts = 0
        val url = when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            t.contains(" ") || !t.contains(".") -> "https://www.google.com/search?q=" + java.net.URLEncoder.encode(t, "UTF-8")
            else -> "https://$t"
        }
        web.loadUrl(url)
        urlBar.clearFocus()
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(urlBar.windowToken, 0)
    }

    private fun updateUi() { tabCount.text = tabs.size.toString() }

    // ---------------- MENU ⋮ ----------------

    private fun showMenu(anchor: View) {
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 1, 0, "Tab mới")
        m.menu.add(0, 2, 0, "Tải lại")
        m.menu.add(0, 3, 0, "Lịch sử")
        m.menu.add(0, 4, 0, "User Agent: ${profile.name}")
        m.menu.add(0, 5, 0, "Proxy: ${currentProxy?.hostPort ?: "tắt"}")
        m.menu.add(0, 6, 0, "Lưu dữ liệu duyệt web: ${if (saveData) "BẬT" else "TẮT"}")
        m.menu.add(0, 7, 0, "Xóa sạch dữ liệu")
        m.menu.add(0, 8, 0, "Nhật ký lỗi (${synchronized(debugLog) { debugLog.size }})")
        m.menu.add(0, 9, 0, "Thêm lớp phủ")
        m.menu.add(0, 10, 0, "Ẩn/Hiện lớp phủ")
        m.menu.add(0, 11, 0, "Lưu bộ lớp phủ")
        m.menu.add(0, 12, 0, "Mở bộ lớp phủ")
        m.menu.add(0, 13, 0, "Kiểm tra cập nhật (bản ${BuildConfig.VERSION_CODE})")
        m.menu.add(0, 14, 0, if (overlays.isLocked) "Mở khóa lớp phủ để sửa" else "Khóa lớp phủ (bấm xuyên qua)")
        m.menu.add(0, 15, 0, "Tự mở lớp phủ cho trang này")
        m.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> newTab(null)
                2 -> web.reload()
                3 -> showHistory()
                4 -> showUaDialog()
                5 -> showProxyDialog()
                6 -> toggleSaveData()
                7 -> confirmClear()
                8 -> showLog()
                9 -> overlays.add()
                10 -> overlays.toggle()
                11 -> overlays.save()
                12 -> overlays.open()
                14 -> overlays.toggleLock()
                15 -> overlays.autoRule()
                13 -> Updater.check(this, BuildConfig.REPO, BuildConfig.VERSION_CODE, true)
            }
            true
        }
        m.show()
    }

    // ---------------- TAB ----------------

    private fun loadStart(w: WebView) =
        w.loadDataWithBaseURL("about:blank", startPage, "text/html", "UTF-8", null)

    @SuppressLint("SetJavaScriptEnabled")
    private fun configure(w: WebView) {
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        w.settings.allowContentAccess = true
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
        w.settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        // WebView mặc định gửi header "X-Requested-With: <tên app>", một số trang chặn vì nhận ra không phải trình duyệt
        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(w.settings, emptySet())
        }
        w.settings.builtInZoomControls = true
        w.settings.displayZoomControls = false
        applyDataMode(w)
        w.webViewClient = object : WebViewClient() {
            override fun onPageStarted(v: WebView, url: String, f: Bitmap?) {
                if (v === web) urlBar.setText(if (url.startsWith("about:")) "" else url)
            }
            override fun doUpdateVisitedHistory(v: WebView, url: String, isReload: Boolean) {
                if (v === web) overlays.match(url)
            }
            override fun onPageFinished(v: WebView, url: String) {
                if (saveData && !url.startsWith("about:")) HistoryStore.add(prefs, url, v.title)
            }
            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
                log("LỖI MẠNG ${e.errorCode} ${e.description} ${r.method} ${short(r.url.toString())}")
                if (r.isForMainFrame && e.errorCode in proxyErrors) maybeFailover(v)
            }
            override fun onReceivedHttpError(v: WebView, r: WebResourceRequest, e: WebResourceResponse) {
                if (e.statusCode >= 400) log("HTTP ${e.statusCode} ${r.method} ${short(r.url.toString())}")
                if (r.isForMainFrame && e.statusCode in listOf(407, 502, 503, 504)) maybeFailover(v)
            }
            // Chỉ trả tài khoản cho đúng máy chủ proxy, không bao giờ gửi cho trang web
            override fun onReceivedHttpAuthRequest(v: WebView, h: HttpAuthHandler, host: String, realm: String) {
                val p = currentProxy
                if (p != null && p.hasAuth && host.substringBefore(":").equals(p.host, true) && authTries < 3) {
                    authTries++
                    h.proceed(p.user, p.pass)
                } else {
                    if (p != null && p.hasAuth && authTries >= 3) toast("Sai tài khoản/mật khẩu proxy?")
                    h.cancel()
                }
            }
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView, p: Int) {
                if (v !== web) return
                progress.visibility = if (p in 1..99) View.VISIBLE else View.INVISIBLE
                progress.progress = p
            }
            override fun onConsoleMessage(cm: ConsoleMessage): Boolean {
                if (cm.messageLevel() == ConsoleMessage.MessageLevel.ERROR ||
                    cm.messageLevel() == ConsoleMessage.MessageLevel.WARNING) {
                    log("JS ${cm.messageLevel()}: ${cm.message().take(200)} (${short(cm.sourceId() ?: "")}:${cm.lineNumber()})")
                }
                return true
            }
            override fun onShowFileChooser(
                v: WebView, cb: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams
            ): Boolean {
                filePathCallback?.onReceiveValue(null)
                log("Mở trình chọn tệp: accept=[${params.acceptTypes.joinToString()}] nhiều=${params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE} camera=${params.isCaptureEnabled}")
                filePathCallback = cb
                val wantsImage = params.acceptTypes.isEmpty() ||
                    params.acceptTypes.any { it.isBlank() || it.startsWith("image") || it == "*/*" }
                val perm = mediaPermission()
                if (wantsImage && ContextCompat.checkSelfPermission(this@MainActivity, perm)
                    != PackageManager.PERMISSION_GRANTED) {
                    pendingParams = params
                    permLauncher.launch(perm)       // xin quyền truy cập ảnh
                } else {
                    launchChooser(params)
                }
                return true
            }
        }
        applyProfileTo(w)
    }

    private fun mediaPermission(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun launchChooser(params: WebChromeClient.FileChooserParams) {
        try {
            val multiple = params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
            val types = params.acceptTypes.filter { it.isNotBlank() }
            val imagesOnly = types.isNotEmpty() && types.all { it.startsWith("image/") }
            when {
                imagesOnly && ActivityResultContracts.PickVisualMedia.isPhotoPickerAvailable(this) -> {
                    log("Dùng Photo Picker")
                    val req = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    if (multiple) pickMulti.launch(req) else pickOne.launch(req)
                }
                imagesOnly -> { log("Dùng trình chọn ảnh dự phòng"); getImages.launch("image/*") }
                else -> { log("Dùng trình chọn tệp"); openDocs.launch(if (types.isEmpty()) arrayOf("*/*") else types.toTypedArray()) }
            }
        } catch (e: Exception) {
            log("Lỗi mở trình chọn: ${e.message}")
            filePathCallback?.onReceiveValue(null)
            filePathCallback = null
            toast("Không mở được trình chọn tệp")
        }
    }

    private fun newTab(url: String?) {
        val w = WebView(this)
        container.addView(w, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        tabs.add(w)
        configure(w)
        switchTo(tabs.size - 1)
        if (url != null) w.loadUrl(url) else loadStart(w)
    }

    private fun switchTo(i: Int) {
        cur = i
        tabs.forEachIndexed { idx, w -> w.visibility = if (idx == i) View.VISIBLE else View.GONE }
        val u = web.url ?: ""
        urlBar.setText(if (u.startsWith("about:")) "" else u)
        overlays.match(u)
        updateUi()
    }

    private fun closeCurrent() {
        if (tabs.size == 1) { loadStart(web); return }
        val w = tabs.removeAt(cur)
        scripts.remove(w)?.remove()
        container.removeView(w)
        w.destroy()
        switchTo(minOf(cur, tabs.size - 1))
    }

    private fun showTabs() {
        val labels = tabs.mapIndexed { i, w ->
            val name = w.title?.takeIf { it.isNotBlank() }
                ?: w.url?.takeUnless { it.startsWith("about:") } ?: "Tab mới"
            (if (i == cur) "✓ " else "") + name
        } + "+ Tab mới"
        AlertDialog.Builder(this).setTitle("Các tab (${tabs.size})")
            .setItems(labels.toTypedArray()) { _, i ->
                if (i < tabs.size) switchTo(i) else newTab(null)
            }
            .setNeutralButton("Đóng tab này") { _, _ -> closeCurrent() }
            .setNegativeButton("Đóng", null).show()
    }

    // ---------------- USER AGENT ----------------

    private fun showUaDialog() {
        val names = UaProfiles.all.map { (if (it === profile) "✓ " else "") + it.name } + "Tùy chỉnh..."
        AlertDialog.Builder(this).setTitle("Chọn thiết bị / User Agent (mọi tab)")
            .setItems(names.toTypedArray()) { _, i ->
                if (i < UaProfiles.all.size) applyProfile(UaProfiles.all[i]) else showCustomUa()
            }.show()
    }

    private fun showCustomUa() {
        val input = EditText(this).apply { hint = "Dán chuỗi User Agent"; setText(profile.ua ?: "") }
        AlertDialog.Builder(this).setTitle("User Agent tùy chỉnh").setView(input)
            .setPositiveButton("Áp dụng") { _, _ ->
                val ua = input.text.toString().trim()
                if (ua.isNotEmpty()) applyProfile(UaProfiles.custom(ua))
            }.setNegativeButton("Hủy", null).show()
    }

    private fun applyProfile(p: UaProfile) {
        profile = p
        tabs.forEach { applyProfileTo(it) }
        toast("Đã đổi User Agent: ${p.name}")
        web.reload()
    }

    private fun applyProfileTo(w: WebView) {
        w.settings.userAgentString = profile.ua          // null = trả về mặc định
        w.settings.useWideViewPort = true
        w.settings.loadWithOverviewMode = true
        scripts.remove(w)?.remove()
        if (profile.ua != null && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            scripts[w] = WebViewCompat.addDocumentStartJavaScript(w, spoofScript(profile), setOf("*"))
        }
    }

    private fun spoofScript(p: UaProfile): String {
        val ua = JSONObject.quote(p.ua)
        return """
        (function () {
          function d(o, k, v) { try { Object.defineProperty(o, k, { get: function () { return v; }, configurable: true }); } catch (e) {} }
          var UA = $ua;
          d(Navigator.prototype, 'userAgent', UA);
          d(Navigator.prototype, 'appVersion', UA.replace('Mozilla/', ''));
          d(Navigator.prototype, 'platform', ${JSONObject.quote(p.platform)});
          d(Navigator.prototype, 'vendor', ${JSONObject.quote(p.vendor)});
          d(Navigator.prototype, 'maxTouchPoints', ${p.touch});
          d(Navigator.prototype, 'userAgentData', undefined);
          d(Screen.prototype, 'width', ${p.width});
          d(Screen.prototype, 'height', ${p.height});
          d(Screen.prototype, 'availWidth', ${p.width});
          d(Screen.prototype, 'availHeight', ${p.height});
          d(window, 'devicePixelRatio', ${p.dpr});
          ${if (p.touch == 0) "try { delete window.ontouchstart; } catch (e) {}" else ""}
        })();
        """.trimIndent()
    }

    // ---------------- PROXY ----------------

    private fun showProxyDialog() {
        val items = arrayOf(
            "Tắt proxy",
            "Nhập proxy thủ công",
            "Chỉnh sửa proxy hiện tại",
            "Tự động lấy proxy miễn phí (chỉ HTTPS)",
            "Lấy thủ công từ free-proxy-list.net",
            "Nhập proxy từ clipboard",
            "Danh sách đã lưu (${ProxyStore.load(prefs).size})",
            "Tự đổi proxy khi chết: ${if (autoFailover) "BẬT" else "TẮT"}"
        )
        AlertDialog.Builder(this).setTitle("Proxy: ${currentProxy?.hostPort ?: "tắt"}")
            .setItems(items) { _, i ->
                when (i) {
                    0 -> setProxy(null)
                    1 -> showProxyForm("Nhập proxy thủ công", null) { e -> saveAndUse(e) }
                    2 -> editCurrent()
                    3 -> autoFetchProxy()
                    4 -> openProxySite()
                    5 -> importFromClipboard(true)
                    6 -> showSaved()
                    7 -> {
                        autoFailover = !autoFailover
                        prefs.edit().putBoolean("failover", autoFailover).apply()
                        toast("Tự đổi proxy khi chết: ${if (autoFailover) "bật" else "tắt"}")
                    }
                }
            }.show()
    }

    private fun saveAndUse(e: ProxyEntry) {
        if (!ProxyStore.add(prefs, e)) toast("Proxy này đã có trong danh sách")
        setProxy(e)
    }

    private fun editCurrent() {
        val old = currentProxy
        if (old == null) { toast("Chưa có proxy đang dùng"); return }
        showProxyForm("Chỉnh sửa proxy hiện tại", old) { e ->
            ProxyStore.replace(prefs, old.hostPort, e)
            setProxy(e)
        }
    }

    /** Form nhập proxy: ip:port + tài khoản/mật khẩu (cho proxy riêng tư). */
    private fun showProxyForm(title: String, initial: ProxyEntry?, onOk: (ProxyEntry) -> Unit) {
        val pad = (16 * resources.displayMetrics.density).toInt()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }
        val hp = EditText(this).apply {
            hint = "ip:port  (ví dụ 1.2.3.4:8080)"
            setText(initial?.hostPort ?: "")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
        }
        val user = EditText(this).apply {
            hint = "Tên đăng nhập (nếu là proxy riêng tư)"
            setText(initial?.user ?: "")
            setSingleLine()
        }
        val pass = EditText(this).apply {
            hint = "Mật khẩu (nếu có)"
            setText(initial?.pass ?: "")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine()
        }
        val tip = TextView(this).apply {
            text = "Proxy công khai: chỉ cần ip:port.\nProxy riêng tư: điền thêm tài khoản, hoặc dán nguyên dạng ip:port:user:pass hay user:pass@ip:port."
            textSize = 12f
            setPadding(0, pad / 2, 0, 0)
        }
        box.addView(hp); box.addView(user); box.addView(pass); box.addView(tip)

        val dlg = AlertDialog.Builder(this).setTitle(title).setView(box)
            .setPositiveButton("Lưu & kết nối", null)
            .setNegativeButton("Hủy", null).create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                var e = ProxyEntry.parse(hp.text.toString())
                if (e != null && user.text.isNotBlank()) {
                    e = e.copy(user = user.text.toString().trim(), pass = pass.text.toString())
                }
                if (e == null) toast("Sai định dạng. Ví dụ: 1.2.3.4:8080") else { dlg.dismiss(); onOk(e) }
            }
        }
        dlg.show()
    }

    private fun showSaved() {
        val list = ProxyStore.load(prefs)
        if (list.isEmpty()) { toast("Danh sách trống"); return }
        AlertDialog.Builder(this).setTitle("Proxy đã lưu (${list.size})")
            .setItems(list.map { it.display() }.toTypedArray()) { _, i ->
                val e = list[i]
                AlertDialog.Builder(this).setTitle(e.hostPort)
                    .setPositiveButton("Dùng") { _, _ -> setProxy(e) }
                    .setNegativeButton("Xóa") { _, _ -> ProxyStore.remove(prefs, e.hostPort); showSaved() }
                    .setNeutralButton("Sửa") { _, _ ->
                        showProxyForm("Sửa proxy", e) { n -> ProxyStore.replace(prefs, e.hostPort, n); setProxy(n) }
                    }.show()
            }
            .setNeutralButton("Xóa tất cả") { _, _ -> ProxyStore.clear(prefs); toast("Đã xóa toàn bộ danh sách") }
            .setNegativeButton("Đóng", null).show()
    }

    private fun autoFetchProxy() {
        val dlg = AlertDialog.Builder(this).setTitle("Tìm proxy HTTPS")
            .setMessage("Đang bắt đầu...").setCancelable(false).show()
        Thread {
            val list = ProxyFetcher.findWorking { msg -> runOnUiThread { dlg.setMessage(msg) } }
            runOnUiThread {
                dlg.dismiss()
                if (list.isEmpty()) {
                    Toast.makeText(this, "Không tìm được proxy HTTPS chạy được, thử lại sau", Toast.LENGTH_LONG).show()
                } else {
                    val labels = list.map { "${it.hostPort}  (${it.latencyMs} ms)" }.toTypedArray()
                    AlertDialog.Builder(this).setTitle("Proxy HTTPS (ping thấp nhất trước)")
                        .setItems(labels) { _, i -> saveAndUse(ProxyEntry(list[i].hostPort)) }
                        .setNeutralButton("Lưu tất cả") { _, _ ->
                            val added = ProxyStore.addAll(prefs, list.map { ProxyEntry(it.hostPort) })
                            toast("Đã lưu $added proxy mới, bỏ qua ${list.size - added} trùng")
                        }
                        .setNegativeButton("Đóng", null).show()
                }
            }
        }.start()
    }

    private fun setProxy(entry: ProxyEntry?, reload: WebView? = web) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            Toast.makeText(this, "WebView trên máy không hỗ trợ proxy", Toast.LENGTH_LONG).show()
            return
        }
        authTries = 0
        failAttempts = if (entry == currentProxy) failAttempts else 0
        val done = Runnable {
            runOnUiThread {
                currentProxy = entry
                toast(if (entry == null) "Đã tắt proxy" else "Đang dùng proxy ${entry.hostPort}")
                log("Proxy: ${entry?.hostPort ?: "tắt"} | UA: ${profile.name}")
                reload?.reload()
            }
        }
        if (entry == null) {
            ProxyController.getInstance().clearProxyOverride(direct, done)
        } else {
            val cfg = ProxyConfig.Builder().addProxyRule(entry.hostPort).build()
            ProxyController.getInstance().setProxyOverride(cfg, direct, done)
        }
    }

    // ---------------- NHẬP PROXY TỪ CLIPBOARD ----------------

    private fun openProxySite() {
        newTab("https://free-proxy-list.net/")
        toast("Lọc HTTPS = Yes rồi bấm Copy, app sẽ tự nhận. Nên tắt proxy khi tải trang này")
    }

    private fun clipText(): String? = try {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
    } catch (e: Exception) { null }

    private fun importFromClipboard(manual: Boolean) {
        val text = clipText()
        if (text.isNullOrBlank()) { if (manual) toast("Clipboard trống"); return }
        if (!manual && text == lastClip) return
        val list = ProxyEntry.parseList(text)
        if (list.size < (if (manual) 1 else 2)) {
            if (manual) toast("Không tìm thấy proxy trong clipboard")
            return
        }
        lastClip = text
        log("Clipboard: ${list.size} proxy")
        AlertDialog.Builder(this).setTitle("Tìm thấy ${list.size} proxy trong clipboard")
            .setMessage("Kiểm tra HTTPS rồi tự lưu những proxy dùng được vào danh sách (tự loại trùng)?")
            .setPositiveButton("Kiểm tra & lưu") { _, _ -> testAndImport(list.take(300)) }
            .setNeutralButton("Lưu tất cả") { _, _ ->
                val a = ProxyStore.addAll(prefs, list)
                toast("Đã lưu $a proxy mới, bỏ qua ${list.size - a} trùng")
            }
            .setNegativeButton("Bỏ qua", null).show()
    }

    private fun testAndImport(entries: List<ProxyEntry>) {
        val dlg = AlertDialog.Builder(this).setTitle("Kiểm tra ${entries.size} proxy")
            .setMessage("Đang thử qua Google, gstatic và Cloudflare (HTTPS), có thể mất tới 1-2 phút...")
            .setCancelable(false).show()
        Thread {
            val byKey = entries.associateBy { it.hostPort }
            val ok = ProxyFetcher.testAll(entries)
            val added = ProxyStore.addAll(prefs, ok.mapNotNull { byKey[it.hostPort] })
            log("Nhập proxy: đạt ${ok.size}/${entries.size}, lưu mới $added")
            runOnUiThread {
                dlg.dismiss()
                if (ok.isEmpty()) {
                    AlertDialog.Builder(this).setTitle("Không proxy nào đạt")
                        .setMessage("0/${entries.size} proxy qua được kiểm tra HTTPS. Proxy miễn phí hay quá tải, hãy thử lại với danh sách mới.")
                        .setPositiveButton("Đóng", null).show()
                } else {
                    val labels = ok.take(30).map { "${it.hostPort}  (${it.latencyMs} ms)" }.toTypedArray()
                    AlertDialog.Builder(this).setTitle("Đạt ${ok.size}/${entries.size} · lưu mới $added")
                        .setItems(labels) { _, i -> byKey[ok[i].hostPort]?.let { saveAndUse(it) } }
                        .setNegativeButton("Đóng", null).show()
                }
            }
        }.start()
    }

    // ---------------- DỮ LIỆU WEB ----------------

    private fun applyDataMode(w: WebView) {
        w.settings.cacheMode = if (saveData) WebSettings.LOAD_DEFAULT else WebSettings.LOAD_NO_CACHE
    }

    private fun toggleSaveData() {
        saveData = !saveData
        prefs.edit().putBoolean("save_data", saveData).apply()
        tabs.forEach { applyDataMode(it) }
        toast(if (saveData) "Đã BẬT lưu dữ liệu" else "Đã TẮT: không ghi lịch sử, xóa dữ liệu khi thoát app")
    }

    private fun showHistory() {
        val list = if (saveData) HistoryStore.load(prefs) else emptyList()
        if (list.isEmpty()) {
            toast(if (saveData) "Lịch sử trống" else "Đang TẮT lưu dữ liệu nên không có lịch sử")
            return
        }
        val labels = list.map { (if (it.title.isNotBlank()) it.title + "\n" else "") + it.url }
        AlertDialog.Builder(this).setTitle("Lịch sử (${list.size})")
            .setItems(labels.toTypedArray()) { _, i -> web.loadUrl(list[i].url) }
            .setNeutralButton("Xóa lịch sử") { _, _ -> HistoryStore.clear(prefs); toast("Đã xóa lịch sử") }
            .setNegativeButton("Đóng", null).show()
    }

    private fun confirmClear() {
        AlertDialog.Builder(this).setTitle("Xóa sạch dữ liệu web?")
            .setMessage("Xóa cookie, cache, bộ nhớ web, lịch sử và dữ liệu biểu mẫu; đóng tab hiện tại và mở một tab mới. Bạn sẽ bị đăng xuất khỏi các trang. Proxy đã lưu được giữ lại.")
            .setPositiveButton("Xóa sạch") { _, _ -> clearAndResetTab() }
            .setNegativeButton("Hủy", null).show()
    }

    private fun clearAndResetTab() {
        clearAllData()
        val old = tabs.removeAt(cur)
        scripts.remove(old)?.remove()
        container.removeView(old)
        old.destroy()
        newTab(null)
        toast("Đã xóa sạch dữ liệu, mở tab mới")
    }

    private fun clearAllData() {
        val cm = CookieManager.getInstance()
        cm.removeAllCookies(null)
        cm.flush()
        WebStorage.getInstance().deleteAllData()
        val temp = if (tabs.isEmpty()) WebView(this) else null
        (temp ?: tabs.first()).clearCache(true)
        tabs.forEach { it.clearHistory(); it.clearFormData() }
        temp?.destroy()
        HistoryStore.clear(prefs)
    }

    private fun showLog() {
        val content = synchronized(debugLog) { debugLog.joinToString("\n") }.ifEmpty { "(chưa có lỗi nào)" }
        val tv = TextView(this).apply {
            text = content; textSize = 11f; setTextIsSelectable(true); setPadding(32, 16, 32, 16)
        }
        val sv = ScrollView(this).apply { addView(tv) }
        AlertDialog.Builder(this).setTitle("Nhật ký lỗi (mới nhất ở trên)").setView(sv)
            .setPositiveButton("Sao chép") { _, _ ->
                (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("log", content))
                toast("Đã sao chép")
            }
            .setNeutralButton("Xóa") { _, _ -> synchronized(debugLog) { debugLog.clear() } }
            .setNegativeButton("Đóng", null).show()
    }

    // ---------------- TỰ ĐỔI PROXY KHI CHẾT ----------------

    private fun maybeFailover(target: WebView) {
        if (!autoFailover || currentProxy == null || failingOver || failAttempts >= 3) return
        failingOver = true
        failAttempts++
        val dead = currentProxy?.hostPort
        runOnUiThread { toast("Proxy lỗi, đang tìm proxy thay thế...") }
        Thread {
            // Ưu tiên proxy đã lưu, không có thì lấy mới (chỉ HTTPS)
            var next: ProxyEntry? = ProxyStore.load(prefs).filter { it.hostPort != dead }
                .shuffled().take(10).firstOrNull { ProxyFetcher.test(it) != null }
            if (next == null) {
                next = ProxyFetcher.findWorking { }.firstOrNull { it.hostPort != dead }
                    ?.let { ProxyEntry(it.hostPort) }
            }
            val result = next
            runOnUiThread {
                failingOver = false
                if (result == null) toast("Không tìm được proxy thay thế")
                else { ProxyStore.add(prefs, result); setProxy(result, target) }
            }
        }.start()
    }

    override fun onDestroy() {
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).removePrimaryClipChangedListener(clipListener)
        if (!saveData && isFinishing) clearAllData()   // chế độ không lưu: dọn sạch khi thoát
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            web.canGoBack() -> web.goBack()
            tabs.size > 1 -> closeCurrent()
            else -> super.onBackPressed()
        }
    }
}
