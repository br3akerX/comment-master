package com.kniok.commentmaster.encoding

import org.junit.jupiter.api.Test
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TxtTextDecoderTest {
    @Test
    fun `auto decodes utf8 text`() {
        val decoded = TxtTextDecoder.decode(
            "第一章 星河旧梦\n正文".toByteArray(StandardCharsets.UTF_8),
            TxtEncodingChoice.Auto,
        )

        assertEquals("第一章 星河旧梦\n正文", decoded.text)
        assertEquals("UTF-8", decoded.charsetName)
        assertTrue(decoded.isAutoDetected)
    }

    @Test
    fun `auto decodes utf8 with bom`() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            "书名：风雪夜归人".toByteArray(StandardCharsets.UTF_8)

        val decoded = TxtTextDecoder.decode(bytes, TxtEncodingChoice.Auto)

        assertEquals("书名：风雪夜归人", decoded.text)
        assertEquals("UTF-8", decoded.charsetName)
    }

    @Test
    fun `auto decodes gb18030 text`() {
        val source = "《修罗天帝》\n第一章 少年秦命\n这里是一段中文小说正文。"
        val decoded = TxtTextDecoder.decode(source.toByteArray(Charset.forName("GB18030")), TxtEncodingChoice.Auto)

        assertEquals(source, decoded.text)
        assertTrue(decoded.isAutoDetected)
    }

    @Test
    fun `manual gbk decodes gbk text`() {
        val source = "书名：江湖夜雨\n第一章 初见"
        val decoded = TxtTextDecoder.decode(
            source.toByteArray(Charset.forName("GBK")),
            TxtEncodingChoice.Manual("GBK"),
        )

        assertEquals(source, decoded.text)
        assertEquals("GBK", decoded.charsetName)
        assertFalse(decoded.isAutoDetected)
    }

    @Test
    fun `manual wrong encoding fails instead of replacing malformed bytes`() {
        val bytes = "中文小说".toByteArray(Charset.forName("GBK"))

        assertFailsWith<IllegalArgumentException> {
            TxtTextDecoder.decode(bytes, TxtEncodingChoice.Manual("UTF-8"))
        }
    }
}
