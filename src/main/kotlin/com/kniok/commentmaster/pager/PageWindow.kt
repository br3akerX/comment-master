package com.kniok.commentmaster.pager

data class PageWindow(
    val startLineOffset: Int,
    val endLineOffset: Int,
    val pageNumber: Int,
    val totalPages: Int,
    val pageSize: Int,
)
