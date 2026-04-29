package com.kniok.commentmaster.pager

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class TxtPaginatorTest {
    @Test
    fun `soft wraps lines by configured character count`() {
        val wrapped = TxtPaginator.softWrapLines(
            listOf("", "abcdefghij", "abcdefghijkl", "你好世界和平春夏秋冬山川"),
            10,
        )

        assertEquals(listOf("", "abcdefghij", "abcdefghij", "kl", "你好世界和平春夏秋冬", "山川"), wrapped)
    }

    @Test
    fun `soft wrapping keeps exact boundary lines intact`() {
        val wrapped = TxtPaginator.softWrapLines(listOf("abcdefghij"), 10)

        assertEquals(listOf("abcdefghij"), wrapped)
    }

    @Test
    fun `soft wrapping keeps original line offsets`() {
        val wrapped = TxtPaginator.softWrapLineMappings(
            listOf("", "abcdefghij", "abcdefghijkl"),
            10,
        )

        assertEquals(listOf("", "abcdefghij", "abcdefghij", "kl"), wrapped.map { it.text })
        assertEquals(listOf(0, 1, 2, 2), wrapped.map { it.originalLineOffset })
    }

    @Test
    fun `maps original chapter lines to wrapped line offsets`() {
        val lines = listOf(
            "",
            "abcdefghijABCDEFGHIJ",
            "chapter",
            "tail",
        )

        assertEquals(0, TxtPaginator.wrappedLineOffsetForOriginalLine(lines, 0, 10))
        assertEquals(1, TxtPaginator.wrappedLineOffsetForOriginalLine(lines, 1, 10))
        assertEquals(3, TxtPaginator.wrappedLineOffsetForOriginalLine(lines, 2, 10))
        assertEquals(4, TxtPaginator.wrappedLineOffsetForOriginalLine(lines, 999, 10))
    }

    @Test
    fun `slices a page from a soft wrap index without materializing all wrapped lines`() {
        val lines = listOf(
            "",
            "abcdefghijABCDEFGHIJ",
            "chapter",
            "tail",
        )
        val index = TxtPaginator.softWrapIndex(lines, 10)
        val page = TxtPaginator.page(lines, index, requestedStartLineOffset = 1, pageSize = 3)

        assertEquals(5, page.wrappedLineCount)
        assertEquals(1, page.window.startLineOffset)
        assertEquals(listOf("abcdefghij", "ABCDEFGHIJ", "chapter"), page.lines.map { it.text })
        assertEquals(listOf(1, 1, 2), page.lines.map { it.originalLineOffset })
    }

    @Test
    fun `turns pages by visible page size`() {
        val lines = (1..45).map { "line $it" }

        assertEquals(20, TxtPaginator.turn(lines, 0, 20, PageDirection.NEXT))
        assertEquals(40, TxtPaginator.turn(lines, 20, 20, PageDirection.NEXT))
        assertEquals(40, TxtPaginator.turn(lines, 40, 20, PageDirection.NEXT))
        assertEquals(20, TxtPaginator.turn(lines, 40, 20, PageDirection.PREVIOUS))
    }

    @Test
    fun `clamps progress to the last page start`() {
        val window = TxtPaginator.window((1..45).map { "$it" }, 999, 20)

        assertEquals(40, window.startLineOffset)
        assertEquals(3, window.pageNumber)
        assertEquals(3, window.totalPages)
    }
}
