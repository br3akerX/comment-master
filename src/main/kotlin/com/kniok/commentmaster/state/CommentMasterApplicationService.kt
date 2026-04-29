package com.kniok.commentmaster.state

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.util.xmlb.XmlSerializerUtil
import com.kniok.commentmaster.pager.PageDirection
import com.kniok.commentmaster.pager.SoftWrapIndex
import com.kniok.commentmaster.pager.TxtPaginator
import com.kniok.commentmaster.pager.WrappedPage
import java.nio.file.Path

@State(
    name = "CommentMasterApplicationState",
    storages = [Storage("commentMaster.xml")],
)
class CommentMasterApplicationService : PersistentStateComponent<CommentMasterApplicationState> {
    private var state = CommentMasterApplicationState()
    private val contentStore: TxtDocumentContentStore
    private val lineCache = mutableMapOf<String, List<String>>()
    private val wrapIndexCache = mutableMapOf<WrapIndexCacheKey, SoftWrapIndex>()

    constructor() {
        contentStore = TxtDocumentContentStore.default()
    }

    constructor(contentRoot: Path) {
        contentStore = TxtDocumentContentStore(contentRoot)
    }

    override fun getState(): CommentMasterApplicationState {
        state.documents.forEach { it.lines.clear() }
        return state
    }

    override fun loadState(state: CommentMasterApplicationState) {
        XmlSerializerUtil.copyBean(state, this.state)
        lineCache.clear()
        wrapIndexCache.clear()
        sanitizeState()
    }

    fun paginationSettings(): TxtPaginationSettings =
        TxtPaginationSettings(
            maxLinesPerPage = TxtPaginator.sanitizeMaxLinesPerPage(state.settings.maxLinesPerPage),
            maxCharsPerLine = TxtPaginator.sanitizeMaxCharsPerLine(state.settings.maxCharsPerLine),
            autoPageEnabled = state.settings.autoPageEnabled,
            autoPageIntervalSeconds = sanitizeAutoPageIntervalSeconds(state.settings.autoPageIntervalSeconds),
            showTitleBar = state.settings.showTitleBar,
            showFileNameLine = state.settings.showFileNameLine,
            showStartMarker = state.settings.showStartMarker,
            showContentMarker = state.settings.showContentMarker,
            showEndMarker = state.settings.showEndMarker,
            chapterTitleRegex = state.settings.chapterTitleRegex.trim(),
            bossKeyTemplate = normalizeMultilineSetting(state.settings.bossKeyTemplate),
        )

    fun updatePaginationSettings(maxLinesPerPage: Int, maxCharsPerLine: Int) {
        val settings = paginationSettings()
        updatePaginationSettings(
            maxLinesPerPage = maxLinesPerPage,
            maxCharsPerLine = maxCharsPerLine,
            showTitleBar = settings.showTitleBar,
            chapterTitleRegex = settings.chapterTitleRegex,
        )
    }

    fun updatePaginationSettings(
        maxLinesPerPage: Int,
        maxCharsPerLine: Int,
        showTitleBar: Boolean,
        chapterTitleRegex: String,
    ) {
        val settings = paginationSettings()
        updatePaginationSettings(
            maxLinesPerPage = maxLinesPerPage,
            maxCharsPerLine = maxCharsPerLine,
            autoPageEnabled = settings.autoPageEnabled,
            autoPageIntervalSeconds = settings.autoPageIntervalSeconds,
            showTitleBar = showTitleBar,
            showFileNameLine = settings.showFileNameLine,
            showStartMarker = settings.showStartMarker,
            showContentMarker = settings.showContentMarker,
            showEndMarker = settings.showEndMarker,
            chapterTitleRegex = chapterTitleRegex,
            bossKeyTemplate = settings.bossKeyTemplate,
        )
    }

