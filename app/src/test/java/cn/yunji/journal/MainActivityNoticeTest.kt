package cn.yunji.journal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MainActivityNoticeTest {
    @Test fun importsUseTheDocumentListForProgress() {
        listOf("IMAGES", "PDF", "CAMERA", "RETRY").forEach {
            assertNull(fileCompletionNotice(it))
        }
    }

    @Test fun completedExternalWritesKeepTheirResultNotice() {
        assertEquals("原件已导出。", fileCompletionNotice("EXPORT"))
        assertEquals("原件已替换并重新加密。", fileCompletionNotice("REPLACE"))
        assertEquals(
            "加密备份已保存，并已通过原件及恢复数据校验。请单独保管恢复密钥。",
            fileCompletionNotice("BACKUP"),
        )
    }
}
