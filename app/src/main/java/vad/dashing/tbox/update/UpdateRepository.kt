package vad.dashing.tbox.update

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import vad.dashing.tbox.BuildConfig
import vad.dashing.tbox.SettingsManager

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data object UpToDate : UpdateUiState
    data class Available(val info: UpdateReleaseInfo) : UpdateUiState
    data class Downloading(val progress: UpdateDownloadProgress) : UpdateUiState
    data object Verifying : UpdateUiState
    data class ReadyToInstall(val apkFile: File, val info: UpdateReleaseInfo) : UpdateUiState
    data class Error(val message: String, val cachedInfo: UpdateReleaseInfo? = null) : UpdateUiState
}

data class UpdateDownloadProgress(
    val downloadedBytes: Long = 0L,
    val totalBytes: Long? = null,
    val speedBytesPerSecond: Long? = null,
    val remainingSeconds: Long? = null,
) {
    val percent: Int?
        get() = if (totalBytes != null && totalBytes > 0L) {
            ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
        } else {
            null
        }
}

class UpdateRepository(
    private val context: Context,
    private val settingsManager: SettingsManager,
    private val cloud: UpdateCloudFacade = defaultCloudFacade(),
) {
    private val _uiState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()

    private var lastAvailableInfo: UpdateReleaseInfo? = null
    private var preparedApkFile: File? = null
    private var downloadInProgress: Boolean = false

    suspend fun checkForUpdate(force: Boolean = false) {
        if (!force && _uiState.value is UpdateUiState.Checking) return
        if (!isNetworkAvailable()) {
            _uiState.value = UpdateUiState.Error(
                message = "network_unavailable",
                cachedInfo = lastAvailableInfo,
            )
            return
        }
        _uiState.value = UpdateUiState.Checking
        try {
            ensureStoreConfigured()
            val channel = settingsManager.updateChannelFlow.first()
            val manifestPath = UpdateOtaPath.manifestPath(channel)
            val manifestJson = withContext(Dispatchers.IO) {
                cloud.fetchText(manifestPath)
            }
            val manifest = UpdateManifest.parse(manifestJson)
            val flavor = BuildConfig.FLAVOR
            val release = manifest.releaseFor(flavor)
                ?: throw IOException("No update entry for flavor $flavor")
            val currentVersionCode = currentVersionCode()
            if (!isUpdateNewer(release.versionCode, currentVersionCode)) {
                resetUpdateCacheAndState()
                _uiState.value = UpdateUiState.UpToDate
                return
            }
            if (currentVersionCode < release.minSupportedVersionCode) {
                throw IOException("Current version is below minSupportedVersionCode")
            }
            val releaseWithSize = withContext(Dispatchers.IO) {
                resolveReleaseInfoSize(release, channel)
            }
            lastAvailableInfo = releaseWithSize
            val cached = findCachedVerifiedApk(releaseWithSize)
            if (cached != null) {
                val info = releaseWithSize.withLocalApkSize(cached)
                lastAvailableInfo = info
                preparedApkFile = cached
                _uiState.value = UpdateUiState.ReadyToInstall(cached, info)
            } else {
                _uiState.value = UpdateUiState.Available(releaseWithSize)
            }
        } catch (error: Exception) {
            _uiState.value = UpdateUiState.Error(
                message = error.message ?: error.javaClass.simpleName,
                cachedInfo = lastAvailableInfo,
            )
        }
    }

    suspend fun downloadAndVerify() {
        if (downloadInProgress || _uiState.value is UpdateUiState.Downloading ||
            _uiState.value is UpdateUiState.Verifying
        ) {
            return
        }
        val info = lastAvailableInfo
            ?: (_uiState.value as? UpdateUiState.Available)?.info
            ?: (_uiState.value as? UpdateUiState.Error)?.cachedInfo
            ?: return
        if (!isNetworkAvailable()) {
            _uiState.value = UpdateUiState.Error("network_unavailable", info)
            return
        }
        downloadInProgress = true
        lastAvailableInfo = info
        withContext(Dispatchers.IO) {
            prepareForDownload()
        }
        _uiState.value = UpdateUiState.Downloading(UpdateDownloadProgress())
        try {
            ensureStoreConfigured()
            val channel = settingsManager.updateChannelFlow.first()
            val destination = apkDestinationFile(info)
            val apkPath = UpdateOtaPath.apkPath(channel, info.apkFileName)
            withContext(Dispatchers.IO) {
                val startedAtNanos = System.nanoTime()
                cloud.downloadToFile(
                    diskPath = apkPath,
                    destination = destination,
                    onProgress = { downloaded, total ->
                        if (!isActive) return@downloadToFile
                        val elapsedSeconds = (System.nanoTime() - startedAtNanos) / 1_000_000_000.0
                        val speed = if (elapsedSeconds >= 0.5) {
                            (downloaded / elapsedSeconds).toLong().takeIf { it > 0L }
                        } else {
                            null
                        }
                        val remainingSeconds = if (total != null && total > downloaded && speed != null) {
                            ((total - downloaded) / speed.toDouble()).toLong().coerceAtLeast(1L)
                        } else {
                            null
                        }
                        _uiState.value = UpdateUiState.Downloading(
                            UpdateDownloadProgress(
                                downloadedBytes = downloaded,
                                totalBytes = total,
                                speedBytesPerSecond = speed,
                                remainingSeconds = remainingSeconds,
                            ),
                        )
                    },
                )
            }
            _uiState.value = UpdateUiState.Verifying
            withContext(Dispatchers.IO) {
                verifyDownloadedApk(destination, info)
            }
            preparedApkFile = destination
            val infoWithSize = info.withLocalApkSize(destination)
            lastAvailableInfo = infoWithSize
            _uiState.value = UpdateUiState.ReadyToInstall(destination, infoWithSize)
        } catch (error: CancellationException) {
            withContext(NonCancellable + Dispatchers.IO) {
                prepareForDownload()
            }
            _uiState.value = UpdateUiState.Available(info)
        } catch (error: Exception) {
            withContext(Dispatchers.IO) {
                prepareForDownload()
            }
            _uiState.value = UpdateUiState.Error(
                message = error.message ?: error.javaClass.simpleName,
                cachedInfo = info,
            )
        } finally {
            downloadInProgress = false
        }
    }

    /**
     * While [downloadAndVerify] is running the caller must cancel its job: the download
     * coroutine then removes partial files itself after the IO loop has stopped writing.
     */
    fun cancelDownload() {
        if (_uiState.value !is UpdateUiState.Downloading) return
        val info = lastAvailableInfo
        if (!downloadInProgress) {
            prepareForDownload()
        }
        _uiState.value = if (info != null) {
            UpdateUiState.Available(info)
        } else {
            UpdateUiState.Idle
        }
    }

    fun installPreparedApk() {
        val state = _uiState.value
        val apkFile = when (state) {
            is UpdateUiState.ReadyToInstall -> state.apkFile
            else -> preparedApkFile
        } ?: return
        try {
            ApkInstaller.install(context, apkFile)
        } catch (error: Exception) {
            _uiState.value = UpdateUiState.Error(
                message = error.message ?: error.javaClass.simpleName,
                cachedInfo = lastAvailableInfo,
            )
        }
    }

    fun resetAfterChannelChange() {
        resetUpdateCacheAndState()
    }

    fun peekUpdateInfo(): UpdateReleaseInfo? = lastAvailableInfo
        ?: when (val state = _uiState.value) {
            is UpdateUiState.Available -> state.info
            is UpdateUiState.ReadyToInstall -> state.info
            is UpdateUiState.Error -> state.cachedInfo
            else -> null
        }

    fun canInstallPackages(): Boolean = InstallPermissionHelper.canInstallPackages(context)

    fun shouldShowMenuEntry(): Boolean = when (val state = _uiState.value) {
        is UpdateUiState.Available,
        is UpdateUiState.Downloading,
        is UpdateUiState.Verifying,
        is UpdateUiState.ReadyToInstall -> true
        is UpdateUiState.Error -> state.cachedInfo != null
        else -> false
    }

    private fun ensureStoreConfigured() {
        val key = BuildConfig.STORE_PUBLIC_KEY
        val weblink = BuildConfig.STORE_MAILRU_WEBLINK
        if (key.isBlank() || key.contains("REPLACE_WITH", ignoreCase = true) ||
            weblink.isBlank() || weblink.contains("REPLACE_WITH", ignoreCase = true)
        ) {
            throw IOException("Update source URL is not configured")
        }
    }

    private fun currentVersionCode(): Long {
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode.toLong()
        }
    }

    private fun apkDestinationFile(info: UpdateReleaseInfo): File {
        val updatesDir = File(context.cacheDir, "updates")
        updatesDir.mkdirs()
        return File(updatesDir, info.apkFileName)
    }

    private fun findCachedVerifiedApk(info: UpdateReleaseInfo): File? {
        val file = apkDestinationFile(info)
        if (!file.exists()) return null
        return runCatching {
            verifyDownloadedApk(file, info)
            file
        }.getOrNull()
    }

    private fun resolveReleaseInfoSize(
        release: UpdateReleaseInfo,
        channel: UpdateChannel,
    ): UpdateReleaseInfo {
        if (release.apkSizeBytes != null && release.apkSizeBytes > 0L) {
            return release
        }
        return runCatching {
            cloud.fetchPublicResourceSize(UpdateOtaPath.apkPath(channel, release.apkFileName))
        }.getOrNull()?.let { release.copy(apkSizeBytes = it) } ?: release
    }

    private fun UpdateReleaseInfo.withLocalApkSize(file: File): UpdateReleaseInfo {
        if (apkSizeBytes != null && apkSizeBytes > 0L) return this
        val size = file.length().takeIf { it > 0L } ?: return this
        return copy(apkSizeBytes = size)
    }

    private fun verifyDownloadedApk(file: File, info: UpdateReleaseInfo) {
        if (!file.exists() || file.length() <= 0L) {
            throw IOException("Downloaded APK is missing")
        }
        if (!ApkVerifier.verifySha256(file, info.sha256)) {
            file.delete()
            throw IOException("APK checksum mismatch")
        }
        if (!ApkVerifier.verifyPackageName(context, file, context.packageName)) {
            file.delete()
            throw IOException("APK package name mismatch")
        }
        val expectedSigningSha = BuildConfig.UPDATE_SIGNING_CERT_SHA256
        if (expectedSigningSha.isNotBlank()) {
            val actual = signingCertSha256(file)
            if (!actual.equals(expectedSigningSha, ignoreCase = true)) {
                file.delete()
                throw IOException("APK signing certificate mismatch")
            }
        }
    }

    private fun signingCertSha256(apkFile: File): String {
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, flags)
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, flags)
        } ?: throw IOException("Cannot read APK signing info")
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archiveInfo.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            archiveInfo.signatures
        } ?: throw IOException("APK has no signatures")
        if (signatures.isEmpty()) throw IOException("APK has no signatures")
        val cert = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(signatures.first().toByteArray())) as X509Certificate
        return MessageDigest.getInstance("SHA-256")
            .digest(cert.encoded)
            .joinToString("") { byte -> "%02x".format(byte) }
    }

    private fun resetUpdateCacheAndState() {
        clearCachedApk()
        lastAvailableInfo = null
        preparedApkFile = null
        if (_uiState.value !is UpdateUiState.Checking) {
            _uiState.value = UpdateUiState.Idle
        }
    }

    private fun prepareForDownload() {
        preparedApkFile = null
        clearCachedApk()
    }

    private fun clearCachedApk() {
        clearUpdateDownloadCache(context)
    }

    private fun isNetworkAvailable(): Boolean {
        val connectivityManager =
            context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

internal fun clearUpdateDownloadCache(context: Context) {
    val dir = File(context.cacheDir, "updates")
    if (!dir.exists()) return
    dir.listFiles()?.forEach { file ->
        file.delete()
    }
}

private fun defaultCloudFacade(): UpdateCloudFacade =
    UpdateCloudFacade(
        yandexPublicKey = BuildConfig.STORE_PUBLIC_KEY,
        mailRuWeblink = BuildConfig.STORE_MAILRU_WEBLINK,
    )
