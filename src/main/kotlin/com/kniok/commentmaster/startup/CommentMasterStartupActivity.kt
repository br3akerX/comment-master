package com.kniok.commentmaster.startup

import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.StartupActivity
import com.intellij.openapi.components.service
import com.kniok.commentmaster.state.CommentMasterProjectService

class CommentMasterStartupActivity : StartupActivity {
    override fun runActivity(project: Project) {
        project.service<CommentMasterProjectService>().migrateLegacyStateIfNeeded()
        CommentMasterInputHandlers.register()
    }
}
