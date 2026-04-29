package com.kniok.commentmaster.comment

sealed class CommentSyntax {
    data class Block(
        val prefix: String,
        val suffix: String,
    ) : CommentSyntax()

    data class Line(
        val prefix: String,
    ) : CommentSyntax()
}
