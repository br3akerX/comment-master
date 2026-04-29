package com.kniok.commentmaster.settings

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.service
import com.intellij.openapi.options.ConfigurationException
import com.intellij.openapi.options.SearchableConfigurable
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.ui.Messages
import com.kniok.commentmaster.encoding.DecodedTxt
import com.kniok.commentmaster.encoding.TxtEncodingChooser
import com.kniok.commentmaster.encoding.TxtTextDecoder
import com.kniok.commentmaster.pager.TxtPaginator
import com.kniok.commentmaster.state.TxtBlockState
import com.kniok.commentmaster.state.CommentMasterApplicationService
import com.kniok.commentmaster.state.CommentMasterProjectService
import com.kniok.commentmaster.state.TxtDocumentState
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import java.awt.GridLayout
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.swing.BorderFactory
import javax.swing.JButton
import javax.swing.JCheckBox
import javax.swing.JComponent
import javax.swing.JFileChooser
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.JSpinner
import javax.swing.JSplitPane
import javax.swing.JTable
import javax.swing.JTextArea
import javax.swing.JTextField
import javax.swing.SpinnerNumberModel
import javax.swing.filechooser.FileNameExtensionFilter
import javax.swing.table.AbstractTableModel

class CommentMasterConfigurable : SearchableConfigurable {
    private val service: CommentMasterApplicationService
        get() = ApplicationManager.getApplication().getService(CommentMasterApplicationService::class.java)

    private var panel: JPanel? = null
    private lateinit var maxLinesSpinner: JSpinner
    private lateinit var maxCharsSpinner: JSpinner
    private lateinit var autoPageEnabledCheckBox: JCheckBox
    private lateinit var autoPageIntervalSpinner: JSpinner
    private lateinit var showTitleBarCheckBox: JCheckBox
    private lateinit var showFileNameLineCheckBox: JCheckBox
    private lateinit var showStartMarkerCheckBox: JCheckBox
    private lateinit var showContentMarkerCheckBox: JCheckBox
    private lateinit var showEndMarkerCheckBox: JCheckBox
    private lateinit var chapterTitleRegexField: JTextField
    private lateinit var bossKeyTemplateArea: JTextArea
    private lateinit var documentTable: JTable
    private lateinit var documentTableModel: DocumentTableModel
    private lateinit var blockTableModel: BlockTableModel
    private lateinit var editTitleButton: JButton
    private lateinit var replaceButton: JButton
    private lateinit var resetButton: JButton
    private lateinit var deleteButton: JButton

    override fun getId(): String = "com.kniok.commentmaster.settings"

    override fun getDisplayName(): String = "Comment Master"

