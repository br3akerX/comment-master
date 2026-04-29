package com.kniok.commentmaster.comment

import com.kniok.commentmaster.state.TxtDocumentState
import com.kniok.commentmaster.state.TxtChapterState
import com.kniok.commentmaster.state.TxtPaginationSettings
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CommentBlockParserTest {
    @Test
    fun `parses rendered block comment metadata`() {
        val document = TxtDocumentState().apply {
            docId = "txt-abc"
            fileName = "book.txt"
            title = "Book"
            lines = mutableListOf("one", "two", "three")
        }
        val rendered = CommentBlockRenderer.render(
            syntax = CommentSyntax.Block("/*", "*/"),
            document = document,
            blockId = "block-1",
            requestedLineOffset = 0,
            maxLinesPerPage = 2,
            maxCharsPerLine = 80,
        )

        val block = CommentBlockParser.findAt(rendered.text, rendered.text.indexOf("one"))

        assertNotNull(block)
        assertEquals("txt-abc", block.docId)
        assertEquals("block-1", block.blockId)
        assertEquals(1, block.pageNumber)
        assertEquals(2, block.totalPages)
        assertEquals(0, block.lineOffset)
    }

    @Test
    fun `renders title bar with current chapter and remains parseable`() {
        val document = TxtDocumentState().apply {
            docId = "txt-abc"
            fileName = "book.txt"
            title = "星河旧梦"
            lines = mutableListOf("《星河旧梦》", "第一章 初遇", "正文")
            chapters = mutableListOf(
                TxtChapterState().apply {
                    title = "第一章 初遇"
                    lineOffset = 1
                },
            )
        }

        val rendered = CommentBlockRenderer.render(
            syntax = CommentSyntax.Line("//"),
            document = document,
            blockId = "block-1",
            requestedLineOffset = 1,
            maxLinesPerPage = 2,
            maxCharsPerLine = 80,
        )

        assertTrue(rendered.text.contains("// 星河旧梦 > 第一章 初遇 1/2"))
        assertNotNull(CommentBlockParser.findAt(rendered.text, rendered.text.indexOf("正文")))
    }

    @Test
    fun `renders auto paging status in title bar`() {
        val document = TxtDocumentState().apply {
            docId = "txt-abc"
            fileName = "book.txt"
            title = "星河旧梦"
            lines = mutableListOf("one", "two")
        }

        val inactive = CommentBlockRenderer.render(
            syntax = CommentSyntax.Line("//"),
            document = document,
            blockId = "block-1",
            requestedLineOffset = 0,
            settings = renderSettings(),
            autoPagingActive = false,
        )
        val active = CommentBlockRenderer.render(
            syntax = CommentSyntax.Line("//"),
            document = document,
            blockId = "block-1",
            requestedLineOffset = 0,
            settings = renderSettings(),
            autoPagingActive = true,
        )

        assertTrue(inactive.text.contains("星河旧梦 1/1 [auto:off]"))
        assertTrue(active.text.contains("星河旧梦 1/1 [auto:on]"))
    }

    @Test
    fun `omits title bar when disabled`() {
        val document = TxtDocumentState().apply {
            docId = "txt-abc"
            fileName = "book.txt"
            title = "星河旧梦"
            lines = mutableListOf("one", "two")
        }

        val rendered = CommentBlockRenderer.render(
            syntax = CommentSyntax.Line("//"),
            document = document,
            blockId = "block-1",
            requestedLineOffset = 0,
            maxLinesPerPage = 2,
            maxCharsPerLine = 80,
            showTitleBar = false,
        )

        assertFalse(rendered.text.contains("星河旧梦 1/1"))
    }

    @Test
    fun `omits file name line when disabled`() {
        val document = TxtDocumentState().apply {
            docId = "txt-abc"
            fileName = "book.txt"
            title = "Book"
            lines = mutableListOf("one", "two")
        }

        val rendered = CommentBlockRenderer.render(
            syntax = CommentSyntax.Line("//"),
            document = document,
            blockId = "block-1",
            requestedLineOffset = 0,
            settings = renderSettings(showFileNameLine = false),
        )

        assertFalse(rendered.text.contains("file=book.txt"))
        assertNotNull(CommentBlockParser.findAt(rendered.text, rendered.text.indexOf("one")))
    }

    @Test
    fun `hidden marker labels remain parseable`() {
        val document = TxtDocumentState().apply {
            docId = "txt-abc"
            fileName = "book.txt"
            title = "Book"
            lines = mutableListOf("one", "two", "three")
        }

        val rendered = CommentBlockRenderer.render(
            syntax = CommentSyntax.Block("/*", "*/"),
            document = document,
            blockId = "block-1",
            requestedLineOffset = 0,
            settings = renderSettings(
                showStartMarker = false,
                showContentMarker = false,
                showEndMarker = false,
            ),
        )
        val block = CommentBlockParser.findAt(rendered.text, rendered.text.indexOf("two"))

        assertFalse(rendered.text.contains(CommentBlockParser.START_MARKER))
        assertFalse(rendered.text.contains(CommentBlockParser.CONTENT_MARKER))
        assertFalse(rendered.text.contains(CommentBlockParser.END_MARKER))
        assertNotNull(block)
        assertEquals("txt-abc", block.docId)
        assertEquals("block-1", block.blockId)
        assertEquals(listOf("block-1"), CommentBlockParser.findAll(rendered.text).map { it.blockId })
    }

    @Test
    fun `uses original line offsets to choose chapter after soft wrapping`() {
        val document = TxtDocumentState().apply {
            docId = "txt-abc"
            fileName = "book.txt"
            title = "书"
            lines = mutableListOf("《书》", "第一章 开始", "abcdefghijABCDEFGHIJ", "第二章 继续", "tail")
            chapters = mutableListOf(
                TxtChapterState().apply {
                    title = "第一章 开始"
                    lineOffset = 1
                },
                TxtChapterState().apply {
                    title = "第二章 继续"
                    lineOffset = 3
                },
            )
        }

        val rendered = CommentBlockRenderer.render(
            syntax = CommentSyntax.Block("/*", "*/"),
            document = document,
            blockId = "block-1",
            requestedLineOffset = 3,
            maxLinesPerPage = 3,
            maxCharsPerLine = 10,
        )

        assertTrue(rendered.text.contains(" * 书 > 第一章 开始 2/2"))
    }

    @Test
    fun `finds multiple managed comment blocks`() {
        val text = """
            // COMMENT_MASTER_START docId=txt-a blockId=block-a page=1/1 offset=0
            // COMMENT_MASTER_CONTENT
            // A
            // COMMENT_MASTER_END
            val x = 1
            // COMMENT_MASTER_START docId=txt-b blockId=block-b page=1/1 offset=0
            // COMMENT_MASTER_CONTENT
            // B
            // COMMENT_MASTER_END
        """.trimIndent()

        val blocks = CommentBlockParser.findAll(text)

        assertEquals(listOf("block-a", "block-b"), blocks.map { it.blockId })
    }

    @Test
    fun `parses legacy txt comment pager markers`() {
        val text = """
            // TXT_COMMENT_PAGER_START docId=txt-a blockId=block-a page=1/1 offset=0
            // TXT_COMMENT_PAGER_CONTENT
            // A
            // TXT_COMMENT_PAGER_END
        """.trimIndent()

        val block = CommentBlockParser.findAt(text, text.indexOf("A"))

        assertNotNull(block)
        assertEquals("txt-a", block.docId)
        assertEquals("block-a", block.blockId)
    }

    private fun renderSettings(
        showTitleBar: Boolean = true,
        showFileNameLine: Boolean = true,
        showStartMarker: Boolean = true,
        showContentMarker: Boolean = true,
        showEndMarker: Boolean = true,
    ): TxtPaginationSettings =
        TxtPaginationSettings(
            maxLinesPerPage = 2,
            maxCharsPerLine = 80,
            autoPageIntervalSeconds = 30,
            showTitleBar = showTitleBar,
            showFileNameLine = showFileNameLine,
            showStartMarker = showStartMarker,
            showContentMarker = showContentMarker,
            showEndMarker = showEndMarker,
            chapterTitleRegex = "",
        )
}
