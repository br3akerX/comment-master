package com.kniok.commentmaster.pager

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/* docId=txt-70e1ce8351de6f1441cce8d1 blockId=block-6c903ed5-26ba-49ac-a131-473906410225 page=5245/54589 offset=26221
 * 修罗天帝 > 第296章 当回恶人 5245/54589 [auto:off]
 * 　　唐玉真更激动，还有些不敢相信。真让我找到太公雷煌的墓了？我是在做梦吗？幸福来得太突然了。
 * 　　秦命正要出手，一位傀儡却淡笑：“我来吧。”
 * 　　白小纯带着众人退到草地边缘，那傀儡跪伏到地上，低下头，闭上眼，静了小会儿，一声低喝，广袤的草地剧
 * 烈一颤，像是被某种力量凶狠的撞击了一下，紧接着开始出现细密的沙沙声，成片的土尘腾空而起，越来越多，像
 * 是蒸汽般在高空云集，整片草地上层很快充斥了无尽的尘土，全部都是从地面腾起的。
 * blockId=block-6c903ed5-26ba-49ac-a131-473906410225 end */

object TxtPaginator {
    const val DEFAULT_MAX_LINES_PER_PAGE = 20
    const val DEFAULT_MAX_CHARS_PER_LINE = 80
    const val MIN_LINES_PER_PAGE = 1
    const val MAX_LINES_PER_PAGE = 200
    const val MIN_CHARS_PER_LINE = 10
    const val MAX_CHARS_PER_LINE = 500

    fun sanitizeMaxLinesPerPage(value: Int): Int =
        value.coerceIn(MIN_LINES_PER_PAGE, MAX_LINES_PER_PAGE)

    fun sanitizeMaxCharsPerLine(value: Int): Int =
        value.coerceIn(MIN_CHARS_PER_LINE, MAX_CHARS_PER_LINE)

    fun softWrapLines(lines: List<String>, maxCharsPerLine: Int): List<String> {
        return softWrapLineMappings(lines, maxCharsPerLine).map { it.text }
    }

    fun wrappedLineOffsetForOriginalLine(
        lines: List<String>,
        originalLineOffset: Int,
        maxCharsPerLine: Int,
    ): Int {
        val targetOriginalLine = originalLineOffset.coerceIn(0, max(0, lines.lastIndex))
        return softWrapIndex(lines, maxCharsPerLine).wrappedOffsetForOriginalLine(targetOriginalLine)
    }

    fun softWrapLineMappings(lines: List<String>, maxCharsPerLine: Int): List<SoftWrappedLine> {
        val safeMaxChars = sanitizeMaxCharsPerLine(maxCharsPerLine)
        if (lines.isEmpty()) {
            return listOf(SoftWrappedLine(text = "", originalLineOffset = 0))
        }

        val wrapped = mutableListOf<SoftWrappedLine>()
        for ((lineOffset, line) in lines.withIndex()) {
            if (line.isEmpty()) {
                wrapped += SoftWrappedLine(text = "", originalLineOffset = lineOffset)
                continue
            }

            var startIndex = 0
            while (startIndex < line.length) {
                val endIndex = endIndexAfterCodePoints(line, startIndex, safeMaxChars)
                wrapped += SoftWrappedLine(
                    text = line.substring(startIndex, endIndex),
                    originalLineOffset = lineOffset,
                )
                startIndex = endIndex
            }
        }

        return if (wrapped.isEmpty()) listOf(SoftWrappedLine(text = "", originalLineOffset = 0)) else wrapped
    }

