package com.linkdrop.app.domain.extractor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class InstagramExtractorClientTest {

    private val client = InstagramExtractorClient()

    @Test
    fun decodesShortcodeToNumericMediaId() {
        // Known Instagram shortcode vector verified against yt-dlp _id_to_pk
        assertEquals("1326872739483275369", InstagramExtractorClient.shortcodeToMediaId("BJp_7n7DNBp"))
        assertEquals("1234", InstagramExtractorClient.shortcodeToMediaId("TS"))
    }

    @Test
    fun extractsLsdTokenFromEqmcOrScriptFallback() {
        val eqmcHtml = """<script id="__eqmc" type="application/json">{"l":"AVqbxe3J_YA"}</script>"""
        assertEquals("AVqbxe3J_YA", client.extractLsdToken(eqmcHtml))

        val lsdHtml = """["LSD",[],{"token":"XYZ_TOKEN_123"},323]"""
        assertEquals("XYZ_TOKEN_123", client.extractLsdToken(lsdHtml))
    }

    @Test
    fun parsesLoggedOutPolarisGraphQlResponse() {
        val json = """
            {
              "data": {
                "xig_polaris_media": {
                  "if_not_gated_logged_out": {
                    "video_duration": 18.7,
                    "user": { "username": "creator_name" },
                    "caption": { "text": "Awesome public Reel" },
                    "image_versions2": {
                      "candidates": [{ "url": "https://scontent.cdninstagram.com/thumb.jpg" }]
                    },
                    "video_versions": [
                      { "width": 576, "height": 1024, "url": "https://scontent.cdninstagram.com/low.mp4" },
                      { "width": 1080, "height": 1920, "url": "https://scontent.cdninstagram.com/hd.mp4" }
                    ]
                  }
                }
              }
            }
        """.trimIndent()

        val meta = client.parseGraphQlMedia(
            rawJson = json,
            originalUrl = "https://www.instagram.com/reel/AbC123/",
            canonicalUrl = "https://www.instagram.com/reel/AbC123/",
            shortcode = "AbC123"
        )
        assertNotNull(meta)
        assertEquals("Awesome public Reel", meta!!.title)
        assertEquals("creator_name", meta.uploader)
        assertEquals(18L, meta.durationSeconds)
        assertEquals("https://scontent.cdninstagram.com/hd.mp4", meta.formats.first().directUrl)
        assertEquals("1920p MP4", meta.formats.first().label)
    }

    @Test
    fun parsesEmbeddedDataSjsPayload() {
        val html = """
            <html><head></head><body>
            <script type="application/json" data-sjs>{"require":[["RelayPrefetchedStreamCache","next",[],[{"__bbox":{"result":{"data":{"xig_polaris_media":{"if_not_gated_logged_out":{"video_versions":[{"width":720,"height":1280,"url":"https://scontent.cdninstagram.com/sjs.mp4"}]}}}}}}]]]}</script>
            </body></html>
        """.trimIndent()

        val meta = client.parseSjsPage(
            html = html,
            originalUrl = "https://www.instagram.com/reel/AbC123/",
            canonicalUrl = "https://www.instagram.com/reel/AbC123/",
            shortcode = "AbC123"
        )
        assertNotNull(meta)
        assertEquals("https://scontent.cdninstagram.com/sjs.mp4", meta!!.formats.first().directUrl)
    }

    @Test
    fun handlesJsonNullFieldsAndDashDurationWithoutCrashing() {
        val json = """
            {
              "data": {
                "xig_polaris_media": {
                  "pk": "4055281608086863707",
                  "if_not_gated_logged_out": {
                    "video_duration": null,
                    "video_dash_manifest": "<MPD mediaPresentationDuration=\"PT1M12.5S\"></MPD>",
                    "user": { "username": "picklesquad320" },
                    "owner": null,
                    "caption": null,
                    "image_versions2": null,
                    "display_uri": "https://scontent.cdninstagram.com/poster.jpg",
                    "video_versions": [
                      { "type": 101, "url": "https://scontent.cdninstagram.com/reel101.mp4" }
                    ]
                  }
                }
              }
            }
        """.trimIndent()

        val meta = client.parseGraphQlMedia(
            rawJson = json,
            originalUrl = "https://www.instagram.com/reel/DhHQSMCMT9b/",
            canonicalUrl = "https://www.instagram.com/reel/DhHQSMCMT9b/",
            shortcode = "DhHQSMCMT9b"
        )
        assertNotNull(meta)
        assertEquals("Video by picklesquad320", meta!!.title)
        assertEquals("https://scontent.cdninstagram.com/poster.jpg", meta.thumbnailUrl)
        assertEquals(72L, meta.durationSeconds)
        assertEquals("Best MP4", meta.formats.first().label)
        assertEquals("https://scontent.cdninstagram.com/reel101.mp4", meta.formats.first().directUrl)
    }

    @Test
    fun ignoresUnrelatedVideoVersionsWithDifferentMediaId() {
        val html = """
            <html><body>
            <script type="application/json" data-sjs>{"target_id":"999999","user":{"edges":[{"node":{"pk":"111111","video_versions":[{"url":"https://scontent.cdninstagram.com/wrong.mp4"}]}}]},"xig_polaris_media":{"pk":"999999","if_not_gated_logged_out":{"pk":"999999","video_versions":[{"url":"https://scontent.cdninstagram.com/right.mp4"}]}}}</script>
            </body></html>
        """.trimIndent()

        val meta = client.parseSjsPage(
            html = html,
            originalUrl = "https://www.instagram.com/reel/AbC123/",
            canonicalUrl = "https://www.instagram.com/reel/AbC123/",
            shortcode = "AbC123",
            expectedMediaId = "999999"
        )
        assertNotNull(meta)
        assertEquals("https://scontent.cdninstagram.com/right.mp4", meta!!.formats.first().directUrl)
    }

    @Test
    fun parsesCobaltStyleEmbedInitContextJson() {
        val embedHtml = """
            <script>require("Bootloader").handlePayload({});requireLazy(["ServerJS"],function(s){s.handle({"define":[],"require":[["PolarisEmbedSimple","init",[],[{"contextJSON":"{\"gql_data\":{\"shortcode_media\":{\"video_url\":\"https://scontent.cdninstagram.com/embed.mp4\",\"display_url\":\"https://scontent.cdninstagram.com/embed.jpg\",\"owner\":{\"username\":\"embed_user\"},\"edge_media_to_caption\":{\"edges\":[{\"node\":{\"text\":\"Embed Caption\"}}]}}}}"}]],["NavigationMetrics","setPage",[],[]]]});});</script>
        """.trimIndent()

        val webClient = PublicWebExtractorClient()
        val meta = webClient.parseInstagramEmbedInitJson(
            html = embedHtml,
            originalUrl = "https://www.instagram.com/reel/AbC123/",
            shortcode = "AbC123"
        )
        assertNotNull(meta)
        assertEquals("Embed Caption", meta!!.title)
        assertEquals("https://scontent.cdninstagram.com/embed.mp4", meta.formats.first().directUrl)
        assertEquals("https://scontent.cdninstagram.com/embed.jpg", meta.thumbnailUrl)
    }
}
