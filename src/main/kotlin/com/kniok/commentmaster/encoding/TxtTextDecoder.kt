package com.kniok.commentmaster.encoding

import com.ibm.icu.text.CharsetDetector
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

sealed class TxtEncodingChoice {
    data object Auto : TxtEncodingChoice()
    data class Manual(val charsetName: String) : TxtEncodingChoice()
}

data class DecodedTxt(
    val text: String,
    val charsetName: String,
    val isAutoDetected: Boolean,
    val confidence: Int?,
)

object TxtTextDecoder {
    const val AUTO_LABEL: String = "自动识别"
    private const val MIN_DETECTION_CONFIDENCE = 50
    private val UTF8 = Charset.forName("UTF-8")
    private val UTF16_LE = Charset.forName("UTF-16LE")
    private val UTF16_BE = Charset.forName("UTF-16BE")
    private val GB18030 = Charset.forName("GB18030")

    val commonEncodingLabels: Array<String> = arrayOf(
        AUTO_LABEL,
        "UTF-8",
        "GB18030",
        "GBK",
        "Big5",
        "UTF-16LE",
        "UTF-16BE",
    )

    fun choiceFromInput(input: String): TxtEncodingChoice {
        val value = input.trim()
        return if (value.equals(AUTO_LABEL, ignoreCase = true) || value.equals("auto", ignoreCase = true)) {
            TxtEncodingChoice.Auto
        } else {
            TxtEncodingChoice.Manual(value)
        }
    }

    fun isSupportedInput(input: String?): Boolean {
        val value = input?.trim().orEmpty()
        return value.isNotEmpty() &&
            (value.equals(AUTO_LABEL, ignoreCase = true) ||
                value.equals("auto", ignoreCase = true) ||
                runCatching { Charset.isSupported(value) }.getOrDefault(false))
    }

    fun decode(bytes: ByteArray, choice: TxtEncodingChoice): DecodedTxt =
        when (choice) {
            TxtEncodingChoice.Auto -> decodeAutomatically(bytes)
            is TxtEncodingChoice.Manual -> decodeManually(bytes, choice.charsetName)
        }

    private fun decodeAutomatically(bytes: ByteArray): DecodedTxt {
        bomCharset(bytes)?.let { (charset, offset) ->
            return DecodedTxt(
                text = decodeStrict(bytes, charset, offset),
                charsetName = charset.name(),
                isAutoDetected = true,
                confidence = 100,
            )
        }

        decodeStrictOrNull(bytes, UTF8)?.let { text ->
            return DecodedTxt(
                text = text,
                charsetName = UTF8.name(),
                isAutoDetected = true,
                confidence = 100,
            )
        }

        val detected = detectWithIcu(bytes)
        if (detected != null && detected.confidence >= MIN_DETECTION_CONFIDENCE) {
            decodeStrictOrNull(bytes, detected.charset)?.let { text ->
                return DecodedTxt(
                    text = text,
                    charsetName = detected.charset.name(),
                    isAutoDetected = true,
                    confidence = detected.confidence,
                )
            }
        }

        return try {
            DecodedTxt(
                text = decodeStrict(bytes, GB18030),
                charsetName = GB18030.name(),
                isAutoDetected = true,
                confidence = detected?.confidence ?: 0,
            )
        } catch (error: CharacterCodingException) {
            throw IllegalArgumentException("无法自动识别 TXT 编码，请手动选择输入编码。", error)
        }
    }

    private fun decodeManually(bytes: ByteArray, charsetName: String): DecodedTxt {
        val charset = try {
            Charset.forName(charsetName.trim())
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException("不支持的输入编码：$charsetName。", error)
        }

        return try {
            DecodedTxt(
                text = decodeStrict(bytes, charset),
                charsetName = charset.name(),
                isAutoDetected = false,
                confidence = null,
            )
        } catch (error: CharacterCodingException) {
            throw IllegalArgumentException("TXT 内容不能按 ${charset.name()} 解码，请换一个输入编码后重试。", error)
        }
    }

    private fun detectWithIcu(bytes: ByteArray): DetectedCharset? {
        val match = CharsetDetector().setText(bytes).detect() ?: return null
        val charset = runCatching { Charset.forName(match.name) }.getOrNull() ?: return null
        return DetectedCharset(charset, match.confidence)
    }

    private fun decodeStrictOrNull(bytes: ByteArray, charset: Charset): String? =
        try {
            decodeStrict(bytes, charset)
        } catch (_: CharacterCodingException) {
            null
        }

    private fun decodeStrict(bytes: ByteArray, charset: Charset, offset: Int = 0): String {
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset))
            .toString()
            .removePrefix("\uFEFF")
    }

    private fun bomCharset(bytes: ByteArray): Pair<Charset, Int>? =
        when {
            bytes.startsWith(0xEF, 0xBB, 0xBF) -> UTF8 to 3
            bytes.startsWith(0xFF, 0xFE) -> UTF16_LE to 2
            bytes.startsWith(0xFE, 0xFF) -> UTF16_BE to 2
            else -> null
        }

    private fun ByteArray.startsWith(vararg prefix: Int): Boolean =
        size >= prefix.size && prefix.indices.all { index -> this[index].toInt() and 0xFF == prefix[index] }

    private data class DetectedCharset(
        val charset: Charset,
        val confidence: Int,
    )
}
