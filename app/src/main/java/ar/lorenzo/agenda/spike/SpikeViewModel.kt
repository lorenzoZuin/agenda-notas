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
    var prepareSource by mutableStateOf("")

    // ---------- Pruebas ----------
    var busy by mutableStateOf<String?>(null)
    val bench = mutableStateListOf<Pair<Caso, Interpretacion>>()
    var benchThreads by mutableStateOf(0)
    var freeText by mutableStateOf("")
    var lastResult by mutableStateOf<Interpretacion?>(null)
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
            // Si ya están guardadas en disco para este modelo y este prompt, se cargan al instante.
            busy = "Preparando instrucciones…"
            val cache = File(getApplication<Application>().filesDir,
                "prefijo-${spec.fileName}-${Parser.SYSTEM_PROMPT.hashCode().toUInt()}.bin")
            val desdeDisco = cache.exists() && withContext(LlamaBridge.dispatcher) {
                LlamaBridge.nativeLoadPrefix(h, cache.absolutePath)
            }
            val r = run("hola").r
            prepareMs = lastPrepare
            prepareSource = if (desdeDisco && r.nReused > 0) "desde disco" else "procesadas"
            if (r.nReused == 0) withContext(LlamaBridge.dispatcher) { LlamaBridge.nativeSavePrefix(h, cache.absolutePath) }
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

    private suspend fun run(text: String): Interpretacion {
        val h = handle
        val raw = withContext(LlamaBridge.dispatcher) {
            LlamaBridge.nativeRun(h, Parser.SYSTEM_PROMPT, Parser.userMessage(text), Parser.GRAMMAR, 64)
        }
        rssPeakMb = maxOf(rssPeakMb, rssMb())
        val r = Parser.parseRun(text, raw)
        lastPrepare = r.tPromptMs
        return Interpretacion(r, DateParser.parse(text, LocalDate.now()))
    }

    fun runBenchmark() = viewModelScope.launch {
        if (handle == 0L) return@launch
        bench.clear()
        benchThreads = threads
        CASOS.forEachIndexed { i, c ->
            busy = "Frase ${i + 1}/${CASOS.size}…"
            bench.add(c to run(c.texto))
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
        if (loadedName != null) sb.appendLine(String.format(Locale.US, "Preparar instrucciones: %.0f ms (%s)", prepareMs, prepareSource))
        if (bench.isNotEmpty()) {
            sb.appendLine("Benchmark con $benchThreads hilos (tipo/lugar=IA, fecha/hora=reglas):")
            var okTipo = 0; var okFecha = 0; var okHora = 0; var okLugar = 0
            bench.forEachIndexed { i, (c, x) ->
                val ok = Parser.check(c, x.r, x.w)
                if (ok.tipo) okTipo++
                if (ok.fecha) okFecha++
                if (ok.hora) okHora++
                if (ok.lugar) okLugar++
                sb.appendLine(
                    String.format(
                        Locale.US, "%d) %s%s%s%s %.0f ms (prompt %d tok, gen %d tok %.1f t/s) %s",
                        i + 1, if (ok.tipo) "T" else "t", if (ok.fecha) "F" else "f", if (ok.hora) "H" else "h",
                        if (ok.lugar) "L" else "l", x.r.tTotalMs, x.r.nEval, x.r.nGen, x.r.genTokPerSec,
                        x.r.error ?: x.resumen(),
                    )
                )
            }
            val totals = bench.map { it.second.r.tTotalMs }.sorted()
            val n = bench.size
            sb.appendLine(
                String.format(
                    Locale.US,
                    "Aciertos: tipo %d/%d, fecha %d/%d, hora %d/%d, lugar %d/%d | mediana %.0f ms | máx %.0f ms | gen %.1f t/s | estado %d KB",
                    okTipo, n, okFecha, n, okHora, n, okLugar, n, totals[totals.size / 2], totals.last(),
                    bench.map { it.second.r.genTokPerSec }.average(), bench.first().second.r.stateKb,
                )
            )
            sb.appendLine("(T/F/H/L mayúscula = acierto en tipo/fecha/hora/lugar)")
        }
        lastResult?.let {
            sb.appendLine("Última frase libre: \"${it.r.input}\" → ${it.resumen()} (${it.r.tTotalMs.toInt()} ms)")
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