    fun updatePaginationSettings(
        maxLinesPerPage: Int,
        maxCharsPerLine: Int,
        autoPageEnabled: Boolean,
        autoPageIntervalSeconds: Int,
        showTitleBar: Boolean,
        showFileNameLine: Boolean,
        showStartMarker: Boolean,
        showContentMarker: Boolean,
        showEndMarker: Boolean,
        chapterTitleRegex: String,
        bossKeyTemplate: String,
    ) {
        val safeChapterTitleRegex = chapterTitleRegex.trim()
        TxtTitleDetector.validateChapterTitleRegex(safeChapterTitleRegex)

        val regexChanged = state.settings.chapterTitleRegex.trim() != safeChapterTitleRegex
        state.settings.maxLinesPerPage = TxtPaginator.sanitizeMaxLinesPerPage(maxLinesPerPage)
        state.settings.maxCharsPerLine = TxtPaginator.sanitizeMaxCharsPerLine(maxCharsPerLine)
        state.settings.autoPageEnabled = autoPageEnabled
        state.settings.autoPageIntervalSeconds = sanitizeAutoPageIntervalSeconds(autoPageIntervalSeconds)
        state.settings.showTitleBar = showTitleBar
        state.settings.showFileNameLine = showFileNameLine
        state.settings.showStartMarker = showStartMarker
        state.settings.showContentMarker = showContentMarker
        state.settings.showEndMarker = showEndMarker
        state.settings.chapterTitleRegex = safeChapterTitleRegex
        state.settings.bossKeyTemplate = normalizeMultilineSetting(bossKeyTemplate)

        if (regexChanged) {
            refreshAllDocumentTitles()
        }

        clampAllProgressesUsingCachedCounts()
    }

    fun updatePaginationSettings(
        maxLinesPerPage: Int,
        maxCharsPerLine: Int,
        autoPageIntervalSeconds: Int,
        showTitleBar: Boolean,
        showFileNameLine: Boolean,
        showStartMarker: Boolean,
        showContentMarker: Boolean,
        showEndMarker: Boolean,
        chapterTitleRegex: String,
    ) {
        val settings = paginationSettings()
        updatePaginationSettings(
            maxLinesPerPage = maxLinesPerPage,
            maxCharsPerLine = maxCharsPerLine,
            autoPageEnabled = settings.autoPageEnabled,
            autoPageIntervalSeconds = autoPageIntervalSeconds,
            showTitleBar = showTitleBar,
            showFileNameLine = showFileNameLine,
            showStartMarker = showStartMarker,
            showContentMarker = showContentMarker,
            showEndMarker = showEndMarker,
            chapterTitleRegex = chapterTitleRegex,
            bossKeyTemplate = settings.bossKeyTemplate,
        )
    }

    fun documents(): List<TxtDocumentState> = state.documents.toList()

    fun blocksFor(docId: String): List<TxtBlockState> =
        state.blocks.filter { it.docId == docId }

    fun findDocument(docId: String): TxtDocumentState? =
        state.documents.firstOrNull { it.docId == docId }

    fun importTxt(fileName: String, rawText: String): TxtDocumentState {
        val lines = TxtDocumentFactory.normalizeLines(rawText)
        val hash = TxtDocumentFactory.contentHash(fileName, lines)
        val docId = TxtDocumentFactory.docId(hash)

        return upsertDocument(
            docId = docId,
            fileName = fileName,
            contentHash = hash,
            lines = lines,
            importedAtEpochMillis = 0L,
        )
    }

    fun replaceDocument(docId: String, fileName: String, rawText: String): TxtDocumentState? {
        val existing = findDocument(docId) ?: return null
        val lines = TxtDocumentFactory.normalizeLines(rawText)
        val hash = TxtDocumentFactory.contentHash(fileName, lines)
        val now = System.currentTimeMillis()

        writeDocumentContent(existing, lines)
        existing.fileName = fileName
        existing.contentHash = hash
        refreshDocumentMetadata(existing, lines)
        existing.updatedAtEpochMillis = now
        if (existing.importedAtEpochMillis <= 0L) {
            existing.importedAtEpochMillis = now
        }

        clampProgressUsingCachedCount(docId)
        return existing
    }

    fun updateDocumentTitle(docId: String, title: String): TxtDocumentState? {
        val document = findDocument(docId) ?: return null
        val safeTitle = title.trim().ifBlank {
            document.fileName.substringBeforeLast('.', document.fileName)
        }

        document.title = safeTitle
        document.updatedAtEpochMillis = System.currentTimeMillis()
        return document
    }

    fun resetProgress(docId: String) {
        ensureProgress(docId).currentLineOffset = 0
    }

    fun deleteDocument(docId: String) {
        val document = findDocument(docId)
        if (document != null) {
            runCatching { contentStore.delete(document) }
        }
        state.documents.removeAll { it.docId == docId }
        state.progresses.removeAll { it.docId == docId }
        state.blocks.removeAll { it.docId == docId }
        clearDocumentCaches(docId)
    }

    fun getProgress(docId: String): Int =
        ensureProgress(docId).currentLineOffset.coerceAtLeast(0)

