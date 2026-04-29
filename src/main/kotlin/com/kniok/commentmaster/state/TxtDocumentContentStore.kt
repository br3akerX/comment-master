package com.kniok.commentmaster.state

import com.intellij.openapi.application.PathManager
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

class TxtDocumentContentStore(
    private val root: Path,
) {
    fun writeLines(docId: String, lines: List<String>): String {
        Files.createDirectories(root)
        val fileName = contentFileName(docId)
        val target = root.resolve(fileName)
        val temp = Files.createTempFile(root, "$fileName.", ".tmp")

        Files.newBufferedWriter(temp, StandardCharsets.UTF_8).use { writer ->
            for ((index, line) in lines.withIndex()) {
                if (index > 0) {
                    writer.newLine()
                }
                writer.write(line)
            }
        }

        runCatching {
            Files.move(
                temp,
                target,
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        }.getOrElse {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING)
        }

        return fileName
    }

    fun readLines(document: TxtDocumentState): MutableList<String> {
        if (document.contentFileName.isBlank()) {
            return document.lines.toMutableList()
        }

        val path = root.resolve(document.contentFileName)
        if (!Files.exists(path)) {
            return document.lines.toMutableList()
        }

        return TxtDocumentFactory.normalizeLines(Files.readString(path, StandardCharsets.UTF_8))
    }

    fun delete(document: TxtDocumentState) {
        if (document.contentFileName.isBlank()) {
            return
        }

        Files.deleteIfExists(root.resolve(document.contentFileName))
    }

    fun pathFor(document: TxtDocumentState): Path =
        root.resolve(document.contentFileName.ifBlank { contentFileName(document.docId) })

    fun fileNameFor(docId: String): String = contentFileName(docId)

    private fun contentFileName(docId: String): String {
        val safeName = docId
            .ifBlank { "txt-document" }
            .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
        return "$safeName.txt"
    }

    companion object {
        fun default(): TxtDocumentContentStore =
            TxtDocumentContentStore(
                Path.of(PathManager.getSystemPath(), "comment-master", "documents"),
            )
    }
}
