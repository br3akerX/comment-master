package com.kniok.commentmaster.state

object TxtTitleDetector {
    private const val TITLE_SCAN_LIMIT = 40
    private const val MAX_TITLE_CODE_POINTS = 80
    private const val MAX_SHORT_TITLE_CODE_POINTS = 40

    private val explicitBookTitlePatterns = listOf(
        Regex("""^《([^》]{1,80})》"""),
        Regex("""^(?:书名|标题|作品名|小说名)\s*[:：]\s*(.{1,80})$"""),
        Regex("""^(?i:Title)\s*[:：]\s*(.{1,80})$"""),
    )

    private val chineseChapterPattern = Regex(
        """^第[\s\d零〇一二三四五六七八九十百千万两壹贰叁肆伍陆柒捌玖拾佰仟]+[章节卷回篇部集]\b?.{0,60}$""",
    )
    private val specialChapterPattern = Regex("""^(?:序章|楔子|引子|前言|番外|尾声|后记)(?:\s*[:：]?.{0,60})?$""")
    private val englishChapterPattern = Regex("""^(?i:Chapter)\s+[0-9IVXLCDM]+(?:\b|\s).{0,60}$""")
    private val sentencePunctuationPattern = Regex("""[。！？!?；;]""")
    private val metadataPrefixPattern = Regex("""^(?:作者|简介|内容简介|版权|声明|网址|来源)\s*[:：]""")

    fun detect(
        fileName: String,
        lines: List<String>,
        chapterTitleRegex: String = "",
    ): TxtTitleDetection {
        val chapterRegex = compileChapterTitleRegex(chapterTitleRegex)

        return TxtTitleDetection(
            title = detectBookTitle(fileName, lines),
            chapters = detectChapters(lines, chapterRegex),
        )
    }

    fun validateChapterTitleRegex(regexText: String) {
        compileChapterTitleRegex(regexText)
    }

    private fun detectBookTitle(fileName: String, lines: List<String>): String {
        val candidates = lines.asSequence()
            .take(TITLE_SCAN_LIMIT)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        for (line in candidates) {
            for (pattern in explicitBookTitlePatterns) {
                val title = pattern.find(line)?.groupValues?.getOrNull(1)?.trim()
                if (isUsableTitle(title)) {
                    return title.orEmpty()
                }
            }
        }

        val shortTitle = candidates.firstOrNull { isShortBookTitleCandidate(it) }
        if (shortTitle != null) {
            return shortTitle
        }

        return fileName.substringBeforeLast('.', fileName).ifBlank { fileName }
    }

    private fun detectChapters(lines: List<String>, customRegex: Regex?): MutableList<TxtChapterDetection> {
        val chapters = mutableListOf<TxtChapterDetection>()

        for ((index, rawLine) in lines.withIndex()) {
            val line = rawLine.trim()
            if (line.isEmpty() || countCodePoints(line) > MAX_TITLE_CODE_POINTS) {
                continue
            }

            val customTitle = customRegex?.let { extractCustomTitle(it, line) }
            val title = customTitle ?: detectBuiltInChapterTitle(line) ?: continue

            chapters += TxtChapterDetection(title = title, lineOffset = index)
        }

        return chapters
    }

    private fun extractCustomTitle(regex: Regex, line: String): String? {
        val match = regex.find(line) ?: return null
        val namedTitle = runCatching { match.groups["title"]?.value }.getOrNull()
        if (isUsableTitle(namedTitle)) {
            return namedTitle!!.trim()
        }

        val firstGroup = match.groupValues.getOrNull(1)
        if (isUsableTitle(firstGroup)) {
            return firstGroup!!.trim()
        }

        val wholeMatch = match.value
        return wholeMatch.trim().takeIf { isUsableTitle(it) }
    }

    private fun detectBuiltInChapterTitle(line: String): String? {
        if (!isUsableTitle(line)) {
            return null
        }

        return line.takeIf {
            chineseChapterPattern.matches(it) ||
                specialChapterPattern.matches(it) ||
                englishChapterPattern.matches(it)
        }
    }

    private fun isShortBookTitleCandidate(line: String): Boolean =
        isUsableTitle(line) &&
            countCodePoints(line) <= MAX_SHORT_TITLE_CODE_POINTS &&
            detectBuiltInChapterTitle(line) == null &&
            !sentencePunctuationPattern.containsMatchIn(line) &&
            !metadataPrefixPattern.containsMatchIn(line) &&
            !line.contains('：') &&
            !line.contains(':')

    private fun isUsableTitle(value: String?): Boolean {
        val title = value?.trim().orEmpty()
        return title.isNotEmpty() && countCodePoints(title) <= MAX_TITLE_CODE_POINTS
    }

    private fun compileChapterTitleRegex(regexText: String): Regex? {
        val trimmed = regexText.trim()
        return if (trimmed.isEmpty()) {
            null
        } else {
            runCatching { Regex(trimmed) }
                .getOrElse { error -> throw IllegalArgumentException("章节标题 Regex 无效：${error.message}", error) }
        }
    }

    private fun countCodePoints(value: String): Int =
        value.codePointCount(0, value.length)
}

data class TxtTitleDetection(
    val title: String,
    val chapters: List<TxtChapterDetection>,
)

data class TxtChapterDetection(
    val title: String,
    val lineOffset: Int,
)
