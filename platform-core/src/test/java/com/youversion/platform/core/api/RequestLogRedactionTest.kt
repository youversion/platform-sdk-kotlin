package com.youversion.platform.core.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RequestLogRedactionTest {
    private val prefix = "REQUEST: https://api.youversion.com/v1-beta/audio-bibles"

    @Test
    fun `test a short recording id is removed from the path and left in the query`() {
        val logged =
            redactAudioBibleRecordingIds(
                "REQUEST: https://api.youversion.com/v1-beta/audio-bibles/111/index?bible_id=111",
            )

        assertTrue(logged.contains("%5Bredacted%5D/index"))
        assertTrue(logged.contains("bible_id=111"))
        assertTrue(logged.contains("api.youversion.com"))
        assertFalse(logged.contains("/111/"))
    }

    @Test
    fun `test a long decoded echo is removed and a malformed segment does not throw`() {
        val logged =
            redactAudioBibleRecordingIds(
                "REQUEST: https://api.youversion.com/v1-beta/audio-bibles/signed%2Fid+.value%252F/index " +
                    "echo=signed/id+.value%2F also https://api.youversion.com/v1-beta/audio-bibles/%GG/index",
            )

        assertTrue(logged.contains("%5Bredacted%5D/index"))
        assertFalse(logged.contains("signed/id+.value%2F"))
        assertFalse(logged.contains("signed%2Fid"))
        assertFalse(logged.contains("%GG"))
    }

    @Test
    fun `test a catalog url and an already redacted segment stay`() {
        val catalog = "REQUEST: https://api.youversion.com/v1-beta/audio-bibles?bible_id=111"
        val redacted = "REQUEST: https://api.youversion.com/v1-beta/audio-bibles/%5Bredacted%5D/index"

        assertEquals(catalog, redactAudioBibleRecordingIds(catalog))
        assertEquals(redacted, redactAudioBibleRecordingIds(redacted))
    }

    @Test
    fun `test recording id stops before query fragment whitespace and end of line`() {
        assertEquals(
            "REQUEST: https://api.youversion.com/v1-beta/audio-bibles/%5Bredacted%5D?bible_id=1",
            redactAudioBibleRecordingIds(
                "REQUEST: https://api.youversion.com/v1-beta/audio-bibles/abc?bible_id=1",
            ),
        )
        assertEquals(
            "REQUEST: https://api.youversion.com/v1-beta/audio-bibles/%5Bredacted%5D#x",
            redactAudioBibleRecordingIds(
                "REQUEST: https://api.youversion.com/v1-beta/audio-bibles/abc#x",
            ),
        )
        assertEquals(
            "REQUEST: https://api.youversion.com/v1-beta/audio-bibles/%5Bredacted%5D METHOD: GET",
            redactAudioBibleRecordingIds(
                "REQUEST: https://api.youversion.com/v1-beta/audio-bibles/abc METHOD: GET",
            ),
        )
        assertEquals(
            "REQUEST: https://api.youversion.com/v1-beta/audio-bibles/%5Bredacted%5D",
            redactAudioBibleRecordingIds(
                "REQUEST: https://api.youversion.com/v1-beta/audio-bibles/abc",
            ),
        )
    }

    @Test
    fun `test empty recording segments stay unchanged and later urls still redact`() {
        val doubleSlash = "REQUEST: https://api.youversion.com/v1-beta/audio-bibles//"
        val trailingSlash = "REQUEST: https://api.youversion.com/v1-beta/audio-bibles/"
        val slashQuery = "REQUEST: https://api.youversion.com/v1-beta/audio-bibles/?bible_id=1"

        assertEquals(doubleSlash, redactAudioBibleRecordingIds(doubleSlash))
        assertEquals(trailingSlash, redactAudioBibleRecordingIds(trailingSlash))
        assertEquals(slashQuery, redactAudioBibleRecordingIds(slashQuery))
        assertEquals(
            "REQUEST: https://api.youversion.com/v1-beta/audio-bibles//v1-beta/audio-bibles/%5Bredacted%5D",
            redactAudioBibleRecordingIds(
                "REQUEST: https://api.youversion.com/v1-beta/audio-bibles//v1-beta/audio-bibles/abc",
            ),
        )
    }

    @Test
    fun `test a recording id inside a redaction marker keeps the markers intact`() {
        assertEquals(
            "$prefix/%5Bredacted%5D/index echo=[redacted] literal [redacted]",
            redactAudioBibleRecordingIds("$prefix/redacted/index echo=redacted literal [redacted]"),
        )
        assertEquals(
            "$prefix/%5Bredacted%5D/index echo=[redacted]",
            redactAudioBibleRecordingIds("$prefix/%255Bredacted%255D/index echo=%255Bredacted%255D"),
        )
        assertEquals(
            "$prefix/%5Bredacted%5D/index echo=[redacted]",
            redactAudioBibleRecordingIds("$prefix/[redacted]secret/index echo=[redacted]secret"),
        )
        listOf("%5Bredacted", "redacted%5D", "[redacted", "redacted]").forEach { id ->
            assertEquals(
                "$prefix/%5Bredacted%5D/index literal [redacted] and $prefix/%5Bredacted%5D",
                redactAudioBibleRecordingIds("$prefix/$id/index literal [redacted] and $prefix/%5Bredacted%5D"),
                id,
            )
        }
    }

    @Test
    fun `test an encoded recording id echoed outside the url is removed`() {
        assertEquals(
            "$prefix/%5Bredacted%5D/index echo=[redacted]",
            redactAudioBibleRecordingIds("$prefix/signed%2Frecording/index echo=signed%2Frecording"),
        )
    }

    @Test
    fun `test a longer echo is removed whole when a shorter echo is its prefix`() {
        assertEquals(
            "$prefix/%5Bredacted%5D/index $prefix/%5Bredacted%5D/index echo=[redacted]",
            redactAudioBibleRecordingIds("$prefix/abcdefgh/index $prefix/abcdefghij/index echo=abcdefghij"),
        )
    }

    @Test
    fun `test an empty line stays empty`() {
        assertEquals("", redactAudioBibleRecordingIds(""))
    }

    @Test
    fun `test an echo of seven characters stays and an echo of eight is removed`() {
        assertEquals(
            "$prefix/%5Bredacted%5D/index echo=1234567",
            redactAudioBibleRecordingIds("$prefix/1234567/index echo=1234567"),
        )
        assertEquals(
            "$prefix/%5Bredacted%5D/index echo=[redacted]",
            redactAudioBibleRecordingIds("$prefix/12345678/index echo=12345678"),
        )
        assertEquals(
            "$prefix/%5Bredacted%5D/index raw=[redacted] decoded=12345/7",
            redactAudioBibleRecordingIds("$prefix/12345%2F7/index raw=12345%2F7 decoded=12345/7"),
        )
    }

    @Test
    fun `test a plain long recording id echoed outside the url is removed`() {
        assertEquals(
            "$prefix/%5Bredacted%5D/books echo=[redacted]",
            redactAudioBibleRecordingIds("$prefix/plainrecording/books echo=plainrecording"),
        )
    }

    @Test
    fun `test a malformed long recording id echoed outside the url is removed`() {
        assertEquals(
            "$prefix/%5Bredacted%5D/index echo=[redacted]",
            redactAudioBibleRecordingIds("$prefix/abcdefgh%/index echo=abcdefgh%"),
        )
    }

    @Test
    fun `test an already redacted url does not stop a later url from being redacted`() {
        assertEquals(
            "$prefix/%5Bredacted%5D/index then $prefix/%5Bredacted%5D/index",
            redactAudioBibleRecordingIds("$prefix/%5Bredacted%5D/index then $prefix/abc/index"),
        )
    }
}
