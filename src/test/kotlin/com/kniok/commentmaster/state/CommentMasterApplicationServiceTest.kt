package com.kniok.commentmaster.state

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CommentMasterApplicationServiceTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `documents share global progress by doc id`() {
        val service = service()
        service.updatePaginationSettings(maxLinesPerPage = 10, maxCharsPerLine = 80)
        val document = service.importTxt("book.txt", (1..35).joinToString("\n") { "line $it" })

        service.upsertBlock("block-1", document.docId, "file://one.kt", "project", "/tmp/project")
        service.upsertBlock("block-2", document.docId, "file://two.kt", "project", "/tmp/project")
        service.setProgress(document.docId, 20)

        assertEquals(20, service.getProgress(document.docId))
        assertEquals(listOf("block-1", "block-2"), service.blocksFor(document.docId).map { it.blockId })
    }

    @Test
    fun `deleting document removes cache progress and references`() {
        val service = service()
        val document = service.importTxt("book.txt", "one\ntwo")
        val contentPath = tempDir.resolve(document.contentFileName)

        service.upsertBlock("block-1", document.docId, "file://one.kt", "project", "/tmp/project")
        service.setProgress(document.docId, 1)
        assertTrue(Files.exists(contentPath))

        service.deleteDocument(document.docId)

        assertNull(service.findDocument(document.docId))
        assertEquals(emptyList(), service.blocksFor(document.docId))
        assertEquals(0, service.documents().size)
        assertFalse(Files.exists(contentPath))
    }

    @Test
    fun `importing and replacing documents refreshes title metadata`() {
        val service = service()
        val document = service.importTxt("book.txt", "《旧书》\n第一章 开始\n正文")

        assertEquals("旧书", document.title)
        assertEquals(listOf("第一章 开始"), document.chapters.map { it.title })
        assertEquals(3, document.lineCount)
        assertEquals(emptyList(), document.lines)
        assertEquals("《旧书》\n第一章 开始\n正文", storedText(document))

        service.replaceDocument(document.docId, "book.txt", "书名：新书\n序章\n正文")

        val replaced = service.findDocument(document.docId)
        assertEquals("新书", replaced?.title)
        assertEquals(listOf("序章"), replaced?.chapters?.map { it.title })
        assertEquals(emptyList<String>(), replaced?.lines.orEmpty())
        assertEquals("书名：新书\n序章\n正文", replaced?.let { storedText(it) })
    }

    @Test
    fun `changing custom chapter regex refreshes cached documents`() {
        val service = service()
        val document = service.importTxt("book.txt", "《书》\n## 自定义章节\n正文")

        assertEquals(emptyList(), document.chapters.map { it.title })

        service.updatePaginationSettings(
            maxLinesPerPage = 20,
            maxCharsPerLine = 80,
            showTitleBar = true,
            chapterTitleRegex = """^##\s+(?<title>.+)$""",
        )

        assertEquals(listOf("自定义章节"), service.findDocument(document.docId)?.chapters?.map { it.title })
    }

    @Test
    fun `chapter jump offset uses soft wrapped lines and clamps near document end`() {
        val service = service()
        service.updatePaginationSettings(maxLinesPerPage = 3, maxCharsPerLine = 10)
        val document = service.importTxt(
            "book.txt",
            listOf(
                "《书》",
                "第一章 开始",
                "abcdefghijABCDEFGHIJ",
                "第二章 继续",
                "tail",
            ).joinToString("\n"),
        )

        assertEquals(4, service.renderedLineOffsetForOriginalLine(document, 3))
        assertEquals(3, service.progressOffsetForOriginalLine(document, 3))
        assertEquals(3, service.progressOffsetForOriginalLine(document, 999))
    }

    @Test
    fun `invalid custom chapter regex does not update settings`() {
        val service = service()

        assertFailsWith<IllegalArgumentException> {
            service.updatePaginationSettings(
                maxLinesPerPage = 10,
                maxCharsPerLine = 70,
                showTitleBar = false,
                chapterTitleRegex = "(",
            )
        }

        val settings = service.paginationSettings()
        assertEquals(20, settings.maxLinesPerPage)
        assertEquals(80, settings.maxCharsPerLine)
        assertEquals(true, settings.autoPageEnabled)
        assertEquals(30, settings.autoPageIntervalSeconds)
        assertEquals(true, settings.showTitleBar)
        assertEquals(true, settings.showFileNameLine)
        assertEquals(true, settings.showStartMarker)
        assertEquals(true, settings.showContentMarker)
        assertEquals(true, settings.showEndMarker)
        assertEquals("", settings.chapterTitleRegex)
        assertEquals("", settings.bossKeyTemplate)
    }

    @Test
    fun `auto page interval is clamped into supported range`() {
        val service = service()

        service.updatePaginationSettings(
            maxLinesPerPage = 20,
            maxCharsPerLine = 80,
            autoPageIntervalSeconds = 0,
            showTitleBar = true,
            showFileNameLine = true,
            showStartMarker = true,
            showContentMarker = true,
            showEndMarker = true,
            chapterTitleRegex = "",
        )
        assertEquals(1, service.paginationSettings().autoPageIntervalSeconds)

        service.updatePaginationSettings(
            maxLinesPerPage = 20,
            maxCharsPerLine = 80,
            autoPageIntervalSeconds = 9999,
            showTitleBar = true,
            showFileNameLine = true,
            showStartMarker = true,
            showContentMarker = true,
            showEndMarker = true,
            chapterTitleRegex = "",
        )
        assertEquals(3600, service.paginationSettings().autoPageIntervalSeconds)
    }

    @Test
    fun `auto page and boss key settings are stored and normalized`() {
        val service = service()

        service.updatePaginationSettings(
            maxLinesPerPage = 20,
            maxCharsPerLine = 80,
            autoPageEnabled = false,
            autoPageIntervalSeconds = 15,
            showTitleBar = true,
            showFileNameLine = true,
            showStartMarker = true,
            showContentMarker = true,
            showEndMarker = true,
            chapterTitleRegex = "",
            bossKeyTemplate = "busy\r\nworking",
        )

        val settings = service.paginationSettings()
        assertEquals(false, settings.autoPageEnabled)
        assertEquals(15, settings.autoPageIntervalSeconds)
        assertEquals("busy\nworking", settings.bossKeyTemplate)
    }

    @Test
    fun `editing document title keeps content chapters and progress`() {
        val service = service()
        service.updatePaginationSettings(maxLinesPerPage = 2, maxCharsPerLine = 80)
        val rawText = "《旧书》\n第一章 开始\n正文一\n正文二\n正文三"
        val document = service.importTxt("book.txt", rawText)
        service.setProgress(document.docId, 2)

        service.updateDocumentTitle(document.docId, "手动书名")

        val updated = service.findDocument(document.docId)
        assertEquals("手动书名", updated?.title)
        assertEquals("book.txt", updated?.fileName)
        assertEquals(listOf("第一章 开始"), updated?.chapters?.map { it.title })
        assertEquals(2, service.getProgress(document.docId))
        assertEquals(rawText, updated?.let { storedText(it) })
    }

    @Test
    fun `loading legacy documents fills missing title metadata`() {
        val service = service()
        val state = CommentMasterApplicationState().apply {
            documents.add(
                TxtDocumentState().apply {
                    docId = "txt-old"
                    fileName = "old.txt"
                    contentHash = "old"
                    lines = mutableListOf("《老书》", "第一章 开始", "正文")
                },
            )
        }

        service.loadState(state)

        val document = service.findDocument("txt-old")
        assertEquals("老书", document?.title)
        assertEquals(listOf("第一章 开始"), document?.chapters?.map { it.title })
        assertEquals(3, document?.lineCount)
        assertEquals(emptyList<String>(), document?.lines.orEmpty())
        assertEquals("《老书》\n第一章 开始\n正文", document?.let { storedText(it) })
    }

    @Test
    fun `legacy migration imports progress once without overwriting existing cache`() {
        val service = service()
        service.updatePaginationSettings(maxLinesPerPage = 10, maxCharsPerLine = 80)
        val legacyState = CommentMasterState().apply {
            documents.add(
                TxtDocumentState().apply {
                    docId = "txt-legacy"
                    fileName = "legacy.txt"
                    contentHash = "old"
                    lines = (1..35).map { "old $it" }.toMutableList()
                },
            )
            progresses.add(
                TxtProgressState().apply {
                    docId = "txt-legacy"
                    currentLineOffset = 20
                },
            )
        }

        service.migrateLegacyProjectState("project", "/tmp/project", legacyState)
        assertEquals(20, service.getProgress("txt-legacy"))

        service.replaceDocument("txt-legacy", "legacy.txt", "new")
        service.setProgress("txt-legacy", 0)
        service.migrateLegacyProjectState("project", "/tmp/project", legacyState)

        val migrated = service.findDocument("txt-legacy")
        assertEquals(emptyList<String>(), migrated?.lines.orEmpty())
        assertEquals(listOf("new"), migrated?.let { service.renderedLines(it) })
        assertEquals("new", migrated?.let { storedText(it) })
        assertEquals(0, service.getProgress("txt-legacy"))
    }

    @Test
    fun `cached rendered line count is only used for the current wrapping setting`() {
        val service = service()
        service.updatePaginationSettings(maxLinesPerPage = 2, maxCharsPerLine = 10)
        val document = service.importTxt("book.txt", "abcdefghijkl")

        assertEquals(2, service.cachedRenderedLineCount(document))

        service.updatePaginationSettings(maxLinesPerPage = 2, maxCharsPerLine = 20)

        assertNull(service.cachedRenderedLineCount(document))
        assertEquals(1, service.renderedLineCount(document))
        assertEquals(1, service.cachedRenderedLineCount(document))
    }

    private fun service(): CommentMasterApplicationService =
        CommentMasterApplicationService(tempDir)

    private fun storedText(document: TxtDocumentState): String =
        Files.readString(tempDir.resolve(document.contentFileName))
}
