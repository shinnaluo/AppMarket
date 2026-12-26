package com.app.market.viewmodel

import com.app.market.domain.model.github.GithubGroup
import com.app.market.domain.repository.GithubUpdateRepository
import com.app.market.resources.check_done_short
import com.app.market.resources.Res
import com.app.market.resources.pack_state_failed
import com.app.market.resources.pack_state_success
import com.app.market.resources.fork_err_http
import com.app.market.resources.fork_err_no_workflow
import com.app.market.resources.fork_err_forbidden
import com.app.market.resources.fork_err_token
import org.jetbrains.compose.resources.getString
import com.app.market.resources.fork_check_done
import com.app.market.resources.fork_check_failed
import com.app.market.resources.fork_check_title
import com.app.market.resources.fork_comparing
import com.app.market.resources.fork_ff_done
import com.app.market.resources.fork_ff_failed
import com.app.market.resources.fork_ff_none
import com.app.market.resources.fork_ff_progress
import com.app.market.resources.fork_ff_start
import com.app.market.resources.fork_ff_summary
import com.app.market.resources.fork_ff_summary_failed
import com.app.market.resources.fork_ff_summary_failed_list
import com.app.market.resources.fork_pack_all_done
import com.app.market.resources.fork_pack_all_start
import com.app.market.resources.fork_artifacts_empty
import com.app.market.resources.fork_artifacts_failed
import com.app.market.resources.fork_artifact_external
import com.app.market.resources.fork_download_queued
import com.app.market.resources.fork_download_queued_zip
import com.app.market.resources.fork_pack_done_title
import com.app.market.resources.fork_pack_none
import com.app.market.resources.fork_ignore_done
import com.app.market.resources.fork_restore_done
import com.app.market.resources.fork_pack_result
import com.app.market.resources.fork_pack_start
import com.app.market.resources.fork_pack_still_running
import com.app.market.resources.fork_pack_trigger_failed
import com.app.market.resources.fork_pack_triggered
import com.app.market.resources.fork_progress_prefix
import com.app.market.resources.fork_retry_failed
import com.app.market.resources.fork_retry_all_done
import com.app.market.resources.fork_retry_all_start
import com.app.market.resources.fork_retry_ok
import com.app.market.resources.fork_retry_still_failed
import com.app.market.resources.fork_summary_ff
import com.app.market.resources.fork_summary_identical
import com.app.market.resources.token_cleared
import com.app.market.resources.token_empty
import com.app.market.resources.token_save_failed
import com.app.market.resources.token_saved_verifying
import com.app.market.resources.unknown_error

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.market.domain.model.download.DownloadMeta
import com.app.market.domain.model.github.GithubArtifact
import com.app.market.domain.model.github.GithubFork
import com.app.market.domain.model.github.PackStatus
import com.app.market.domain.model.github.RepoKind
import com.app.market.domain.model.installer.DownloadTarget
import com.app.market.domain.repository.DownloadRepository
import com.app.market.domain.repository.GithubForkRepository
import com.app.market.domain.repository.InstallerPreferencesRepository
import com.app.market.platform.UiPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlin.time.Clock

/** 轮询节奏：每 3 秒看一眼可见性，可见时最快 8 秒查一次，总共最多跟 12 分钟。 */
private const val POLL_TICK_MS = 3_000L
private const val POLL_INTERVAL_MS = 8_000L
private const val POLL_BUDGET_MS = 12 * 60_000L
private const val PACK_SESSION = "fork-pack"

/** 批量重试失败项的并发：比整页扫描的 6 路低，专门给「刚被打回来的请求」留出余量。 */
private const val RETRY_CONCURRENCY = 3

/** 批量快进的并发数：写操作限流更紧，3 条一批足够快也够安全。 */
private const val FORWARD_CONCURRENCY = 3

@Immutable
data class GithubForkUiState(
    val loading: Boolean = false,
    val forks: List<GithubFork> = emptyList(),
    val checked: Boolean = false,
    val error: String? = null,
    /** 上一次对比完成的时间（毫秒），0 表示还没比过。 */
    val lastCheckedAt: Long = 0,
)

