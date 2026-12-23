package com.spendobserver.ui.backup

import java.io.ByteArrayOutputStream
import java.io.InputStream

/** The stream's text (UTF-8), or null once it turns out longer than [maxBytes]; the rest is then left unread. */
internal fun InputStream.readTextUpTo(maxBytes: Int): String? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        val count = read(buffer)
        if (count < 0) return out.toByteArray().decodeToString()
        if (out.size() + count > maxBytes) return null
        out.write(buffer, 0, count)
    }
}
