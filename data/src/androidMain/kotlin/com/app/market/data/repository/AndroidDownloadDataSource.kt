package com.app.market.data.repository

import android.content.pm.PackageInstaller
import com.app.market.data.download.PlatformDownloadDataSource
import com.app.market.data.install.BackgroundLaunchBlockedException
import com.app.market.data.install.DeltaFallbackBus
import com.app.market.data.install.DownloadRouteNotifier
import com.app.market.data.install.RemotePackageDownloader
import com.app.market.data.install.platform.InstallResultHandler
import com.app.market.data.install.platform.InstallTaskLauncher
import com.app.market.data.install.platform.InstallTaskProcessor
import com.app.market.data.install.platform.PackageChangeHandler
import com.app.market.data.install.platform.SavedPackageInstallLauncher
import com.app.market.data.install.storage.ArtifactStagingStore
import com.app.market.data.install.storage.MediaStorePackageStore
import com.app.market.data.install.task.InstallTaskRecord
import com.app.market.data.install.task.InstallTaskStore
import com.app.market.data.platform.debugLog
import com.app.market.data.platform.eventLog
import com.app.market.domain.model.download.DownloadMeta
import com.app.market.domain.model.download.DownloadPart
import com.app.market.domain.model.download.DownloadPhase
import com.app.market.domain.model.download.DownloadState
import com.app.market.domain.model.download.DownloadTaskKey
import com.app.market.domain.model.download.taskKey
import com.app.market.domain.model.install.DeltaFallback
import com.app.market.domain.model.install.RouteSwitch
import com.app.market.domain.model.install.InstallArtifact
import com.app.market.domain.model.install.InstallEvent
import com.app.market.domain.model.install.InstallFailureCode
import com.app.market.domain.model.install.InstallRequest
import com.app.market.domain.model.install.InstallSource
import com.app.market.domain.model.install.InstallUserAction
import com.app.market.domain.model.installer.InstallerMode
import com.app.market.domain.repository.InstallRepository
import com.app.market.domain.repository.InstallerPreferencesRepository
import com.app.market.domain.repository.PackageRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal class AndroidDownloadDataSource(
    private val tasks: InstallTaskStore,
    private val installer: InstallRepository,
    private val downloader: RemotePackageDownloader,
    private val packageStore: MediaStorePackageStore,
    private val staging: ArtifactStagingStore,
    private val preferences: InstallerPreferencesRepository,
    private val packages: PackageRepository,
    private val launcher: InstallTaskLauncher,
    private val packageChanges: PackageChangeHandler,
    private val deltaFallbackBus: DeltaFallbackBus,
    private val routeNotifier: DownloadRouteNotifier,
    private val scope: CoroutineScope,
    private val context: android.content.Context,
) : PlatformDownloadDataSource, InstallTaskProcessor, InstallResultHandler, SavedPackageInstallLauncher {
    private val mutableStates = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    override val states: StateFlow<Map<String, DownloadState>> = mutableStates.asStateFlow()
    private val mutableTaskStates = MutableStateFlow<Map<DownloadTaskKey, DownloadState>>(emptyMap())
    override val taskStates: StateFlow<Map<DownloadTaskKey, DownloadState>> = mutableTaskStates.asStateFlow()

    private val mutableInstalledPackages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val installedPackages: SharedFlow<String> = mutableInstalledPackages.asSharedFlow()
    override val deltaFallbacks: SharedFlow<DeltaFallback> = deltaFallbackBus.events
    override val routeSwitches: SharedFlow<RouteSwitch> = routeNotifier.events

    private val mutablePendingUserAction = MutableStateFlow<InstallUserAction?>(null)
    override val pendingUserAction: StateFlow<InstallUserAction?> = mutablePendingUserAction.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val lifecycleMutex = Mutex()
    private val restored = CompletableDeferred<Unit>()
    private val downloadSlots = Semaphore(MAX_CONCURRENT_DOWNLOADS)

    init {
        scope.launch {
            try {
                restoreTasks()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                // 恢复失败只降级为空任务列表，绝不能阻断后续下载/安装能力
                debugLog("InstallTask") { "Task restore failed: ${error.stackTraceToString()}" }
            } finally {
                restored.complete(Unit)
            }
            // 冷启动：把上次被系统冻结/杀掉而中断的任务自动接上
            resumeInterrupted()
            // 冷启动对账：上次装完但没收到回执的任务直接收尾
            reconcilePendingInstalls()
        }
    }

    /**
     * 续传被系统打断（息屏冻结、后台起前台服务被拒）而暂停的任务。
     * 用户自己点暂停的不在其中：[InstallTaskRecord.resumeOnStart] 只在系统中断时置位。
     */
    override fun resumeInterrupted() {
        scope.launch {
            restored.await()
            val pending = tasks.all().filter { it.resumeOnStart && it.phase == DownloadPhase.PAUSED }
            pending.forEach { record ->
                val resumed = tasks.update(record.id) {
                    it.copy(
                        phase = DownloadPhase.QUEUED,
                        errorMessage = "",
                        failureCode = null,
                        resumeOnStart = false,
                    )
                } ?: return@forEach
                publishState(resumed)
                launchTask(resumed)
            }
        }
    }

    override fun start(meta: DownloadMeta, installAfterDownload: Boolean) {
        scope.launch {
            restored.await()
            val saveToDownloads = !installAfterDownload ||
                    runCatching { preferences.saveToDownloads() }.getOrDefault(false)
            val deltaUpdateEnabled = runCatching {
                preferences.deltaUpdateEnabled()
                // 兜底对齐持久化键默认值（DeltaUpdate default=true）；canUseDelta 仍要求可读基线包与补丁片段，兜底为 true 不会强制不安全补丁。
            }.getOrDefault(true)
            val record = lifecycleMutex.withLock {
                val taskKey = meta.taskKey
                val existing = tasks.all().filter { it.taskKey == taskKey }
                if (existing.any { it.phase in ActivePhases }) return@withLock null
                // 暂停/失败的同版本任务保留原 id，复用暂存数据实现断点续传；其余记录清掉
                val resumable = existing.lastOrNull {
                    it.phase in ResumablePhases
                }
                existing.forEach { stale ->
                    if (stale.id == resumable?.id) return@forEach
                    tasks.remove(stale.id)
                    staging.clear(stale.id)
                    removePublishedState(stale)
                }

                val id = resumable?.id ?: UUID.randomUUID().toString()
                InstallTaskRecord(
                    id = id,
                    appId = meta.appId,
                    request = meta.toInstallRequest(id, saveToDownloads, deltaUpdateEnabled),
                    installAfterDownload = installAfterDownload,
                    progress = resumable?.progress,
                ).also {
                    tasks.put(it)
                    publishState(it)
                }
            } ?: return@launch
            launchTask(record)
        }
    }

    override fun install(packageName: String) {
        scope.launch {
            restored.await()
            val current = mutableStates.value[packageName] ?: return@launch
            val savedId = current.savedPackageId ?: return@launch
            runCatching { enqueueSavedPackage(savedId, current.appId, propagateLaunchFailure = false) }
                .onFailure { error ->
                    val message = error.message ?: "Saved package is unavailable"
                    publishFailureAction(InstallFailureCode.STORAGE, message)
                    // 失败态必须经统一漏斗同时下发 states 与 taskStates，
                    // 只写 states 会让按 taskKey 订阅的历史版本列表保留旧的已下载/已保存状态。
                    val failedState = current.copy(
                        phase = DownloadPhase.FAILED,
                        savedPackageId = null,
                        errorMessage = message,
                        failureCode = InstallFailureCode.STORAGE,
                    )
                    publishTransientState(failedState)
                    runCatching {
                        tasks.all()
                            .filter { it.request.packageName == packageName }
                            .forEach { record ->
                                tasks.update(record.id) {
                                    it.copy(
                                        phase = DownloadPhase.FAILED,
                                        errorMessage = message,
                                    )
                                }
                            }
                    }.onFailure { persistenceError ->
                        debugLog("InstallTask") { "Unable to persist saved package failure: $persistenceError" }
                    }
                }
        }
    }

    override suspend fun installSavedPackage(savedPackageId: String) {
        restored.await()
        try {
            enqueueSavedPackage(savedPackageId, appId = null, propagateLaunchFailure = true)
        } catch (error: Throwable) {
            publishFailureAction(
                InstallFailureCode.STORAGE,
                error.message ?: "Saved package is unavailable",
            )
            throw error
        }
    }

    override fun cancel(packageName: String) {
        scope.launch {
            restored.await()
            val record = tasks.all().lastOrNull {
                it.request.packageName == packageName && it.phase !in setOf(DownloadPhase.DOWNLOADED, DownloadPhase.FAILED)
            } ?: return@launch
            pauseTask(record.id)
        }
    }

    override fun cancel(packageName: String, versionCode: Long) {
        scope.launch {
            restored.await()
            val record = tasks.all().lastOrNull {
                it.request.packageName == packageName &&
                        it.request.versionCode == versionCode &&
                        it.phase !in setOf(DownloadPhase.DOWNLOADED, DownloadPhase.FAILED)
            } ?: return@launch
            pauseTask(record.id)
        }
    }

    override fun clear(packageName: String) {
        scope.launch {
            restored.await()
            val records = tasks.all().filter { it.request.packageName == packageName }
            records.forEach { record ->
                activeJobs[record.id]?.cancel()
                installer.cancel(record.id)
                tasks.remove(record.id)
                staging.clear(record.id)
            }
            // 从「已保存」发起的任务，其 savedPackageId 指向用户自己的已保存包（sourceSavedPackageId），
            // 删下载记录不该顺手把用户的包从下载目录和「已保存」列表里抹掉。
            val userOwned = records.mapNotNullTo(mutableSetOf()) { it.request.sourceSavedPackageId }
            val savedIds = buildSet {
                mutableStates.value[packageName]?.savedPackageId?.let(::add)
                records.mapNotNullTo(this) { it.savedPackageId }
            } - userOwned
            savedIds.forEach { packageStore.delete(it) }
            mutableStates.update { it - packageName }
            mutableTaskStates.update { states -> states.filterKeys { it.packageName != packageName } }
        }
    }

    override fun consumePendingUserAction() {
        mutablePendingUserAction.value = null
    }

    override suspend fun process(taskId: String) {
        restored.await()
        val job = currentCoroutineContext().job
        // 暂停后立刻恢复时旧任务可能还在收尾：等它完全退出再接管，避免状态互相覆盖
        while (true) {
            val previous = activeJobs.putIfAbsent(taskId, job) ?: break
            if (previous === job) break
            previous.cancel()
            previous.join()
            activeJobs.remove(taskId, previous)
        }
        val record = tasks.get(taskId) ?: run {
            activeJobs.remove(taskId)
            return
        }
        try {
            // 「全部更新」会一次拉起几十个任务，不限并发会切碎带宽并塞满暂存区
            val needsSlot = record.request.artifacts.any { it.source !is InstallSource.Local }
            if (needsSlot) {
                updateRecord(taskId) {
                    it.copy(phase = DownloadPhase.QUEUED, errorMessage = "", failureCode = null)
                }
                downloadSlots.acquire()
            }
            try {
                updateRecord(taskId) {
                    it.copy(
                        phase = DownloadPhase.DOWNLOADING,
                        errorMessage = "",
                        failureCode = null,
                    )
                }
                // 下载与安装都跑在 InstallForegroundService 里：同一个前台服务、同一条常驻通知，
                // 这里不再额外挂保活服务，否则通知栏会出现两条并排的进度通知
                val events = if (record.installAfterDownload) {
                    installer.install(record.request)
                } else {
                    downloader.download(record.request)
                }
                events.collect { event ->
                    handleEvent(taskId, record, event)
                }
            } finally {
                if (needsSlot) downloadSlots.release()
            }
            confirmInstall(taskId)
        } catch (error: CancellationException) {
            withContext(NonCancellable) {
                updateRecordIfActive(taskId, job) { it.copy(phase = DownloadPhase.PAUSED, errorMessage = "") }
            }
            throw error
        } catch (error: Throwable) {
            val message = error.message ?: "Task failed"
            recordFailure(taskId, InstallFailureCode.UNKNOWN, message) {
                it.copy(
                    phase = DownloadPhase.FAILED,
                    errorMessage = message,
                )
            }
        } finally {
            activeJobs.remove(taskId, job)
        }
    }

    override suspend fun onUnhandledFailure(taskId: String, error: Throwable) {
        if (error is CancellationException) return
        val message = error.message ?: "Installation failed"
        recordFailure(taskId, InstallFailureCode.UNKNOWN, message) {
            it.copy(
                phase = DownloadPhase.FAILED,
                errorMessage = message,
            )
        }
    }

    override fun cancelTask(taskId: String) {
        scope.launch {
            restored.await()
            pauseTask(taskId)
        }
    }

    override suspend fun onPendingUserAction(taskId: String, sessionId: Int?) {
        restored.await()
        val record = tasks.get(taskId) ?: return
        // 与 onResult 同一道会话甄别：重试复用 taskId 时，旧会话的迟到待确认回执不能打到新任务上
        if (sessionId != null && record.sessionId != null && record.sessionId != sessionId) {
            debugLog("InstallTask") {
                "Ignore pending-user-action of ${record.request.packageName} from stale session $sessionId " +
                        "(current ${record.sessionId})"
            }
            return
        }
        updateRecord(taskId) { it.copy(phase = DownloadPhase.AWAITING_USER_ACTION) }
        // 用户在系统弹窗里点了安装之后，PACKAGE_ADDED 广播和小米系 ROM 的回执都可能被压制，
        // 不盯着就会永远停在「等待安装完成」。这里只轮询本机已装版本，命中即收尾。
        scope.launch { awaitInstallAfterUserAction(taskId) }
    }

    /**
     * 等待用户确认后的安装结果。
     *
     * 只读 PackageManager（不发广播依赖），命中就按「已安装」收尾；超时不动状态——
     * 用户可能只是还没点，判失败会更让人困惑。
     */
    private suspend fun awaitInstallAfterUserAction(taskId: String) {
        val record = tasks.get(taskId) ?: return
        val packageName = record.request.packageName
        val expected = record.request.versionCode
        var elapsed = 0L
        while (elapsed < USER_ACTION_CONFIRM_TIMEOUT_MS) {
            delay(INSTALL_CONFIRM_INTERVAL_MS)
            elapsed += INSTALL_CONFIRM_INTERVAL_MS
            val current = tasks.get(taskId) ?: return
            if (current.phase != DownloadPhase.AWAITING_USER_ACTION) return
            val installed = runCatching { packages.freshInstalledVersionCode(packageName) }.getOrNull()
            if (installed != null && (expected <= 0L || installed >= expected)) {
                onPackageChanged(packageName)
                return
            }
        }
    }

    override suspend fun onResult(taskId: String, sessionId: Int?, status: Int, message: String?) {
        restored.await()
        val record = tasks.get(taskId) ?: return
        // 重试会复用同一个 taskId，旧会话的迟到回执只能靠 sessionId 认出来：
        // 套用上去会把正在装的新任务判失败，而新任务真装成功时 onPackageChanged 又因
        // 记录已不在等待态而收不了尾，卡片就永久停在「安装失败」。
        if (sessionId != null && record.sessionId != null && record.sessionId != sessionId) {
            debugLog("InstallTask") {
                "Ignore result of ${record.request.packageName} from stale session $sessionId " +
                        "(current ${record.sessionId})"
            }
            return
        }
        if (status == PackageInstaller.STATUS_SUCCESS) {
            // Normally PACKAGE_ADDED/REPLACED wins. This is a safety net for ROMs that suppress
            // package broadcasts: preserve the same cache-first ordering before completing.
            if (packageChanges.onPackageChanged(record.request.packageName, installed = true)) {
                onPackageChanged(record.request.packageName)
            }
            return
        }

        val hasSavedPackage = record.savedPackageId != null
        val failureMessage = message ?: "Installation failed ($status)"
        val shouldShowFailure = status != PackageInstaller.STATUS_FAILURE_ABORTED
        recordFailure(
            taskId = taskId,
            code = if (shouldShowFailure) InstallFailureCode.SESSION else InstallFailureCode.CANCELLED,
            message = failureMessage,
        ) {
            it.copy(
                phase = if (hasSavedPackage) DownloadPhase.DOWNLOADED else DownloadPhase.FAILED,
                errorMessage = failureMessage,
            )
        }
    }

    override suspend fun onPackageChanged(packageName: String) {
        restored.await()
        val completed = tasks.all().filter { record ->
            record.request.packageName == packageName &&
                    record.phase in setOf(DownloadPhase.INSTALLING, DownloadPhase.AWAITING_USER_ACTION)
        }
        completed.forEach { record ->
            // 只清理「本次下载顺手存下来的副本」。从「已保存」列表装的包（sourceSavedPackageId
            // 非空）是用户自己的资产，装完必须留着 —— 标准/root/shizuku 模式下那条路径的
            // saveToDownloads 恒为 false，只看它会把用户的包连同下载目录里的文件一起删掉。
            if (record.request.sourceSavedPackageId == null && !record.request.saveToDownloads) {
                record.savedPackageId?.let { savedId -> runCatching { packageStore.delete(savedId) } }
            }
            tasks.remove(record.id)
            staging.clear(record.id)
            removePublishedState(record)
        }
        // This broadcast is the authoritative signal that PackageManager now sees the package.
        // Emit it even when the install-result callback already removed our task record.
        mutableInstalledPackages.emit(packageName)
    }

    /** commit 后主动确认：STATUS 回调与 PACKAGE_ADDED 广播都可能被 ROM 压制，丢一次就永远卡 INSTALLING。 */
    private suspend fun confirmInstall(taskId: String) {
        val record = tasks.get(taskId) ?: return
        if (record.phase !in PendingResultPhases) return
        val packageName = record.request.packageName
        val expected = record.request.versionCode
        // 特权模式无需用户交互，很快就该有结果；标准模式要留出系统确认弹窗的时间
        val timeout = if (preferences.mode() in PrivilegedModes) {
            PRIVILEGED_CONFIRM_TIMEOUT_MS
        } else {
            STANDARD_CONFIRM_TIMEOUT_MS
        }
        var elapsed = 0L
        while (elapsed < timeout) {
            // 转入 AWAITING_USER_ACTION 后进度由用户掌握，不能按超时判失败
            val current = tasks.get(taskId) ?: return
            if (current.phase != DownloadPhase.INSTALLING) return
            val installed = runCatching { packages.freshInstalledVersionCode(packageName) }.getOrNull()
            if (installed != null && (expected <= 0L || installed >= expected)) {
                onPackageChanged(packageName)
                return
            }
            delay(INSTALL_CONFIRM_INTERVAL_MS)
            elapsed += INSTALL_CONFIRM_INTERVAL_MS
        }
        timeOutInstall(taskId, "安装结果未回传，请重试")
    }

    /**
     * 对账：进程被杀 / 广播丢失后，已装成功的任务还停在 INSTALLING / AWAITING_USER_ACTION。
     * 只比对 PackageManager 里的版本，命中就按已安装收尾，不改动其他任务。
     */
    override fun reconcilePendingInstalls() {
        scope.launch {
            restored.await()
            tasks.all()
                .filter { it.phase in PendingResultPhases }
                .forEach { record ->
                    val expected = record.request.versionCode
                    val installed = runCatching {
                        packages.freshInstalledVersionCode(record.request.packageName)
                    }.getOrNull() ?: return@forEach
                    if (expected <= 0L || installed >= expected) {
                        onPackageChanged(record.request.packageName)
                    }
                }
        }
    }

    /** 无回执的 INSTALLING / AWAITING_USER_ACTION 收敛回可操作相位：有本地包退回 DOWNLOADED，否则判失败。 */
    private suspend fun timeOutInstall(taskId: String, message: String) {
        val record = tasks.get(taskId) ?: return
        if (record.phase !in PendingResultPhases) return
        debugLog("InstallTask") { "No install result for ${record.request.packageName}, releasing $taskId" }
        updateRecord(taskId) {
            it.copy(
                phase = if (it.savedPackageId != null) DownloadPhase.DOWNLOADED else DownloadPhase.FAILED,
                externalInstallerPackage = null,
                errorMessage = message,
            )
        }
    }

    private suspend fun handleEvent(taskId: String, original: InstallTaskRecord, event: InstallEvent) {
        when (event) {
            InstallEvent.Preparing -> updateRecord(taskId) {
                // 新一轮下载开始：上一轮的错误码不能留着，否则界面会拿旧归类解释新失败
                it.copy(phase = DownloadPhase.QUEUED, failureCode = null)
            }
            is InstallEvent.Progress -> {
                val percent = if (event.total > 0L) {
                    ((event.completed * 100L) / event.total).coerceIn(0L, 100L).toInt()
                } else {
                    null
                }
                val current = mutableTaskStates.value[original.taskKey] ?: original.toDownloadState()
                if (current.progress != percent || current.phase != DownloadPhase.DOWNLOADING) {
                    publishTransientState(
                        current.copy(
                            progress = percent,
                            phase = DownloadPhase.DOWNLOADING,
                        )
                    )
                }
            }

            is InstallEvent.Downloaded -> updateRecord(taskId) {
                it.copy(
                    phase = DownloadPhase.DOWNLOADED,
                    progress = 100,
                    savedPackageId = event.savedPackageId,
                )
            }

            is InstallEvent.SessionReady -> updateRecord(taskId) {
                it.copy(
                    phase = DownloadPhase.INSTALLING,
                    progress = 100,
                    sessionId = event.sessionId,
                    savedPackageId = event.savedPackageId ?: it.savedPackageId,
                )
            }

            is InstallEvent.Committed -> Unit
            is InstallEvent.ExternalInstallerPrepared -> updateRecord(taskId) {
                it.copy(
                    phase = DownloadPhase.INSTALLING,
                    progress = 100,
                    savedPackageId = event.savedPackageId,
                    externalInstallerPackage = event.installerPackageName,
                )
            }

            is InstallEvent.ExternalInstallerLaunched -> updateRecord(taskId) {
                it.copy(
                    phase = DownloadPhase.AWAITING_USER_ACTION,
                    progress = 100,
                    savedPackageId = event.savedPackageId,
                    externalInstallerPackage = event.installerPackageName,
                )
            }

            is InstallEvent.Failed -> recordFailure(taskId, event.code, event.message) {
                it.copy(
                    phase = if (it.savedPackageId != null) DownloadPhase.DOWNLOADED else DownloadPhase.FAILED,
                    externalInstallerPackage = null,
                    errorMessage = event.message,
                )
            }
        }
    }

    private suspend fun updateRecord(
        taskId: String,
        transform: (InstallTaskRecord) -> InstallTaskRecord,
    ): InstallTaskRecord? {
        val updated = tasks.update(taskId, transform) ?: return null
        publishState(updated)
        return updated
    }

    /**
     * 与 Desktop 侧 `updateIfActive` 同一道闸：已被接管/取代的旧协程落盘前，先确认自己仍是
     * 该任务的在途 job，避免迟到的取消回执把新任务的状态覆盖回暂停。
     */
    private suspend fun updateRecordIfActive(
        taskId: String,
        job: Job,
        transform: (InstallTaskRecord) -> InstallTaskRecord,
    ): InstallTaskRecord? {
        if (activeJobs[taskId] !== job) return null
        return updateRecord(taskId, transform)
    }

    private fun publishState(record: InstallTaskRecord) {
        publishTransientState(record.toDownloadState())
    }

    private fun publishTransientState(state: DownloadState) {
        mutableTaskStates.update { states -> states + (state.taskKey to state) }
        mutableStates.update { states ->
            states + (state.packageName to state)
        }
    }

    private fun removePublishedState(record: InstallTaskRecord) {
        val key = record.taskKey
        mutableTaskStates.update { it - key }
        val replacement = mutableTaskStates.value.values.lastOrNull { it.packageName == key.packageName }
        mutableStates.update { states ->
            if (replacement == null) states - key.packageName
            else states + (key.packageName to replacement)
        }
    }

    private suspend fun launchTask(record: InstallTaskRecord, propagateFailure: Boolean = false) {
        try {
            launcher.start(record.id)
        } catch (error: BackgroundLaunchBlockedException) {
            // 系统拒绝后台启动前台服务：任务数据还在，转成暂停让用户回到前台续传，不能判失败
            val message = error.message ?: "Background start blocked by the system"
            updateRecord(record.id) {
                it.copy(
                    phase = DownloadPhase.PAUSED,
                    errorMessage = message,
                    resumeOnStart = true,
                )
            }
            if (propagateFailure) throw error
        } catch (error: Throwable) {
            val message = error.message ?: "Unable to start installer service"
            recordFailure(record.id, InstallFailureCode.UNKNOWN, message) {
                it.copy(
                    phase = DownloadPhase.FAILED,
                    errorMessage = message,
                )
            }
            if (propagateFailure) throw error
        }
    }

    private suspend fun enqueueSavedPackage(
        savedPackageId: String,
        appId: Long?,
        propagateLaunchFailure: Boolean,
    ) {
        val record = lifecycleMutex.withLock {
            val saved = packageStore.get(savedPackageId) ?: error("Saved package is unavailable")
            val existing = tasks.all().filter { it.request.packageName == saved.packageName }
            check(existing.none { it.phase in ActivePhases }) {
                "An installation for ${saved.displayName} is already active"
            }
            existing.forEach {
                tasks.remove(it.id)
                staging.clear(it.id)
                removePublishedState(it)
            }

            val id = UUID.randomUUID().toString()
            val request = InstallRequest(
                id = id,
                packageName = saved.packageName,
                displayName = saved.displayName,
                versionName = saved.versionName,
                versionCode = saved.versionCode,
                icon = saved.icon,
                artifacts = saved.artifacts.mapIndexed { index, artifact ->
                    InstallArtifact(
                        name = sessionName(index, artifact.fileName, "split"),
                        source = InstallSource.Local(artifact.uri),
                        size = artifact.size,
                    )
                },
                saveToDownloads = if (preferences.mode() == InstallerMode.THIRD_PARTY) {
                    preferences.saveToDownloads()
                } else {
                    false
                },
                sourceSavedPackageId = savedPackageId,
            )
            InstallTaskRecord(
                id = id,
                appId = appId ?: mutableStates.value[saved.packageName]?.appId ?: 0L,
                request = request,
                installAfterDownload = true,
                savedPackageId = savedPackageId,
            ).also {
                tasks.put(it)
                publishState(it)
            }
        }
        launchTask(record, propagateLaunchFailure)
    }

    private suspend fun pauseTask(taskId: String) {
        // 先把在途 job 从闸口表摘除再取消：旧协程的取消兜底仍按「自己仍是在途 job」判闸，
        // 若不摘除，它在本函数落盘之后迟到醒来，会把「已下载」相位覆盖回暂停（AWAITING+已存副本）。
        val previous = activeJobs.remove(taskId)
        previous?.cancel()
        installer.cancel(taskId)
        updateRecord(taskId) { record ->
            // 这里是用户主动暂停/取消（下载列表、通知栏「暂停」按钮、取消全部）的唯一落点，
            // 必须把 resumeOnStart 一起清掉：系统拦截后台启动、进程被冻结时该标记会被置位，
            // 只靠 resumeInterrupted 清除的话，用户暂停过的任务下次冷启动仍会被自动拉起。
            if (record.phase == DownloadPhase.AWAITING_USER_ACTION && record.savedPackageId != null) {
                record.copy(
                    phase = DownloadPhase.DOWNLOADED,
                    externalInstallerPackage = null,
                    errorMessage = "",
                    failureCode = null,
                    resumeOnStart = false,
                )
            } else {
                record.copy(phase = DownloadPhase.PAUSED, resumeOnStart = false)
            }
        }
    }

    private suspend fun restoreTasks() {
        val records = tasks.all()
        if (records.isEmpty()) {
            staging.retainOnly(emptyList())
            reclaimSessions(emptyList())
            return
        }
        val installed = runCatching {
            packages.installedVersionCodes(records.map { it.request.packageName })
        }.getOrDefault(emptyMap())
        records.forEach { original ->
            val installedVersion = installed[original.request.packageName]
            if (original.phase in setOf(DownloadPhase.INSTALLING, DownloadPhase.AWAITING_USER_ACTION) &&
                original.request.versionCode > 0L &&
                installedVersion != null && installedVersion >= original.request.versionCode
            ) {
                if (original.externalInstallerPackage != null &&
                    original.request.sourceSavedPackageId == null &&
                    !original.request.saveToDownloads
                ) {
                    original.savedPackageId?.let { savedId -> runCatching { packageStore.delete(savedId) } }
                }
                tasks.remove(original.id)
                return@forEach
            }
            var record = if (original.phase in setOf(DownloadPhase.QUEUED, DownloadPhase.DOWNLOADING)) {
                // 进程被杀 / 冻结后这里必然命中：标记为可续传，冷启动后自动接上
                tasks.update(original.id) { it.copy(phase = DownloadPhase.PAUSED, resumeOnStart = true) } ?: original
            } else {
                original
            }
            // 长期无进展说明回执已丢；留着会拦下用户的所有后续操作
            if (record.phase in PendingResultPhases &&
                System.currentTimeMillis() - record.modifiedAt > STALE_INSTALL_AGE_MS
            ) {
                timeOutInstall(record.id, "安装结果未回传，请重试")
                record = tasks.get(record.id) ?: record
            }
            if (record.phase == DownloadPhase.DOWNLOADED &&
                (record.savedPackageId == null || packageStore.get(record.savedPackageId) == null)
            ) {
                record = tasks.update(record.id) {
                    it.copy(
                        phase = DownloadPhase.FAILED,
                        savedPackageId = null,
                        errorMessage = "Saved package is unavailable",
                    )
                } ?: record
            }
            publishState(record)
        }
        val surviving = tasks.all()
        staging.retainOnly(surviving.map { it.id })
        reclaimSessions(surviving)
        runCatching { packageStore.sweepOrphans() }
            .onFailure { error -> debugLog("InstallTask") { "Saved package sweep failed: $error" } }
    }

    private suspend fun reclaimSessions(records: List<InstallTaskRecord>) {
        val retained = records.asSequence()
            .filter { it.phase in PendingResultPhases }
            .mapNotNull { it.sessionId }
            .toSet()
        runCatching { installer.reclaimSessions(retained) }
            .onFailure { error -> debugLog("InstallTask") { "Session reclaim failed: $error" } }
    }

    private fun publishFailureAction(code: InstallFailureCode, message: String) {
        if (code == InstallFailureCode.CANCELLED) return
        val action = userAction(code, message)
        mutablePendingUserAction.update { current ->
            when {
                action == InstallUserAction.GrantUnknownSourcesPermission -> action
                current == InstallUserAction.GrantUnknownSourcesPermission -> current
                else -> action
            }
        }
    }

    private suspend fun recordFailure(
        taskId: String,
        code: InstallFailureCode,
        message: String,
        transform: (InstallTaskRecord) -> InstallTaskRecord,
    ) {
        // 所有失败都从这里出去：趁机落一条运行日志，用户导日志时能看到「哪个包、什么码、什么原文」
        eventLog("Install") {
            "task=$taskId code=${code.name} message=${message.take(400)}"
        }
        publishFailureAction(code, message)
        // 错误码统一在这里盖章：调用点只写 phase / errorMessage，不会漏
        runCatching { updateRecord(taskId) { transform(it).copy(failureCode = code.name) } }
            .onFailure { error -> debugLog("InstallTask") { "Unable to persist failure for $taskId: $error" } }
    }

    private fun userAction(code: InstallFailureCode, message: String): InstallUserAction =
        if (
            code == InstallFailureCode.UNKNOWN_SOURCES_PERMISSION ||
            message.contains("install unknown apps", ignoreCase = true)
        ) {
            InstallUserAction.GrantUnknownSourcesPermission
        } else {
            InstallUserAction.InstallationFailed(message.ifBlank { "Installation failed" })
        }

    private fun InstallTaskRecord.toDownloadState(): DownloadState = DownloadState(
        appId = appId,
        packageName = request.packageName,
        displayName = request.displayName,
        progress = progress,
        phase = phase,
        savedPackageId = savedPackageId,
        errorMessage = errorMessage,
        failureCode = failureCode?.let { runCatching { InstallFailureCode.valueOf(it) }.getOrNull() },
        icon = request.icon,
        versionName = request.versionName,
        versionCode = request.versionCode,
        source = request.marketSource,
    )

    private fun DownloadMeta.toInstallRequest(
        id: String,
        saveToDownloads: Boolean,
        deltaUpdateEnabled: Boolean,
    ): InstallRequest {
        val resolvedParts = parts.takeIf { it.isNotEmpty() }
            ?: listOf(DownloadPart("base", "base", url, size))
        // 整包摘要只对单包成立；分卷、增量都不套用
        val wholeChecksum = checksum.takeIf { resolvedParts.size == 1 }.orEmpty()
        val baseApk = File(installedBaseApkPath)
        val canUseDelta = deltaUpdateEnabled &&
                resolvedParts.size == 1 &&
                baseApk.isFile &&
                baseApk.canRead()
        return InstallRequest(
            id = id,
            packageName = packageName,
            displayName = displayName,
            versionName = versionName,
            versionCode = versionCode,
            icon = icon,
            marketSource = source,
            artifacts = resolvedParts.mapIndexed { index, part ->
                val fullSource = InstallSource.Remote(part.url, requestHeaders)
                val patch = part.patch
                InstallArtifact(
                    name = sessionName(index, part.name, part.type),
                    source = if (canUseDelta && patch != null) {
                        InstallSource.Delta(
                            full = fullSource,
                            patch = InstallSource.Remote(
                                patch.url,
                                patch.requestHeaders.ifEmpty { requestHeaders },
                            ),
                            patchSize = patch.size,
                            patchChecksum = patch.hash,
                            patchVersion = patch.version,
                            baseApkPath = installedBaseApkPath,
                            patchProtocol = patch.protocol,
                        )
                    } else {
                        fullSource
                    },
                    size = part.size,
                    checksum = part.hash.ifBlank { wholeChecksum },
                )
            },
            saveToDownloads = saveToDownloads,
        )
    }

    private fun sessionName(index: Int, name: String, type: String): String {
        if (index == 0 && (name.equals("base", true) || type.equals("base", true))) return "base.apk"
        val safe = listOf(name, type)
            .filter { it.isNotBlank() && !it.equals("base", true) }
            .joinToString("_")
            .ifBlank { "split_$index" }
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        return "${index}_$safe".let { if (it.endsWith(".apk", true)) it else "$it.apk" }
    }

    private val InstallTaskRecord.taskKey: DownloadTaskKey
        get() = DownloadTaskKey(request.packageName, request.versionCode)

    private companion object {
        val ActivePhases = setOf(
            DownloadPhase.QUEUED,
            DownloadPhase.DOWNLOADING,
            DownloadPhase.INSTALLING,
            DownloadPhase.AWAITING_USER_ACTION,
        )
        val ResumablePhases = setOf(DownloadPhase.PAUSED, DownloadPhase.FAILED)
        val PendingResultPhases = setOf(DownloadPhase.INSTALLING, DownloadPhase.AWAITING_USER_ACTION)
        val PrivilegedModes = setOf(InstallerMode.ROOT, InstallerMode.SHIZUKU)
        const val PRIVILEGED_CONFIRM_TIMEOUT_MS = 30_000L
        const val STANDARD_CONFIRM_TIMEOUT_MS = 180_000L
        const val INSTALL_CONFIRM_INTERVAL_MS = 800L
        const val USER_ACTION_CONFIRM_TIMEOUT_MS = 600_000L
        const val MAX_CONCURRENT_DOWNLOADS = 3
        const val STALE_INSTALL_AGE_MS = 30 * 60 * 1000L
    }
}
