package com.example.uabrowser

import android.content.SharedPreferences

/** Danh sách proxy đã lưu. Luôn loại trùng theo host:port. */
object ProxyStore {
    private const val KEY = "saved_proxies"

    fun load(p: SharedPreferences): List<ProxyEntry> =
        (p.getString(KEY, "") ?: "").split("\n")
            .mapNotNull { ProxyEntry.decode(it) }
            .distinctBy { it.key }

    private fun save(p: SharedPreferences, list: List<ProxyEntry>) {
        p.edit().putString(KEY, list.distinctBy { it.key }.joinToString("\n") { it.encode() }).apply()
    }

    /** true nếu là proxy mới; false nếu đã có (khi đó chỉ cập nhật tài khoản nếu có). */
    fun add(p: SharedPreferences, e: ProxyEntry): Boolean {
        val list = load(p).toMutableList()
        val i = list.indexOfFirst { it.key == e.key }
        return if (i >= 0) {
            if (e.hasAuth && list[i] != e) { list[i] = e; save(p, list) }
            false
        } else {
            list.add(e); save(p, list); true
        }
    }

    /** Trả về số proxy thực sự mới (bỏ qua trùng). */
    fun addAll(p: SharedPreferences, entries: List<ProxyEntry>): Int {
        val list = load(p).toMutableList()
        var added = 0
        for (e in entries) {
            if (list.none { it.key == e.key }) { list.add(e); added++ }
        }
        save(p, list)
        return added
    }

    fun replace(p: SharedPreferences, oldHostPort: String, e: ProxyEntry) {
        val list = load(p).toMutableList()
        val i = list.indexOfFirst { it.key == oldHostPort.lowercase() }
        list.removeAll { it.key == e.key }
        if (i >= 0 && i <= list.size) list.add(i, e) else list.add(e)
        save(p, list)
    }

    fun remove(p: SharedPreferences, hostPort: String) =
        save(p, load(p).filter { it.key != hostPort.lowercase() })

    fun clear(p: SharedPreferences) = p.edit().remove(KEY).apply()
}