    override fun createComponent(): JComponent {
        val existing = panel
        if (existing != null) {
            return existing
        }

        maxLinesSpinner = JSpinner(
            SpinnerNumberModel(
                TxtPaginator.DEFAULT_MAX_LINES_PER_PAGE,
                TxtPaginator.MIN_LINES_PER_PAGE,
                TxtPaginator.MAX_LINES_PER_PAGE,
                1,
            ),
        )
        maxCharsSpinner = JSpinner(
            SpinnerNumberModel(
                TxtPaginator.DEFAULT_MAX_CHARS_PER_LINE,
                TxtPaginator.MIN_CHARS_PER_LINE,
                TxtPaginator.MAX_CHARS_PER_LINE,
                1,
            ),
        )
        autoPageIntervalSpinner = JSpinner(
            SpinnerNumberModel(
                CommentMasterApplicationService.DEFAULT_AUTO_PAGE_INTERVAL_SECONDS,
                CommentMasterApplicationService.MIN_AUTO_PAGE_INTERVAL_SECONDS,
                CommentMasterApplicationService.MAX_AUTO_PAGE_INTERVAL_SECONDS,
                1,
            ),
        )
        autoPageEnabledCheckBox = JCheckBox("启用自动翻页")
        showTitleBarCheckBox = JCheckBox("显示书名/章节标题栏")
        showFileNameLineCheckBox = JCheckBox("显示 file 名称行")
        showStartMarkerCheckBox = JCheckBox("显示 COMMENT_MASTER_START")
        showContentMarkerCheckBox = JCheckBox("显示 COMMENT_MASTER_CONTENT")
        showEndMarkerCheckBox = JCheckBox("显示 COMMENT_MASTER_END")
        chapterTitleRegexField = JTextField(40)
        bossKeyTemplateArea = JTextArea(3, 40).apply {
            lineWrap = true
            wrapStyleWord = true
        }

        documentTableModel = DocumentTableModel(service)
        blockTableModel = BlockTableModel()
        documentTable = JTable(documentTableModel)
        val blockTable = JTable(blockTableModel)

        documentTable.selectionModel.addListSelectionListener { event ->
            if (!event.valueIsAdjusting) {
                updateSelectedDocument()
            }
        }

        val importButton = JButton("导入 TXT 到缓存").apply {
            addActionListener { importTxtToCache() }
        }
        editTitleButton = JButton("编辑书名").apply {
            addActionListener { editSelectedTitle() }
        }
        replaceButton = JButton("重新导入/替换").apply {
            addActionListener { replaceSelectedDocument() }
        }
        resetButton = JButton("重置进度").apply {
            addActionListener { resetSelectedProgress() }
        }
        deleteButton = JButton("删除书籍").apply {
            addActionListener { deleteSelectedDocument() }
        }

        val root = JPanel(BorderLayout(0, 12)).apply {
            border = BorderFactory.createEmptyBorder(12, 12, 12, 12)
            add(settingsPanel(), BorderLayout.NORTH)
            add(
                JSplitPane(
                    JSplitPane.VERTICAL_SPLIT,
                    tablePanel("TXT 文件", documentTable),
                    tablePanel("插入块引用", blockTable),
                ).apply {
                    resizeWeight = 0.55
                },
                BorderLayout.CENTER,
            )
            add(
                JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply {
                    add(importButton)
                    add(editTitleButton)
                    add(replaceButton)
                    add(resetButton)
                    add(deleteButton)
                },
                BorderLayout.SOUTH,
            )
        }

        panel = root
        reset()
        return root
    }

    override fun isModified(): Boolean {
        val settings = service.paginationSettings()
        return intValue(maxLinesSpinner) != settings.maxLinesPerPage ||
            intValue(maxCharsSpinner) != settings.maxCharsPerLine ||
            autoPageEnabledCheckBox.isSelected != settings.autoPageEnabled ||
            intValue(autoPageIntervalSpinner) != settings.autoPageIntervalSeconds ||
            showTitleBarCheckBox.isSelected != settings.showTitleBar ||
            showFileNameLineCheckBox.isSelected != settings.showFileNameLine ||
            showStartMarkerCheckBox.isSelected != settings.showStartMarker ||
            showContentMarkerCheckBox.isSelected != settings.showContentMarker ||
            showEndMarkerCheckBox.isSelected != settings.showEndMarker ||
            chapterTitleRegexField.text.trim() != settings.chapterTitleRegex ||
            bossKeyTemplateArea.text != settings.bossKeyTemplate
    }

    override fun apply() {
        try {
            service.updatePaginationSettings(
                maxLinesPerPage = intValue(maxLinesSpinner),
                maxCharsPerLine = intValue(maxCharsSpinner),
                autoPageEnabled = autoPageEnabledCheckBox.isSelected,
                autoPageIntervalSeconds = intValue(autoPageIntervalSpinner),
                showTitleBar = showTitleBarCheckBox.isSelected,
                showFileNameLine = showFileNameLineCheckBox.isSelected,
                showStartMarker = showStartMarkerCheckBox.isSelected,
                showContentMarker = showContentMarkerCheckBox.isSelected,
                showEndMarker = showEndMarkerCheckBox.isSelected,
                chapterTitleRegex = chapterTitleRegexField.text,
                bossKeyTemplate = bossKeyTemplateArea.text,
            )
        } catch (error: IllegalArgumentException) {
            throw ConfigurationException(error.message ?: "章节标题 Regex 无效。")
        }
        if (!autoPageEnabledCheckBox.isSelected) {
            stopOpenProjectAutoPaging()
        }
        refreshTables(selectedDocId())
    }

