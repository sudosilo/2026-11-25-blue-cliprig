@file:Suppress("unused", "UNUSED_PARAMETER", "PackageDirectoryMismatch")
package com.sudosilo.cliprig

// BLUE PHONE EDIT: the few phone only pieces the shared code mentions.

import android.content.Context

const val R_BLUE = 0xFF1E6BFF.toInt()
const val R_BLUE_DARK = 0xFF0F4FCC.toInt()
const val R_BLUE_SOFT = 0xFFE8F0FF.toInt()
const val R_INK = 0xFF1A2233.toInt()
const val R_MUTED = 0xFF5B6478.toInt()
const val R_PAPER = 0xFFF7F9FC.toInt()

object WorkService {
    fun start(ctx: Context) {}
    fun stop(ctx: Context) {}
    fun update(ctx: Context, text: String, progress: Float) {}
}

object RecordService { val instance: Any? = null }
