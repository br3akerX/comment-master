package com.kniok.commentmaster.util

import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.project.Project

object CommentMasterNotifier {
    private const val GROUP_ID = "Comment Master"

    fun info(project: Project, message: String) {
        notify(project, message, NotificationType.INFORMATION)
    }

    fun warn(project: Project, message: String) {
        notify(project, message, NotificationType.WARNING)
    }

    fun error(project: Project, message: String) {
        notify(project, message, NotificationType.ERROR)
    }

    private fun notify(project: Project, message: String, type: NotificationType) {
        NotificationGroupManager.getInstance()
            .getNotificationGroup(GROUP_ID)
            .createNotification(message, type)
            .notify(project)
    }
}
