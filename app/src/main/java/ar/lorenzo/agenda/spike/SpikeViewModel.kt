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
import java.time.LocalDate
import java.util.Locale

class SpikeViewModel(app: Application) : AndroidViewModel(app) {

    private val store = ModelStore(app)
    val voice = VoiceTester(app)

    // ---------- Voz ----------
    var lang by mutableStateOf("es-US")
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
    var prepareMs by mutableStateOf(0.0)

    // ---------- Pruebas ----------
    var busy by mutableStateOf<String?>(null)
    val bench = mutableStateListOf<Triple<Caso, Parser.Result, Cuando>>()
    var benchThreads by mutableStateOf(0)
    var freeText by mutableStateOf("")
    var lastResult by mutableStateOf<Pair<Parser.Result, Cuando>?>(null)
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
            // Procesa las instrucciones una vez y guarda el estado: es el costo fijo al abrir la app.
            busy = "Preparando instrucciones (una sola vez)…"
            run("hola")
            prepareMs = lastPrepare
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
    private var lastPrepare = 0.0

    private suspend fun run(text: String): Pair<Parser.Result, Cuando> {
        val h = handle
        val raw = withContext(LlamaBridge.dispatcher) {
            LlamaBridge.nativeRun(h, Parser.SYSTEM_PROMPT, Parser.userMessage(text), Parser.GRAMMAR, 64)
        }
        rssPeakMb = maxOf(rssPeakMb, rssMb())
        val r = Parser.parseRun(text, raw)
        lastPrepare = r.tPromptMs
        return r to DateParser.parse(text, LocalDate.now())
    }

    fun runBenchmark() = viewModelScope.launch {
        if (handle == 0L) return@launch
        bench.clear()
        benchThreads = threads
        CASOS.forEachIndexed { i, c ->
            busy = "Frase ${i + 1}/${CASOS.size}…"
            val (r, w) = run(c.texto)
            bench.add(Triple(c, r, w))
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
        if (loadedName != null) sb.appendLine(String.format(Locale.US, "Preparar instrucciones (1 vez): %.0f ms", prepareMs))
        if (bench.isNotEmpty()) {
            sb.appendLine("Benchmark con $benchThreads hilos (tipo=IA, fecha/hora=reglas):")
            var okTipo = 0; var okFecha = 0; var okHora = 0
            bench.forEachIndexed { i, (c, r, w) ->
                val (t, f, h) = Parser.check(c, r, w)
                if (t) okTipo++
                if (f) okFecha++
                if (h) okHora++
                sb.appendLine(
                    String.format(
                        Locale.US, "%d) %s%s%s %.0f ms (prompt %d/%d tok %.0f ms, restaurar %.0f ms, gen %d tok %.1f t/s) %s | %s %s",
                        i + 1, if (t) "T" else "t", if (f) "F" else "f", if (h) "H" else "h",
                        r.tTotalMs, r.nEval, r.nPrompt, r.tPromptMs, r.tRestoreMs, r.nGen, r.genTokPerSec,
                        r.error ?: r.output, w.fecha ?: w.clave ?: "-", w.hora ?: "-",
                    )
                )
            }
            val totals = bench.map { it.second.tTotalMs }.sorted()
            sb.appendLine(
                String.format(
                    Locale.US,
                    "Aciertos: tipo %d/%d, fecha %d/%d, hora %d/%d | mediana %.0f ms | máx %.0f ms | gen %.1f t/s | estado %d KB",
                    okTipo, bench.size, okFecha, bench.size, okHora, bench.size,
                    totals[totals.size / 2], totals.last(),
                    bench.map { it.second.genTokPerSec }.average(), bench.first().second.stateKb,
                )
            )
            sb.appendLine("(T/F/H mayúscula = acierto en tipo/fecha/hora)")
        }
        lastResult?.let { (r, w) ->
            sb.appendLine("Última frase libre: \"${r.input}\" → ${r.output} | ${w.fecha ?: "-"} ${w.hora ?: "-"} (${r.tTotalMs.toInt()} ms)")
        }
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
