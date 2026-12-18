package com.app.market.data.install

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.app.market.domain.model.install.InstallFailureCode
import com.app.market.domain.model.install.InstallRequest
import java.io.File
import java.security.MessageDigest

/**
 * 安装前的本地校验：下载到的东西到底是不是这个应用、能不能装得上。
 *
 * 三件事在把安装会话提交给系统之前就要挡住，否则用户看到的只会是系统给的一句
 * 「应用未安装」，既不知道原因也没法处理：
 * 1. 包名对不上——链接被换成了别的东西（或 Release 资产挂错），直接报错；
 * 2. 签名和已装的同包名应用不同——系统必然拒绝安装，只能先卸载；
 * 3. minSdk 高于本机——这个版本根本跑不起来。
 *
 * 校验对象是暂存区里的文件，所以在 publish（落到公共下载目录）之前就能失败，
 * 不会在下载目录里留下一个装不上的包。
 */
internal class ApkPreflightCheck(private val context: Context) {

    fun verify(request: InstallRequest, staged: List<File?>) {
        // 本地源（已保存的安装包）没有暂存文件，它在当初下载时已经过了同一套校验
        val file = baseApkFile(request, staged) ?: return
        val manager = context.packageManager
        val archive = archiveInfo(manager, file)
            ?: throw InstallPipelineException(
                InstallFailureCode.INTEGRITY,
                "下载到的安装包无法解析，可能不是完整的 APK",
            )

        if (archive.packageName != request.packageName) {
            throw InstallPipelineException(
                InstallFailureCode.INTEGRITY,
                "下载到的安装包不是这个应用",
            )
        }

        val actualVersion = versionCodeOf(archive)
        if (request.versionCode > 0L && actualVersion != request.versionCode) {
            throw InstallPipelineException(
                InstallFailureCode.INTEGRITY,
                "安装包版本与预期不符：期望 ${request.versionCode}，实际 $actualVersion",
            )
        }

        val minSdk = archive.applicationInfo?.minSdkVersion ?: 0
        if (minSdk > Build.VERSION.SDK_INT) {
            throw InstallPipelineException(
                InstallFailureCode.INTEGRITY,
                "这个版本需要更高的系统版本",
            )
        }

        verifySignature(manager, archive, request.packageName)
    }

    /** 同包名已装时比签名摘要：不一致系统一定装不上，提前说清楚比等系统报错好。 */
    private fun verifySignature(manager: PackageManager, archive: PackageInfo, packageName: String) {
        val installed = runCatching { installedInfo(manager, packageName) }.getOrNull() ?: return
        val incoming = signatureDigests(archive)
        val current = signatureDigests(installed)
        // 取不到摘要（老系统 / 厂商裁剪）时不做判断，交给系统安装器兜底
        if (incoming.isEmpty() || current.isEmpty()) return
        // 不能直接比集合相等：签名轮换（APK Signature Scheme v3）之后，已装版本的
        // signingCertificateHistory 里留着新旧证书，新包又可能把整条 lineage 都带上，
        // 两边的集合大小天然不一样——按相等判会把正常轮换当成「签名不同」，逼用户卸载重装。
        // 这里只挡「完全不沾边」的情况（换了签名的重签包），只要有一张证书对得上就交给系统判。
        if (incoming.intersect(current).isEmpty()) {
            throw InstallPipelineException(
                InstallFailureCode.INTEGRITY,
                "签名与已安装版本不同，需先卸载再安装",
            )
        }
    }

    private fun baseApkFile(request: InstallRequest, staged: List<File?>): File? {
        val named = request.artifacts.indexOfFirst { it.name.equals("base.apk", ignoreCase = true) }
        val index = if (named >= 0) named else if (request.artifacts.size == 1) 0 else -1
        if (index < 0) return null
        return staged.getOrNull(index)?.takeIf(File::isFile)
    }

    // API 26/27 上没有 GET_SIGNING_CERTIFICATES，要用老的 GET_SIGNATURES 位
    @Suppress("DEPRECATION")
    private val signatureFlag: Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }

    private fun archiveInfo(manager: PackageManager, file: File): PackageInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.getPackageArchiveInfo(file.path, PackageManager.PackageInfoFlags.of(signatureFlag.toLong()))
        } else {
            manager.getPackageArchiveInfo(file.path, signatureFlag)
        }

    private fun installedInfo(manager: PackageManager, packageName: String): PackageInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(signatureFlag.toLong()))
        } else {
            manager.getPackageInfo(packageName, signatureFlag)
        }

    private fun versionCodeOf(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }

    /** 每个签名证书取 SHA-256，多签名（签名轮换）时按集合比较。 */
    private fun signatureDigests(info: PackageInfo): Set<String> {
        val certificates: List<ByteArray> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signing = info.signingInfo ?: return emptySet()
            if (signing.hasMultipleSigners()) {
                signing.apkContentsSigners.orEmpty().map { it.toByteArray() }
            } else {
                signing.signingCertificateHistory.orEmpty().map { it.toByteArray() }
            }
        } else {
            @Suppress("DEPRECATION")
            info.signatures.orEmpty().map { it.toByteArray() }
        }
        return certificates.filter { it.isNotEmpty() }
            .mapTo(mutableSetOf()) { bytes ->
                MessageDigest.getInstance("SHA-256").digest(bytes).toHex()
            }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}