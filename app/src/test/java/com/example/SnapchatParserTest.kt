package com.example

import com.example.data.remote.SnapchatHtmlParser
import com.example.domain.model.AppError
import com.example.util.SnapchatUrlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SnapchatParserTest {

    private val htmlParser = SnapchatHtmlParser()

    @Test
    fun `extracts snapchat url from share sheet text`() {
        val raw = "Check out this video! https://www.snapchat.com/spotlight/W7_EDlXWTBiXAEEniNoMPwAAYc2V2"
        val extracted = SnapchatUrlParser.extractFirstSnapchatUrl(raw)
        assertEquals("https://www.snapchat.com/spotlight/W7_EDlXWTBiXAEEniNoMPwAAYc2V2", extracted)
    }

    @Test
    fun `rejects non snapchat urls`() {
        assertNull(SnapchatUrlParser.extractFirstSnapchatUrl("https://example.com/video.mp4"))
        assertNull(SnapchatUrlParser.extractFirstSnapchatUrl("https://snapchat.com/"))
    }

    @Test
    fun `parses opengraph video metadata`() {
        val html = """
            <html>
              <head>
                <meta property="og:title" content="Sunset Run | Snapchat" />
                <meta property="og:image" content="https://cf-st.sc-cdn.net/thumb.jpg" />
                <meta property="og:video" content="https://cf-st.sc-cdn.net/video.mp4" />
                <meta property="og:video:duration" content="18" />
              </head>
              <body></body>
            </html>
        """.trimIndent()

        val result = htmlParser.parse(html, "https://www.snapchat.com/spotlight/abc")
        assertTrue(result.isSuccess)
        val media = result.getOrThrow()
        assertEquals("Sunset Run", media.title)
        assertEquals("https://cf-st.sc-cdn.net/video.mp4", media.qualityOptions.first().url)
        assertEquals(18, media.durationSeconds)
    }

    @Test
    fun `parses json ld VideoObject`() {
        val html = """
            <html>
              <head>
                <script type="application/ld+json">
                  {
                    "@type": "VideoObject",
                    "name": "City Timelapse",
                    "contentUrl": "https://bolt-gcdn.sc-cdn.net/sample.mp4",
                    "thumbnailUrl": "https://cf-st.sc-cdn.net/poster.jpg",
                    "duration": "PT1M12S",
                    "creator": { "name": "Alex" }
                  }
                </script>
              </head>
              <body></body>
            </html>
        """.trimIndent()

        val result = htmlParser.parse(html, "https://story.snapchat.com/s/alex")
        assertTrue(result.isSuccess)
        val media = result.getOrThrow()
        assertEquals("City Timelapse", media.title)
        assertEquals("Alex", media.creatorName)
        assertEquals(72, media.durationSeconds)
        assertEquals("https://bolt-gcdn.sc-cdn.net/sample.mp4", media.qualityOptions.first().url)
    }

    @Test
    fun `returns PrivateOrUnavailable when no video stream exists`() {
        val html = "<html><head><title>Snapchat</title></head><body>This Story is private</body></html>"
        val result = htmlParser.parse(html, "https://www.snapchat.com/add/privateuser")
        assertTrue(result.isFailure)
        assertEquals(AppError.PrivateOrUnavailable, result.exceptionOrNull())
    }
}
