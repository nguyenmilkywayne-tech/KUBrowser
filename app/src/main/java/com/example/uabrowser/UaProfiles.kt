package com.example.uabrowser

data class UaProfile(
    val name: String,
    val ua: String?,          // null = mặc định của WebView
    val platform: String = "",
    val vendor: String = "",
    val touch: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val dpr: Double = 1.0
)

object UaProfiles {
    private const val SAFARI_VENDOR = "Apple Computer, Inc."
    private const val GOOGLE_VENDOR = "Google Inc."

    val all = listOf(
        UaProfile("Mặc định (WebView)", null),
        UaProfile("iPhone 15 - Safari",
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1",
            "iPhone", SAFARI_VENDOR, 5, 393, 852, 3.0),
        UaProfile("iPad - Safari",
            "Mozilla/5.0 (iPad; CPU OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1",
            "iPad", SAFARI_VENDOR, 5, 820, 1180, 2.0),
        UaProfile("Pixel 8 - Chrome",
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
            "Linux armv81", GOOGLE_VENDOR, 5, 412, 915, 2.625),
        UaProfile("Galaxy S24 - Chrome",
            "Mozilla/5.0 (Linux; Android 14; SM-S921B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
            "Linux armv81", GOOGLE_VENDOR, 5, 360, 780, 3.0),
        UaProfile("Windows - Chrome",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
            "Win32", GOOGLE_VENDOR, 0, 1920, 1080, 1.0),
        UaProfile("Windows - Firefox",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:127.0) Gecko/20100101 Firefox/127.0",
            "Win32", "", 0, 1920, 1080, 1.0),
        UaProfile("macOS - Safari",
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Safari/605.1.15",
            "MacIntel", SAFARI_VENDOR, 0, 1440, 900, 2.0)
    )

    /** Tạo profile từ UA tự nhập, tự đoán các thông số cho khớp. */
    fun custom(ua: String): UaProfile {
        val mobile = ua.contains("Mobile", true) || ua.contains("iPhone") || ua.contains("Android")
        val platform = when {
            ua.contains("iPhone") -> "iPhone"
            ua.contains("iPad") -> "iPad"
            ua.contains("Android") -> "Linux armv81"
            ua.contains("Windows") -> "Win32"
            ua.contains("Macintosh") -> "MacIntel"
            else -> "Linux x86_64"
        }
        val vendor = when {
            ua.contains("Firefox") -> ""
            ua.contains("Chrome") -> GOOGLE_VENDOR
            else -> SAFARI_VENDOR
        }
        return if (mobile) UaProfile("Tùy chỉnh", ua, platform, vendor, 5, 412, 915, 2.625)
        else UaProfile("Tùy chỉnh", ua, platform, vendor, 0, 1920, 1080, 1.0)
    }
}
