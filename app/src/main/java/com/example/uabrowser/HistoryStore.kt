package com.example.uabrowser

import android.content.SharedPreferences

/** Lịch sử duyệt web do app tự ghi (tối đa 200 mục, mới nhất trước). */
object HistoryStore {
    private const val KEY = "history"
    data class Entry(val url: String, val title: String)

    fun load(p: SharedPreferences): List<Entry> =
        (p.getString(KEY, "") ?: "").split("\n").filter { it.isNotBlank() }.map {
            val i = it.indexOf('\t')
            if (i < 0) Entry(it, "") else Entry(it.substring(0, i), it.substring(i + 1))
        }

    fun add(p: SharedPreferences, url: String, title: String?) {
        if (url.startsWith("about:") || url.startsWith("data:")) return
        val list = load(p)
        if (list.firstOrNull()?.url == url) return
        val clean = (title ?: "").replace('\t', ' ').replace('\n', ' ')
        val out = (listOf(Entry(url, clean)) + list).take(200)
        p.edit().putString(KEY, out.joinToString("\n") { it.url + "\t" + it.title }).apply()
    }

    fun clear(p: SharedPreferences) = p.edit().remove(KEY).apply()
}