/** GitHub 页的「Fork 项目跟进」子页：列自家 fork 与上游的提交差。 */
class GithubForkViewModel(
    private val repo: GithubForkRepository,
    private val downloads: DownloadRepository,
    private val uiPlatform: UiPlatform,
    private val installerPrefs: InstallerPreferencesRepository,
    private val updateRepo: GithubUpdateRepository,
) : ViewModel() {

    val token: StateFlow<String> = repo.token

    /**
     * 当前页面是否在前台可见。
     *
     * 打包轮询一次最多跟 12 分钟，如果用户切走还在每 10 秒发请求，纯属白耗电耗流量；
     * 不可见时暂停网络请求，回到页面立刻补一次。
     */
    private val _visible = MutableStateFlow(false)

    fun setVisible(value: Boolean) {
        _visible.value = value
    }

    /** 每次运行的产物：key 是 owner/repo，只在用户点「产物」时才去拉。 */
    private val _artifacts = MutableStateFlow<Map<String, List<GithubArtifact>>>(emptyMap())
    val artifacts: StateFlow<Map<String, List<GithubArtifact>>> = _artifacts.asStateFlow()

    private val _artifactLoading = MutableStateFlow<Set<String>>(emptySet())
    val artifactLoading: StateFlow<Set<String>> = _artifactLoading.asStateFlow()

    private val _uiState = MutableStateFlow(GithubForkUiState())
    val uiState: StateFlow<GithubForkUiState> = _uiState.asStateFlow()

    private var job: kotlinx.coroutines.Job? = null

    /** 当前这一轮检测的代数：只让最后发起的那一轮改 loading 与通知。 */
    private val checkGeneration = MutableStateFlow(0L)

    /** 输入框草稿放在 ViewModel 里，避免列表重组时把没保存的内容清掉。 */
    private val _tokenDraft = MutableStateFlow("")
    val tokenDraft: StateFlow<String> = _tokenDraft.asStateFlow()

    /** 保存结果提示（成功/失败），保存后不清空输入框。 */
    private val _tokenMessage = MutableStateFlow<String?>(null)
    val tokenMessage: StateFlow<String?> = _tokenMessage.asStateFlow()

    /** 快进/一键快进的进度提示。 */
    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    /** 页面提示跟别处一样会自己消失，避免「快进完成 …」一直挂在页头像当前状态。 */
    fun clearActionMessage() {
        _actionMessage.value = null
    }

    /** Fork 列表的筛选档位与关键词：放 ViewModel 里，切子页不丢。 */
    private val _filter = MutableStateFlow(0)
    val filter: StateFlow<Int> = _filter.asStateFlow()

    private val _keyword = MutableStateFlow("")
    val keyword: StateFlow<String> = _keyword.asStateFlow()

    fun setFilter(index: Int) {
        _filter.value = index
    }

    fun setKeyword(value: String) {
        _keyword.value = value
    }

    /** 仓库类型筛选：0 全部 / 1 APK / 2 模块 / 3 HA，与上面几档叠加。 */
    private val _kindFilter = MutableStateFlow(0)
    val kindFilter: StateFlow<Int> = _kindFilter.asStateFlow()

    fun setKindFilter(index: Int) {
        _kindFilter.value = index
    }

    /** 自定义分组：null 表示不按分组筛，选了就只看这个组里的上游仓库。 */
    val groups: StateFlow<List<GithubGroup>> = updateRepo.groups

    private val _groupFilter = MutableStateFlow<String?>(null)
    val groupFilter: StateFlow<String?> = _groupFilter.asStateFlow()

    fun setGroupFilter(id: String?) {
        _groupFilter.value = id
    }

    /** 已忽略跟进的项目（owner/repo）。忽略只停这个 App 的跟进，不动 GitHub 仓库。 */
    val ignoredForks: StateFlow<Set<String>> = repo.ignoredForks

    fun ignoreFork(fork: GithubFork) {
        val id = "${fork.owner}/${fork.repo}"
        viewModelScope.launch {
            runCatching { repo.ignoreFork(id) }
            _actionMessage.value = getString(Res.string.fork_ignore_done, id)
        }
    }

    fun restoreFork(fork: GithubFork) {
        val id = "${fork.owner}/${fork.repo}"
        viewModelScope.launch {
            runCatching { repo.restoreForkIgnore(id) }
            // 恢复后立刻补一次对比：忽略期间上游可能又动了，直接显示旧结论会误导
            repo.compareOne(fork).onSuccess { patchFork(it) }
            _actionMessage.value = getString(Res.string.fork_restore_done, id)
        }
    }

    private val _forwarding = MutableStateFlow<Set<String>>(emptySet())
    val forwarding: StateFlow<Set<String>> = _forwarding.asStateFlow()

    /** 整批重试失败项进行中：批量入口在此期间不重复触发。 */
    private val _retryingAll = MutableStateFlow(false)
    val retryingAll: StateFlow<Boolean> = _retryingAll.asStateFlow()

    private val _packing = MutableStateFlow<Set<String>>(emptySet())
    val packing: StateFlow<Set<String>> = _packing.asStateFlow()

    /**
     * 手动打包：按仓库类型派发工作流，之后只轮询「这次派发出来的运行」。
     *
     * 不再读「仓库最近一次运行」——push 触发的 CI、别人在网页上跑的任务都会混进来，
     * 造成没点过打包也显示成功。
     */
    fun triggerPackage(fork: GithubFork) {
        val id = "${fork.owner}/${fork.repo}"
        if (id in _packing.value) return
        viewModelScope.launch {
            _packing.value = _packing.value + id
            _actionMessage.value = getString(Res.string.fork_pack_start, id)
            repo.triggerPackage(fork).fold(
                onSuccess = { started ->
                    patchFork(started)
                    _actionMessage.value = getString(Res.string.fork_pack_triggered, id)
                    pollPackage(started)
                },
                onFailure = {
                    _actionMessage.value = getString(
                        Res.string.fork_pack_trigger_failed,
                        id,
                        packFailureReason(it.friendlyErrorMessage(getString(Res.string.unknown_error))),
                    )
                },
            )
            _packing.value = _packing.value - id
        }
    }

    /**
     * 一键打包当前筛选里的 APK 类型仓库。
     *
     * 只挑类型判定为应用的（模块、HA 集成、认不出类型的都不碰），派发完各自后台轮询，
     * 不阻塞界面；结束给一句汇总。
     */
    /**
     * 打包可打包的项目。[scope] 是当前页面看得见的那批 key：筛选了分组或类型时，
     * 批量动作必须只动这一批，否则按钮上写着 3 个、实际把别的分组也一起打了。
     */
    fun packApps(scope: Set<String>? = null) {
        val ignored = ignoredForks.value
        val targets = _uiState.value.forks.filter { fork ->
            val id = "${fork.owner}/${fork.repo}"
            // LSPosed 模块的产物就是 apk，和普通应用走同一套打包工作流
            (fork.kind == RepoKind.APP || fork.kind == RepoKind.LSP) &&
                (scope == null || id in scope) &&
                id !in _packing.value &&
                id !in ignored
        }
        if (targets.isEmpty()) {
            viewModelScope.launch {
                _actionMessage.value = getString(Res.string.fork_pack_none)
            }
            return
        }
        viewModelScope.launch {
            _actionMessage.value = getString(Res.string.fork_pack_all_start, targets.size)
            var ok = 0
            var failed = 0
            for (fork in targets) {
                val id = "${fork.owner}/${fork.repo}"
                _packing.value = _packing.value + id
                repo.triggerPackage(fork).fold(
                    onSuccess = { started ->
                        patchFork(started)
                        ok++
                        launch { pollPackage(started, quiet = true) }
                    },
                    onFailure = { failed++ },
                )
                _packing.value = _packing.value - id
            }
            _actionMessage.value = getString(Res.string.fork_pack_all_done, ok, failed)
        }
    }

    /**
     * 跟着这次运行看结果：可见时每 8 秒查一次，最多跟 12 分钟。
     *
     * 三条规则：
     * 1. 派发后运行可能十几秒才出现在列表里，runId 还是 0 时也要继续（仓库层按工作流 + 基线继续定位）；
     * 2. 页面不可见（切走 / 切后台）不发请求，只等到可见再补，避免后台每 10 秒打一次 GitHub；
     * 3. 出结果就停下，并在系统通知里留一条，人不在页面上也能知道。
     */
    private suspend fun pollPackage(started: GithubFork, quiet: Boolean = false) {
        val id = "${started.owner}/${started.repo}"
        var current = started
        // 第一次可见才开始计时：一直没打开页面就不该把 12 分钟耗掉
        var deadline = 0L
        var lastPoll = 0L
        var visibleRounds = 0
        while (true) {
            kotlinx.coroutines.delay(POLL_TICK_MS)
            if (!_visible.value) {
                lastPoll = 0L
                continue
            }
            val now = Clock.System.now().toEpochMilliseconds()
            if (deadline == 0L) deadline = now + POLL_BUDGET_MS
            if (now > deadline) break
            if (lastPoll != 0L && now - lastPoll < POLL_INTERVAL_MS) continue
            lastPoll = now
            val refreshed = repo.refreshPackage(current).getOrNull() ?: continue
            // 状态没变也回写：第一次定位到 run、拿到 html_url 都靠这一步
            current = refreshed
            patchFork(current)
            visibleRounds++
            if (!quiet && visibleRounds % 3 == 0 && current.packStatus != PackStatus.SUCCESS &&
                current.packStatus != PackStatus.FAILED
            ) {
                _actionMessage.value = getString(Res.string.fork_pack_still_running, id)
            }
            if (current.packStatus == PackStatus.SUCCESS || current.packStatus == PackStatus.FAILED) {
                val ok = current.packStatus == PackStatus.SUCCESS
                val label = getString(
                    if (ok) Res.string.pack_state_success else Res.string.pack_state_failed,
                )
                _actionMessage.value = getString(Res.string.fork_pack_result, id, label)
                // 系统通知：人切走了也能看到结果（沿用检测结果通知的通道与开关）
                uiPlatform.showCheckResult(
                    getString(Res.string.fork_pack_done_title),
                    getString(Res.string.fork_pack_result, id, label),
                    4,
                    PACK_SESSION,
                    getString(Res.string.check_done_short),
                )
                return
            }
        }
        _actionMessage.value = getString(Res.string.fork_pack_still_running, id)
    }

    /** 拉一次这次运行上传的产物；同一仓库重复点不重复请求。 */
    fun loadArtifacts(fork: GithubFork) {
        val id = "${fork.owner}/${fork.repo}"
        if (id in _artifactLoading.value) return
        viewModelScope.launch {
            _artifactLoading.value = _artifactLoading.value + id
            repo.packArtifacts(fork).fold(
                onSuccess = { list ->
                    _artifacts.value = _artifacts.value + (id to list)
                    if (list.isEmpty()) _actionMessage.value = getString(Res.string.fork_artifacts_empty, id)
                },
                onFailure = {
                    _actionMessage.value = getString(Res.string.fork_artifacts_failed, id)
                },
            )
            _artifactLoading.value = _artifactLoading.value - id
        }
    }

    /**
     * 把产物交给应用内下载队列，落在「下载/AppMarket」。
     *
     * 不走自动安装：产物可能是模块或 HA 的 zip，硬装只会失败；用户拿到文件自己决定。
     */
    fun downloadArtifact(fork: GithubFork, artifact: GithubArtifact) {
        val token = repo.token.value
        if (token.isBlank()) {
            viewModelScope.launch { _actionMessage.value = getString(Res.string.fork_err_token) }
            return
        }
        viewModelScope.launch {
            val target = runCatching { installerPrefs.downloadTarget() }.getOrDefault(DownloadTarget.BUILT_IN)
            if (target != DownloadTarget.BUILT_IN) {
                // 打包产物是 Actions artifact，必须带令牌才能取，浏览器/系统下载器拿不到权限；
                // 这里改成打开这次运行的页面，让用户在网页里点下载。
                val runId = fork.packRunId
                val page = if (runId > 0) {
                    "https://github.com/${fork.owner}/${fork.repo}/actions/runs/$runId"
                } else {
                    "https://github.com/${fork.owner}/${fork.repo}/actions"
                }
                uiPlatform.openUrl(page)
                _actionMessage.value = getString(Res.string.fork_artifact_external)
                return@launch
            }
            downloadArtifactInApp(fork, artifact, token)
        }
    }

    private fun downloadArtifactInApp(fork: GithubFork, artifact: GithubArtifact, token: String) {
        downloads.start(
            DownloadMeta(
                appId = 0L,
                packageName = "gh-artifact-${fork.owner}-${fork.repo}-${artifact.id}",
                displayName = artifact.name,
                versionName = "",
                versionCode = 0L,
                url = "https://api.github.com/repos/${fork.owner}/${fork.repo}/actions/artifacts/${artifact.id}/zip",
                size = artifact.size,
                changeLog = "",
                requestHeaders = mapOf(
                    "Accept" to "application/octet-stream",
                    "Authorization" to "Bearer $token",
                    "X-GitHub-Api-Version" to "2022-11-28",
                ),
            ),
            installAfterDownload = false,
        )
        viewModelScope.launch {
            val message = if (artifact.name.endsWith(".apk", ignoreCase = true)) {
                Res.string.fork_download_queued
            } else {
                Res.string.fork_download_queued_zip
            }
            _actionMessage.value = getString(message, artifact.name)
        }
    }

    /** 单条 fork 的最新状态写回列表并落缓存，别的条目不动。 */
    private fun patchFork(updated: GithubFork) {
        _uiState.update { state ->
            state.copy(forks = state.forks.map { if (it.repoUrl == updated.repoUrl) updated else it })
        }
        viewModelScope.launch { runCatching { repo.saveCachedForks(_uiState.value.forks) } }
    }

    /** 触发失败的原因编码翻成当前语言的短句，未知就原样给出。 */
    private suspend fun packFailureReason(raw: String): String = when {
        raw.startsWith("http_401") -> getString(Res.string.fork_err_token)
        raw.startsWith("http_403") -> getString(Res.string.fork_err_forbidden)
        raw.startsWith("http_404") -> getString(Res.string.fork_err_no_workflow)
        raw.startsWith("http_") -> getString(Res.string.fork_err_http, raw.removePrefix("http_"))
        else -> raw
    }

    fun fastForward(fork: GithubFork) {
        viewModelScope.launch {
            val id = "${fork.owner}/${fork.repo}"
            _forwarding.update { it + id }
            _actionMessage.value = getString(Res.string.fork_ff_start, id)
            // 标记必须无条件摘掉：中途取消/抛错时若残留，会一直占着这个仓库，
            // 之后「全部快进」还会因为 _forwarding 非空被整体拦掉，表现就是点了没反应。
            val result = try {
                repo.fastForward(fork)
            } finally {
                _forwarding.update { it - id }
            }
            result.fold(
                onSuccess = {
                    _actionMessage.value = getString(Res.string.fork_ff_done, id)
                    // 以前这里还会延迟 8 秒再整轮 refresh 一遍。用户明确不要这个行为：
                    // 快进完再自动跑一轮检测，等于刚结束又开一轮，通知栏还跟着再闪一次。
                    // 结论已经由 markForwarded 按本地写回，无需再回读服务端。
                    markForwarded(fork)
                },
                onFailure = { _actionMessage.value = getString(Res.string.fork_ff_failed, id, it.friendlyErrorMessage(getString(Res.string.unknown_error))) },
            )
        }
    }

    /**
     * 快进成功后直接把本地这条记录判定成「与上游一致」。
     *
     * 不再立刻整轮 refresh：GitHub 的 compare 结果有缓存，紧接着回读经常还是
     * 「落后 2 个提交」，看着像没生效。写操作已经成功，以本地为准更可靠。
     */
    private fun markForwarded(fork: GithubFork) {
        val id = "${fork.owner}/${fork.repo}"
        _uiState.update { state ->
            state.copy(
                forks = state.forks.map { current ->
                    if ("${current.owner}/${current.repo}" == id) {
                        current.copy(
                            behindBy = 0,
                            aheadBy = 0,
                            status = "identical",
                            error = null,
                            forwardedAt = Clock.System.now().toEpochMilliseconds(),
                        )
                    } else {
                        current
                    }
                }.sortedForDisplay(),
            )
        }
        viewModelScope.launch { runCatching { repo.saveCachedForks(_uiState.value.forks) } }
    }

    /** 把所有「可快进」的 fork 分批推上去。 */
    fun fastForwardAll(scope: Set<String>? = null) {
        // 连点两下「全部快进」会同时跑两轮，同一批仓库被推两遍；转发标记非空即视为在跑
        if (_forwarding.value.isNotEmpty()) return
        val ignored = ignoredForks.value
        val targets = _uiState.value.forks.filter {
            val id = "${it.owner}/${it.repo}"
            it.canFastForward && (scope == null || id in scope) && id !in ignored
        }
        if (targets.isEmpty()) {
            viewModelScope.launch {
                val msg = getString(Res.string.fork_ff_none)
                _actionMessage.value = msg
            }
            return
        }
        viewModelScope.launch {
            var ok = 0
            val failures = mutableListOf<Pair<String, String>>()
            var done = 0
            // 3 条一批并发：写操作比读更容易撞二级限流，这个数之前已经验证过安全
            targets.chunked(FORWARD_CONCURRENCY).forEach { batch ->
                // 并发块里只发请求并回传结果，计数与状态回写留在单线程，
                // 否则 ok++ / 集合 += / forwarding 的读改写并发下会互相覆盖
                // 同一批是并发跑的，done 要等整批结束才 += batch.size，
                // 所以进度必须用 done + 批内序号，否则一批三条都会显示成「1/N」。
                val outcomes = batch.withIndex().map { (indexInBatch, fork) ->
                    async {
                        val id = "${fork.owner}/${fork.repo}"
                        _forwarding.update { it + id }
                        _actionMessage.value =
                            getString(Res.string.fork_ff_progress, done + indexInBatch + 1, targets.size, id)
                        val outcome = try {
                            repo.fastForward(fork)
                        } finally {
                            _forwarding.update { it - id }
                        }
                        Triple(fork, outcome.isSuccess, outcome.exceptionOrNull()?.friendlyErrorMessage(getString(Res.string.unknown_error)).orEmpty())
                    }
                }.awaitAll()
                outcomes.forEach { (fork, success, message) ->
                    if (success) {
                        ok++
                        markForwarded(fork)
                    } else {
                        // 失败原因以前直接丢掉，用户只看到「失败 1」却不知道是哪条、为什么
                        failures += "${fork.owner}/${fork.repo}" to message
                    }
                }
                done += batch.size
            }
            val first = failures.firstOrNull()
            _actionMessage.value = if (first == null) {
                getString(Res.string.fork_ff_summary, ok, 0)
            } else {
                // 只报「首个失败」时，其余失败的仓库名全丢了，用户不知道该重试哪个。
                // 这里把失败仓库名按条列出来（过多时省略），原因仍取第一条。
                val names = failures.take(3).joinToString("、") { it.first } +
                        if (failures.size > 3) "…" else ""
                getString(
                    Res.string.fork_ff_summary_failed_list,
                    ok,
                    failures.size,
                    names,
                    first.first,
                    first.second,
                )
            }
            // 批量快进成功后不再自动补一轮全量检测：用户要的是「推完就停」，
            // 结果以 markForwarded 的本地写回为准，避免刚结束又自动开一轮。
        }
    }

    /** 单条重试：只重算失败的那一条，不动其它已成功的结果。 */
    fun retry(fork: GithubFork) {
        val id = "${fork.owner}/${fork.repo}"
        if (id in _forwarding.value) return
        viewModelScope.launch {
            _forwarding.update { it + id }
            val result = repo.compareOne(fork)
            _forwarding.update { it - id }
            result.onSuccess { refreshed ->
                _uiState.update { state ->
                    state.copy(
                        forks = state.forks.map {
                            if ("${it.owner}/${it.repo}" == id) {
                                it.copy(
                                    behindBy = refreshed.behindBy,
                                    aheadBy = refreshed.aheadBy,
                                    status = refreshed.status,
                                    error = refreshed.error,
                                )
                            } else {
                                it
                            }
                        }.sortedForDisplay(),
                    )
                }
                runCatching { repo.saveCachedForks(_uiState.value.forks) }
                _uiState.value = _uiState.value.copy(lastCheckedAt = runCatching { repo.lastCheckedAt() }.getOrDefault(0L))
                _actionMessage.value = if (refreshed.error == null) {
                    getString(Res.string.fork_retry_ok, id)
                } else {
                    getString(Res.string.fork_retry_still_failed, refreshed.error.orEmpty())
                }
            }.onFailure { _actionMessage.value = getString(Res.string.fork_retry_failed, id, it.friendlyErrorMessage(getString(Res.string.unknown_error))) }
        }
    }

    /**
     * 批量重试失败项：只补跑飘红的那几条，一次把整页失败清掉。
     *
     * 失败十几条时逐条点「重试」纯属折磨，和「应用更新」页的「全部重试」对齐。
     * 3 条一批：再快就会撞上 GitHub 的二级限流，反而更慢。
     */
    fun retryFailed(scope: Set<String>? = null) {
        if (_retryingAll.value) return
        val ignored = ignoredForks.value
        val targets = _uiState.value.forks.filter {
            val id = "${it.owner}/${it.repo}"
            it.error != null && (scope == null || id in scope) && id !in ignored
        }
        if (targets.isEmpty()) return
        job?.cancel()
        viewModelScope.launch {
            _retryingAll.value = true
            _actionMessage.value = getString(Res.string.fork_retry_all_start, targets.size)
            val collected: List<GithubFork?> = try {
                targets.chunked(RETRY_CONCURRENCY).flatMap { chunk ->
                    chunk.map { fork ->
                        async(Dispatchers.Default) { repo.compareOne(fork).getOrNull() }
                    }.awaitAll()
                }
            } finally {
                _retryingAll.value = false
            }
            val refreshed = collected.filterNotNull()
            val fixed = refreshed.count { it.error == null }
            applyRefreshed(refreshed)
            _actionMessage.value = getString(
                Res.string.fork_retry_all_done,
                fixed,
                targets.size - fixed,
            )
        }
    }

    /** 一批刷新结果一次性写回列表：只更新对应仓库，其余条目保持原样。 */
    private fun applyRefreshed(refreshed: List<GithubFork>) {
        if (refreshed.isEmpty()) return
        val byId = refreshed.associateBy { "${it.owner}/${it.repo}" }
        _uiState.update { state ->
            state.copy(
                forks = state.forks.map { current ->
                    val fresh = byId["${current.owner}/${current.repo}"] ?: return@map current
                    current.copy(
                        behindBy = fresh.behindBy,
                        aheadBy = fresh.aheadBy,
                        status = fresh.status,
                        error = fresh.error,
                    )
                }.sortedForDisplay(),
                lastCheckedAt = Clock.System.now().toEpochMilliseconds(),
            )
        }
        viewModelScope.launch { runCatching { repo.saveCachedForks(_uiState.value.forks) } }
    }

    fun editTokenDraft(value: String) {
        _tokenDraft.value = value
        _tokenMessage.value = null
    }

    fun saveToken(value: String) {
        val token = value.trim()
        if (token.isEmpty()) {
            viewModelScope.launch {
                val msg = getString(Res.string.token_empty)
                _tokenMessage.value = msg
            }
            return
        }
        viewModelScope.launch {
            val savedMsg = getString(Res.string.token_saved_verifying)
            runCatchingCancellable { repo.setToken(token) }
                .onSuccess {
                    // 存好以后把输入框清空：上方已有 **** 掩码，别再让令牌明文留在屏幕上
                    _tokenDraft.value = ""
                    _tokenMessage.value = savedMsg
                    refresh()
                }
                .onFailure { _tokenMessage.value = getString(Res.string.token_save_failed, it.friendlyErrorMessage(getString(Res.string.unknown_error))) }
        }
    }

    fun clearToken() {
        viewModelScope.launch {
            repo.setToken("")
            _tokenDraft.value = ""
            _tokenMessage.value = getString(Res.string.token_cleared)
        }
    }

    fun refresh() {
        if (_uiState.value.loading) return
        job?.cancel()
        // 每轮一个代数：被新一轮顶掉的旧协程收尾时不许再动 loading 与进度通知，
        // 否则「连点刷新」时旧轮的 finally 会把新一轮刚贴出的进度通知撤掉、还会停掉前台服务。
        val generation = checkGeneration.updateAndGet { it + 1 }
        job = viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            val checkTitle = getString(Res.string.fork_check_title)
            val progressPrefix = getString(Res.string.fork_progress_prefix)
            uiPlatform.showCheckProgress(checkTitle, getString(Res.string.fork_comparing), 0, 0, SESSION)
            var reported = false
            try {
                repo.forks { done, total ->
                    uiPlatform.showCheckProgress(checkTitle, "$progressPrefix $done/$total", done, total, SESSION)
                }
                    .onSuccess { forks ->
                        // compare 每次都新建对象：把「本 App 派发过的打包记录」按仓库地址接回来，
                        // 否则一检查就把打包状态清成「未发起」
                        val previous = _uiState.value.forks.associateBy { it.repoUrl }
                        val now = Clock.System.now().toEpochMilliseconds()
                        val sorted = forks.map { fresh ->
                            previous[fresh.repoUrl]?.let { old ->
                                // 刚快进过的条目：GitHub 的 compare 有服务端缓存，短时间内还会
                                // 报「落后 N 个提交」，照抄回列表就成了「快进成功却没刷新」。
                                // 15 分钟内以本地结论为准，之后再接受服务端结果。
                                val staleAfterForward = old.forwardedAt > 0L &&
                                    now - old.forwardedAt < 15 * 60_000L &&
                                    fresh.error == null &&
                                    fresh.behindBy > 0 && fresh.aheadBy == 0
                                if (staleAfterForward) {
                                    old.copy(
                                        packStatus = old.packStatus,
                                        packUrl = old.packUrl,
                                        packRequestedAt = old.packRequestedAt,
                                        packRunId = old.packRunId,
                                        packWorkflow = old.packWorkflow,
                                        packBaseline = old.packBaseline,
                                        kind = if (fresh.kind == RepoKind.OTHER) old.kind else fresh.kind,
                                    )
                                } else {
                                    fresh.copy(
                                        packStatus = old.packStatus,
                                        packUrl = old.packUrl,
                                        packRequestedAt = old.packRequestedAt,
                                        packRunId = old.packRunId,
                                        packWorkflow = old.packWorkflow,
                                        packBaseline = old.packBaseline,
                                        forwardedAt = old.forwardedAt,
                                        kind = if (fresh.kind == RepoKind.OTHER) old.kind else fresh.kind,
                                    )
                                }
                            } ?: fresh
                        }.sortedForDisplay()
                        _uiState.update {
                            it.copy(
                                loading = false,
                                forks = sorted,
                                checked = true,
                                lastCheckedAt = Clock.System.now().toEpochMilliseconds(),
                            )
                        }
                        runCatching { repo.saveCachedForks(sorted) }
                        reported = true
                        val ahead = sorted.count { it.canFastForward }
                        uiPlatform.showCheckResult(
                            getString(Res.string.fork_check_done),
                            if (ahead > 0) {
                                getString(Res.string.fork_summary_ff, sorted.size, ahead)
                            } else {
                                getString(Res.string.fork_summary_identical, sorted.size)
                            },
                            6,
                            SESSION,
                            getString(Res.string.check_done_short),
                        )
                    }
                    .onFailure { error ->
                        _uiState.value = GithubForkUiState(
                            loading = false,
                            forks = _uiState.value.forks,
                            checked = true,
                            error = error.friendlyErrorMessage(getString(Res.string.fork_check_failed)),
                        )
                    }
            } finally {
                // 已被新一轮接管时什么都别做：旧协程的 finally 会清掉新一轮的 loading 与进度通知
                if (checkGeneration.value == generation) {
                    _uiState.update { it.copy(loading = false) }
                    if (!reported) uiPlatform.clearCheckProgress(SESSION)
                }
            }
        }
    }

    /** 用户中途取消：停掉这一轮，进度通知立刻收掉，列表保持上一次结果。 */
    fun cancelCheck() {
        // 先让旧协程的 finally 失效，再取消，别让它收尾时又把状态与通知改一遍
        checkGeneration.updateAndGet { it + 1 }
        job?.cancel()
        job = null
        _uiState.update { it.copy(loading = false) }
        uiPlatform.clearCheckProgress(SESSION)
    }

    fun openUrl(url: String) {
        uiPlatform.openUrl(url)
    }

    /*
     * 初始化块必须留在所有属性声明之后。
     *
     * viewModelScope 跑在 Dispatchers.Main.immediate 上，launch 会就地执行到第一次挂起；
     * 而 StateFlow.collect 是先同步吐一次当前值再挂起，于是 collect 的 lambda 会在构造函数
     * 还没跑完时就执行。之前这块写在字段中间，lambda 里读 _groupFilter（声明在后面的字段）
     * 拿到的是 null，直接 NPE —— 2.10.80~2.10.86 一进首页就闪退就是它。
     */
    init {
        // 只铺上次的 fork 对比结果：切到这一页不自动联网对比，
        // 要刷新由用户下拉或点右上角按钮；设置里开了「进入页面自动刷新」才自动跑。
        // 分组在别的页面被删掉时，这里的筛选要跟着退回「全部」，不然列表会一直空
        viewModelScope.launch {
            updateRepo.groups.collect { list ->
                val selected = _groupFilter.value ?: return@collect
                if (list.none { it.id == selected }) _groupFilter.value = null
            }
        }
        viewModelScope.launch {
            val cached = runCatching { repo.cachedForks() }.getOrDefault(emptyList())
            val checkedAt = runCatching { repo.lastCheckedAt() }.getOrDefault(0L)
            if (_uiState.value.forks.isEmpty()) {
                _uiState.value = _uiState.value.copy(
                    forks = if (cached.isNotEmpty()) cached.sortedForDisplay() else _uiState.value.forks,
                    checked = cached.isNotEmpty(),
                    lastCheckedAt = checkedAt,
                )
                // 上次点过打包、App 却被关掉的：只续查这一条自己派发的运行，不碰别的仓库
                cached.filter {
                    it.packRequestedAt > 0L &&
                        (it.packRunId > 0L || it.packWorkflow.isNotBlank()) &&
                        (it.packStatus == PackStatus.QUEUED || it.packStatus == PackStatus.RUNNING)
                }.forEach { fork -> launch { pollPackage(fork, quiet = true) } }
            }
        }
    }

    private companion object {
        /** 检测会话名：前台服务按会话计数，两个页面同时检测不会互相停掉对方。 */
        const val SESSION = "github-fork"
    }

    /**
     * 列表顺序：
     * 1) 需要跟进的（落后上游，含可快进和需手动合并）在最前，按落后提交数从多到少；
     * 2) 不需要跟进的（已一致、领先上游）在后，按领先上游提交数从多到少；
     * 3) 检查失败的垫底；
     * 同一档内再按仓库名兜底，保证每次刷新的顺序固定。
     */
    private fun List<GithubFork>.sortedForDisplay(): List<GithubFork> = sortedWith(
        compareBy<GithubFork> { fork ->
            when {
                fork.error != null -> 2
                fork.behindBy > 0 -> 0
                else -> 1
            }
        }
            .thenByDescending { if (it.error == null && it.behindBy > 0) it.behindBy else 0 }
            .thenByDescending { if (it.error == null && it.behindBy <= 0) it.aheadBy else 0 }
            .thenBy { "${it.owner}/${it.repo}".lowercase() }
    )
}
