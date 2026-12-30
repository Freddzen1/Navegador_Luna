package info.plateaukao.einkbro.unit

import android.app.Activity
import android.app.DownloadManager
import android.content.ContentValues
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Context.DOWNLOAD_SERVICE
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebSettings
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import info.plateaukao.einkbro.R
import info.plateaukao.einkbro.activity.BrowserActivity
import info.plateaukao.einkbro.luna.Bajadas
import info.plateaukao.einkbro.luna.Cara
import info.plateaukao.einkbro.luna.conectarConGalletas
import info.plateaukao.einkbro.unit.HelperUnit.needGrantStoragePermission
import info.plateaukao.einkbro.view.EBWebView
import info.plateaukao.einkbro.view.EBToast.showShort
import info.plateaukao.einkbro.view.dialog.TextInputDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URLDecoder
import java.lang.ref.WeakReference
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object DownloadHelper {

    private const val SUPERNOTE_DOCUMENT_DIR = "Document"
    private const val MAX_BLOB_BASE64_LENGTH = 64 * 1024 * 1024
    private const val BLOB_SESSION_TTL_MS = 5 * 60 * 1000L

    private data class PendingBlobDownload(
        val activityRef: WeakReference<Activity>,
        val fileName: String,
        val fallbackMimeType: String,
        val createdAt: Long = System.currentTimeMillis(),
        val base64Data: StringBuffer = StringBuffer(),
    ) {
        val activity: Activity? get() = activityRef.get()
    }

    private val pendingBlobDownloads = ConcurrentHashMap<String, PendingBlobDownload>()

    private fun pruneStaleBlobSessions() {
        val now = System.currentTimeMillis()
        val iter = pendingBlobDownloads.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            val pending = entry.value
            if (pending.activity == null || now - pending.createdAt > BLOB_SESSION_TTL_MS) {
                iter.remove()
            }
        }
    }

    private fun publicDownloadDirName(context: Context): String =
        if (HelperUnit.isSupernoteDocumentInstalled(context)) {
            SUPERNOTE_DOCUMENT_DIR
        } else {
            Environment.DIRECTORY_DOWNLOADS
        }

    private fun publicDownloadDir(context: Context): File =
        Environment.getExternalStoragePublicDirectory(publicDownloadDirName(context))

    private fun useSupernoteStorage(context: Context): Boolean =
        HelperUnit.isSupernoteDocumentInstalled(context)

    /**
     * MediaStore normalizes DISPLAY_NAME against the given MIME type and appends
     * the canonical extension when they disagree (e.g. `skin.cskin` +
     * `application/zip` becomes `skin.cskin.zip`). Derive the MIME from the
     * extension instead, falling back to octet-stream (no canonical extension,
     * so unknown extensions are kept verbatim).
     */
    private fun mediaStoreMime(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: "application/octet-stream"
    }

    /**
     * Stream a new file into the public Download folder. On API 29+ this must go
     * through MediaStore.Downloads: scoped storage denies raw `File` writes on
     * Android 10 (EACCES) and the manifest caps WRITE_EXTERNAL_STORAGE at API 28,
     * so there is no permission left to request. Pre-29 keeps the direct write,
     * guarded by the runtime prompt in [needGrantStoragePermission]. Throws on
     * failure; a partially written MediaStore row is deleted before rethrowing.
     * Returns where the file ended up.
     */
    private fun writeToPublicDownloads(
        context: Context,
        fileName: String,
        write: (OutputStream) -> Unit,
    ): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mediaStoreMime(fileName))
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(
                MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                values,
            ) ?: throw IOException("MediaStore insert failed for $fileName")
            try {
                (resolver.openOutputStream(uri)
                    ?: throw IOException("openOutputStream failed for $uri")).use(write)
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            return uri
        }
        val file = File(publicDownloadDir(context), fileName)
        file.outputStream().use(write)
        return Uri.fromFile(file)
    }

    private fun guessMime(fileName: String, fallback: String): String {
        if (fallback.isNotBlank()) return fallback
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return android.webkit.MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    /**
     * Write [bytes] into the granted Supernote `Document/` tree. Prompts for SAF
     * permission on first use. Reports completion / failure via toast.
     */
    private fun writeBytesViaSupernote(
        activity: Activity,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
    ) {
        SupernoteStorage.ensureTreeUri { treeUri ->
            if (treeUri == null) {
                showShort(activity, R.string.error_download_link_invalid)
                return@ensureTreeUri
            }
            try {
                val opened = SupernoteStorage.openOutputStream(
                    activity, treeUri, fileName, guessMime(fileName, mimeType),
                ) ?: run {
                    showShort(activity, R.string.error_download_link_invalid)
                    return@ensureTreeUri
                }
                opened.first.use { it.write(bytes) }
                showShort(activity, R.string.toast_downloadComplete)
            } catch (e: Exception) {
                Log.w("browser", "Supernote write failed: $e")
                showShort(activity, R.string.error_download_link_invalid)
            }
        }
    }

    private fun faceOf(activity: Activity): Cara? = (activity as? BrowserActivity)?.browserState?.cara

    /** Asks for the file name: on Luna's own sheet, or with the plain dialog where there is none (web apps). */
    private fun askName(
        activity: Activity,
        filename: String,
        mimeType: String,
        url: String,
        size: Long,
        exact: Boolean,
        onName: (String) -> Unit,
    ) {
        val face = faceOf(activity)
        if (face != null) return face.antesDeBajar(filename, mimeType, url, size) { onName(sanitizeFilename(it)) }
        if (exact) return onName(filename)
        (activity as LifecycleOwner).lifecycleScope.launch {
            TextInputDialog(activity, "", activity.getString(R.string.dialog_title_download), filename).show()?.let(onName)
        }
    }

    private fun notifyStarted(activity: Activity, fileName: String) =
        faceOf(activity)?.empezoDescarga(fileName) ?: showShort(activity, R.string.toast_start_download)

    /** The file was written by us, not by DownloadManager: list it with the other downloads. */
    private fun notifySaved(activity: Activity, uri: Uri, fileName: String, mimeType: String, url: String) {
        val face = faceOf(activity)
        Bajadas.anotar(activity.applicationContext, -1, uri, fileName, Bajadas.tipoDe(fileName, mimeType), url, face?.paginaDeDescarga())
        activity.runOnUiThread { face?.terminoDescarga(fileName) ?: showShort(activity, R.string.toast_downloadComplete) }
    }

    @JvmStatic
    fun download(
        context: Context,
        url: String,
        contentDisposition: String,
        mimeType: String,
        webView: EBWebView? = null,
        size: Long = -1,
    ) {
        val activity = context as Activity
        if (needGrantStoragePermission(activity)) {
            return
        }

        if (url.startsWith("data:")) {
            saveDataUrl(activity, url, mimeType)
            return
        }

        val filename = sanitizeFilename(Uri.decode(guessFilename(url, contentDisposition, mimeType, webView?.url)))

        if (url.startsWith("blob:")) {
            if (webView == null) {
                showShort(activity, R.string.error_download_link_invalid)
                return
            }
            val githubRawUrl = GithubUtil.rawUrlForBlobPage(webView.url)
            if (githubRawUrl != null) {
                askName(activity, filename, mimeType, githubRawUrl, size, exact = true) { internalDownload(activity, githubRawUrl, mimeType, it) }
                return
            }
            // Blob URLs never carry a real filename; the page URL is unreliable too.
            // Always confirm the name with the user before saving (unless the server
            // provided an explicit Content-Disposition).
            askName(activity, filename, mimeType, webView.url.orEmpty(), size, hasExactFilename(contentDisposition)) {
                downloadBlobUrl(activity, webView, url, it, mimeType)
            }
            return
        }

        askName(activity, filename, mimeType, url, size, hasExactFilename(contentDisposition)) { internalDownload(activity, url, mimeType, it) }
    }

    private fun downloadBlobUrl(
        activity: Activity,
        webView: EBWebView,
        blobUrl: String,
        filename: String,
        mimeType: String,
    ) {
        pruneStaleBlobSessions()
        val downloadId = UUID.randomUUID().toString()
        pendingBlobDownloads[downloadId] = PendingBlobDownload(
            activityRef = WeakReference(activity),
            fileName = sanitizeFilename(filename),
            fallbackMimeType = mimeType,
        )
        notifyStarted(activity, filename)
        webView.jsBridge.downloadBlobUrl(blobUrl, mimeType, downloadId)
    }

    fun beginBlobDownload(activity: Activity, fileName: String, mimeType: String): String {
        pruneStaleBlobSessions()
        val downloadId = UUID.randomUUID().toString()
        pendingBlobDownloads[downloadId] = PendingBlobDownload(
            activityRef = WeakReference(activity),
            fileName = sanitizeFilename(fileName),
            fallbackMimeType = mimeType,
        )
        activity.runOnUiThread { notifyStarted(activity, fileName) }
        return downloadId
    }

    private fun saveDataUrl(activity: Activity, dataUrl: String, fallbackMimeType: String) {
        try {
            val header = dataUrl.substring(dataUrl.indexOf(":") + 1, dataUrl.indexOf(","))
            val dataMimeType = if (header.contains(";")) {
                header.substring(0, header.indexOf(";"))
            } else {
                header
            }
            val isBase64 = header.contains("base64", ignoreCase = true)
            val rawData = dataUrl.substring(dataUrl.indexOf(",") + 1)

            val effectiveMimeType = dataMimeType.ifEmpty { fallbackMimeType }
            val ext = android.webkit.MimeTypeMap.getSingleton()
                .getExtensionFromMimeType(effectiveMimeType)
                ?: effectiveMimeType.substringAfter('/').removePrefix("x-").takeIf { it.matches(Regex("[a-z0-9]{2,5}")) } ?: "bin"
            val filename = "download_${System.currentTimeMillis()}.$ext"

            val bytes = if (isBase64) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Base64.getDecoder().decode(rawData)
                } else {
                    android.util.Base64.decode(rawData, android.util.Base64.DEFAULT)
                }
            } else {
                java.net.URLDecoder.decode(rawData, "UTF-8").toByteArray()
            }

            if (useSupernoteStorage(activity)) {
                writeBytesViaSupernote(activity, filename, effectiveMimeType, bytes)
            } else {
                val saved = writeToPublicDownloads(activity, filename) { it.write(bytes) }
                notifySaved(activity, saved, filename, effectiveMimeType, "")
            }
        } catch (e: Exception) {
            Log.w("browser", "Failed to save data URL: $e")
            showShort(activity, R.string.error_download_link_invalid)
        }
    }

    fun appendBlobDownloadChunk(downloadId: String, base64Chunk: String) {
        val pending = pendingBlobDownloads[downloadId]
        if (pending == null) {
            Log.w("browser", "Missing blob download session for chunk: $downloadId")
            return
        }
        val activity = pending.activity
        if (activity == null) {
            pendingBlobDownloads.remove(downloadId)
            Log.w("browser", "Activity gone for blob download: $downloadId")
            return
        }
        if (pending.base64Data.length + base64Chunk.length > MAX_BLOB_BASE64_LENGTH) {
            pendingBlobDownloads.remove(downloadId)
            Log.w("browser", "Blob download exceeded supported size: $downloadId")
            showShort(activity, R.string.error_download_link_invalid)
            return
        }
        pending.base64Data.append(base64Chunk)
    }

    fun completeBlobDownload(downloadId: String, mimeType: String) {
        val pending = pendingBlobDownloads.remove(downloadId)
        if (pending == null) {
            Log.w("browser", "Missing blob download session on completion: $downloadId")
            return
        }
        val activity = pending.activity
        if (activity == null) {
            Log.w("browser", "Activity gone before blob download completion: $downloadId")
            return
        }

        val effectiveMimeType = mimeType.ifBlank { pending.fallbackMimeType }
        val encodedData = pending.base64Data.toString()
        (activity as LifecycleOwner).lifecycleScope.launch(Dispatchers.IO) {
            try {
                val bytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Base64.getDecoder().decode(encodedData)
                } else {
                    android.util.Base64.decode(encodedData, android.util.Base64.DEFAULT)
                }
                if (useSupernoteStorage(activity)) {
                    withContext(Dispatchers.Main) {
                        writeBytesViaSupernote(
                            activity,
                            pending.fileName,
                            effectiveMimeType,
                            bytes,
                        )
                    }
                } else {
                    val saved = writeToPublicDownloads(activity, pending.fileName) { it.write(bytes) }
                    notifySaved(activity, saved, pending.fileName, effectiveMimeType, "")
                }
            } catch (e: Exception) {
                // The link already delivered its bytes at this point — only the local
                // save can fail here, so don't blame the download link.
                Log.w("browser", "Failed to complete blob download: $e")
                withContext(Dispatchers.Main) {
                    showShort(activity, R.string.error_download_save_failed)
                }
            }
        }
    }

    fun failBlobDownload(downloadId: String, message: String?) {
        val pending = pendingBlobDownloads.remove(downloadId) ?: return
        Log.w("browser", "Blob download failed: $message")
        pending.activity?.let { showShort(it, R.string.error_download_link_invalid) }
    }

    private fun hasExactFilename(contentDisposition: String): Boolean =
        parseContentDispositionFilename(contentDisposition) != null

    /** Starts a failed download over, under the same name. */
    fun retry(activity: Activity, url: String, mimeType: String, filename: String) = internalDownload(activity, url, mimeType, filename)

    private fun internalDownload(
        activity: Activity,
        url: String,
        mimeType: String,
        filename: String
    ) {
        val face = faceOf(activity)
        val cookie = CookieManager.getInstance().getCookie(url)
        val userAgent = WebSettings.getDefaultUserAgent(activity)
        if (Uri.parse(url).host == null) {
            showShort(activity, R.string.error_download_link_invalid)
            return
        }
        try {
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                if (cookie != null) addRequestHeader("Cookie", cookie)
                addRequestHeader("User-Agent", userAgent)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setTitle(filename)
                setMimeType(Bajadas.tipoDe(filename, mimeType))
                if (face?.soloConWifi == true) setAllowedOverMetered(false)
                try {
                    setDestinationInExternalPublicDir(publicDownloadDirName(activity), filename)
                } catch (e: Exception) {
                    setDestinationUri(Uri.fromFile(File(publicDownloadDir(activity), filename)))
                }
            }
            val manager = activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val id = manager.enqueue(request)
            Bajadas.anotar(activity.applicationContext, id, null, filename, mimeType, url, face?.paginaDeDescarga())
            notifyStarted(activity, filename)
        } catch (e: Exception) {
            Log.w("browser", "DownloadManager failed, falling back to direct download: $e")
            directDownload(activity, url, userAgent, filename, mimeType)
        }
    }

    private fun directDownload(
        activity: Activity,
        url: String,
        userAgent: String,
        filename: String,
        mimeType: String
    ) {
        notifyStarted(activity, filename)
        (activity as LifecycleOwner).lifecycleScope.launch(Dispatchers.IO) {
            try {
                val connection = conectarConGalletas(url) {
                    setRequestProperty("User-Agent", userAgent)
                    connectTimeout = 15000
                    readTimeout = 30000
                }

                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    withContext(Dispatchers.Main) {
                        showShort(activity, R.string.error_download_link_invalid)
                    }
                    return@launch
                }

                if (useSupernoteStorage(activity)) {
                    val bytes = connection.inputStream.use { it.readBytes() }
                    withContext(Dispatchers.Main) {
                        writeBytesViaSupernote(activity, filename, mimeType, bytes)
                    }
                } else {
                    val saved = writeToPublicDownloads(activity, filename) { output ->
                        connection.inputStream.use { input -> input.copyTo(output) }
                    }
                    notifySaved(activity, saved, filename, mimeType, url)
                }
            } catch (e: Exception) {
                Log.w("browser", "Direct download also failed: $e")
                withContext(Dispatchers.Main) {
                    showShort(activity, R.string.error_download_link_invalid)
                }
            }
        }
    }

    fun guessFilename(
        url: String,
        contentDisposition: String,
        mimeType: String,
        fallbackUrl: String? = null,
    ): String {
        val cdFilename = parseContentDispositionFilename(contentDisposition)
        if (cdFilename != null) return sanitizeFilename(cdFilename)

        if (url.startsWith("blob:")) {
            val fallbackFilename = fallbackUrl?.let { extractFilenameFromUrl(it, mimeType) }
            if (fallbackFilename != null) return sanitizeFilename(fallbackFilename)
        }

        val urlFilename = extractFilenameFromUrl(url, mimeType)
        if (urlFilename != null) return sanitizeFilename(urlFilename)

        val fallbackFilename = fallbackUrl?.let { extractFilenameFromUrl(it, mimeType) }
        if (fallbackFilename != null) return sanitizeFilename(fallbackFilename)

        return sanitizeFilename(URLUtil.guessFileName(url, contentDisposition, mimeType))
    }

    private fun parseContentDispositionFilename(contentDisposition: String): String? {
        if (contentDisposition.isBlank()) return null

        // RFC 5987: filename*=UTF-8''percent-encoded-name (takes priority per RFC 6266)
        val extValuePattern = Regex("""filename\*\s*=\s*[^']*'[^']*'(.+?)(?:\s*;|$)""", RegexOption.IGNORE_CASE)
        extValuePattern.find(contentDisposition)?.let { match ->
            val encoded = match.groupValues[1].trim()
            return try {
                URLDecoder.decode(encoded, "UTF-8")
            } catch (e: Exception) {
                encoded
            }
        }

        // Quoted: filename="name"
        val quotedPattern = Regex("""filename\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE)
        quotedPattern.find(contentDisposition)?.let { match ->
            return match.groupValues[1]
        }

        // Unquoted: filename=name
        val unquotedPattern = Regex("""filename\s*=\s*([^\s;]+)""", RegexOption.IGNORE_CASE)
        unquotedPattern.find(contentDisposition)?.let { match ->
            return match.groupValues[1]
        }

        return null
    }

    private fun extractFilenameFromUrl(url: String, mimeType: String): String? {
        // Strip query string and fragment first; only the path itself becomes the filename.
        // Decode after stripping so URLDecoder's `+` -> space rule (form-encoding) does not
        // corrupt path characters like `1.0+rc1.apk`.
        val cleanUrl = url.substringBefore('?').substringBefore('#')
        if (cleanUrl.endsWith("/")) return null

        val lastSegment = cleanUrl.substringAfterLast('/')
        if (lastSegment.isBlank()) return null

        val decodedSegment = try { Uri.decode(lastSegment) } catch (e: Exception) { lastSegment }

        // If it has a recognizable file extension, use it
        if (decodedSegment.contains('.')) return decodedSegment

        // No extension -- try to derive one from mimeType
        val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
        return if (ext != null) "$decodedSegment.$ext" else null
    }

    private fun sanitizeFilename(filename: String): String {
        return filename
            .replace(Regex("[/\\\\]"), "_")
            .replace(Regex("[\\x00-\\x1f]"), "")
            // Invisible marks that flip the reading order: "foto<mark>gpj.apk" would read as a .jpg.
            .replace(Regex("[\\u200e\\u200f\\u202a-\\u202e\\u2066-\\u2069]"), "")
            .trim()
            .ifBlank { "download" }
    }

    fun createDownloadReceiver(activity: Activity): BroadcastReceiver {
        return object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (activity.isFinishing) return
                // The id comes from outside: it only counts if it is one of our own downloads,
                // which are the only ones DownloadManager lets us see.
                val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1).takeIf { it > 0 } ?: return
                (activity as LifecycleOwner).lifecycleScope.launch {
                    val file = withContext(Dispatchers.IO) { Bajadas.una(activity.applicationContext, id) } ?: return@launch
                    val done = file.estado == Bajadas.Estado.Lista
                    faceOf(activity)?.terminoDescarga(file.nombre, done)
                        ?: showShort(activity, if (done) R.string.toast_downloadComplete else R.string.error_download_link_invalid)
                }
            }
        }
    }

    fun openDownloadFolder(activity: Activity) {
        val uri = Uri.parse(publicDownloadDir(activity).toString())
        val intent =
            Intent(Intent.ACTION_GET_CONTENT).apply { setDataAndType(uri, "resource/folder") }
        activity.startActivity(
            Intent.createChooser(intent, activity.getString(R.string.dialog_title_download))
        )
    }
}
