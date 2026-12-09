package com.youversion.platform.core.api

import io.ktor.http.URLDecodeException
import io.ktor.http.decodeURLPart

/** Path of the beta Audio Bible routes. The log redaction marker is this path plus a slash. */
internal const val AUDIO_BIBLES_PATH = "/v1-beta/audio-bibles"

private const val AUDIO_BIBLES_MARKER = "$AUDIO_BIBLES_PATH/"
private const val REDACTED_SEGMENT = "%5Bredacted%5D"

/**
 * A decoded id shorter than this stays in the rest of the line. Replacing it everywhere would also
 * remove a bible id, a host label, or the word `index` when the recording id happens to match.
 */
private const val MINIMUM_ECHO_LENGTH = 8

/**
 * Removes each Audio Bible recording id from an HTTP client log line.
 *
 * The id is the first path segment after [AUDIO_BIBLES_PATH]. That segment is always replaced, including
 * when it is short. A catalog URL has no segment, so its query stays. A decoded copy is removed from the
 * rest of the line only when it is at least [MINIMUM_ECHO_LENGTH] characters. A segment that cannot be
 * percent-decoded is still replaced, and the logger does not throw.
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
    return echoes.distinct().fold(redacted.toString()) { current, echo ->
        current.replace(echo, "[redacted]")
    }
}
