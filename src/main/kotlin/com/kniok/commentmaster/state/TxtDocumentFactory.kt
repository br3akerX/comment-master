package com.kniok.commentmaster.state

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

object TxtDocumentFactory {
    fun normalizeLines(rawText: String): MutableList<String> {
        val normalized = rawText
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')

        return if (normalized.isEmpty()) {
            mutableListOf("")
        } else {
            normalized.split('\n').toMutableList()
        }
    }

    fun contentHash(fileName: String, lines: List<String>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(fileName.toByteArray(StandardCharsets.UTF_8))
        digest.update('\n'.code.toByte())
        for ((index, line) in lines.withIndex()) {
            if (index > 0) {
                digest.update('\n'.code.toByte())
            }
            digest.update(line.toByteArray(StandardCharsets.UTF_8))
        }

        return digest.digest().toHex()
    }

    fun docId(contentHash: String): String = "txt-${contentHash.take(24)}"

    private fun ByteArray.toHex(): String =
        joinToString(separator = "") { byte -> "%02x".format(byte) }
}
