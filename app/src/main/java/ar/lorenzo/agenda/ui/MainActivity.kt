package ar.lorenzo.agenda.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import android.graphics.Color as AndroidColor
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import ar.lorenzo.agenda.proc.Resumenes
import ar.lorenzo.agenda.texto.Tipo
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private val vm: AgendaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val oscuro = esOscuro(vm.tema)
            // Íconos de la barra de estado según el tema elegido, no el del sistema.
            DisposableEffect(oscuro) {
                val barra = if (oscuro) SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = barra, navigationBarStyle = barra)
                onDispose {}
            }
            TemaAgenda(vm.tema) {
                val porId = remember(vm.personas) { vm.personas.associateBy { it.id } }
                CompositionLocalProvider(LocalPersonas provides porId) { App(vm) }
            }
        }
        if (savedInstanceState == null) manejar(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        manejar(intent)
    }

    override fun onResume() {
        super.onResume()
        vm.reanudarPendientes()
        vm.actualizarServidor()
    }

    override fun onStop() {
        super.onStop()
        vm.dictado.detener()
    }

    /** Acciones del widget: "dictar", "escribir", "tarea" o "nota". */
    private fun manejar(intent: Intent?) {
        // Notificación de resumen: abrir el día que resume.
        val dia = intent?.getLongExtra(Resumenes.EXTRA_DIA, Long.MIN_VALUE) ?: Long.MIN_VALUE
        if (dia != Long.MIN_VALUE) {
            vm.irA(LocalDate.ofEpochDay(dia))
            vm.accionPendiente = ACCION_VER_DIA
            return
        }
        when (intent?.getStringExtra(EXTRA_ACCION) ?: intent?.data?.host) {
            ACCION_DICTAR -> vm.accionPendiente = ACCION_DICTAR
            ACCION_ESCRIBIR -> vm.pedirFoco++
            ACCION_TAREA -> vm.editando = Edicion.nueva(Tipo.TAREA)
            ACCION_NOTA -> vm.editando = Edicion.nueva(Tipo.NOTA)
        }
    }

    companion object {
        const val EXTRA_ACCION = "accion"
        const val ACCION_DICTAR = "dictar"
        const val ACCION_ESCRIBIR = "escribir"
        const val ACCION_TAREA = "tarea"
        const val ACCION_NOTA = "nota"
        const val ACCION_VER_DIA = "ver_dia"
    }
}

private enum class Pestania(val titulo: String, val icono: ImageVector) {
    HOY("Hoy", Icons.Default.Home),
    AGENDA("Agenda", Icons.Default.DateRange),
    NOTAS("Notas", Icons.Default.Edit),
    NOTICIAS("Noticias", Icons.Default.Info),
    PROMOS("Promos", Icons.Default.ShoppingCart),
    AJUSTES("Ajustes", Icons.Default.Settings),
}

@Composable
private fun App(vm: AgendaViewModel) {
    val ctx = LocalContext.current
    var pestania by rememberSaveable { mutableIntStateOf(0) }
    var despuesDelPermiso by remember { mutableStateOf<(() -> Unit)?>(null) }

    val permisoMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) despuesDelPermiso?.invoke()
        despuesDelPermiso = null
    }
    val permisoNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) permisoNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    val conMicrofono: (() -> Unit) -> Unit = { accion ->
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            accion()
        } else {
            despuesDelPermiso = accion
            permisoMic.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    // Widget → "Dictar": arranca a escuchar apenas se abre la app.
    LaunchedEffect(vm.accionPendiente) {
        when (vm.accionPendiente) {
            MainActivity.ACCION_DICTAR -> {
                vm.accionPendiente = null
                pestania = 0
                conMicrofono { vm.dictar() }
            }
            MainActivity.ACCION_VER_DIA -> {
                vm.accionPendiente = null
                pestania = 0
            }
        }
    }
    LaunchedEffect(vm.pedirFoco) { if (vm.pedirFoco > 0) pestania = 0 }

    val c = LocalColores.current
    Scaffold(
        containerColor = c.fondo,
        bottomBar = {
            Column {
                BarraCaptura(vm, conMicrofono)
                Navegacion(pestania) { pestania = it }
            }
        },
        modifier = Modifier.imePadding(),
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (Pestania.entries[pestania]) {
                Pestania.HOY -> PantallaHoy(
                    vm,
                    onVerPromos = { pestania = Pestania.PROMOS.ordinal },
                    onVerNoticias = { pestania = Pestania.NOTICIAS.ordinal },
                    onVerNotas = { pestania = Pestania.NOTAS.ordinal },
                )
                Pestania.AGENDA -> PantallaAgenda(vm)
                Pestania.NOTAS -> PantallaNotas(vm)
                Pestania.NOTICIAS -> PantallaNoticias(vm)
                Pestania.PROMOS -> PantallaPromos(vm)
                Pestania.AJUSTES -> PantallaAjustes(vm)
            }
        }
    }
    // Las notas tienen su editor a pantalla completa, estilo Keep.
    vm.editando?.let { if (it.tipo == Tipo.NOTA) EditorNota(vm, it) else Editor(vm, it) }
}

/** Barra inferior propia: ícono y nombre; la pestaña activa va en el color de acento. */
@Composable
private fun Navegacion(actual: Int, onElegir: (Int) -> Unit) {
    val c = LocalColores.current
    Row(Modifier.fillMaxWidth().background(c.bloque).navigationBarsPadding().height(62.dp)) {
        Pestania.entries.forEachIndexed { i, p ->
            val sel = i == actual
            Column(
                Modifier.weight(1f).fillMaxHeight().selectable(selected = sel, role = Role.Tab) { onElegir(i) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(p.icono, null, Modifier.size(22.dp), tint = if (sel) c.acento else c.tintaSuave)
                Text(
                    p.titulo, style = MaterialTheme.typography.labelSmall,
                    color = if (sel) c.acento else c.tintaSuave, modifier = Modifier.padding(top = 2.dp),
                )
                Box(
                    Modifier.padding(top = 4.dp).width(18.dp).height(3.dp).clip(CircleShape)
                        .background(if (sel) c.acento else Color.Transparent)
                )
            }
        }
    }
}
