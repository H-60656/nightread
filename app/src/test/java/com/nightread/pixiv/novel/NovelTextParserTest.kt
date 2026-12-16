package com.nightread.pixiv.novel

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NovelTextParserTest {

    private fun novel(body: String, images: Map<String, Map<String, String>> = emptyMap()) =
        NovelText(novelId = 7L, text = body, images = images, fetchedAt = 0L)

    @Test
    fun emptyBodyHasNoBlocks() {
        assertEquals(emptyList<ContentBlock>(), NovelTextParser.parse(novel("")))
    }

    @Test
    fun blankOnlyBodyHasNoBlocks() {
        assertEquals(emptyList<ContentBlock>(), NovelTextParser.parse(novel("  \n\t\n ")))
    }

    @Test
    fun newPageSplitsPagesWithASpacer() {
        assertEquals(
            listOf(
                ContentBlock.Text(listOf(TextRun.Plain("一"))),
                ContentBlock.Spacer,
                ContentBlock.Text(listOf(TextRun.Plain("二"))),
            ),
            NovelTextParser.parse(novel("一[newpage]二")),
        )
    }

    @Test
    fun consecutiveBlankLinesCollapseIntoOneSpacer() {
        assertEquals(
            listOf(
                ContentBlock.Text(listOf(TextRun.Plain("一"))),
                ContentBlock.Spacer,
                ContentBlock.Text(listOf(TextRun.Plain("二"))),
            ),
            NovelTextParser.parse(novel("一\n\n\n二")),
        )
    }

    @Test
    fun leadingBlankLinesDoNotProduceASpacer() {
        assertEquals(
            listOf(ContentBlock.Text(listOf(TextRun.Plain("一")))),
            NovelTextParser.parse(novel("\n\n一")),
        )
    }

    @Test
    fun chapterLineBecomesTrimmedHeading() {
        assertEquals(
            listOf(ContentBlock.Heading("第一话")),
            NovelTextParser.parse(novel("[chapter: 第一话 ]")),
        )
    }

    @Test
    fun chapterLineMustSpanTheWholeLine() {
        assertEquals(
            listOf(ContentBlock.Text(listOf(TextRun.Plain("[chapter:第一话] 尾巴")))),
            NovelTextParser.parse(novel("[chapter:第一话] 尾巴")),
        )
    }

    @Test
    fun trailingSpacesAreDropped() {
        assertEquals(
            listOf(ContentBlock.Text(listOf(TextRun.Plain("正文")))),
            NovelTextParser.parse(novel("正文   ")),
        )
    }

    @Test
    fun rubyBecomesRubyRunWithSurroundingPlainRuns() {
        assertEquals(
            listOf(
                ContentBlock.Text(
                    listOf(
                        TextRun.Plain("先"),
                        TextRun.Ruby(base = "漢字", ruby = "かんじ"),
                        TextRun.Plain("后"),
                    ),
                ),
            ),
            NovelTextParser.parse(novel("先[[rb:漢字>かんじ]]后")),
        )
    }

    @Test
    fun inlineImageSplitsTheLineAndResolvesBothUrls() {
        val images = mapOf("p0" to mapOf("large" to "L", "original" to "O"))
        assertEquals(
            listOf(
                ContentBlock.Text(listOf(TextRun.Plain("前"))),
                ContentBlock.Image(id = "p0", url = "L", largeUrl = "O"),
                ContentBlock.Text(listOf(TextRun.Plain("后"))),
            ),
            NovelTextParser.parse(novel("前[uploadedimage:p0]后", images)),
        )
    }

    @Test
    fun imageWithoutKnownUrlsKeepsNulls() {
        assertEquals(
            listOf(ContentBlock.Image(id = "p9", url = null, largeUrl = null)),
            NovelTextParser.parse(novel("[uploadedimage:p9]")),
        )
    }

    @Test
    fun imageUrlPrefersLargeThenMediumThenOriginalThenThumb() {
        val full = mapOf("thumb" to "T", "original" to "O", "medium" to "M", "large" to "L")
        assertEquals("L", novel("", mapOf("a" to full)).imageUrl("a"))
        assertEquals("O", novel("", mapOf("a" to full)).imageUrl("a", preferLarge = true))
        assertEquals("M", novel("", mapOf("a" to full - "large" - "original")).imageUrl("a"))
        assertEquals("T", novel("", mapOf("a" to mapOf("thumb" to "T"))).imageUrl("a"))
        assertNull(novel("", mapOf("a" to full)).imageUrl("missing"))
    }

    @Test
    fun blankUrlsAreSkipped() {
        val images = mapOf("a" to mapOf("large" to "  ", "original" to "O"))
        assertEquals("O", novel("", images).imageUrl("a"))
    }

    @Test
    fun jsonRoundTripKeepsTextAndImages() {
        val original = novel(
            "正文\n[newpage]\n续",
            mapOf("p0" to mapOf("large" to "L", "original" to "O")),
        )
        assertEquals(original, NovelText.fromJson(JSONObject(original.toJson())))
    }

    @Test
    fun fromJsonToleratesMissingFields() {
        val parsed = NovelText.fromJson(JSONObject("{}"))
        assertEquals(0L, parsed.novelId)
        assertEquals("", parsed.text)
        assertTrue(parsed.images.isEmpty())
        assertEquals(0L, parsed.fetchedAt)
    }

    @Test
    fun extractsNovelPayloadAfterMarker() {
        val html = """<script>var meta={"a":1};var novel:{"text":"正文","id":"7"};</script>"""
        val json = NovelTextParser.extractNovelJson(html)
        assertEquals("正文", json?.getString("text"))
    }

    @Test
    fun bracesInsideStringsDoNotEndThePayload() {
        val html = """var novel:{"text":"a}b","id":"7"}"""
        assertEquals("a}b", NovelTextParser.extractNovelJson(html)?.getString("text"))
    }

    @Test
    fun payloadWithoutTextIsRejected() {
        assertNull(NovelTextParser.extractNovelJson("""novel:{"id":"7"}"""))
    }

    @Test
    fun extractsEmbeddedImagesAndStripsSizePrefix() {
        val html = """var d = {"textEmbeddedImages":{"123:p0":{"original":"https://i.pximg.net/o.jpg","1200x1200":"https://i.pximg.net/l.jpg"}}};"""
        val images = NovelTextParser.extractImages(html)
        assertEquals("https://i.pximg.net/l.jpg", images["p0"]?.get("large"))
        assertEquals("https://i.pximg.net/o.jpg", images["p0"]?.get("original"))
    }

    @Test
    fun extractsImagesFromASecondKnownKey() {
        val html = """{"embeddedImages":{"55:p1":"https://i.pximg.net/only.jpg"}}"""
        assertEquals("https://i.pximg.net/only.jpg", NovelTextParser.extractImages(html)["p1"]?.get("original"))
    }

    @Test
    fun htmlWithoutImagesYieldsEmptyMap() {
        assertTrue(NovelTextParser.extractImages("<html>没有图片</html>").isEmpty())
    }
}
