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

    /**
     * 判仓库类型：决定打包时挑哪个工作流、产物是 apk 还是 zip，以及列表右侧那个小标识。
     *
     * 顺序是先认「不是应用」的 topic（面具模块、HA 集成），再看应用信号。
     * 只用仓库详情里免费给的 name / description / language / topics，不额外发请求。
     */
    fun repoKind(
        name: String,
        description: String,
        language: String,
        topics: List<String> = emptyList(),
    ): String {
        val lowerTopics = topics.map { it.lowercase() }
        val lang = language.trim().lowercase()
        val text = "$name $description ${topics.joinToString(" ")}".lowercase()
        // LSPosed / Xposed 模块要单独认：它们的产物是 apk（装完在 LSPosed 里启用），
        // 和面具模块的 zip 刷机包不是一回事，混在一起会判成「面具模块」。
        if (lowerTopics.any { it in lspTopics } ||
            text.contains("lsposed") || text.contains("xposed") ||
            text.contains("edxposed") || text.contains("lspatch")
        ) {
            return RepoKind.LSP
        }
        if (lowerTopics.any { it in moduleTopics } ||
            text.contains("magisk") || text.contains("面具模块") ||
            text.contains("zygisk") || text.contains("kernelsu")
        ) {
            return RepoKind.MODULE
        }
        if (lowerTopics.any { it in homeTopics } ||
            text.contains("home assistant") || text.contains("home-assistant") ||
            text.contains("hacs") || text.contains("lovelace")
        ) {
            return RepoKind.HOME
        }
        val androidTopic = lowerTopics.any { it in appTopics } ||
            text.contains("android") || text.contains("安卓")
        if (androidTopic) return RepoKind.APP
        if (lang in appLanguages || lang in mobileLanguages) return RepoKind.APP
        return RepoKind.OTHER
    }

    // ---- 导入器的分桶规则（照 G-Update 的 StarClassifier）----

    private val homeTopics = setOf(
        "home-assistant", "homeassistant", "hass", "hacs", "lovelace", "esphome",
        "custom-components", "custom-component", "home-assistant-custom-component",
        "home-assistant-integration", "blueprint", "node-red", "tasmota", "zigbee",
        "zwave", "mushroom-cards", "card", "cards", "frontend-card",
    )

    /** LSPosed / Xposed 模块的 topic：产物是 apk，不算刷机包。 */
    private val lspTopics = setOf(
        "lsposed", "lsposed-module", "xposed", "xposed-module", "edxposed",
        "xposed-framework", "lspatch",
    )

    private val moduleTopics = setOf(
        "magisk-module", "magiskmodule", "magisk-modules", "zygisk",
        "kernel", "kernel-module", "kernelsu-module", "twrp", "recovery",
        "rom", "bootanimation", "gki", "ksu-module", "apatch-module",
    )

    private val nonAppLanguages = setOf(
        "python", "shell", "dockerfile", "jupyter notebook", "php", "ruby", "powershell",
        "hcl", "vim script", "makefile", "batchfile", "html", "css", "scss", "less",
        "vue", "svelte", "tex", "r", "matlab", "perl", "lua",
    )

    private val nonAppWords = listOf(
        "home assistant", "home-assistant", "hassio", "lovelace", "esphome",
        "magisk module", "magisk 模块", "面具模块", "modules for magisk",
        "dotfiles", "awesome-", "cheatsheet", "roadmap", "interview", "leetcode",
        "学习笔记", "教程", "tutorial", "笔记", "wallpaper", "壁纸", "icon pack", "图标包",
        "kernel source", "内核源码", "rom ", "刷机", "bootanimation", "开机动画",
        "配置文件", "配置模板", "docker compose", "docker-compose", "helm chart",
        " cli ", "command line", "self-hosted", "obsidian", "vscode", "neovim",
        "npm package", "python library", "web ui for", "for linux", "desktop app",
    )

    private val appTopics = setOf(
        "android", "apk", "android-app", "androidapp", "f-droid", "fdroid",
        "android-application", "material-you", "jetpack-compose",
    )

    private val appLanguages = setOf("kotlin", "java", "dart")

    private val maybeLanguages = setOf(
        "c#", "c++", "c", "rust", "go", "swift", "objective-c", "typescript",
        "javascript", "javascript/typescript",
    )

    /**
     * 导入页对每个候选仓库的结论。
     *
     * 判断方向是「先证明它是 App」：Home Assistant 集成、面具模块、内核、文档站一律归到
     * [StarQuality.OTHER]，默认折叠；拿不准的进 [StarQuality.MAYBE]，提示去点「验证 APK」。
     * [StarVerdict.reason] 是给用户看的依据，避免出现「为什么这行被丢掉了」的疑问。
     */
    data class StarVerdict(
        val quality: StarQuality,
        val reasonCode: StarReasonCode,
        val reasonArg: String = "",
    )

    enum class StarQuality { APP, MAYBE, OTHER, ARCHIVED }

    enum class StarReasonCode {
        ARCHIVED, FORK, HOME_TOPIC, MODULE_TOPIC, NON_APP_WORD, NON_APP_LANGUAGE,
        EVIDENCE, NEED_VERIFY, LIST_NO_META, NO_CLUE,
    }

    fun classify(
        name: String,
        description: String,
        language: String,
        topics: List<String> = emptyList(),
        archived: Boolean = false,
        fork: Boolean = false,
        fromList: Boolean = false,
    ): StarVerdict {
        if (archived) return StarVerdict(StarQuality.ARCHIVED, StarReasonCode.ARCHIVED)
        if (fork) return StarVerdict(StarQuality.ARCHIVED, StarReasonCode.FORK)

        val lang = language.trim().lowercase()
        val lowerTopics = topics.map { it.lowercase() }
        val text = "$name $description $language ${topics.joinToString(" ")}".lowercase()
        val androidTopic = lowerTopics.any { it in appTopics } ||
            text.contains("android") || text.contains("安卓")

        lowerTopics.firstOrNull { it in lspTopics }?.let {
            return StarVerdict(StarQuality.APP, StarReasonCode.EVIDENCE, "topic $it")
        }
        // LSPosed / Xposed 模块的产物是 apk，装完在 LSPosed 里启用；它们的描述里常常同时写着
        // magisk module / 面具模块（很多模块两边都能用），先认 LSP 才不会被打进「不是应用」。
        // 这里必须和 repoKind() 同序，否则详情页标 LSP、导入页却折进 OTHER，同一仓库两套结论。
        if (text.contains("lsposed") || text.contains("xposed") ||
            text.contains("edxposed") || text.contains("lspatch")
        ) {
            return StarVerdict(StarQuality.APP, StarReasonCode.EVIDENCE, "lsposed")
        }

        lowerTopics.firstOrNull { it in homeTopics }?.let {
            return StarVerdict(StarQuality.OTHER, StarReasonCode.HOME_TOPIC, it)
        }
        lowerTopics.firstOrNull { it in moduleTopics }?.let {
            return StarVerdict(StarQuality.OTHER, StarReasonCode.MODULE_TOPIC, it)
        }
        nonAppWords.firstOrNull { text.contains(it) }?.takeIf { !androidTopic }?.let {
            return StarVerdict(StarQuality.OTHER, StarReasonCode.NON_APP_WORD, it.trim())
        }
        if (lang in nonAppLanguages && !androidTopic) {
            return StarVerdict(StarQuality.OTHER, StarReasonCode.NON_APP_LANGUAGE, language)
        }

        var score = 0
        val why = mutableListOf<String>()
        if (lang in appLanguages) {
            score += 3
            why += language
        } else if (lang in maybeLanguages) {
            score += 1
            why += language
        }
        lowerTopics.firstOrNull { it in appTopics }?.let {
            score += 3
            why += "topic $it"
        }
        if (text.contains("apk")) {
            score += 2
            why += "apk"
        }
        val evidence = why.joinToString(" · ")
        return when {
            score >= 3 -> StarVerdict(StarQuality.APP, StarReasonCode.EVIDENCE, evidence)
            score >= 1 -> StarVerdict(StarQuality.MAYBE, StarReasonCode.NEED_VERIFY, evidence)
            // 列表页只有 owner/repo，没有描述和 topics，沉默不能当成证据
            fromList -> StarVerdict(StarQuality.MAYBE, StarReasonCode.LIST_NO_META)
            else -> StarVerdict(StarQuality.OTHER, StarReasonCode.NO_CLUE)
        }
    }
}