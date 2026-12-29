package com.pulsetv.youtube

import com.pulsetv.youtube.data.api.YouTubeInnerTubeParser
import com.pulsetv.youtube.data.stream.YouTubeStreamResolver
import com.pulsetv.youtube.data.update.AppUpdater
import com.pulsetv.youtube.domain.model.formatDuration
import com.pulsetv.youtube.domain.model.parseDurationSeconds
import com.pulsetv.youtube.ui.auth.extractYouTubeSession
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeParserTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun extractVideosNoShorts_stripsReelShelvesAndShortsItems() {
        val sample = """
            {
              "contents": [
                {
                  "reelShelfRenderer": {
                    "items": [
                      {
                        "videoRenderer": {
                          "videoId": "SHORT123456",
                          "title": { "runs": [{ "text": "Short Inside Reel" }] }
                        }
                      }
                    ]
                  }
                },
                {
                  "videoRenderer": {
                    "videoId": "SHRTURL1234",
                    "title": { "runs": [{ "text": "Vertical clip" }] },
                    "navigationEndpoint": {
                      "commandMetadata": { "webCommandMetadata": { "url": "/shorts/SHRTURL1234" } }
                    }
                  }
                },
                {
                  "videoRenderer": {
                    "videoId": "dQw4w9WgXcQ",
                    "title": { "runs": [{ "text": "Full 4K Documentary" }] },
                    "ownerText": { "runs": [{ "text": "Cinema Channel" }] },
                    "lengthText": { "simpleText": "24:15" },
                    "shortViewCountText": { "simpleText": "1.2M views" }
                  }
                }
              ]
            }
        """.trimIndent()

        val videos = YouTubeInnerTubeParser.extractVideosNoShorts(json.parseToJsonElement(sample))
        assertEquals(1, videos.size)
        assertEquals("dQw4w9WgXcQ", videos[0].id)
        assertEquals("Full 4K Documentary", videos[0].title)
        assertEquals("Cinema Channel", videos[0].channelName)
        assertEquals(1455L, videos[0].durationSeconds)
    }

    @Test
    fun extractYouTubeSession_requiresSapisidAndSid() {
        val valid = "PREF=tz=Europe.Moscow; SID=abc123456; SAPISID=xyz9876543210/A123; HSID=foo"
        val session = extractYouTubeSession(valid)
        assertNotNull(session)
        assertEquals("xyz9876543210/A123", session?.sapisid)

        assertNull(extractYouTubeSession("PREF=tz=Europe.Moscow"))
        assertNull(extractYouTubeSession(""))
    }

    @Test
    fun durationAndVideoIdHelpers_workCorrectly() {
        assertEquals(1455L, parseDurationSeconds("24:15"))
        assertEquals(3661L, parseDurationSeconds("1:01:01"))
        assertEquals("1:01:01", formatDuration(3661L))
        assertEquals("dQw4w9WgXcQ", YouTubeStreamResolver.extractVideoIdFromUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=10"))
        assertNull(YouTubeStreamResolver.extractVideoIdFromUrl("https://www.youtube.com/shorts/abcdefghijk"))
        assertTrue(AppUpdater.isNewerVersion("v1.1.0", "1.0.0"))
        assertFalse(AppUpdater.isNewerVersion("v1.0.0", "1.0.0"))
    }
}
