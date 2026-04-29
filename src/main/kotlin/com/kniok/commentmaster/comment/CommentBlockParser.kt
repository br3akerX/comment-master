package com.kniok.commentmaster.comment

object CommentBlockParser {
    const val START_MARKER = "COMMENT_MASTER_START"
    const val CONTENT_MARKER = "COMMENT_MASTER_CONTENT"
    const val END_MARKER = "COMMENT_MASTER_END"
    private const val LEGACY_START_MARKER = "TXT_COMMENT_PAGER_START"
    private const val LEGACY_END_MARKER = "TXT_COMMENT_PAGER_END"

    private val metadataRegex = Regex(
        """(?:(?:$START_MARKER|$LEGACY_START_MARKER)\s+)?docId=([^\s]+)\s+blockId=([^\s]+)\s+page=(\d+)/(\d+)\s+offset=(\d+)""",
    )

    fun findAt(text: CharSequence, offset: Int): ParsedCommentBlock? {
        val value = text.toString()
        val safeOffset = offset.coerceIn(0, value.length)
        return findAll(value).firstOrNull { block ->
            safeOffset >= block.startOffset && safeOffset <= block.endOffset
        }
    }

    fun findByBlockId(text: CharSequence, blockId: String): ParsedCommentBlock? =
        findAll(text).firstOrNull { it.blockId == blockId }

    fun findAll(text: CharSequence): List<ParsedCommentBlock> {
        val value = text.toString()
        val blocks = mutableListOf<ParsedCommentBlock>()
        var searchStart = 0

        while (searchStart < value.length) {
            val match = metadataRegex.find(value, searchStart)
            if (match == null) {
                break
            }

            val block = parseMetadataMatch(value, match)
            if (block != null) {
                blocks.add(block)
                searchStart = block.endOffset
            } else {
                searchStart = match.range.last + 1
            }
        }

        return blocks
    }

    private fun parseMetadataMatch(text: String, match: MatchResult): ParsedCommentBlock? {
        val startLineStart = lineStartOffset(text, match.range.first)
        val startLineEnd = lineEndOffset(text, match.range.first)
        val endTokenStart = endTokenStartOffset(text, startLineEnd, match.groupValues[2]) ?: return null
        val nextMetadata = metadataRegex.find(text, match.range.last + 1)
        if (nextMetadata != null && nextMetadata.range.first < endTokenStart) {
            return null
        }
        val endLineEnd = lineEndOffset(text, endTokenStart)
        return ParsedCommentBlock(
            startOffset = startLineStart,
            endOffset = endLineEnd,
            docId = match.groupValues[1],
            blockId = match.groupValues[2],
            pageNumber = match.groupValues[3].toInt(),
            totalPages = match.groupValues[4].toInt(),
            lineOffset = match.groupValues[5].toInt(),
        )
    }

    private fun endTokenStartOffset(text: String, searchStart: Int, blockId: String): Int? {
        val visibleEndIndex = text.indexOf(END_MARKER, searchStart).takeIf { it >= 0 }
        val legacyVisibleEndIndex = text.indexOf(LEGACY_END_MARKER, searchStart).takeIf { it >= 0 }
        val hiddenEndIndex = hiddenEndRegex(blockId).find(text, searchStart)?.range?.first
        return listOfNotNull(visibleEndIndex, legacyVisibleEndIndex, hiddenEndIndex).minOrNull()
    }

    private fun hiddenEndRegex(blockId: String): Regex =
        Regex("""blockId=${Regex.escape(blockId)}\s+end""")

    private fun lineStartOffset(text: String, offset: Int): Int {
        val previousNewline = text.lastIndexOf('\n', offset.coerceAtMost(text.length - 1))
        return if (previousNewline < 0) 0 else previousNewline + 1
    }

    private fun lineEndOffset(text: String, offset: Int): Int {
        val nextNewline = text.indexOf('\n', offset)
        return if (nextNewline < 0) text.length else nextNewline
    }
}

data class ParsedCommentBlock(
    val startOffset: Int,
    val endOffset: Int,
    val docId: String,
    val blockId: String,
    val pageNumber: Int,
    val totalPages: Int,
    val lineOffset: Int,
)
