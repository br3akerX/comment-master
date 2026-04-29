package com.kniok.commentmaster.actions

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.components.service
import com.intellij.openapi.project.DumbAwareAction
import com.kniok.commentmaster.state.CommentMasterApplicationService
import com.kniok.commentmaster.state.CommentMasterProjectService
import com.kniok.commentmaster.util.CommentMasterNotifier

class ToggleAutoPageAction : DumbAwareAction() {
    override fun actionPerformed(event: AnActionEvent) {
        val project = event.project ?: return
        val editor = event.getData(CommonDataKeys.EDITOR) ?: return
        val enabled = project.service<CommentMasterProjectService>().toggleAutoPaging(editor) ?: return

        if (enabled) {
            CommentMasterNotifier.info(project, "TXT 自动翻页已开启。")
        } else {
            CommentMasterNotifier.info(project, "TXT 自动翻页已关闭。")
        }
    }

    override fun update(event: AnActionEvent) {
        val project = event.project
        val editor = event.getData(CommonDataKeys.EDITOR)
        val service = project?.service<CommentMasterProjectService>()
        val autoPageEnabled = ApplicationManager.getApplication()
            .getService(CommentMasterApplicationService::class.java)
            .paginationSettings()
            .autoPageEnabled

        event.presentation.isEnabledAndVisible = project != null && editor != null
        event.presentation.isEnabled = project != null && editor != null && autoPageEnabled
        event.presentation.text = if (editor != null && service?.isAutoPagingActive(editor) == true) {
            "关闭 TXT 自动翻页"
        } else if (!autoPageEnabled) {
            "TXT 自动翻页已禁用"
        } else {
            "开启 TXT 自动翻页"
        }
    }
}
