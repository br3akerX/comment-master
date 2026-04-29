package com.kniok.commentmaster.actions

import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.components.service
import com.intellij.openapi.editor.Document
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiFile
import com.kniok.commentmaster.encoding.TxtEncodingChooser
import com.kniok.commentmaster.encoding.TxtTextDecoder
import com.kniok.commentmaster.state.CommentMasterProjectService
import com.kniok.commentmaster.util.CommentMasterNotifier

class ImportTxtAction : DumbAwareAction() {
    override fun actionPerformed(event: AnActionEvent) {
        val project = event.project ?: return
        val editor = event.getData(CommonDataKeys.EDITOR)
        val psiFile = editor?.let { event.getData(CommonDataKeys.PSI_FILE) ?: psiFileFor(project, it.document) }

        if (editor == null || psiFile == null) {
            CommentMasterNotifier.warn(project, "请先打开可写的编辑器，并把光标放到要插入的位置。")
            return
        }

        val descriptor = FileChooserDescriptorFactory.createSingleFileDescriptor("txt")
            .withTitle("导入 TXT 分页注释")
            .withDescription("选择要插入为分页注释的 TXT 文件。")

        FileChooser.chooseFile(descriptor, project, null) { selectedFile ->
            if (!selectedFile.extension.equals("txt", ignoreCase = true)) {
                CommentMasterNotifier.warn(project, "请选择 .txt 文件。")
                return@chooseFile
            }

            val choice = TxtEncodingChooser.choose("导入 TXT 分页注释") ?: return@chooseFile
            val decoded = runCatching {
                TxtTextDecoder.decode(selectedFile.contentsToByteArray(), choice)
            }.onFailure { error ->
                CommentMasterNotifier.error(project, error.message ?: "读取 TXT 失败。")
            }.getOrNull() ?: return@chooseFile

            project.service<CommentMasterProjectService>()
                .importTxt(editor, psiFile, selectedFile.name, decoded.text, TxtEncodingChooser.summary(decoded))
        }
    }

    override fun update(event: AnActionEvent) {
        val project = event.project
        val editor = event.getData(CommonDataKeys.EDITOR)
        val psiFile = if (project != null && editor != null) {
            event.getData(CommonDataKeys.PSI_FILE) ?: psiFileFor(project, editor.document)
        } else {
            null
        }

        event.presentation.isVisible = project != null
        event.presentation.isEnabled = project != null && editor != null && psiFile != null && editor.document.isWritable
    }

    private fun psiFileFor(project: Project, document: Document): PsiFile? {
        FileDocumentManager.getInstance().getFile(document) ?: return null
        return PsiDocumentManager.getInstance(project).getPsiFile(document)
    }
}
