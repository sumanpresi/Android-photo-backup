package com.sumanpresi.photobackup.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** A short history of what the app did (scans, drives, backups, checks, deletions) for the Integrity & Logs tab. */
object ActivityLog {
    enum class Level { INFO, OK, WARN }
    data class Entry(val time: Long, val level: Level, val text: String)

    private const val MAX = 300
    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()
    private var file: File? = null

    @Synchronized
    fun init(context: Context) {
        if (file != null) return
        file = File(context.filesDir, "activity.log")
        _entries.value = runCatching {
            file!!.readLines().mapNotNull { parse(it) }.takeLast(MAX)
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun add(context: Context, level: Level, text: String) {
        init(context)
        val e = Entry(System.currentTimeMillis(), level, text.replace('\n', ' ').replace('\t', ' '))
        val list = (_entries.value + e).takeLast(MAX)
        _entries.value = list
        runCatching {
            val f = file!!
            if (list.size == MAX && f.length() > 64 * 1024) f.writeText(list.joinToString("") { format(it) })
            else f.appendText(format(e))
        }
    }

    fun format(e: Entry) = "${e.time}\t${e.level}\t${e.text}\n"

    fun parse(line: String): Entry? {
        val p = line.split('\t', limit = 3)
        if (p.size < 3) return null
        val t = p[0].toLongOrNull() ?: return null
        val l = runCatching { Level.valueOf(p[1]) }.getOrNull() ?: return null
        return Entry(t, l, p[2])
    }
}