    fun setProgress(docId: String, lineOffset: Int) {
        val document = findDocument(docId)
        val wrappedLineCount = document?.let { cachedRenderedLineCount(it) }
        ensureProgress(docId).currentLineOffset = if (wrappedLineCount == null) {
            lineOffset.coerceAtLeast(0)
        } else {
            TxtPaginator.clampStartOffset(
                lineOffset,
                wrappedLineCount,
                paginationSettings().maxLinesPerPage,
            )
        }
    }

    fun setProgress(docId: String, lineOffset: Int, wrappedLineCount: Int) {
        ensureProgress(docId).currentLineOffset =
            TxtPaginator.clampStartOffset(lineOffset, wrappedLineCount, paginationSettings().maxLinesPerPage)
    }

    fun renderedPage(
        document: TxtDocumentState,
        requestedLineOffset: Int,
        settings: TxtPaginationSettings = paginationSettings(),
    ): WrappedPage {
        val lines = linesFor(document)
        val index = wrapIndexFor(document, lines, settings.maxCharsPerLine)
        return TxtPaginator.page(lines, index, requestedLineOffset, settings.maxLinesPerPage)
    }

    fun renderedLines(document: TxtDocumentState): List<String> {
        val lines = linesFor(document)
        val index = wrapIndexFor(document, lines, paginationSettings().maxCharsPerLine)
        return TxtPaginator.page(lines, index, 0, index.wrappedLineCount).lines.map { it.text }
    }

    fun renderedLineCount(document: TxtDocumentState): Int {
        val lines = linesFor(document)
        return wrapIndexFor(document, lines, paginationSettings().maxCharsPerLine).wrappedLineCount
    }

    fun cachedRenderedLineCount(document: TxtDocumentState): Int? {
        val settings = paginationSettings()
        return document.cachedWrappedLineCount
            .takeIf { it > 0 && document.cachedMaxCharsPerLine == settings.maxCharsPerLine }
    }

    fun renderedLineOffsetForOriginalLine(document: TxtDocumentState, originalLineOffset: Int): Int {
        val lines = linesFor(document)
        return wrapIndexFor(document, lines, paginationSettings().maxCharsPerLine)
            .wrappedOffsetForOriginalLine(originalLineOffset)
    }

    fun progressOffsetForOriginalLine(document: TxtDocumentState, originalLineOffset: Int): Int {
        val settings = paginationSettings()
        val lines = linesFor(document)
        val index = wrapIndexFor(document, lines, settings.maxCharsPerLine)
        val renderedLineOffset = index.wrappedOffsetForOriginalLine(
            originalLineOffset.coerceIn(0, (document.lineCount - 1).coerceAtLeast(0)),
        )

        return TxtPaginator.clampStartOffset(renderedLineOffset, index.wrappedLineCount, settings.maxLinesPerPage)
    }

    fun turnPageOffset(
        document: TxtDocumentState,
        currentStartLineOffset: Int,
        settings: TxtPaginationSettings,
        direction: PageDirection,
    ): Int {
        val lines = linesFor(document)
        val index = wrapIndexFor(document, lines, settings.maxCharsPerLine)
        return TxtPaginator.turn(index.wrappedLineCount, currentStartLineOffset, settings.maxLinesPerPage, direction)
    }

    fun clampProgressOffset(
        document: TxtDocumentState,
        requestedLineOffset: Int,
        settings: TxtPaginationSettings,
    ): Int {
        val lines = linesFor(document)
        val index = wrapIndexFor(document, lines, settings.maxCharsPerLine)
        return TxtPaginator.clampStartOffset(requestedLineOffset, index.wrappedLineCount, settings.maxLinesPerPage)
    }

    fun upsertBlock(
        blockId: String,
        docId: String,
        fileUrl: String,
        projectName: String,
        projectPath: String,
    ) {
        if (blockId.isBlank() || docId.isBlank()) {
            return
        }

        val now = System.currentTimeMillis()
        val existing = state.blocks.firstOrNull { it.blockId == blockId }
        if (existing != null) {
            existing.docId = docId
            existing.fileUrl = fileUrl
            existing.projectName = projectName
            existing.projectPath = projectPath
            if (existing.createdAtEpochMillis <= 0L) {
                existing.createdAtEpochMillis = now
            }
            existing.lastSeenAtEpochMillis = now
            return
        }

        state.blocks.add(
            TxtBlockState().apply {
                this.blockId = blockId
                this.docId = docId
                this.fileUrl = fileUrl
                this.projectName = projectName
                this.projectPath = projectPath
                this.createdAtEpochMillis = now
                this.lastSeenAtEpochMillis = now
            },
        )
    }

