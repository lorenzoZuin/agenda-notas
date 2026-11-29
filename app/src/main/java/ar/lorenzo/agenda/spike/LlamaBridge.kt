package ar.lorenzo.agenda.spike

import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors

/** Acceso a llama.cpp. Todas las llamadas nativas corren en un único hilo dedicado. */
object LlamaBridge {
    val dispatcher: ExecutorCoroutineDispatcher =
        Executors.newSingleThreadExecutor { r -> Thread(r, "llama").apply { priority = Thread.MAX_PRIORITY } }
            .asCoroutineDispatcher()

    init {
        System.loadLibrary("llama_jni")
        nativeInit()
    }

    external fun nativeInit()
    external fun nativeLoad(path: String, nThreads: Int, nCtx: Int): Long
    external fun nativeModelInfo(handle: Long): String
    external fun nativeSetThreads(handle: Long, nThreads: Int)
    external fun nativeClearCache(handle: Long)
    external fun nativeRun(handle: Long, system: String, user: String, grammar: String, maxTokens: Int): String
    external fun nativeSavePrefix(handle: Long, path: String): Boolean
    external fun nativeLoadPrefix(handle: Long, path: String): Boolean
    external fun nativeFree(handle: Long)
}
