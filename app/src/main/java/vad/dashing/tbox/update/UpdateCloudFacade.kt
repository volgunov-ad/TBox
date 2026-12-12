package vad.dashing.tbox.update

import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import vad.dashing.tbox.mailru.MailRuCloudClient

/**
 * Yandex Disk primary, Mail.ru Cloud mirror fallback for Monitor OTA.
 * [diskPath] is the physical path on the AppStore share, e.g.
 * `/release/apps/tbox-monitor/version.json`.
 *
 * Always uses Auto order (Yandex → Mail.ru), same default as `:store`
 * [vad.dashing.store.disk.StoreCloudFacade] with `CloudSource.AUTO`.
 */
class UpdateCloudFacade(
    private val yandexPublicKey: String,
    mailRuWeblink: String,
    private val yandex: YandexDiskClient = YandexDiskClient(),
    private val mailRu: MailRuCloudClient = MailRuCloudClient(mailRuWeblink),
) {
    fun fetchText(diskPath: String): String =
        withFallback("fetchText $diskPath") { source ->
            when (source) {
                CloudHost.YANDEX -> yandex.fetchText(yandexPublicKey, diskPath)
                CloudHost.MAILRU -> mailRu.fetchText(diskPath)
            }
        }

    suspend fun downloadToFile(
        diskPath: String,
        destination: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit = { _, _ -> },
    ) {
        withFallbackSuspend("download $diskPath") { source ->
            when (source) {
                CloudHost.YANDEX -> yandex.downloadToFile(
                    yandexPublicKey,
                    diskPath,
                    destination,
                    onProgress,
                )
                CloudHost.MAILRU -> mailRu.downloadToFile(diskPath, destination, onProgress)
            }
        }
    }

    fun fetchPublicResourceSize(diskPath: String): Long =
        withFallback("size $diskPath") { source ->
            when (source) {
                CloudHost.YANDEX -> yandex.fetchPublicResourceSize(yandexPublicKey, diskPath)
                CloudHost.MAILRU -> mailRu.fetchPublicResourceSize(diskPath)
            }
        }

    private inline fun <T> withFallback(label: String, block: (CloudHost) -> T): T {
        var last: Exception? = null
        for (candidate in CloudHost.AUTO_ORDER) {
            try {
                return block(candidate)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                last = error
            }
        }
        throw IOException(
            "Cloud $label failed (auto): ${last?.message ?: "unknown"}",
            last,
        )
    }

    private suspend inline fun withFallbackSuspend(
        label: String,
        crossinline block: suspend (CloudHost) -> Unit,
    ) {
        var last: Exception? = null
        for (candidate in CloudHost.AUTO_ORDER) {
            try {
                block(candidate)
                return
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                last = error
            }
        }
        throw IOException(
            "Cloud $label failed (auto): ${last?.message ?: "unknown"}",
            last,
        )
    }

    private enum class CloudHost {
        YANDEX,
        MAILRU,
        ;

        companion object {
            val AUTO_ORDER = listOf(YANDEX, MAILRU)
        }
    }
}
