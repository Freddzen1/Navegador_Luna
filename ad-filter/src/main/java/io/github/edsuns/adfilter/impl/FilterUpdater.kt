package io.github.edsuns.adfilter.impl

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Process
import io.github.edsuns.adblockclient.AdBlockClient
import io.github.edsuns.adblockclient.RegexFilterSet
import io.github.edsuns.adfilter.DownloadState
import io.github.edsuns.adfilter.Filter
import io.github.edsuns.adfilter.FilterViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Downloads and installs filter lists on a background coroutine scope.
 *
 * Replaces the former WorkManager chain (DownloadWorker -> InstallationWorker).
 * Jobs live only as long as the process; [FilterViewModelImpl] restarts any
 * filter still flagged as running at startup. A failed attempt ends in
 * [DownloadState.FAILED] and is never retried on its own.
 */
internal class FilterUpdater(
    private val context: Context,
    private val binaryDataStore: BinaryDataStore,
    private val updateFilter: (id: String, transform: (Filter) -> Filter) -> Unit,
    /** Called after a filter's data has been installed and its record updated. */
    private val onInstalled: (id: String) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = HashMap<String, Job>()

    // One list at a time and behind the UI. Three at once took close to 500 MB and
    // froze a phone with little memory for as long as they lasted.
    private val oneByOne = Executors.newSingleThreadExecutor { work ->
        Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT + 4); work.run() }, "ad-lists")
    }.asCoroutineDispatcher()

    /**
     * Ids of filters with a download or installation in progress.
     */
    private val _activeDownloads = MutableStateFlow<Set<String>>(emptySet())
    val activeDownloads: StateFlow<Set<String>> = _activeDownloads.asStateFlow()

    /**
     * Start downloading [filter]. A second call for the same id while the first is
     * still running is ignored (the old ExistingWorkPolicy.KEEP).
     */
    @Synchronized
    fun download(filter: Filter) {
        val id = filter.id
        if (jobs[id]?.isActive == true) return
        _activeDownloads.update { it + id }
        updateFilter(id) { it.copy(downloadState = DownloadState.NONE) }
        jobs[id] = scope.launch {
            try {
                run(id, filter.url)
            } catch (e: CancellationException) {
                updateFilter(id) { it.copy(downloadState = DownloadState.CANCELLED) }
                throw e
            } finally {
                finish(id)
            }
        }
    }

    /**
     * Install a list that ships with the app, so blocking works before (or without)
     * the first download. It comes already processed by the same engine (see
     * herramientas/armar_lista.cpp), so all that is left is adding its regex rules
     * and writing it down. [date] is when that copy was fetched, which keeps the
     * regular update due on time.
     */
    @Synchronized
    fun installBundled(filter: Filter, date: Long, read: () -> FilterViewModel.Bundled) {
        val id = filter.id
        if (jobs[id]?.isActive == true) return
        jobs[id] = scope.launch(oneByOne) {
            try {
                val list = read()
                val regex = RegexFilterSet.parse(list.regexRules)
                binaryDataStore.saveData(id, RegexFilterSet.pack(list.processed, regex))
                updateFilter(id) {
                    it.copy(
                        isEnabled = it.isEnabled || !it.hasDownloaded(),
                        downloadState = DownloadState.SUCCESS,
                        updateTime = date,
                        filtersCount = list.count + regex.size,
                    )
                }
                onInstalled(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Timber.w(e, "Failed to install bundled filter: $id")
            } finally {
                finish(id)
            }
        }
    }

    @Synchronized
    fun cancel(id: String) {
        jobs[id]?.cancel()
    }

    @Synchronized
    private fun finish(id: String) {
        jobs.remove(id)
        _activeDownloads.update { it - id }
    }

    private suspend fun run(id: String, url: String) {
        updateFilter(id) { it.copy(downloadState = DownloadState.ENQUEUED) }
        awaitNetwork()

        updateFilter(id) { it.copy(downloadState = DownloadState.DOWNLOADING) }
        val rawData = try {
            fetch(id, url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Failed to download: $url $id")
            null
        }
        if (rawData == null) {
            updateFilter(id) { it.copy(downloadState = DownloadState.FAILED) }
            return
        }
        withContext(oneByOne) { install(id, rawData, System.currentTimeMillis()) }
    }

    private fun install(id: String, rawData: ByteArray, date: Long) {
        updateFilter(id) { it.copy(downloadState = DownloadState.INSTALLING) }
        try {
            // The title is at the very top; the whole list as text would take twice its size.
            val name = extractTitle(String(rawData, 0, minOf(rawData.size, 4096))) ?: ""
            val filtersCount = persistFilterData(id, rawData)
            updateFilter(id) {
                it.copy(
                    name = name.ifEmpty { it.name },
                    // A first download switches the filter on; an update keeps
                    // whatever the user chose.
                    isEnabled = it.isEnabled || !it.hasDownloaded(),
                    downloadState = DownloadState.SUCCESS,
                    updateTime = date,
                    filtersCount = filtersCount,
                )
            }
            onInstalled(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Also when memory runs out: a list that did not fit is no reason to close the app.
            Timber.w(e, "Failed to install filter: $id")
            updateFilter(id) { it.copy(downloadState = DownloadState.FAILED) }
        }
    }

    private fun fetch(id: String, url: String): ByteArray? {
        Timber.v("Start download: $url $id")
        var currentUrl = url
        var redirects = 0
        while (redirects <= MAX_REDIRECTS) {
            val conn = (URL(currentUrl).openConnection() as? HttpURLConnection) ?: return null
            conn.instanceFollowRedirects = false
            conn.connectTimeout = HTTP_TIMEOUT_MS
            conn.readTimeout = HTTP_TIMEOUT_MS
            conn.requestMethod = "GET"
            try {
                val status = conn.responseCode
                if (status in 300..399) {
                    val location = conn.getHeaderField("Location") ?: return null
                    currentUrl = URL(URL(currentUrl), location).toString()
                    redirects++
                    continue
                }
                if (status !in 200..299) {
                    Timber.v("Failed to download ($status): $url $id")
                    return null
                }
                val rawBytes = conn.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val read = input.read(buf)
                        if (read < 0) break
                        total += read
                        if (total > MAX_FILTER_BYTES) {
                            Timber.w("Filter list exceeded size limit ($MAX_FILTER_BYTES bytes): $url $id")
                            return null
                        }
                        out.write(buf, 0, read)
                    }
                    out.toByteArray()
                }
                val charset = parseCharset(conn.contentType)
                return if (charset == StandardCharsets.UTF_8) rawBytes
                else String(rawBytes, charset).toByteArray(StandardCharsets.UTF_8)
            } finally {
                conn.disconnect()
            }
        }
        Timber.v("Too many redirects: $url $id")
        return null
    }

    private fun parseCharset(contentType: String?): Charset {
        if (contentType.isNullOrBlank()) return StandardCharsets.UTF_8
        val match = CHARSET_REGEX.find(contentType) ?: return StandardCharsets.UTF_8
        return runCatching { Charset.forName(match.groupValues[1].trim().trim('"')) }
            .getOrDefault(StandardCharsets.UTF_8)
    }

    companion object {
        private const val HTTP_TIMEOUT_MS = 10_000
        private const val MAX_REDIRECTS = 5
        private const val MAX_FILTER_BYTES = 20L * 1024 * 1024
        private val CHARSET_REGEX = Regex("charset=([^;\\s]+)", RegexOption.IGNORE_CASE)
    }

    private fun persistFilterData(id: String, rawBytes: ByteArray): Int {
        if (rawBytes.isEmpty()) {
            return 0
        }
        val client = AdBlockClient(id)
        client.loadBasicData(rawBytes, true)
        binaryDataStore.saveData(id, client.getProcessedData())
        return client.getFiltersCount()
    }

    private val titleRegexp = Regex(
        "^\\s*!\\s*title[\\s\\-:]+([\\S ]+)$",
        setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
    )

    private fun extractTitle(data: String): String? = titleRegexp.find(data)?.groupValues?.get(1)

    /**
     * Suspend until a network with internet capability is available, standing in
     * for the old NetworkType.CONNECTED constraint. Returns immediately when one
     * is already up, or when connectivity state cannot be queried at all (the
     * download then simply fails on its own).
     */
    private suspend fun awaitNetwork() {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return
        if (cm.isConnected()) return
        suspendCancellableCoroutine { cont ->
            val resumed = AtomicBoolean(false)
            fun resumeOnce() {
                if (resumed.compareAndSet(false, true)) cont.resume(Unit)
            }
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    runCatching { cm.unregisterNetworkCallback(this) }
                    resumeOnce()
                }
            }
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            if (runCatching { cm.registerNetworkCallback(request, callback) }.isFailure) {
                resumeOnce()
                return@suspendCancellableCoroutine
            }
            cont.invokeOnCancellation { runCatching { cm.unregisterNetworkCallback(callback) } }
            // Connectivity may have come up between the check and the registration.
            if (cm.isConnected()) {
                runCatching { cm.unregisterNetworkCallback(callback) }
                resumeOnce()
            }
        }
    }

    private fun ConnectivityManager.isConnected(): Boolean = runCatching {
        val caps = getNetworkCapabilities(activeNetwork ?: return false) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)
}
