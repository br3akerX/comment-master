package com.kniok.commentmaster.actions

import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.components.service
import com.intellij.openapi.project.DumbAwareAction
import com.kniok.commentmaster.state.CommentMasterProjectService
import com.kniok.commentmaster.util.CommentMasterNotifier

class ExitReadingModeAction : DumbAwareAction() {
    override fun actionPerformed(event: AnActionEvent) {
        val project = event.project ?: return
        val exited = project.service<CommentMasterProjectService>().exitReadingMode()

        if (exited) {
            CommentMasterNotifier.info(project, "TXT 注释阅读模式已退出。")
        }
    }

    override fun update(event: AnActionEvent) {
        val project = event.project
        val active = project?.service<CommentMasterProjectService>()?.isReadingModeActive() == true

        event.presentation.isEnabledAndVisible = active
    }
}