    fun softWrapIndex(lines: List<String>, maxCharsPerLine: Int): SoftWrapIndex {
        val safeMaxChars = sanitizeMaxCharsPerLine(maxCharsPerLine)
        if (lines.isEmpty()) {
            return SoftWrapIndex(
                lineStartOffsets = intArrayOf(0),
                wrappedLineCount = 1,
                maxCharsPerLine = safeMaxChars,
            )
        }

        val lineStartOffsets = IntArray(lines.size)
        var wrappedLineCount = 0
        for ((lineOffset, line) in lines.withIndex()) {
            lineStartOffsets[lineOffset] = wrappedLineCount
            wrappedLineCount += wrappedSegmentCount(line, safeMaxChars)
        }

        return SoftWrapIndex(
            lineStartOffsets = lineStartOffsets,
            wrappedLineCount = max(1, wrappedLineCount),
            maxCharsPerLine = safeMaxChars,
        )
    }

    fun page(
        lines: List<String>,
        index: SoftWrapIndex,
        requestedStartLineOffset: Int,
        pageSize: Int,
    ): WrappedPage {
        val window = window(index.wrappedLineCount, requestedStartLineOffset, pageSize)
        return WrappedPage(
            lines = slice(lines, index, window.startLineOffset, window.endLineOffset),
            window = window,
            wrappedLineCount = index.wrappedLineCount,
        )
    }

    fun window(lines: List<String>, requestedStartLineOffset: Int, pageSize: Int): PageWindow {
        return window(lines.size, requestedStartLineOffset, pageSize)
    }

    fun window(lineCount: Int, requestedStartLineOffset: Int, pageSize: Int): PageWindow {
        val safeLineCount = max(1, lineCount)
        val safePageSize = max(1, pageSize)
        val start = clampStartOffset(requestedStartLineOffset, safeLineCount, safePageSize)
        val end = min(start + safePageSize, safeLineCount)
        val total = max(1, ceil(safeLineCount.toDouble() / safePageSize.toDouble()).toInt())

        return PageWindow(
            startLineOffset = start,
            endLineOffset = end,
            pageNumber = start / safePageSize + 1,
            totalPages = total,
            pageSize = safePageSize,
        )
    }

    fun turn(lines: List<String>, currentStartLineOffset: Int, pageSize: Int, direction: PageDirection): Int {
        return turn(lines.size, currentStartLineOffset, pageSize, direction)
    }

    fun turn(lineCount: Int, currentStartLineOffset: Int, pageSize: Int, direction: PageDirection): Int {
        val safeLineCount = max(1, lineCount)
        val safePageSize = max(1, pageSize)
        val current = clampStartOffset(currentStartLineOffset, safeLineCount, safePageSize)

        val requested = when (direction) {
            PageDirection.PREVIOUS -> current - safePageSize
            PageDirection.NEXT -> current + safePageSize
        }

        return clampStartOffset(requested, safeLineCount, safePageSize)
    }

    fun clampStartOffset(requestedStartLineOffset: Int, lineCount: Int, pageSize: Int): Int {
        val safeLineCount = max(1, lineCount)
        val safePageSize = max(1, pageSize)
        val lastPageStart = ((safeLineCount - 1) / safePageSize) * safePageSize

        return requestedStartLineOffset.coerceIn(0, lastPageStart)
    }

    private fun slice(
        lines: List<String>,
        index: SoftWrapIndex,
        startWrappedOffset: Int,
        endWrappedOffset: Int,
    ): List<SoftWrappedLine> {
        if (lines.isEmpty()) {
            return listOf(SoftWrappedLine(text = "", originalLineOffset = 0))
        }

        val safeStart = startWrappedOffset.coerceIn(0, index.wrappedLineCount)
        val safeEnd = endWrappedOffset.coerceIn(safeStart, index.wrappedLineCount)
        val pageLines = mutableListOf<SoftWrappedLine>()
        var lineOffset = index.originalLineOffsetForWrappedLine(safeStart)

        while (lineOffset < lines.size && pageLines.size < safeEnd - safeStart) {
            val line = lines[lineOffset]
            val lineWrappedStart = index.wrappedOffsetForOriginalLine(lineOffset)
            val segmentCount = wrappedSegmentCount(line, index.maxCharsPerLine)
            val firstSegment = max(0, safeStart - lineWrappedStart)
            val lastSegmentExclusive = min(segmentCount, safeEnd - lineWrappedStart)

            if (firstSegment < lastSegmentExclusive) {
                pageLines += wrappedLineSegments(
                    line = line,
                    originalLineOffset = lineOffset,
                    firstSegment = firstSegment,
                    lastSegmentExclusive = lastSegmentExclusive,
                    maxCharsPerLine = index.maxCharsPerLine,
                )
            }

            lineOffset++
        }

        return pageLines.ifEmpty { listOf(SoftWrappedLine(text = "", originalLineOffset = 0)) }
    }

