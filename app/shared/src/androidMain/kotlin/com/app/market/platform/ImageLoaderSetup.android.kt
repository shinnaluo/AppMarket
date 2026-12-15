package com.app.market.platform

import coil3.PlatformContext
import coil3.disk.DiskCache
import okio.Path.Companion.toOkioPath

/**
 * 图标、截图、今日封面的磁盘缓存。
 *
 * 桌面端一直显式指定目录与上限，Android 端却留空交给 Coil 的默认值，
 * 结果同一个应用在两端的缓存行为不一致，也没法按自己的口径控住占用。
 * 这里统一到「应用 cacheDir/image_cache + 256MB 上限」：缓存目录随应用卸载清掉，
 * 上限比 Coil 的默认值保守，装几百个应用也不会把用户的存储吃满。
 */
internal actual fun imageDiskCache(context: PlatformContext): DiskCache? = DiskCache.Builder()
    .directory(context.cacheDir.resolve(IMAGE_DISK_CACHE_DIR).toOkioPath())
    .maxSizeBytes(IMAGE_DISK_CACHE_MAX_BYTES)
    .build()

private const val IMAGE_DISK_CACHE_DIR = "image_cache"
private const val IMAGE_DISK_CACHE_MAX_BYTES = 256L * 1024 * 1024