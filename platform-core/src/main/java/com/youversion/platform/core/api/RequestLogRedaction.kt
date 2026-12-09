package com.youversion.platform.core.api

import io.ktor.http.decodeURLPart

private const val AUDIO_BIBLES_MARKER = "/v1-beta/audio-bibles/"
private const val REDACTED_SEGMENT = "%5Bredacted%5D"

/**
 * Removes each Audio Bible recording id from an HTTP client log line.
 *
 * The id is the first path segment after `/v1-beta/audio-bibles/`. A catalog URL has no such
 * segment, so its query stays. The decoded id is removed as well when the log echoes it.
 */
internal fun redactAudioBibleRecordingIds(message: String): String {
    val secrets = mutableListOf<String>()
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
        secrets += segment
        val decoded = segment.decodeURLPart()
        if (decoded.isNotEmpty() && decoded != segment) secrets += decoded
        redacted.append(REDACTED_SEGMENT)
        cursor = segmentEnd
    }
    return secrets.distinct().fold(redacted.toString()) { current, secret ->
        if (secret == REDACTED_SEGMENT || secret == "[redacted]") current else current.replace(secret, "[redacted]")
    }
}