    fun migrateLegacyProjectState(
        projectName: String,
        projectPath: String,
        legacyState: CommentMasterState,
    ) {
        val migratedDocIds = mutableSetOf<String>()

        for (document in legacyState.documents) {
            if (document.docId.isBlank() || document.lines.isEmpty()) {
                continue
            }

            if (findDocument(document.docId) == null) {
                upsertDocument(
                    docId = document.docId,
                    fileName = document.fileName,
                    contentHash = document.contentHash,
                    lines = document.lines,
                    importedAtEpochMillis = document.importedAtEpochMillis,
                )
                migratedDocIds += document.docId
            }
        }

        for (progress in legacyState.progresses) {
            if (progress.docId in migratedDocIds) {
                setProgress(progress.docId, progress.currentLineOffset)
            }
        }

        for (block in legacyState.blocks) {
            if (findDocument(block.docId) != null) {
                upsertBlock(
                    blockId = block.blockId,
                    docId = block.docId,
                    fileUrl = block.fileUrl,
                    projectName = projectName,
                    projectPath = projectPath,
                )
            }
        }
    }

    private fun upsertDocument(
        docId: String,
        fileName: String,
        contentHash: String,
        lines: MutableList<String>,
        importedAtEpochMillis: Long,
    ): TxtDocumentState {
        val now = System.currentTimeMillis()
        val safeImportedAt = importedAtEpochMillis.takeIf { it > 0L } ?: now
        val existing = findDocument(docId)

        if (existing != null) {
            existing.fileName = fileName
            existing.contentHash = contentHash
            writeDocumentContent(existing, lines)
            refreshDocumentMetadata(existing, lines)
            if (existing.importedAtEpochMillis <= 0L) {
                existing.importedAtEpochMillis = safeImportedAt
            }
            existing.updatedAtEpochMillis = now
            clampProgressUsingCachedCount(docId)
            return existing
        }

        val created = TxtDocumentState().apply {
            this.docId = docId
            this.fileName = fileName
            this.contentHash = contentHash
            this.importedAtEpochMillis = safeImportedAt
            this.updatedAtEpochMillis = now
        }
        writeDocumentContent(created, lines)
        refreshDocumentMetadata(created, lines)

        state.documents.add(created)
        ensureProgress(docId)
        return created
    }

    private fun ensureProgress(docId: String): TxtProgressState {
        val existing = state.progresses.firstOrNull { it.docId == docId }
        if (existing != null) {
            return existing
        }

        val created = TxtProgressState().apply {
            this.docId = docId
            this.currentLineOffset = 0
        }

        state.progresses.add(created)
        return created
    }

    private fun sanitizeState() {
        state.settings.maxLinesPerPage = TxtPaginator.sanitizeMaxLinesPerPage(state.settings.maxLinesPerPage)
        state.settings.maxCharsPerLine = TxtPaginator.sanitizeMaxCharsPerLine(state.settings.maxCharsPerLine)
        state.settings.autoPageIntervalSeconds = sanitizeAutoPageIntervalSeconds(state.settings.autoPageIntervalSeconds)
        state.settings.bossKeyTemplate = normalizeMultilineSetting(state.settings.bossKeyTemplate)
        state.settings.chapterTitleRegex = runCatching {
            TxtTitleDetector.validateChapterTitleRegex(state.settings.chapterTitleRegex.trim())
            state.settings.chapterTitleRegex.trim()
        }.getOrDefault("")

        for (document in state.documents) {
            sanitizeDocument(document)
        }
        clampAllProgressesUsingCachedCounts()
    }

    private fun sanitizeDocument(document: TxtDocumentState) {
        if (document.docId.isBlank()) {
            return
        }

        if (document.contentFileName.isBlank()) {
            document.contentFileName = contentStore.fileNameFor(document.docId)
        }

        if (document.lines.isNotEmpty()) {
            val lines = document.lines.toMutableList()
            if (document.contentHash.isBlank()) {
                document.contentHash = TxtDocumentFactory.contentHash(document.fileName, lines)
            }
            writeDocumentContent(document, lines)
            refreshDocumentMetadata(document, lines)
        } else {
            document.lineCount = document.lineCount.coerceAtLeast(0)
            document.cachedMaxCharsPerLine = document.cachedMaxCharsPerLine
                .takeIf { it in TxtPaginator.MIN_CHARS_PER_LINE..TxtPaginator.MAX_CHARS_PER_LINE }
                ?: 0
            document.cachedWrappedLineCount = document.cachedWrappedLineCount.coerceAtLeast(0)
            if (document.title.isBlank()) {
                document.title = document.fileName.substringBeforeLast('.', document.fileName)
            }
            document.chapters.removeAll { it.lineOffset < 0 || it.title.isBlank() }
        }

        document.lines.clear()
    }

