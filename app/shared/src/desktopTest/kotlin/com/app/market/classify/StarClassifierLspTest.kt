package com.app.market.classify

import com.app.market.domain.model.github.StarClassifier
import com.app.market.domain.model.github.StarClassifier.StarQuality
import com.app.market.domain.model.github.StarClassifier.StarReasonCode
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 导入页分桶：LSPosed / Xposed 模块必须先于面具模块被认出来。
 *
 * 以前 `classify()` 没有 LSP 分支，而 `repoKind()` 有：模块仓库的描述里常同时写
 * 「magisk module」，于是导入页把它折叠进 OTHER（不是应用），详情页却标成 LSP 模块，
 * 同一个仓库两套结论，用户就看不到这些能直接装的模块。
 */
class StarClassifierLspTest {

    @Test
    fun lsposedTopicIsAppEvenWithMagiskTopic() {
        val verdict = StarClassifier.classify(
            name = "HyperCopy",
            description = "Xposed module for clipboard history, also a magisk module",
            language = "Kotlin",
            topics = listOf("lsposed-module", "magisk-module"),
        )
        assertEquals(StarQuality.APP, verdict.quality)
        assertEquals(StarReasonCode.EVIDENCE, verdict.reasonCode)
        assertEquals("topic lsposed-module", verdict.reasonArg)
    }

    @Test
    fun xposedInDescriptionIsApp() {
        for (word in listOf("lsposed", "xposed", "edxposed", "lspatch")) {
            val verdict = StarClassifier.classify(
                name = "SomeModule",
                description = "$word module, magisk module, 面具模块",
                language = "Java",
                topics = emptyList(),
            )
            assertEquals(StarQuality.APP, verdict.quality, "description=$word")
            assertEquals(StarReasonCode.EVIDENCE, verdict.reasonCode, "description=$word")
        }
    }

    @Test
    fun plainMagiskModuleStaysOther() {
        val verdict = StarClassifier.classify(
            name = "SomeMagiskThing",
            description = "magisk module for tweaking scheduler",
            language = "Shell",
            topics = listOf("magisk-module"),
        )
        assertEquals(StarQuality.OTHER, verdict.quality)
        assertEquals(StarReasonCode.MODULE_TOPIC, verdict.reasonCode)
    }

    @Test
    fun repoKindAndClassifyAgreeOnLsp() {
        // 详情页的 repoKind 与导入页的 classify 不能给出相反结论
        val kind = StarClassifier.repoKind(
            name = "HyperCopy",
            description = "Xposed module, a magisk module too",
            language = "Kotlin",
            topics = listOf("lsposed-module"),
        )
        assertEquals("lsp", kind)
        val verdict = StarClassifier.classify(
            name = "HyperCopy",
            description = "Xposed module, a magisk module too",
            language = "Kotlin",
            topics = listOf("lsposed-module"),
        )
        assertEquals(StarQuality.APP, verdict.quality)
    }

    @Test
    fun archivedStillWins() {
        val verdict = StarClassifier.classify(
            name = "OldModule",
            description = "xposed module",
            language = "Kotlin",
            topics = listOf("lsposed"),
            archived = true,
        )
        assertEquals(StarQuality.ARCHIVED, verdict.quality)
        assertEquals(StarReasonCode.ARCHIVED, verdict.reasonCode)
    }
}