    override fun reset() {
        if (!::maxLinesSpinner.isInitialized || !::maxCharsSpinner.isInitialized || !::autoPageIntervalSpinner.isInitialized) {
            return
        }

        val settings = service.paginationSettings()
        maxLinesSpinner.value = settings.maxLinesPerPage
        maxCharsSpinner.value = settings.maxCharsPerLine
        autoPageEnabledCheckBox.isSelected = settings.autoPageEnabled
        autoPageIntervalSpinner.value = settings.autoPageIntervalSeconds
        showTitleBarCheckBox.isSelected = settings.showTitleBar
        showFileNameLineCheckBox.isSelected = settings.showFileNameLine
        showStartMarkerCheckBox.isSelected = settings.showStartMarker
        showContentMarkerCheckBox.isSelected = settings.showContentMarker
        showEndMarkerCheckBox.isSelected = settings.showEndMarker
        chapterTitleRegexField.text = settings.chapterTitleRegex
        bossKeyTemplateArea.text = settings.bossKeyTemplate
        refreshTables(selectedDocId())
    }

    override fun disposeUIResources() {
        panel = null
    }

    private fun settingsPanel(): JPanel =
        JPanel(GridBagLayout()).apply {
            border = BorderFactory.createTitledBorder("分页配置")

            val labelConstraints = GridBagConstraints().apply {
                gridx = 0
                anchor = GridBagConstraints.WEST
                insets.set(4, 4, 4, 8)
            }
            val fieldConstraints = GridBagConstraints().apply {
                gridx = 1
                anchor = GridBagConstraints.WEST
                weightx = 1.0
                insets.set(4, 0, 4, 4)
            }

            labelConstraints.gridy = 0
            fieldConstraints.gridy = 0
            add(JLabel("每页最大行数"), labelConstraints)
            add(maxLinesSpinner, fieldConstraints)

            labelConstraints.gridy = 1
            fieldConstraints.gridy = 1
            add(JLabel("每行字数"), labelConstraints)
            add(maxCharsSpinner, fieldConstraints)

            labelConstraints.gridy = 2
            fieldConstraints.gridy = 2
            add(JLabel("自动翻页"), labelConstraints)
            add(autoPageEnabledCheckBox, fieldConstraints)

            labelConstraints.gridy = 3
            fieldConstraints.gridy = 3
            add(JLabel("自动翻页间隔（秒）"), labelConstraints)
            add(autoPageIntervalSpinner, fieldConstraints)

            labelConstraints.gridy = 4
            fieldConstraints.gridy = 4
            add(JLabel("标题栏"), labelConstraints)
            add(showTitleBarCheckBox, fieldConstraints)

            labelConstraints.gridy = 5
            fieldConstraints.gridy = 5
            add(JLabel("文件名"), labelConstraints)
            add(showFileNameLineCheckBox, fieldConstraints)

            labelConstraints.gridy = 6
            fieldConstraints.gridy = 6
            add(JLabel("标识位"), labelConstraints)
            add(
                JPanel(GridLayout(0, 1, 0, 2)).apply {
                    add(showStartMarkerCheckBox)
                    add(showContentMarkerCheckBox)
                    add(showEndMarkerCheckBox)
                },
                fieldConstraints,
            )

            labelConstraints.gridy = 7
            fieldConstraints.gridy = 7
            fieldConstraints.fill = GridBagConstraints.HORIZONTAL
            add(JLabel("章节标题 Regex"), labelConstraints)
            add(chapterTitleRegexField, fieldConstraints)

            labelConstraints.gridy = 8
            fieldConstraints.gridy = 8
            add(JLabel("老板键模板"), labelConstraints)
            add(JScrollPane(bossKeyTemplateArea), fieldConstraints)
        }

    private fun tablePanel(title: String, table: JTable): JPanel =
        JPanel(BorderLayout()).apply {
            border = BorderFactory.createTitledBorder(title)
            add(JScrollPane(table), BorderLayout.CENTER)
        }

