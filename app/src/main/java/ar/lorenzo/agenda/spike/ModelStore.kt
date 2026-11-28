package ar.lorenzo.agenda.spike

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import java.io.File

data class ModelSpec(val name: String, val url: String, val approxMb: Int, val note: String) {
    val fileName: String get() = url.substringAfterLast('/').substringBefore('?')
}

/** Modelos candidatos (GGUF Q4) para un celular de 6 GB de RAM. */
val CANDIDATES = listOf(
    ModelSpec(
        "Qwen3.5 0.8B Q4_K_M",
        "https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF/resolve/main/Qwen3.5-0.8B-Q4_K_M.gguf",
        533, "el más liviano; arquitectura híbrida",
    ),
    ModelSpec(
        "Gemma 3 1B Q4_K_M",
        "https://huggingface.co/unsloth/gemma-3-1b-it-GGUF/resolve/main/gemma-3-1b-it-Q4_K_M.gguf",
        806, "buen español para su tamaño",
    ),
    ModelSpec(
        "Qwen2.5 1.5B Q4_K_M",
        "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
        1120, "atención clásica: reusa la caché del prompt",
    ),
    ModelSpec(
        "Qwen3.5 2B Q4_K_M",
        "https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/resolve/main/Qwen3.5-2B-Q4_K_M.gguf",
        1280, "el más capaz que entra cómodo",
    ),
)

sealed class DlState {
    data object None : DlState()
    data class Running(val done: Long, val total: Long) : DlState()
    data object Ready : DlState()
    data class Failed(val reason: String) : DlState()
}

class ModelStore(private val context: Context) {
    private val dm = context.getSystemService(DownloadManager::class.java)
    private val prefs = context.getSharedPreferences("downloads", Context.MODE_PRIVATE)

    val dir: File get() = File(context.getExternalFilesDir(null), "models").apply { mkdirs() }

    fun file(spec: ModelSpec) = File(dir, spec.fileName)

    fun download(spec: ModelSpec) {
        file(spec).delete()
        val req = DownloadManager.Request(Uri.parse(spec.url))
            .setTitle("Modelo ${spec.name}")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, "models", spec.fileName)
            .setAllowedOverMetered(true)
        prefs.edit().putLong(spec.fileName, dm.enqueue(req)).apply()
    }

    fun delete(spec: ModelSpec) {
        val id = prefs.getLong(spec.fileName, -1)
        if (id >= 0) dm.remove(id)
        prefs.edit().remove(spec.fileName).apply()
        file(spec).delete()
    }

    fun state(spec: ModelSpec): DlState {
        val id = prefs.getLong(spec.fileName, -1)
        if (id < 0) return if (file(spec).length() > 1_000_000) DlState.Ready else DlState.None
        dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (!c.moveToFirst()) return if (file(spec).length() > 1_000_000) DlState.Ready else DlState.None
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            val reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
            return when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> DlState.Ready
                DownloadManager.STATUS_FAILED -> DlState.Failed("código $reason" + if (reason == 404) " (archivo no encontrado)" else "")
                else -> DlState.Running(done, total)
            }
        }
    }
}
