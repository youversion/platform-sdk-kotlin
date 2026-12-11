package com.youversion.platform.core.api

import io.ktor.http.URLDecodeException
import io.ktor.http.decodeURLPart

/** Path of the beta Audio Bible routes. The log redaction marker is this path plus a slash. */
internal const val AUDIO_BIBLES_PATH = "/v1-beta/audio-bibles"

private const val AUDIO_BIBLES_MARKER = "$AUDIO_BIBLES_PATH/"
private const val REDACTED_SEGMENT = "%5Bredacted%5D"
private const val REDACTED_ECHO = "[redacted]"
private val REDACTION_MARKERS = listOf(REDACTED_SEGMENT, REDACTED_ECHO)
private const val MINIMUM_ECHO_LENGTH = 8

/**
 * Removes each Audio Bible recording id from an HTTP client log line.
 *
 * The id is the first path segment after [AUDIO_BIBLES_PATH]. That segment is always replaced, including
 * when it is short. A catalog URL has no segment, so its query stays. In the rest of the line, the raw segment
 * and, when it can be percent-decoded, its decoded form are each replaced with `[redacted]` when it is at least
 * [MINIMUM_ECHO_LENGTH] characters. A segment that cannot be percent-decoded is still replaced, and the logger
 * does not throw. Redaction markers already in the line stay intact.
 */
internal fun redactAudioBibleRecordingIds(message: String): String {
    val echoes = mutableListOf<String>()
    val redacted = StringBuilder()
    var cursor = 0
    while (cursor < message.length) {
        val markerAt = message.indexOf(AUDIO_BIBLES_MARKER, cursor)
        if (markerAt < 0) {
            redacted.append(message, cursor, message.length)
            break
        }
        val segmentStart = markerAt + AUDIO_BIBLES_MARKER.length
        redacted.append(message, cursor, segmentStart)
        var segmentEnd = segmentStart
        while (segmentEnd < message.length) {
            val character = message[segmentEnd]
            if (character == '/' || character == '?' || character == '#' || character.isWhitespace()) break
            segmentEnd++
        }
        val segment = message.substring(segmentStart, segmentEnd)
        if (segment.isEmpty() || segment == REDACTED_SEGMENT) {
            cursor = segmentStart
            continue
        }
        val decoded =
            try {
                segment.decodeURLPart()
            } catch (_: URLDecodeException) {
                null
            }
        if (segment.length >= MINIMUM_ECHO_LENGTH) echoes += segment
        if (decoded != null && decoded.length >= MINIMUM_ECHO_LENGTH && decoded != segment) echoes += decoded
        redacted.append(REDACTED_SEGMENT)
        cursor = segmentEnd
    }
    return redacted.toString().replaceEchoes(echoes)
}

private fun String.replaceEchoes(echoes: List<String>): String {
    if (echoes.isEmpty()) return this
    val longestFirst = echoes.distinct().sortedByDescending { it.length }
    val replaced = StringBuilder()
    var cursor = 0
    while (cursor < length) {
        val echo = longestFirst.firstOrNull { startsWith(it, cursor) }
        val marker = REDACTION_MARKERS.firstOrNull { startsWith(it, cursor) }
        when {
            marker != null && (echo == null || marker.length >= echo.length) -> {
                replaced.append(marker)
                cursor += marker.length
            }

            echo != null -> {
                replaced.append(REDACTED_ECHO)
                cursor += echo.length
            }

            else -> {
                replaced.append(this[cursor])
                cursor++
            }
        }
    }
    return replaced.toString()
}
