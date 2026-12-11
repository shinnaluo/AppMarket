package com.app.market.domain.model.github

/**
 * 星标 / 搜索结果里判断「这个仓库到底是不是一个能装的 App」的粗打分。
 *
 * 搜索 GitHub 时命中的绝大多数条目是库、SDK、教程和清单合集，用户想找的是能装到自己
 * 手机上的软件。这里只用手上已有的元数据（语言、描述、更新时间、是否归档、有没有 apk）
 * 打分，不额外发请求：
 *
 * - 有 apk 的 Release 是强信号，直接给最高分；
 * - 30 天内还在更新的仓库更像在维护的应用；
 * - 移动端语言比 Web 语言更像客户端；
 * - 描述里带 app / client / 客户端 这类词加分，带 library / sdk / plugin 这类词扣分。
 */
object StarClassifier {

    /** 达到这个分数就认为「像应用」，在列表里打标记，也作为默认筛选项。 */
    const val APP_THRESHOLD = 5

    private val mobileLanguages = setOf(
        "kotlin", "java", "dart", "swift", "objective-c", "c#", "c++", "rust",
    )

    private val libraryPattern = Regex(
        "\\b(library|libraries|sdk|plugin|plugins|framework|theme|template|cli|bot|" +
            "binding|bindings|wrapper|api wrapper|component|components|toolkit)\\b",
    )

    private val appPattern = Regex("\\b(app|apps|application|client)\\b|客户端|应用|助手")

    fun score(
        name: String,
        description: String,
        language: String,
        hasApk: Boolean,
        updatedRecent: Boolean,
        archived: Boolean,
        stars: Int,
    ): Int {
        if (archived) return 0
        val text = "$name $description".lowercase()
        var score = 0
        if (hasApk) score += 5
        if (updatedRecent) score += 2
        if (language.lowercase() in mobileLanguages) score += 2
        if (appPattern.containsMatchIn(text)) score += 2
        if (libraryPattern.containsMatchIn(text)) score -= 4
        if (stars >= 200) score += 1
        return score.coerceAtLeast(0)
    }

    fun looksLikeApp(score: Int): Boolean = score >= APP_THRESHOLD
}