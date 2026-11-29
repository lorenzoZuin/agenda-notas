package ar.lorenzo.agenda.spike

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val vm: SpikeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) { SpikeScreen(vm) }
            }
        }
    }
}

@Composable
fun SpikeScreen(vm: SpikeViewModel) {
    val ctx = LocalContext.current
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        vm.voiceStatus = if (ok) "Permiso otorgado: tocá grabar de nuevo" else "Sin permiso de micrófono"
    }
    fun withMic(onDevice: Boolean) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            vm.listen(onDevice)
        } else {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Agenda · Prueba de rendimiento", style = MaterialTheme.typography.headlineSmall)
        vm.busy?.let {
            Text(it, color = MaterialTheme.colorScheme.primary)
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        // ---------------- 1. Voz ----------------
        Section("1. Voz") {
            Text("En el dispositivo: ${yesNo(vm.voice.onDeviceAvailable)} · Estándar: ${yesNo(vm.voice.standardAvailable)}")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("es-US", "es-ES", "es-AR").forEach { l ->
                    Choice(l, vm.lang == l) { vm.lang = l }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = vm::checkVoiceSupport) { Text("Ver idiomas") }
                OutlinedButton(onClick = vm::downloadVoiceLanguage) { Text("Bajar idioma") }
            }
            if (vm.voiceSupport.isNotBlank()) Small(vm.voiceSupport)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { withMic(true) }) { Text("🎙 Offline") }
                OutlinedButton(onClick = { withMic(false) }) { Text("🎙 Estándar") }
            }
            if (vm.voiceStatus.isNotBlank()) Text(vm.voiceStatus, fontWeight = FontWeight.Medium)
            if (vm.transcript.isNotBlank()) Text("“${vm.transcript}”")
        }

        // ---------------- 2. Modelo ----------------
        Section("2. Modelo de IA") {
            Text("Hilos de CPU")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(2, 4, 6, 8).forEach { n -> Choice("$n", vm.threads == n) { vm.updateThreads(n) } }
            }
            vm.models.forEach { spec -> ModelRow(vm, spec) }
            OutlinedTextField(
                value = vm.customUrl,
                onValueChange = { vm.customUrl = it },
                label = { Text("Otra URL .gguf (opcional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (vm.customUrl.isNotBlank()) OutlinedButton(onClick = vm::addCustom) { Text("Descargar esa URL") }
            val loaded = vm.loadedName
            if (loaded != null) {
                HorizontalDivider()
                Text("Cargado: $loaded", fontWeight = FontWeight.Medium)
                Small(vm.modelInfo)
                Small(String.format(Locale.US, "Carga %d ms · instrucciones %.1f s · RAM %d MB",
                    vm.loadMs, vm.prepareMs / 1000, vm.rssAfterLoadMb))
            } else if (vm.modelInfo.isNotBlank()) {
                Small(vm.modelInfo)
            }
        }

        // ---------------- 3. Pruebas ----------------
        Section("3. Interpretar frases") {
            val enabled = vm.loadedName != null && vm.busy == null
            Button(onClick = { vm.runBenchmark() }, enabled = enabled) { Text("Correr las ${CASOS.size} frases de prueba") }
            vm.bench.forEachIndexed { i, (c, r, w) ->
                val (t, f, h) = Parser.check(c, r, w)
                Small(
                    String.format(Locale.US, "%d) %s · %.1f s · %s", i + 1,
                        listOf(t, f, h).count { it }.let { "$it/3" }, r.tTotalMs / 1000, c.texto)
                )
                Small("   → ${r.error ?: r.output} · ${w.fecha ?: "-"} ${w.hora ?: ""}", mono = true)
            }
            HorizontalDivider()
            OutlinedTextField(
                value = vm.freeText,
                onValueChange = { vm.freeText = it },
                label = { Text("Frase libre (o la que dictaste)") },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(onClick = { vm.interpret() }, enabled = enabled && vm.freeText.isNotBlank()) { Text("Interpretar") }
            vm.lastResult?.let { (r, w) ->
                Small(r.error ?: r.output, mono = true)
                Small("Fecha: ${w.fecha ?: "-"} · Hora: ${w.hora ?: "-"}")
                Small(String.format(Locale.US, "%.1f s · gen %.1f tok/s", r.tTotalMs / 1000, r.genTokPerSec))
            }
        }

        // ---------------- 4. Reporte ----------------
        Section("4. Reporte") {
            Button(onClick = {
                val cm = ctx.getSystemService(ClipboardManager::class.java)
                cm.setPrimaryClip(ClipData.newPlainText("reporte", vm.report()))
                Toast.makeText(ctx, "Reporte copiado", Toast.LENGTH_SHORT).show()
            }) { Text("Copiar reporte") }
            Small("Pegámelo en el chat de Claude.")
            SelectionContainer { Small(vm.report(), mono = true) }
        }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun ModelRow(vm: SpikeViewModel, spec: ModelSpec) {
    val st = vm.dlStates[spec.fileName] ?: DlState.None
    Column(Modifier.fillMaxWidth()) {
        Text(spec.name + if (spec.approxMb > 0) " · ~${spec.approxMb} MB" else "", fontWeight = FontWeight.Medium)
        Small(spec.note)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            when (st) {
                is DlState.None -> OutlinedButton(onClick = { vm.download(spec) }) { Text("Descargar") }
                is DlState.Running -> {
                    val frac = if (st.total > 0) st.done.toFloat() / st.total else 0f
                    LinearProgressIndicator(progress = { frac }, modifier = Modifier.weight(1f))
                    Small("${st.done / 1048576}/${maxOf(st.total, 0) / 1048576} MB")
                    TextButton(onClick = { vm.delete(spec) }) { Text("Cancelar") }
                }
                is DlState.Failed -> {
                    Small("Falló: ${st.reason}")
                    OutlinedButton(onClick = { vm.download(spec) }) { Text("Reintentar") }
                }
                is DlState.Ready -> {
                    val loaded = vm.loadedName == spec.name
                    Button(onClick = { vm.load(spec) }, enabled = vm.busy == null && !loaded) {
                        Text(if (loaded) "Cargado" else "Cargar")
                    }
                    TextButton(onClick = { vm.delete(spec) }) { Text("Borrar") }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    if (selected) Button(onClick = onClick) { Text(label) } else OutlinedButton(onClick = onClick) { Text(label) }
}

@Composable
private fun Small(text: String, mono: Boolean = false) {
    Text(
        text,
        fontSize = 13.sp,
        fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun yesNo(b: Boolean) = if (b) "sí" else "no"