    private fun importTxtToCache() {
        val file = chooseTxtFile() ?: return
        val decoded = chooseAndDecode(file, "导入 TXT 到缓存") ?: return
        runCatching {
            service.importTxt(file.name, decoded.text)
        }.onSuccess { document ->
            refreshTables(document.docId)
            Messages.showInfoMessage("已导入 ${document.fileName}（${TxtEncodingChooser.summary(decoded)}）。", displayName)
        }.onFailure { error ->
            Messages.showErrorDialog(error.message ?: "导入 TXT 失败。", displayName)
        }
    }

    private fun replaceSelectedDocument() {
        val docId = selectedDocId() ?: return
        val file = chooseTxtFile() ?: return
        val decoded = chooseAndDecode(file, "重新导入/替换 TXT") ?: return

        runCatching {
            service.replaceDocument(docId, file.name, decoded.text)
        }.onSuccess { document ->
            refreshTables(document?.docId ?: docId)
            Messages.showInfoMessage("已替换为 ${file.name}（${TxtEncodingChooser.summary(decoded)}）。", displayName)
        }.onFailure { error ->
            Messages.showErrorDialog(error.message ?: "重新导入 TXT 失败。", displayName)
        }
    }

    private fun editSelectedTitle() {
        val owner = panel ?: return
        val docId = selectedDocId() ?: return
        val document = service.findDocument(docId) ?: return
        val currentTitle = document.title.ifBlank { document.fileName.substringBeforeLast('.', document.fileName) }
        val nextTitle = Messages.showInputDialog(
            owner,
            "输入新的书名：",
            displayName,
            Messages.getQuestionIcon(),
            currentTitle,
            null,
        ) ?: return

        service.updateDocumentTitle(docId, nextTitle)
        refreshTables(docId)
    }

    private fun resetSelectedProgress() {
        val docId = selectedDocId() ?: return
        service.resetProgress(docId)
        refreshTables(docId)
    }

    private fun deleteSelectedDocument() {
        val docId = selectedDocId() ?: return
        val document = service.findDocument(docId) ?: return
        val choice = Messages.showYesNoDialog(
            "删除 ${document.fileName} 的全局缓存、阅读进度和引用记录？源码中的注释块不会被修改。",
            displayName,
            Messages.getQuestionIcon(),
        )

        if (choice == Messages.YES) {
            service.deleteDocument(docId)
            refreshTables(null)
        }
    }

    private fun stopOpenProjectAutoPaging() {
        ProjectManager.getInstance().openProjects.forEach { project ->
            project.service<CommentMasterProjectService>().stopAutoPaging(renderInactiveStatus = true)
        }
    }

    private fun chooseTxtFile(): File? {
        val chooser = JFileChooser().apply {
            fileFilter = FileNameExtensionFilter("TXT 文件 (*.txt)", "txt")
        }

        return if (chooser.showOpenDialog(panel) == JFileChooser.APPROVE_OPTION) {
            chooser.selectedFile
        } else {
            null
        }
    }

    private fun chooseAndDecode(file: File, title: String): DecodedTxt? {
        val choice = TxtEncodingChooser.choose(title) ?: return null
        return runCatching {
            TxtTextDecoder.decode(Files.readAllBytes(file.toPath()), choice)
        }.onFailure { error ->
            Messages.showErrorDialog(error.message ?: "读取 TXT 失败。", displayName)
        }.getOrNull()
    }

    private fun refreshTables(preferredDocId: String?) {
        if (!::documentTableModel.isInitialized || !::blockTableModel.isInitialized) {
            return
        }

        documentTableModel.refresh()
        val selectedIndex = documentTableModel.indexOf(preferredDocId)
        if (selectedIndex >= 0) {
            documentTable.selectionModel.setSelectionInterval(selectedIndex, selectedIndex)
        } else {
            documentTable.clearSelection()
            blockTableModel.refresh(emptyList())
            updateButtons(null)
        }
    }

