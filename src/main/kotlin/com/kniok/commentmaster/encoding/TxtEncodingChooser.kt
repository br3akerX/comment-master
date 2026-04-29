package com.kniok.commentmaster.encoding

import com.intellij.openapi.ui.InputValidator
import com.intellij.openapi.ui.Messages

object TxtEncodingChooser {
    fun choose(title: String): TxtEncodingChoice? {
        val selected = Messages.showEditableChooseDialog(
            "请选择 TXT 文件输入编码。默认自动识别；如果导入后仍有乱码，请重新导入并手动选择 GB18030 或 GBK。",
            title,
            Messages.getQuestionIcon(),
            TxtTextDecoder.commonEncodingLabels,
            TxtTextDecoder.AUTO_LABEL,
            EncodingInputValidator,
        ) ?: return null

        return TxtTextDecoder.choiceFromInput(selected)
    }

    fun summary(decoded: DecodedTxt): String =
        if (decoded.isAutoDetected) {
            "编码：${decoded.charsetName}（自动识别）"
        } else {
            "编码：${decoded.charsetName}"
        }

    private object EncodingInputValidator : InputValidator {
        override fun checkInput(inputString: String?): Boolean =
            TxtTextDecoder.isSupportedInput(inputString)

        override fun canClose(inputString: String?): Boolean =
            checkInput(inputString)
    }
}
