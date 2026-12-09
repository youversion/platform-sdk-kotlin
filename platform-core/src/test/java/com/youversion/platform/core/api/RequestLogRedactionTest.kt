package com.youversion.platform.core.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RequestLogRedactionTest {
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
}