    private fun updateSelectedDocument() {
        val docId = selectedDocId()
        blockTableModel.refresh(docId?.let { service.blocksFor(it) } ?: emptyList())
        updateButtons(docId)
    }

    private fun updateButtons(docId: String?) {
        val enabled = docId != null
        editTitleButton.isEnabled = enabled
        replaceButton.isEnabled = enabled
        resetButton.isEnabled = enabled
        deleteButton.isEnabled = enabled
    }

    private fun selectedDocId(): String? {
        if (!::documentTable.isInitialized || documentTable.selectedRow < 0) {
            return null
        }

        return documentTableModel.docIdAt(documentTable.selectedRow)
    }

    private fun intValue(spinner: JSpinner): Int {
        runCatching { spinner.commitEdit() }
        return (spinner.value as Number).toInt()
    }
}

private class DocumentTableModel(
    private val service: CommentMasterApplicationService,
) : AbstractTableModel() {
    private var documents: List<TxtDocumentState> = emptyList()

    fun refresh() {
        documents = service.documents().sortedWith(
            compareBy<TxtDocumentState> { it.title.lowercase() }
                .thenBy { it.fileName.lowercase() },
        )
        fireTableDataChanged()
    }

    fun indexOf(docId: String?): Int =
        documents.indexOfFirst { it.docId == docId }

    fun docIdAt(rowIndex: Int): String? =
        documents.getOrNull(rowIndex)?.docId

    override fun getRowCount(): Int = documents.size

    override fun getColumnCount(): Int = COLUMNS.size

    override fun getColumnName(column: Int): String = COLUMNS[column]

    override fun getValueAt(rowIndex: Int, columnIndex: Int): Any {
        val document = documents[rowIndex]
        val progress = service.getProgress(document.docId)
        val totalLines = service.cachedRenderedLineCount(document)
        val settings = service.paginationSettings()
        val page = progress / settings.maxLinesPerPage + 1
        val totalPages = totalLines?.let { ((it - 1) / settings.maxLinesPerPage) + 1 }

        return when (columnIndex) {
            0 -> document.title.ifBlank { document.fileName.substringBeforeLast('.', document.fileName) }
            1 -> document.fileName
            2 -> document.lineCount.takeIf { it > 0 } ?: document.lines.size
            3 -> document.chapters.size
            4 -> totalPages?.let { "$page/$it ($progress/$totalLines)" } ?: "待计算 ($progress)"
            5 -> service.blocksFor(document.docId).size
            6 -> formatTime(document.importedAtEpochMillis)
            7 -> formatTime(document.updatedAtEpochMillis)
            else -> ""
        }
    }

    companion object {
        private val COLUMNS = arrayOf("标题", "文件名", "总行数", "章节数", "当前进度", "引用数", "导入时间", "更新时间")
    }
}

private class BlockTableModel : AbstractTableModel() {
    private var blocks: List<TxtBlockState> = emptyList()

    fun refresh(blocks: List<TxtBlockState>) {
        this.blocks = blocks.sortedWith(
            compareBy<TxtBlockState> { it.projectName.lowercase() }
                .thenBy { it.fileUrl.lowercase() }
                .thenBy { it.blockId },
        )
        fireTableDataChanged()
    }

    override fun getRowCount(): Int = blocks.size

    override fun getColumnCount(): Int = COLUMNS.size

    override fun getColumnName(column: Int): String = COLUMNS[column]

    override fun getValueAt(rowIndex: Int, columnIndex: Int): Any {
        val block = blocks[rowIndex]
        return when (columnIndex) {
            0 -> block.projectName
            1 -> block.fileUrl.ifBlank { block.projectPath }
            2 -> block.blockId
            3 -> formatTime(block.lastSeenAtEpochMillis.takeIf { it > 0L } ?: block.createdAtEpochMillis)
            else -> ""
        }
    }

    companion object {
        private val COLUMNS = arrayOf("项目", "文件", "Block ID", "最后发现")
    }
}

private fun formatTime(epochMillis: Long): String {
    if (epochMillis <= 0L) {
        return "-"
    }

    return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(epochMillis))
}
