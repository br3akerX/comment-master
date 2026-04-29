package com.kniok.commentmaster.actions

import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.components.service
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.ui.SimpleListCellRenderer
import com.intellij.util.Consumer
import com.intellij.util.Function
import com.kniok.commentmaster.state.TxtChapterJumpTarget
import com.kniok.commentmaster.state.CommentMasterProjectService
import com.kniok.commentmaster.util.CommentMasterNotifier
import java.awt.Dimension

class JumpToChapterAction : DumbAwareAction() {
    override fun actionPerformed(event: AnActionEvent) {
        val project = event.project ?: return
        val editor = event.getData(CommonDataKeys.EDITOR) ?: return
        val service = project.service<CommentMasterProjectService>()
        val targets = service.chapterJumpTargets(editor, showMessage = true)
        if (targets.isEmpty()) {
            return
        }

        JBPopupFactory.getInstance()
            .createPopupChooserBuilder(targets)
            .setTitle("跳转到 TXT 章节")
            .setNamerForFiltering(Function { it.filterText() })
            .setFilterAlwaysVisible(true)
            .setAutoPackHeightOnFiltering(true)
            .setVisibleRowCount(targets.size.coerceIn(8, 20))
            .setMinSize(Dimension(420, 280))
            .setRenderer(SimpleListCellRenderer.create("", Function<TxtChapterJumpTarget, String> { it.displayText() }))
            .setItemChosenCallback(
                Consumer { target ->
                    if (service.jumpToChapter(editor, target.lineOffset)) {
                        CommentMasterNotifier.info(project, "已跳转到章节：${target.title}")
                    }
                },
            )
            .createPopup()
            .showInBestPositionFor(editor)
    }

    override fun update(event: AnActionEvent) {
        val project = event.project
        val editor = event.getData(CommonDataKeys.EDITOR)
        val targets = if (project != null && editor != null) {
            project.service<CommentMasterProjectService>().chapterJumpTargets(editor, showMessage = false)
        } else {
            emptyList()
        }

        event.presentation.isEnabledAndVisible = targets.isNotEmpty()
    }

    private fun TxtChapterJumpTarget.displayText(): String =
        "$number. $title"

    private fun TxtChapterJumpTarget.filterText(): String =
        "$number $title"
}