    private fun wrappedLineSegments(
        line: String,
        originalLineOffset: Int,
        firstSegment: Int,
        lastSegmentExclusive: Int,
        maxCharsPerLine: Int,
    ): List<SoftWrappedLine> {
        if (line.isEmpty()) {
            return listOf(SoftWrappedLine(text = "", originalLineOffset = originalLineOffset))
                .drop(firstSegment)
                .take(lastSegmentExclusive - firstSegment)
        }

        val segments = mutableListOf<SoftWrappedLine>()
        var startIndex = charIndexAfterCodePoints(line, firstSegment * maxCharsPerLine)
        for (segment in firstSegment until lastSegmentExclusive) {
            val endIndex = endIndexAfterCodePoints(line, startIndex, maxCharsPerLine)
            segments += SoftWrappedLine(
                text = line.substring(startIndex, endIndex),
                originalLineOffset = originalLineOffset,
            )
            startIndex = endIndex
        }

        return segments
    }

    private fun wrappedSegmentCount(value: String, maxCharsPerLine: Int): Int {
        if (value.isEmpty()) {
            return 1
        }

        var index = 0
        var segments = 0
        while (index < value.length) {
            index = endIndexAfterCodePoints(value, index, maxCharsPerLine)
            segments++
        }

        return max(1, segments)
    }

    private fun endIndexAfterCodePoints(value: String, startIndex: Int, maxCodePoints: Int): Int {
        var index = startIndex
        var count = 0

        while (index < value.length && count < maxCodePoints) {
            val codePoint = value.codePointAt(index)
            index += Character.charCount(codePoint)
            count++
        }

        return index
    }

    private fun charIndexAfterCodePoints(value: String, codePointCount: Int): Int {
        var index = 0
        var count = 0

        while (index < value.length && count < codePointCount) {
            val codePoint = value.codePointAt(index)
            index += Character.charCount(codePoint)
            count++
        }

        return index
    }
}

class SoftWrapIndex(
    private val lineStartOffsets: IntArray,
    val wrappedLineCount: Int,
    val maxCharsPerLine: Int,
) {
    fun wrappedOffsetForOriginalLine(originalLineOffset: Int): Int {
        if (lineStartOffsets.isEmpty()) {
            return 0
        }

        return lineStartOffsets[originalLineOffset.coerceIn(0, lineStartOffsets.lastIndex)]
    }

    fun originalLineOffsetForWrappedLine(wrappedLineOffset: Int): Int {
        if (lineStartOffsets.isEmpty()) {
            return 0
        }

        val target = wrappedLineOffset.coerceIn(0, (wrappedLineCount - 1).coerceAtLeast(0))
        var low = 0
        var high = lineStartOffsets.lastIndex
        var result = 0

        while (low <= high) {
            val middle = (low + high) ushr 1
            if (lineStartOffsets[middle] <= target) {
                result = middle
                low = middle + 1
            } else {
                high = middle - 1
            }
        }

        return result
    }
}

data class SoftWrappedLine(
    val text: String,
    val originalLineOffset: Int,
)

data class WrappedPage(
    val lines: List<SoftWrappedLine>,
    val window: PageWindow,
    val wrappedLineCount: Int,
)
