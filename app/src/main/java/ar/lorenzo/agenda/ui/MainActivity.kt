package ar.lorenzo.agenda.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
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

class MainActivity : ComponentActivity() {
    private val vm: AgendaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val ctx = LocalContext.current
            val oscuro = isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (oscuro) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)) {
                App(vm)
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
    }

    override fun onStop() {
        super.onStop()
        vm.dictado.detener()
    }

    /** Acciones del widget: "dictar" o "escribir". */
    private fun manejar(intent: Intent?) {
        when (intent?.getStringExtra(EXTRA_ACCION) ?: intent?.data?.host) {
            ACCION_DICTAR -> vm.accionPendiente = ACCION_DICTAR
            ACCION_ESCRIBIR -> vm.pedirFoco++
        }
    }

    companion object {
        const val EXTRA_ACCION = "accion"
        const val ACCION_DICTAR = "dictar"
        const val ACCION_ESCRIBIR = "escribir"
    }
}

private enum class Pestania(val titulo: String, val icono: ImageVector) {
    HOY("Hoy", Icons.Default.Home),
    TAREAS("Tareas", Icons.Default.List),
    AGENDA("Agenda", Icons.Default.DateRange),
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
        if (vm.accionPendiente == MainActivity.ACCION_DICTAR) {
            vm.accionPendiente = null
            pestania = 0
            conMicrofono { vm.dictar() }
        }
    }
    LaunchedEffect(vm.pedirFoco) { if (vm.pedirFoco > 0) pestania = 0 }

    Scaffold(
        bottomBar = {
            Column {
                BarraCaptura(vm, conMicrofono)
                NavigationBar {
                    Pestania.entries.forEachIndexed { i, p ->
                        NavigationBarItem(
                            selected = pestania == i,
                            onClick = { pestania = i },
                            icon = { Icon(p.icono, p.titulo) },
                            label = { Text(p.titulo) },
                        )
                    }
                }
            }
        },
        modifier = Modifier.imePadding(),
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (Pestania.entries[pestania]) {
                Pestania.HOY -> PantallaHoy(vm)
                Pestania.TAREAS -> PantallaTareas(vm)
                Pestania.AGENDA -> PantallaAgenda(vm)
                Pestania.AJUSTES -> PantallaAjustes(vm)
            }
        }
    }
    vm.editando?.let { Editor(vm, it) }
}
