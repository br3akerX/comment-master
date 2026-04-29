package com.kniok.commentmaster.startup

import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.actionSystem.IdeActions
import com.intellij.openapi.components.service
import com.intellij.openapi.editor.Caret
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.actionSystem.EditorActionHandler
import com.intellij.openapi.editor.actionSystem.EditorActionManager
import com.intellij.openapi.editor.actionSystem.TypedActionHandler
import com.intellij.openapi.editor.event.CaretEvent
import com.intellij.openapi.editor.event.CaretListener
import com.intellij.openapi.project.Project
import com.kniok.commentmaster.pager.PageDirection
import com.kniok.commentmaster.state.CommentMasterProjectService
import java.util.concurrent.atomic.AtomicBoolean

object CommentMasterInputHandlers {
    private val registered = AtomicBoolean(false)

    fun register() {
        if (!registered.compareAndSet(false, true)) {
            return
        }

        val actionManager = EditorActionManager.getInstance()
        val originalLeft = actionManager.getActionHandler(IdeActions.ACTION_EDITOR_MOVE_CARET_LEFT)
        val originalRight = actionManager.getActionHandler(IdeActions.ACTION_EDITOR_MOVE_CARET_RIGHT)
        val originalUp = actionManager.getActionHandler(IdeActions.ACTION_EDITOR_MOVE_CARET_UP)
        val originalDown = actionManager.getActionHandler(IdeActions.ACTION_EDITOR_MOVE_CARET_DOWN)
        val originalEscape = actionManager.getActionHandler(IdeActions.ACTION_EDITOR_ESCAPE)
        val originalTyped = actionManager.typedAction.rawHandler

        actionManager.setActionHandler(
            IdeActions.ACTION_EDITOR_MOVE_CARET_LEFT,
            PagingActionHandler(originalLeft, PageDirection.PREVIOUS),
        )
        actionManager.setActionHandler(
            IdeActions.ACTION_EDITOR_MOVE_CARET_RIGHT,
            PagingActionHandler(originalRight, PageDirection.NEXT),
        )
        actionManager.setActionHandler(
            IdeActions.ACTION_EDITOR_MOVE_CARET_UP,
            BossKeyActionHandler(originalUp, BossKeyAction.RESTORE),
        )
        actionManager.setActionHandler(
            IdeActions.ACTION_EDITOR_MOVE_CARET_DOWN,
            BossKeyActionHandler(originalDown, BossKeyAction.HIDE),
        )
        actionManager.setActionHandler(
            IdeActions.ACTION_EDITOR_ESCAPE,
            EscapeActionHandler(originalEscape),
        )
        actionManager.typedAction.setupRawHandler(ExitReadingModeOnTypeHandler(originalTyped))

        EditorFactory.getInstance().eventMulticaster.addCaretListener(
            object : CaretListener {
                override fun caretPositionChanged(event: CaretEvent) {
                    val project = event.editor.project ?: return
                    val service = project.service<CommentMasterProjectService>()

                    if (!service.isInternalEditorUpdate()) {
                        service.handleCaretMove(event.editor)
                    }
                }
            },
        )
    }

    private class PagingActionHandler(
        private val original: EditorActionHandler,
        private val direction: PageDirection,
    ) : EditorActionHandler() {
        override fun doExecute(editor: Editor, caret: Caret?, dataContext: DataContext) {
            val project = project(editor, dataContext)
            val handled = project
                ?.service<CommentMasterProjectService>()
                ?.turnPage(editor, direction) == true

            if (!handled) {
                original.execute(editor, caret, dataContext)
            }
        }

        override fun isEnabledForCaret(editor: Editor, caret: Caret, dataContext: DataContext): Boolean =
            true
    }

    private class BossKeyActionHandler(
        private val original: EditorActionHandler,
        private val action: BossKeyAction,
    ) : EditorActionHandler() {
        override fun doExecute(editor: Editor, caret: Caret?, dataContext: DataContext) {
            val service = project(editor, dataContext)
                ?.service<CommentMasterProjectService>()
            val handled = when (action) {
                BossKeyAction.HIDE -> service?.hideActiveReadingBlock(editor)
                BossKeyAction.RESTORE -> service?.restoreHiddenReadingBlock(editor)
            } == true

            if (!handled) {
                original.execute(editor, caret, dataContext)
            }
        }

        override fun isEnabledForCaret(editor: Editor, caret: Caret, dataContext: DataContext): Boolean =
            true
    }

    private class EscapeActionHandler(
        private val original: EditorActionHandler,
    ) : EditorActionHandler() {
        override fun doExecute(editor: Editor, caret: Caret?, dataContext: DataContext) {
            val project = project(editor, dataContext)
            val exited = project
                ?.service<CommentMasterProjectService>()
                ?.exitReadingMode() == true

            if (!exited) {
                original.execute(editor, caret, dataContext)
            }
        }

        override fun isEnabledForCaret(editor: Editor, caret: Caret, dataContext: DataContext): Boolean =
            true
    }

    private class ExitReadingModeOnTypeHandler(
        private val original: TypedActionHandler,
    ) : TypedActionHandler {
        override fun execute(editor: Editor, charTyped: Char, dataContext: DataContext) {
            project(editor, dataContext)
                ?.service<CommentMasterProjectService>()
                ?.exitReadingMode()

            original.execute(editor, charTyped, dataContext)
        }
    }

    private fun project(editor: Editor, dataContext: DataContext): Project? =
        editor.project ?: CommonDataKeys.PROJECT.getData(dataContext)

    private enum class BossKeyAction {
        HIDE,
        RESTORE,
    }
}
