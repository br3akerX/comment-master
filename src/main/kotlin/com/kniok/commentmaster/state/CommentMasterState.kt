package com.kniok.commentmaster.state

class CommentMasterState {
    var documents: MutableList<TxtDocumentState> = mutableListOf()
    var progresses: MutableList<TxtProgressState> = mutableListOf()
    var blocks: MutableList<TxtBlockState> = mutableListOf()
    var migratedToApplicationState: Boolean = false
}

class CommentMasterApplicationState {
    var settings: TxtPaginationSettingsState = TxtPaginationSettingsState()
    var documents: MutableList<TxtDocumentState> = mutableListOf()
    var progresses: MutableList<TxtProgressState> = mutableListOf()
    var blocks: MutableList<TxtBlockState> = mutableListOf()
}

class TxtPaginationSettingsState {
    var maxLinesPerPage: Int = 20
    var maxCharsPerLine: Int = 80
    var autoPageEnabled: Boolean = true
    var autoPageIntervalSeconds: Int = 30
    var showTitleBar: Boolean = true
    var showFileNameLine: Boolean = true
    var showStartMarker: Boolean = true
    var showContentMarker: Boolean = true
    var showEndMarker: Boolean = true
    var chapterTitleRegex: String = ""
    var bossKeyTemplate: String = ""
}

class TxtDocumentState {
    var docId: String = ""
    var fileName: String = ""
    var title: String = ""
    var chapters: MutableList<TxtChapterState> = mutableListOf()
    var contentHash: String = ""
    var contentFileName: String = ""
    var lineCount: Int = 0
    var cachedMaxCharsPerLine: Int = 0
    var cachedWrappedLineCount: Int = 0
    var importedAtEpochMillis: Long = 0L
    var updatedAtEpochMillis: Long = 0L
    var lines: MutableList<String> = mutableListOf()
}

class TxtChapterState {
    var title: String = ""
    var lineOffset: Int = 0
}

class TxtProgressState {
    var docId: String = ""
    var currentLineOffset: Int = 0
}

class TxtBlockState {
    var blockId: String = ""
    var docId: String = ""
    var fileUrl: String = ""
    var projectName: String = ""
    var projectPath: String = ""
    var createdAtEpochMillis: Long = 0L
    var lastSeenAtEpochMillis: Long = 0L
}
