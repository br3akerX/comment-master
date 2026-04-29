package com.kniok.commentmaster.comment

import com.kniok.commentmaster.pager.PageWindow
import com.kniok.commentmaster.pager.TxtPaginator
import com.kniok.commentmaster.pager.WrappedPage
import com.kniok.commentmaster.state.TxtDocumentState
import com.kniok.commentmaster.state.TxtPaginationSettings

object CommentBlockRenderer {
    fun render(
        syntax: CommentSyntax,
        document: TxtDocumentState,
        blockId: String,
        requestedLineOffset: Int,
        settings: TxtPaginationSettings,
        autoPagingActive: Boolean = false,
    ): RenderedCommentBlock {
        val index = TxtPaginator.softWrapIndex(document.lines, settings.maxCharsPerLine)
        val page = TxtPaginator.page(document.lines, index, requestedLineOffset, settings.maxLinesPerPage)
        return render(syntax, document, blockId, page, settings, autoPagingActive)
    }

    fun render(
        syntax: CommentSyntax,
        document: TxtDocumentState,
        blockId: String,
        page: WrappedPage,
        settings: TxtPaginationSettings,
        autoPagingActive: Boolean = false,
    ): RenderedCommentBlock {
        val window = page.window
        val pageLines = page.lines.map { it.text }
        val firstOriginalLineOffset = page.lines.firstOrNull()?.originalLineOffset ?: 0
        val titleBar = titleBarText(
            document = document,
            originalLineOffset = firstOriginalLineOffset,
            window = window,
            autoPagingActive = autoPagingActive,
        ).takeIf { settings.showTitleBar }
        val rendered = when (syntax) {
            is CommentSyntax.Block -> renderBlockComment(syntax, document, blockId, window, pageLines, titleBar, settings)
            is CommentSyntax.Line -> renderLineComment(syntax, document, blockId, window, pageLines, titleBar, settings)
        }

        return RenderedCommentBlock(rendered, window)
    }

    fun render(
        syntax: CommentSyntax,
        document: TxtDocumentState,
        blockId: String,
        requestedLineOffset: Int,
        maxLinesPerPage: Int,
        maxCharsPerLine: Int,
        showTitleBar: Boolean = true,
    ): RenderedCommentBlock =
        render(
            syntax = syntax,
            document = document,
            blockId = blockId,
            requestedLineOffset = requestedLineOffset,
            settings = TxtPaginationSettings(
                maxLinesPerPage = maxLinesPerPage,
                maxCharsPerLine = maxCharsPerLine,
                autoPageIntervalSeconds = 30,
                showTitleBar = showTitleBar,
                showFileNameLine = true,
                showStartMarker = true,
                showContentMarker = true,
                showEndMarker = true,
                chapterTitleRegex = "",
            ),
        )

    private fun renderBlockComment(
        syntax: CommentSyntax.Block,
        document: TxtDocumentState,
        blockId: String,
        window: PageWindow,
        pageLines: List<String>,
        titleBar: String?,
        settings: TxtPaginationSettings,
    ): String {
        val lines = mutableListOf<String>()
        lines += "${syntax.prefix} ${metadataLine(document.docId, blockId, window, settings.showStartMarker)}"
        if (titleBar != null) {
            lines += " * ${escapeBlockLine(titleBar, syntax.suffix)}"
        }
        if (settings.showFileNameLine) {
            lines += " * file=${escapeBlockLine(document.fileName, syntax.suffix)}"
        }
        if (settings.showContentMarker) {
            lines += " * ${CommentBlockParser.CONTENT_MARKER}"
        }

        for (line in pageLines) {
            val escaped = escapeBlockLine(line, syntax.suffix)
            lines += if (escaped.isEmpty()) " *" else " * $escaped"
        }

        lines += " * ${endLine(blockId, settings.showEndMarker)} ${syntax.suffix}"
        return lines.joinToString("\n")
    }

    private fun renderLineComment(
        syntax: CommentSyntax.Line,
        document: TxtDocumentState,
        blockId: String,
        window: PageWindow,
        pageLines: List<String>,
        titleBar: String?,
        settings: TxtPaginationSettings,
    ): String {
        val prefix = syntax.prefix
        val lines = mutableListOf<String>()
        lines += "$prefix ${metadataLine(document.docId, blockId, window, settings.showStartMarker)}"
        if (titleBar != null) {
            lines += "$prefix $titleBar"
        }
        if (settings.showFileNameLine) {
            lines += "$prefix file=${document.fileName}"
        }
        if (settings.showContentMarker) {
            lines += "$prefix ${CommentBlockParser.CONTENT_MARKER}"
        }

        for (line in pageLines) {
            lines += if (line.isEmpty()) prefix else "$prefix $line"
        }

        lines += "$prefix ${endLine(blockId, settings.showEndMarker)}"
        return lines.joinToString("\n")
    }

    private fun metadataLine(documentId: String, blockId: String, window: PageWindow, showStartMarker: Boolean): String {
        val metadata = "docId=$documentId blockId=$blockId page=${window.pageNumber}/${window.totalPages} offset=${window.startLineOffset}"
        return if (showStartMarker) {
            "${CommentBlockParser.START_MARKER} $metadata"
        } else {
            metadata
        }
    }

    private fun endLine(blockId: String, showEndMarker: Boolean): String =
        if (showEndMarker) {
            CommentBlockParser.END_MARKER
        } else {
            "blockId=$blockId end"
        }

    private fun titleBarText(
        document: TxtDocumentState,
        originalLineOffset: Int,
        window: PageWindow,
        autoPagingActive: Boolean,
    ): String {
        val bookTitle = document.title.ifBlank { document.fileName.substringBeforeLast('.', document.fileName) }
        val chapterTitle = document.chapters
            .asReversed()
            .firstOrNull { it.lineOffset <= originalLineOffset }
            ?.title
            .orEmpty()
        val page = "${window.pageNumber}/${window.totalPages} [auto:${if (autoPagingActive) "on" else "off"}]"

        return if (chapterTitle.isBlank()) {
            "$bookTitle $page"
        } else {
            "$bookTitle > $chapterTitle $page"
        }
    }

    private fun escapeBlockLine(line: String, suffix: String): String =
        line.replace(suffix, spacedToken(suffix))

    private fun spacedToken(token: String): String = token.toCharArray().joinToString(" ")
}

data class RenderedCommentBlock(
    val text: String,
    val window: PageWindow,
)
