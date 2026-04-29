package com.kniok.commentmaster.state

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TxtTitleDetectorTest {
    @Test
    fun `detects book title from explicit lines and short title lines`() {
        assertEquals(
            "星河旧梦",
            TxtTitleDetector.detect("fallback.txt", listOf("《星河旧梦》", "作者：某人")).title,
        )
        assertEquals(
            "风雪夜归人",
            TxtTitleDetector.detect("fallback.txt", listOf("书名：风雪夜归人", "正文")).title,
        )
        assertEquals(
            "孤城",
            TxtTitleDetector.detect("fallback.txt", listOf("", "孤城", "第一章 开始")).title,
        )
    }

    @Test
    fun `falls back to file name when no reliable book title exists`() {
        val detection = TxtTitleDetector.detect(
            fileName = "fallback-title.txt",
            lines = listOf("这是一句普通正文。", "它不是标题。"),
        )

        assertEquals("fallback-title", detection.title)
    }

    @Test
    fun `detects built in chapter title forms`() {
        val detection = TxtTitleDetector.detect(
            fileName = "book.txt",
            lines = listOf(
                "《书》",
                "序章",
                "正文",
                "第一章 初遇",
                "第2卷 风起",
                "番外：后来",
                "Chapter 3 The Road",
            ),
        )

        assertEquals(
            listOf("序章", "第一章 初遇", "第2卷 风起", "番外：后来", "Chapter 3 The Road"),
            detection.chapters.map { it.title },
        )
        assertEquals(listOf(1, 3, 4, 5, 6), detection.chapters.map { it.lineOffset })
    }

    @Test
    fun `custom chapter regex takes priority and extracts named group first`() {
        val detection = TxtTitleDetector.detect(
            fileName = "book.txt",
            lines = listOf("《书》", "第1章 内置前缀", "正文"),
            chapterTitleRegex = """^第\d+章\s+(?<title>.+)$""",
        )

        assertEquals(listOf("内置前缀"), detection.chapters.map { it.title })
    }

    @Test
    fun `custom chapter regex falls back to first group then whole match`() {
        val firstGroup = TxtTitleDetector.detect(
            fileName = "book.txt",
            lines = listOf("## 第一回 雪夜"),
            chapterTitleRegex = """^##\s+(.+)$""",
        )
        val wholeMatch = TxtTitleDetector.detect(
            fileName = "book.txt",
            lines = listOf("@@@ 幕间"),
            chapterTitleRegex = """^@@@\s+幕间$""",
        )

        assertEquals(listOf("第一回 雪夜"), firstGroup.chapters.map { it.title })
        assertEquals(listOf("@@@ 幕间"), wholeMatch.chapters.map { it.title })
    }

    @Test
    fun `invalid custom chapter regex is rejected`() {
        assertFailsWith<IllegalArgumentException> {
            TxtTitleDetector.validateChapterTitleRegex("(")
        }
    }
}