    private fun refreshAllDocumentTitles() {
        for (document in state.documents) {
            val lines = linesFor(document)
            refreshDocumentMetadata(document, lines)
        }
    }

    private fun refreshDocumentMetadata(document: TxtDocumentState, lines: List<String>) {
        val detection = TxtTitleDetector.detect(
            fileName = document.fileName,
            lines = lines,
            chapterTitleRegex = state.settings.chapterTitleRegex,
        )

        document.title = detection.title
        document.chapters = detection.chapters.mapTo(mutableListOf()) { chapter ->
            TxtChapterState().apply {
                title = chapter.title
                lineOffset = chapter.lineOffset
            }
        }
        document.lineCount = lines.size
        updateWrapStats(document, wrapIndexFor(document, lines, paginationSettings().maxCharsPerLine))
        document.lines.clear()
    }

    private fun linesFor(document: TxtDocumentState): List<String> {
        lineCache[document.docId]?.let { return it }

        val loaded = contentStore.readLines(document)
            .ifEmpty { mutableListOf("") }
            .toList()
        lineCache[document.docId] = loaded
        if (document.lineCount <= 0) {
            document.lineCount = loaded.size
        }
        return loaded
    }

    private fun writeDocumentContent(document: TxtDocumentState, lines: List<String>) {
        document.contentFileName = contentStore.writeLines(document.docId, lines)
        lineCache[document.docId] = lines.toList()
        clearWrapIndexCaches(document.docId)
        document.lines.clear()
    }

    private fun wrapIndexFor(document: TxtDocumentState, lines: List<String>, maxCharsPerLine: Int): SoftWrapIndex {
        val key = WrapIndexCacheKey(document.docId, document.contentHash, TxtPaginator.sanitizeMaxCharsPerLine(maxCharsPerLine))
        val index = wrapIndexCache.getOrPut(key) {
            TxtPaginator.softWrapIndex(lines, key.maxCharsPerLine)
        }
        updateWrapStats(document, index)
        return index
    }

    private fun updateWrapStats(document: TxtDocumentState, index: SoftWrapIndex) {
        document.cachedMaxCharsPerLine = index.maxCharsPerLine
        document.cachedWrappedLineCount = index.wrappedLineCount
    }

    private fun clampAllProgressesUsingCachedCounts() {
        for (document in state.documents) {
            clampProgressUsingCachedCount(document.docId)
        }
    }

    private fun clampProgressUsingCachedCount(docId: String) {
        val document = findDocument(docId) ?: return
        val wrappedLineCount = cachedRenderedLineCount(document) ?: return
        val progress = ensureProgress(docId)

        progress.currentLineOffset =
            TxtPaginator.clampStartOffset(progress.currentLineOffset, wrappedLineCount, paginationSettings().maxLinesPerPage)
    }

    private fun clearDocumentCaches(docId: String) {
        lineCache.remove(docId)
        clearWrapIndexCaches(docId)
    }

    private fun clearWrapIndexCaches(docId: String) {
        wrapIndexCache.keys.removeAll { it.docId == docId }
    }

    private data class WrapIndexCacheKey(
        val docId: String,
        val contentHash: String,
        val maxCharsPerLine: Int,
    )

    companion object {
        const val DEFAULT_AUTO_PAGE_INTERVAL_SECONDS = 30
        const val MIN_AUTO_PAGE_INTERVAL_SECONDS = 1
        const val MAX_AUTO_PAGE_INTERVAL_SECONDS = 3600

        fun sanitizeAutoPageIntervalSeconds(value: Int): Int =
            value.coerceIn(MIN_AUTO_PAGE_INTERVAL_SECONDS, MAX_AUTO_PAGE_INTERVAL_SECONDS)

        fun normalizeMultilineSetting(value: String): String =
            value.replace("\r\n", "\n").replace('\r', '\n')
    }
}

data class TxtPaginationSettings(
    val maxLinesPerPage: Int,
    val maxCharsPerLine: Int,
    val autoPageEnabled: Boolean = true,
    val autoPageIntervalSeconds: Int,
    val showTitleBar: Boolean,
    val showFileNameLine: Boolean,
    val showStartMarker: Boolean,
    val showContentMarker: Boolean,
    val showEndMarker: Boolean,
    val chapterTitleRegex: String,
    val bossKeyTemplate: String = "",
)
