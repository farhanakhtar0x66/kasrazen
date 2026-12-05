package app.kasrazen.data.fuel.ai

import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.StatFs
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/** What this phone can run. Under ~4 GB of RAM the food model would be killed mid-read, so those phones get Lite Mode. */
data class DeviceClass(val ramBytes: Long) {
    val ramGb: Double get() = ramBytes / 1_073_741_824.0
    /** A phone sold as "4 GB" reports about 3.6 GB; anything below that runs Lite Mode (barcode, label, search, quick add). */
    val lite: Boolean get() = ramBytes < 3_400_000_000L
    /** 4–6 GB phones run it, but slowly and with the rest of the app squeezed. */
    val tight: Boolean get() = !lite && ramBytes < 5_500_000_000L

    companion object {
        fun of(ctx: Context): DeviceClass {
            val mi = ActivityManager.MemoryInfo()
            (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
            return DeviceClass(mi.totalMem)
        }
    }
}

/**
 * The food model file. Never bundled in the APK: the phone's own download manager fetches it once, on Wi-Fi only,
 * into app storage (deleted with the app, excluded from backups). It resumes by itself after drops and reboots,
 * and shows its own notification.
 */
class ModelStore(private val ctx: Context, private val scope: CoroutineScope) {
    data class Spec(val file: String, val url: String, val approxBytes: Long, val title: String)

    sealed interface State {
        data object Missing : State
        data class Downloading(val done: Long, val total: Long, val waitingForWifi: Boolean) : State
        data class Ready(val file: File) : State
        data class Failed(val reason: String) : State
    }

    val spec = Spec(
        file = "gemma-4-E2B-it.litertlm",
        url = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm?download=true",
        approxBytes = 2_588_147_712L,
        title = "Kasrazen food model",
    )

    private val dir: File = (ctx.getExternalFilesDir("models") ?: File(ctx.filesDir, "models")).apply { mkdirs() }
    val file = File(dir, spec.file)
    private val part = File(dir, spec.file + ".part")
    private val prefs = ctx.getSharedPreferences("models", Context.MODE_PRIVATE)
    private val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    private val _state = MutableStateFlow<State>(State.Missing)
    val state: StateFlow<State> = _state
    private var watch: Job? = null

    init { refresh() }

    /** Re-reads where things stand: finished file, a download in flight, or nothing. */
    fun refresh() {
        if (file.length() > spec.approxBytes * 0.9) { _state.value = State.Ready(file); return }
        val id = prefs.getLong(KEY, -1)
        if (id >= 0 && query(id) != null) follow(id) else _state.value = State.Missing
    }

    /** Starts (or rejoins) the download. Wi-Fi only unless [allowMobile]. */
    fun start(allowMobile: Boolean = false) {
        val existing = prefs.getLong(KEY, -1)
        if (existing >= 0 && query(existing)?.status in setOf(DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PENDING, DownloadManager.STATUS_PAUSED)) {
            follow(existing); return
        }
        part.delete()
        if (StatFs(dir.path).availableBytes < spec.approxBytes + 300_000_000L) {
            _state.value = State.Failed("Not enough free space. The model needs about 2.6 GB; free some up and try again."); return
        }
        val req = DownloadManager.Request(Uri.parse(spec.url))
            .setTitle(spec.title)
            .setDescription("One-time download for photo food logging. Stays on this phone.")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(allowMobile)
            .setAllowedOverRoaming(false)
            .setDestinationInExternalFilesDir(ctx, "models", part.name)
            .addRequestHeader("User-Agent", "Kasrazen")
        val id = dm.enqueue(req)
        prefs.edit { putLong(KEY, id) }
        follow(id)
    }

    fun cancel() {
        val id = prefs.getLong(KEY, -1)
        if (id >= 0) dm.remove(id)
        prefs.edit { remove(KEY) }
        part.delete()
        watch?.cancel()
        _state.value = State.Missing
    }

    /** Frees the 2.6 GB. Photo logging goes back to needing the download. */
    fun delete() { cancel(); file.delete() }

    private class Row(val status: Int, val done: Long, val total: Long, val reason: Int)

    private fun query(id: Long): Row? = dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
        if (!c.moveToFirst()) return null
        Row(
            c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
            c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
            c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
            c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)),
        )
    }

    private fun follow(id: Long) {
        watch?.cancel()
        watch = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val r = query(id)
                when {
                    r == null -> { prefs.edit { remove(KEY) }; _state.value = State.Missing; return@launch }
                    r.status == DownloadManager.STATUS_SUCCESSFUL -> { finish(r); return@launch }
                    r.status == DownloadManager.STATUS_FAILED -> {
                        prefs.edit { remove(KEY) }
                        dm.remove(id)
                        _state.value = State.Failed(failure(r.reason)); return@launch
                    }
                    else -> _state.value = State.Downloading(r.done, if (r.total > 0) r.total else spec.approxBytes,
                        waitingForWifi = r.status == DownloadManager.STATUS_PAUSED &&
                            r.reason in setOf(DownloadManager.PAUSED_QUEUED_FOR_WIFI, DownloadManager.PAUSED_WAITING_FOR_NETWORK, DownloadManager.PAUSED_WAITING_TO_RETRY))
                }
                delay(1000)
            }
        }
    }

    private fun finish(r: Row) {
        prefs.edit { remove(KEY) }
        // A truncated file would only fail later, inside the model loader; catch it here.
        if (part.length() < spec.approxBytes * 0.9 || (r.total > 0 && part.length() != r.total)) {
            part.delete(); _state.value = State.Failed("The download was incomplete. Try again on Wi-Fi."); return
        }
        file.delete()
        _state.value = if (part.renameTo(file)) State.Ready(file) else State.Failed("Couldn't save the model file.")
    }

    private fun failure(reason: Int) = when (reason) {
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Not enough free space. The model needs about 2.6 GB."
        DownloadManager.ERROR_DEVICE_NOT_FOUND -> "Storage isn't available right now."
        in 400..599 -> "The model server said no (HTTP $reason). Try again later."
        else -> "The download stopped. Try again on Wi-Fi."
    }

    companion object { private const val KEY = "gemma_download" }
}
