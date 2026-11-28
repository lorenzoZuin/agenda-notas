package ar.lorenzo.agenda.spike

import android.app.ActivityManager
import android.app.Application
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class SpikeViewModel(app: Application) : AndroidViewModel(app) {

    private val store = ModelStore(app)
    val voice = VoiceTester(app)

    // ---------- Voz ----------
    var lang by mutableStateOf("es-AR")
    var voiceStatus by mutableStateOf("")
    var transcript by mutableStateOf("")
    val voiceLog = mutableStateListOf<String>()
    var voiceSupport by mutableStateOf("")

    // ---------- Modelos ----------
    val models = mutableStateListOf<ModelSpec>().apply { addAll(CANDIDATES) }
    val dlStates = mutableStateMapOf<String, DlState>()
    var customUrl by mutableStateOf("")
    var threads by mutableStateOf(4)

    private var handle = 0L
    var loadedName by mutableStateOf<String?>(null)
    var modelInfo by mutableStateOf("")
    var loadMs by mutableStateOf(0L)
    var rssAfterLoadMb by mutableStateOf(0L)

    // ---------- Pruebas ----------
    var busy by mutableStateOf<String?>(null)
    val bench = mutableStateListOf<Pair<Parser.Case, Parser.Result>>()
    var benchThreads by mutableStateOf(0)
    var freeText by mutableStateOf("")
    var lastResult by mutableStateOf<Parser.Result?>(null)
    var rssPeakMb by mutableStateOf(0L)

    init {
        viewModelScope.launch {
            while (true) {
                refreshDownloads()
                delay(1000)
            }
        }
    }

    fun refreshDownloads() {
        models.forEach { dlStates[it.fileName] = store.state(it) }
    }

    // ---------- Voz ----------
    fun checkVoiceSupport() {
        voiceSupport = "Consultando…"
        voice.checkSupport(lang) { voiceSupport = it }
    }

    fun downloadVoiceLanguage() {
        voiceSupport = voice.downloadLanguage(lang)
    }

    fun listen(onDevice: Boolean) {
        val modo = if (onDevice) "offline" else "estándar"
        transcript = ""
        voice.listen(onDevice, lang, object : VoiceTester.Callbacks {
            override fun onStatus(text: String) { voiceStatus = text }
            override fun onPartial(text: String) { transcript = text }
            override fun onFinal(text: String, latencyMs: Long, totalMs: Long) {
                transcript = text
                freeText = text
                voiceStatus = "Listo: ${latencyMs} ms desde que terminaste de hablar"
                voiceLog.add("[$modo $lang] fin→texto ${latencyMs} ms, total ${totalMs} ms: \"$text\"")
            }
            override fun onError(text: String) {
                voiceStatus = "Error: $text"
                voiceLog.add("[$modo $lang] ERROR $text")
            }
        })
    }

    // ---------- Modelos ----------
    fun addCustom() {
        val url = customUrl.trim()
        if (!url.startsWith("http") || !url.substringBefore('?').endsWith(".gguf")) {
            busy = null
            modelInfo = "La URL tiene que terminar en .gguf"
            return
        }
        val spec = ModelSpec("Personalizado: ${url.substringAfterLast('/')}", url, 0, "URL propia")
        if (models.none { it.fileName == spec.fileName }) models.add(spec)
        store.download(spec)
        customUrl = ""
    }

    fun download(spec: ModelSpec) { store.download(spec); refreshDownloads() }
    fun delete(spec: ModelSpec) {
        if (loadedName == spec.name) unload()
        store.delete(spec); refreshDownloads()
    }

    fun load(spec: ModelSpec) = viewModelScope.launch {
        busy = "Cargando ${spec.name}…"
        val path = store.file(spec).absolutePath
        val (h, ms) = withContext(LlamaBridge.dispatcher) {
            if (handle != 0L) LlamaBridge.nativeFree(handle)
            handle = 0L
            val t0 = SystemClock.elapsedRealtime()
            val h = LlamaBridge.nativeLoad(path, threads, 2048)
            h to (SystemClock.elapsedRealtime() - t0)
        }
        handle = h
        if (h == 0L) {
            loadedName = null
            modelInfo = "No se pudo cargar ${spec.name} (¿archivo incompleto o arquitectura no soportada?)"
        } else {
            loadedName = spec.name
            loadMs = ms
            modelInfo = withContext(LlamaBridge.dispatcher) { LlamaBridge.nativeModelInfo(h) }
            rssAfterLoadMb = rssMb()
            rssPeakMb = rssAfterLoadMb
            bench.clear()
            lastResult = null
        }
        busy = null
    }

    fun unload() {
        val h = handle
        handle = 0L
        loadedName = null
        viewModelScope.launch(LlamaBridge.dispatcher) { if (h != 0L) LlamaBridge.nativeFree(h) }
    }

    fun updateThreads(n: Int) {
        threads = n
        val h = handle
        if (h != 0L) viewModelScope.launch(LlamaBridge.dispatcher) { LlamaBridge.nativeSetThreads(h, n) }
    }

    // ---------- Pruebas ----------
    private suspend fun run(text: String): Parser.Result {
        val h = handle
        val raw = withContext(LlamaBridge.dispatcher) {
            LlamaBridge.nativeRun(h, Parser.SYSTEM_PROMPT, Parser.userMessage(text), Parser.GRAMMAR, 96)
        }
        rssPeakMb = maxOf(rssPeakMb, rssMb())
        return Parser.parseRun(text, raw)
    }

    fun runBenchmark() = viewModelScope.launch {
        if (handle == 0L) return@launch
        bench.clear()
        benchThreads = threads
        val h = handle
        withContext(LlamaBridge.dispatcher) { LlamaBridge.nativeClearCache(h) }
        Parser.CASES.forEachIndexed { i, c ->
            busy = "Frase ${i + 1}/${Parser.CASES.size}…"
            bench.add(c to run(c.text))
        }
        busy = null
    }

    fun interpret() = viewModelScope.launch {
        if (handle == 0L || freeText.isBlank()) return@launch
        busy = "Interpretando…"
        lastResult = run(freeText)
        busy = null
    }

    // ---------- Reporte ----------
    private fun rssMb(): Long = runCatching {
        File("/proc/self/status").readLines().first { it.startsWith("VmRSS:") }
            .filter { it.isDigit() }.toLong() / 1024
    }.getOrDefault(0)

    fun report(): String {
        val am = getApplication<Application>().getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val sb = StringBuilder()
        sb.appendLine("=== Agenda · Prueba de rendimiento ===")
        sb.appendLine("Equipo: ${Build.MANUFACTURER} ${Build.MODEL} | SoC ${Build.SOC_MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        sb.appendLine("RAM: total ${mi.totalMem / 1048576} MB, libre ${mi.availMem / 1048576} MB, núcleos ${Runtime.getRuntime().availableProcessors()}")
        sb.appendLine()
        sb.appendLine("--- Voz ---")
        sb.appendLine("Reconocedor en dispositivo: ${voice.onDeviceAvailable} | estándar: ${voice.standardAvailable}")
        if (voiceSupport.isNotBlank()) sb.appendLine("Soporte ($lang): $voiceSupport")
        voiceLog.forEach { sb.appendLine(it) }
        sb.appendLine()
        sb.appendLine("--- LLM ---")
        if (loadedName == null) {
            sb.appendLine("Sin modelo cargado. $modelInfo")
        } else {
            sb.appendLine("Modelo: $loadedName")
            sb.appendLine("Info: $modelInfo")
            sb.appendLine("Carga: $loadMs ms | RAM proceso tras cargar: $rssAfterLoadMb MB | pico: $rssPeakMb MB")
        }
        if (bench.isNotEmpty()) {
            sb.appendLine("Benchmark con $benchThreads hilos:")
            var okTipo = 0; var okHora = 0; var okFecha = 0
            bench.forEachIndexed { i, (c, r) ->
                val (t, h, f) = Parser.check(c, r)
                if (t) okTipo++; if (h) okHora++; if (f) okFecha++
                sb.appendLine(
                    String.format(
                        Locale.US, "%d) %s%s%s %.0f ms (prompt %d/%d tok %.0f ms, gen %d tok %.1f t/s, gram %.0f ms) %s",
                        i + 1, if (t) "T" else "t", if (h) "H" else "h", if (f) "F" else "f",
                        r.tTotalMs, r.nEval, r.nPrompt, r.tPromptMs, r.nGen, r.genTokPerSec, r.tGrammarMs,
                        r.error ?: r.output,
                    )
                )
            }
            val totals = bench.map { it.second.tTotalMs }.sorted()
            val warm = bench.drop(1).map { it.second }
            sb.appendLine(
                String.format(
                    Locale.US,
                    "Aciertos: tipo %d/%d, hora %d/%d, fecha %d/%d | 1ª frase %.0f ms | mediana %.0f ms | gen %.1f t/s | prompt %.0f t/s",
                    okTipo, bench.size, okHora, bench.size, okFecha, bench.size,
                    bench.first().second.tTotalMs, totals[totals.size / 2],
                    warm.map { it.genTokPerSec }.average().takeIf { !it.isNaN() } ?: 0.0,
                    bench.map { it.second }.filter { it.nEval > 20 }.map { it.promptTokPerSec }.average()
                        .takeIf { !it.isNaN() } ?: 0.0,
                )
            )
            sb.appendLine("(T/H/F mayúscula = acierto en tipo/hora/fecha)")
        }
        lastResult?.let { sb.appendLine("Última frase libre: \"${it.input}\" → ${it.output} (${it.tTotalMs.toInt()} ms)") }
        return sb.toString()
    }

    override fun onCleared() {
        voice.stop()
        val h = handle
        handle = 0L
        // viewModelScope ya está cancelado acá: liberamos directo en el hilo de llama.
        if (h != 0L) LlamaBridge.dispatcher.executor.execute { LlamaBridge.nativeFree(h) }
    }
}
