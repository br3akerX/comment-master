package com.kniok.commentmaster.state

import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.StoragePathMacros
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiFile
import com.intellij.util.xmlb.XmlSerializerUtil
import com.kniok.commentmaster.comment.CommentBlockParser
import com.kniok.commentmaster.comment.CommentBlockRenderer
import com.kniok.commentmaster.comment.CommentSyntax
import com.kniok.commentmaster.comment.CommentSyntaxResolver
import com.kniok.commentmaster.comment.ParsedCommentBlock
import com.kniok.commentmaster.pager.PageDirection
import com.kniok.commentmaster.util.CommentMasterNotifier
import java.awt.KeyboardFocusManager
import java.awt.event.FocusAdapter
import java.awt.event.FocusEvent
import java.awt.event.FocusListener
import java.util.UUID
import javax.swing.Timer

data class TxtChapterJumpTarget(
    val number: Int,
    val title: String,
    val lineOffset: Int,
)

@State(
    name = "CommentMasterState",
    storages = [Storage(StoragePathMacros.WORKSPACE_FILE)],
)
class CommentMasterProjectService(
    private val project: Project,
) : PersistentStateComponent<CommentMasterState> {
    private var state = CommentMasterState()
    private var activeBlock: ActiveReadingBlock? = null
    private var autoPagingSession: AutoPagingSession? = null
    private var hiddenBlock: HiddenReadingBlock? = null
    private var internalEditorUpdate = false
    private var legacyStateMigrated = false
    private val applicationState: CommentMasterApplicationService
        get() = ApplicationManager.getApplication().getService(CommentMasterApplicationService::class.java)

    override fun getState(): CommentMasterState = state

    override fun loadState(state: CommentMasterState) {
        XmlSerializerUtil.copyBean(state, this.state)
        legacyStateMigrated = false
    }

    fun importTxt(editor: Editor, psiFile: PsiFile, fileName: String, rawText: String, importSummary: String? = null) {
        migrateLegacyStateIfNeeded()

        val syntax = CommentSyntaxResolver.resolve(psiFile, editor.caretModel.offset)
        if (syntax == null) {
            CommentMasterNotifier.error(project, "当前文件类型不支持可用的注释语法。")
            return
        }

        val documentState = applicationState.importTxt(fileName, rawText)
        val blockId = "block-${UUID.randomUUID()}"
        val settings = applicationState.paginationSettings()
        val lineOffset = applicationState.getProgress(documentState.docId)
        val page = applicationState.renderedPage(documentState, lineOffset, settings)
        val rendered = CommentBlockRenderer.render(
            syntax,
            documentState,
            blockId,
            page,
            settings,
        )
        val insertion = insertionText(editor.document, editor.caretModel.offset, rendered.text)
        val fileUrl = psiFile.virtualFile?.url.orEmpty()

        WriteCommandAction.runWriteCommandAction(
            project,
            "导入 TXT 分页注释",
            null,
            Runnable {
                internalEditorUpdate = true
                try {
                    editor.document.insertString(editor.caretModel.offset, insertion.text)
                    editor.caretModel.moveToOffset(insertion.blockStartOffset)
                } finally {
                    internalEditorUpdate = false
                }
            },
            psiFile,
        )

        applicationState.upsertBlock(blockId, documentState.docId, fileUrl, project.name, project.basePath.orEmpty())
        stopAutoPaging(renderInactiveStatus = true)
        activeBlock = ActiveReadingBlock(blockId, documentState.docId, editor.document)
        applicationState.setProgress(documentState.docId, rendered.window.startLineOffset, page.wrappedLineCount)
        val suffix = importSummary?.let { "（$it）" }.orEmpty()
        CommentMasterNotifier.info(project, "已将 $fileName 导入为分页 TXT 注释块$suffix。")
    }

    fun enterReadingMode(editor: Editor, showMessage: Boolean): Boolean {
        migrateLegacyStateIfNeeded()

        val block = CommentBlockParser.findAt(editor.document.charsSequence, editor.caretModel.offset)
        if (block == null) {
            if (showMessage) {
                CommentMasterNotifier.warn(project, "请将光标放在 TXT 分页注释块内。")
            }
            return false
        }

        val documentState = applicationState.findDocument(block.docId)
        if (documentState == null) {
            if (showMessage) {
                CommentMasterNotifier.error(project, "此 TXT 注释块没有匹配的全局 TXT 缓存。")
            }
            return false
        }

        val syntax = inferSyntaxFromBlock(editor.document, block)
        if (syntax == null) {
            if (showMessage) {
                CommentMasterNotifier.error(project, "无法识别此 TXT 注释块使用的注释语法。")
            }
            return false
        }

        stopAutoPaging(renderInactiveStatus = true)
        activeBlock = ActiveReadingBlock(block.blockId, block.docId, editor.document)
        applicationState.upsertBlock(block.blockId, block.docId, editor.virtualFileUrl(), project.name, project.basePath.orEmpty())
        restoreBlockAtSavedProgress(editor, syntax, block, documentState)

        if (showMessage) {
            CommentMasterNotifier.info(project, "TXT 注释阅读模式已开启。")
        }

        return true
    }

    fun exitReadingMode(): Boolean {
        val wasActive = activeBlock != null
        stopAutoPaging(renderInactiveStatus = true)
        activeBlock = null
        return wasActive
    }

    fun turnPage(editor: Editor, direction: PageDirection): Boolean {
        migrateLegacyStateIfNeeded()

        val active = activeBlock ?: return false
        if (active.document !== editor.document) {
            return false
        }

        val block = CommentBlockParser.findByBlockId(editor.document.charsSequence, active.blockId)
        if (block == null) {
            exitReadingMode()
            return false
        }

        val documentState = applicationState.findDocument(active.docId)
        if (documentState == null) {
            CommentMasterNotifier.error(project, "此 TXT 注释块没有匹配的全局 TXT 缓存。")
            exitReadingMode()
            return true
        }

        val syntax = inferSyntaxFromBlock(editor.document, block)
        if (syntax == null) {
            CommentMasterNotifier.error(project, "无法识别此 TXT 注释块使用的注释语法。")
            exitReadingMode()
            return true
        }

        val settings = applicationState.paginationSettings()
        val currentOffset = applicationState.getProgress(active.docId)
        val nextOffset = applicationState.turnPageOffset(documentState, currentOffset, settings, direction)
        if (direction == PageDirection.NEXT && nextOffset == currentOffset && isAutoPagingActive(editor)) {
            stopAutoPaging(renderInactiveStatus = false)
        }
        applicationState.setProgress(active.docId, nextOffset)
        replaceBlock(editor, syntax, block, documentState, nextOffset, settings)
        return true
    }

    fun chapterJumpTargets(editor: Editor, showMessage: Boolean): List<TxtChapterJumpTarget> {
        val context = currentBlockContext(editor, showMessage) ?: return emptyList()
        if (context.documentState.chapters.isEmpty()) {
            if (showMessage) {
                CommentMasterNotifier.warn(project, "当前 TXT 未检测到章节。可在设置中配置章节标题 Regex 后重试。")
            }
            return emptyList()
        }

        return context.documentState.chapters
            .sortedBy { it.lineOffset }
            .mapIndexed { index, chapter ->
                TxtChapterJumpTarget(
                    number = index + 1,
                    title = chapter.title,
                    lineOffset = chapter.lineOffset,
                )
            }
    }

    fun jumpToChapter(editor: Editor, chapterLineOffset: Int): Boolean {
        val context = currentBlockContext(editor, showMessage = true) ?: return false
        val settings = applicationState.paginationSettings()
        val nextOffset = applicationState.progressOffsetForOriginalLine(context.documentState, chapterLineOffset)

        activeBlock = ActiveReadingBlock(context.block.blockId, context.block.docId, editor.document)
        applicationState.upsertBlock(
            context.block.blockId,
            context.block.docId,
            editor.virtualFileUrl(),
            project.name,
            project.basePath.orEmpty(),
        )
        applicationState.setProgress(context.documentState.docId, nextOffset)
        replaceBlock(
            editor = editor,
            syntax = context.syntax,
            block = context.block,
            documentState = context.documentState,
            lineOffset = applicationState.getProgress(context.documentState.docId),
            settings = settings,
        )
        return true
    }

    fun handleCaretMove(editor: Editor) {
        if (internalEditorUpdate || activeBlock == null) {
            return
        }

        val block = CommentBlockParser.findAt(editor.document.charsSequence, editor.caretModel.offset)
        if (block == null) {
            exitReadingMode()
            return
        }

        val active = activeBlock
        if (active != null && active.document === editor.document && active.blockId == block.blockId) {
            return
        }

        migrateLegacyStateIfNeeded()

        val documentState = applicationState.findDocument(block.docId)
        val syntax = inferSyntaxFromBlock(editor.document, block)
        if (documentState == null || syntax == null) {
            exitReadingMode()
            return
        }

        stopAutoPaging(renderInactiveStatus = true)
        activeBlock = ActiveReadingBlock(block.blockId, block.docId, editor.document)
        applicationState.upsertBlock(block.blockId, block.docId, editor.virtualFileUrl(), project.name, project.basePath.orEmpty())
        restoreBlockAtSavedProgress(editor, syntax, block, documentState)
    }

    fun isReadingModeActive(): Boolean = activeBlock != null

    fun toggleAutoPaging(editor: Editor): Boolean? {
        if (!applicationState.paginationSettings().autoPageEnabled) {
            stopAutoPaging(renderInactiveStatus = true)
            CommentMasterNotifier.warn(project, "TXT 自动翻页已在设置中关闭。")
            return null
        }

        val context = currentBlockContext(editor, showMessage = true) ?: return null
        if (isAutoPagingActive(editor)) {
            stopAutoPaging(renderInactiveStatus = true)
            return false
        }

        startAutoPaging(editor, context)
        return true
    }

    fun stopAutoPaging(renderInactiveStatus: Boolean = true) {
        val session = autoPagingSession ?: return
        autoPagingSession = null
        session.timer.stop()
        session.editor.contentComponent.removeFocusListener(session.focusListener)

        if (renderInactiveStatus) {
            renderAutoPagingInactive(session)
        }
    }

    fun isAutoPagingActive(): Boolean = autoPagingSession != null

    fun isAutoPagingActive(editor: Editor): Boolean {
        val session = autoPagingSession ?: return false
        return session.editor === editor && session.document === editor.document
    }

    fun isInternalEditorUpdate(): Boolean = internalEditorUpdate

    fun hideActiveReadingBlock(editor: Editor): Boolean {
        migrateLegacyStateIfNeeded()

        val active = activeBlock ?: return false
        if (active.document !== editor.document || hiddenBlock != null) {
            return false
        }

        val block = CommentBlockParser.findByBlockId(editor.document.charsSequence, active.blockId) ?: return false
        val syntax = inferSyntaxFromBlock(editor.document, block) ?: return false
        val originalText = editor.document.charsSequence
            .subSequence(block.startOffset, block.endOffset)
            .toString()
        val placeholder = bossKeyPlaceholder(syntax, applicationState.paginationSettings().bossKeyTemplate)

        stopAutoPaging(renderInactiveStatus = false)
        WriteCommandAction.runWriteCommandAction(
            project,
            "隐藏 TXT 注释块",
            null,
            Runnable {
                internalEditorUpdate = true
                try {
                    editor.document.replaceString(block.startOffset, block.endOffset, placeholder)
                    editor.caretModel.moveToOffset(block.startOffset.coerceAtMost(editor.document.textLength))
                } finally {
                    internalEditorUpdate = false
                }
            },
        )

        hiddenBlock = HiddenReadingBlock(
            blockId = active.blockId,
            docId = active.docId,
            document = editor.document,
            startOffset = block.startOffset,
            placeholderText = placeholder,
            originalText = originalText,
        )
        return true
    }

    fun restoreHiddenReadingBlock(editor: Editor): Boolean {
        val hidden = hiddenBlock ?: return false
        if (hidden.document !== editor.document) {
            return false
        }

        val placeholderEnd = hidden.startOffset + hidden.placeholderText.length
        val placeholderStillPresent = hidden.startOffset >= 0 &&
            placeholderEnd <= editor.document.textLength &&
            editor.document.charsSequence
                .subSequence(hidden.startOffset, placeholderEnd)
                .toString() == hidden.placeholderText

        if (!placeholderStillPresent) {
            hiddenBlock = null
            activeBlock = null
            CommentMasterNotifier.warn(project, "老板键占位内容已被修改，未恢复 TXT 注释块。")
            return true
        }

        WriteCommandAction.runWriteCommandAction(
            project,
            "恢复 TXT 注释块",
            null,
            Runnable {
                internalEditorUpdate = true
                try {
                    editor.document.replaceString(hidden.startOffset, placeholderEnd, hidden.originalText)
                    editor.caretModel.moveToOffset(hidden.startOffset.coerceAtMost(editor.document.textLength))
                } finally {
                    internalEditorUpdate = false
                }
            },
        )

        hiddenBlock = null
        activeBlock = ActiveReadingBlock(hidden.blockId, hidden.docId, editor.document)
        applicationState.upsertBlock(
            hidden.blockId,
            hidden.docId,
            editor.virtualFileUrl(),
            project.name,
            project.basePath.orEmpty(),
        )
        return true
    }

    fun migrateLegacyStateIfNeeded() {
        if (legacyStateMigrated) {
            return
        }

        legacyStateMigrated = true
        if (!state.migratedToApplicationState) {
            applicationState.migrateLegacyProjectState(project.name, project.basePath.orEmpty(), state)
            state.migratedToApplicationState = true
        }
        clearMigratedProjectState()
    }

    private fun clearMigratedProjectState() {
        state.documents.clear()
        state.progresses.clear()
        state.blocks.clear()
    }

    private fun restoreBlockAtSavedProgress(
        editor: Editor,
        syntax: CommentSyntax,
        block: ParsedCommentBlock,
        documentState: TxtDocumentState,
    ) {
        val settings = applicationState.paginationSettings()
        val offset = applicationState.clampProgressOffset(
            documentState,
            applicationState.getProgress(documentState.docId),
            settings,
        )
        applicationState.setProgress(documentState.docId, offset)
        replaceBlock(editor, syntax, block, documentState, offset, settings)
    }

    private fun currentBlockContext(editor: Editor, showMessage: Boolean): CurrentBlockContext? {
        migrateLegacyStateIfNeeded()

        val block = CommentBlockParser.findAt(editor.document.charsSequence, editor.caretModel.offset)
        if (block == null) {
            if (showMessage) {
                CommentMasterNotifier.warn(project, "请将光标放在 TXT 分页注释块内。")
            }
            return null
        }

        val documentState = applicationState.findDocument(block.docId)
        if (documentState == null) {
            if (showMessage) {
                CommentMasterNotifier.error(project, "此 TXT 注释块没有匹配的全局 TXT 缓存。")
            }
            return null
        }

        val syntax = inferSyntaxFromBlock(editor.document, block)
        if (syntax == null) {
            if (showMessage) {
                CommentMasterNotifier.error(project, "无法识别此 TXT 注释块使用的注释语法。")
            }
            return null
        }

        return CurrentBlockContext(block, documentState, syntax)
    }

    private fun replaceBlock(
        editor: Editor,
        syntax: CommentSyntax,
        block: ParsedCommentBlock,
        documentState: TxtDocumentState,
        lineOffset: Int,
        settings: TxtPaginationSettings,
        moveCaretToBlockStart: Boolean = true,
    ) {
        val page = applicationState.renderedPage(documentState, lineOffset, settings)
        val rendered = CommentBlockRenderer.render(
            syntax,
            documentState,
            block.blockId,
            page,
            settings,
            autoPagingActive = isAutoPagingActive(editor, block.blockId),
        )

        WriteCommandAction.runWriteCommandAction(
            project,
            "翻页 TXT 注释",
            null,
            Runnable {
                internalEditorUpdate = true
                try {
                    val caretOffset = editor.caretModel.offset
                    editor.document.replaceString(block.startOffset, block.endOffset, rendered.text)
                    val nextCaretOffset = if (moveCaretToBlockStart) {
                        block.startOffset
                    } else {
                        caretOffset
                    }
                    editor.caretModel.moveToOffset(nextCaretOffset.coerceAtMost(editor.document.textLength))
                } finally {
                    internalEditorUpdate = false
                }
            },
        )
    }

    private fun insertionText(document: Document, offset: Int, blockText: String): InsertionText {
        val needsLeadingNewline = offset > 0 && document.charsSequence[offset - 1] != '\n'
        val needsTrailingNewline = offset < document.textLength && document.charsSequence[offset] != '\n'
        val prefix = if (needsLeadingNewline) "\n" else ""
        val suffix = if (needsTrailingNewline) "\n" else ""

        return InsertionText(
            text = prefix + blockText + suffix,
            blockStartOffset = offset + prefix.length,
        )
    }

    private fun inferSyntaxFromBlock(document: Document, block: ParsedCommentBlock): CommentSyntax? {
        val firstLineEnd = document.getLineEndOffset(document.getLineNumber(block.startOffset))
        val firstLine = document.charsSequence.subSequence(block.startOffset, firstLineEnd).toString()
        val lastLineStart = document.getLineStartOffset(document.getLineNumber((block.endOffset - 1).coerceAtLeast(0)))
        val lastLine = document.charsSequence.subSequence(lastLineStart, block.endOffset).toString()

        val metadataStart = firstLine.indexOf(CommentBlockParser.START_MARKER)
            .takeIf { it >= 0 }
            ?: firstLine.indexOf("docId=").takeIf { it >= 0 }
            ?: return null
        val prefix = firstLine.substring(0, metadataStart).trimEnd()
        val suffixStart = endTokenEndIndex(lastLine, block.blockId)
        val suffix = suffixStart?.let { lastLine.substring(it).trim() }.orEmpty()

        if (prefix.isNotBlank() && suffix.isNotBlank() && !prefix.trimStart().startsWith("//") && !prefix.trimStart().startsWith("#")) {
            return CommentSyntax.Block(prefix, suffix)
        }

        if (prefix.isNotBlank()) {
            return CommentSyntax.Line(prefix.trimEnd())
        }

        return null
    }

    private fun startAutoPaging(editor: Editor, context: CurrentBlockContext) {
        if (!applicationState.paginationSettings().autoPageEnabled) {
            CommentMasterNotifier.warn(project, "TXT 自动翻页已在设置中关闭。")
            return
        }

        stopAutoPaging(renderInactiveStatus = true)

        activeBlock = ActiveReadingBlock(context.block.blockId, context.block.docId, editor.document)
        applicationState.upsertBlock(
            context.block.blockId,
            context.block.docId,
            editor.virtualFileUrl(),
            project.name,
            project.basePath.orEmpty(),
        )

        lateinit var timer: Timer
        val focusListener = object : FocusAdapter() {
            override fun focusLost(event: FocusEvent) {
                ApplicationManager.getApplication().invokeLater {
                    val session = autoPagingSession ?: return@invokeLater
                    if (session.editor === editor && !editorHasFocus(editor)) {
                        stopAutoPaging(renderInactiveStatus = true)
                    }
                }
            }
        }
        timer = Timer(applicationState.paginationSettings().autoPageIntervalSeconds * 1000) {
            val session = autoPagingSession ?: return@Timer
            if (session.editor !== editor || !editorHasFocus(editor)) {
                stopAutoPaging(renderInactiveStatus = true)
                return@Timer
            }

            val handled = turnPage(editor, PageDirection.NEXT)
            if (!handled) {
                stopAutoPaging(renderInactiveStatus = true)
            }
        }

        autoPagingSession = AutoPagingSession(
            editor = editor,
            document = editor.document,
            blockId = context.block.blockId,
            docId = context.block.docId,
            timer = timer,
            focusListener = focusListener,
        )
        editor.contentComponent.addFocusListener(focusListener)
        timer.start()

        replaceBlock(
            editor = editor,
            syntax = context.syntax,
            block = context.block,
            documentState = context.documentState,
            lineOffset = applicationState.getProgress(context.documentState.docId),
            settings = applicationState.paginationSettings(),
        )
    }

    private fun renderAutoPagingInactive(session: AutoPagingSession) {
        val block = CommentBlockParser.findByBlockId(session.editor.document.charsSequence, session.blockId) ?: return
        val documentState = applicationState.findDocument(session.docId) ?: return
        val syntax = inferSyntaxFromBlock(session.editor.document, block) ?: return

        replaceBlock(
            editor = session.editor,
            syntax = syntax,
            block = block,
            documentState = documentState,
            lineOffset = applicationState.getProgress(session.docId),
            settings = applicationState.paginationSettings(),
            moveCaretToBlockStart = false,
        )
    }

    private fun isAutoPagingActive(editor: Editor, blockId: String): Boolean {
        val session = autoPagingSession ?: return false
        return session.editor === editor && session.document === editor.document && session.blockId == blockId
    }

    private fun editorHasFocus(editor: Editor): Boolean {
        val focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner ?: return false
        return focusOwner === editor.contentComponent || editor.component.isAncestorOf(focusOwner)
    }

    private fun endTokenEndIndex(line: String, blockId: String): Int? {
        val visibleEnd = line.indexOf(CommentBlockParser.END_MARKER)
            .takeIf { it >= 0 }
            ?.let { it + CommentBlockParser.END_MARKER.length }
        val legacyVisibleEnd = line.indexOf(LEGACY_END_MARKER)
            .takeIf { it >= 0 }
            ?.let { it + LEGACY_END_MARKER.length }
        val hiddenEnd = Regex("""blockId=${Regex.escape(blockId)}\s+end""")
            .find(line)
            ?.range
            ?.last
            ?.plus(1)

        return listOfNotNull(visibleEnd, legacyVisibleEnd, hiddenEnd).minOrNull()
    }

    private fun bossKeyPlaceholder(syntax: CommentSyntax, template: String): String {
        val text = CommentMasterApplicationService.normalizeMultilineSetting(template)
        return when (syntax) {
            is CommentSyntax.Block -> blockBossKeyPlaceholder(syntax, text)
            is CommentSyntax.Line -> lineBossKeyPlaceholder(syntax, text)
        }
    }

    private fun blockBossKeyPlaceholder(syntax: CommentSyntax.Block, template: String): String {
        if (template.isBlank()) {
            return "${syntax.prefix} ${syntax.suffix}"
        }

        val escapedLines = template.lines().map { it.replace(syntax.suffix, spacedToken(syntax.suffix)) }
        val lines = mutableListOf(syntax.prefix)
        for (line in escapedLines) {
            lines += if (line.isEmpty()) " *" else " * $line"
        }
        lines += " ${syntax.suffix}"
        return lines.joinToString("\n")
    }

    private fun lineBossKeyPlaceholder(syntax: CommentSyntax.Line, template: String): String {
        if (template.isBlank()) {
            return syntax.prefix
        }

        return template.lines().joinToString("\n") { line ->
            if (line.isEmpty()) syntax.prefix else "${syntax.prefix} $line"
        }
    }

    private fun spacedToken(token: String): String =
        token.toCharArray().joinToString(" ")

    private companion object {
        const val LEGACY_END_MARKER = "TXT_COMMENT_PAGER_END"
    }

    private fun Editor.virtualFileUrl(): String =
        FileDocumentManager.getInstance().getFile(document)?.url.orEmpty()

    private data class ActiveReadingBlock(
        val blockId: String,
        val docId: String,
        val document: Document,
    )

    private data class AutoPagingSession(
        val editor: Editor,
        val document: Document,
        val blockId: String,
        val docId: String,
        val timer: Timer,
        val focusListener: FocusListener,
    )

    private data class HiddenReadingBlock(
        val blockId: String,
        val docId: String,
        val document: Document,
        val startOffset: Int,
        val placeholderText: String,
        val originalText: String,
    )

    private data class CurrentBlockContext(
        val block: ParsedCommentBlock,
        val documentState: TxtDocumentState,
        val syntax: CommentSyntax,
    )

    private data class InsertionText(
        val text: String,
        val blockStartOffset: Int,
    )
}
