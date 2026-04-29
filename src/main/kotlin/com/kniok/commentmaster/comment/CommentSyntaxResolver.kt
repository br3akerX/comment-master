package com.kniok.commentmaster.comment

import com.intellij.lang.Language
import com.intellij.lang.LanguageCommenters
import com.intellij.psi.PsiFile

object CommentSyntaxResolver {
    fun resolve(psiFile: PsiFile, offset: Int): CommentSyntax? {
        val languages = linkedSetOf<Language>()
        val element = if (psiFile.textLength > 0) {
            psiFile.findElementAt(offset.coerceIn(0, psiFile.textLength - 1))
        } else {
            null
        }

        if (element != null) {
            languages.add(element.language)
        }

        languages.add(psiFile.language)
        languages.addAll(psiFile.viewProvider.languages)

        for (language in languages) {
            val commenter = LanguageCommenters.INSTANCE.forLanguage(language) ?: continue
            val blockPrefix = commenter.blockCommentPrefix
            val blockSuffix = commenter.blockCommentSuffix

            if (!blockPrefix.isNullOrBlank() && !blockSuffix.isNullOrBlank()) {
                return CommentSyntax.Block(blockPrefix, blockSuffix)
            }

            val linePrefix = commenter.lineCommentPrefix
            if (!linePrefix.isNullOrBlank()) {
                return CommentSyntax.Line(linePrefix)
            }
        }

        return null
    }
}
