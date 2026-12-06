package ar.lorenzo.agenda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ar.lorenzo.agenda.data.Evento
import ar.lorenzo.agenda.texto.ColorPersona
import ar.lorenzo.agenda.texto.Persona
import ar.lorenzo.agenda.texto.Personas

/** Personas de Ajustes por id, para pintar sus eventos en cualquier pantalla. */
val LocalPersonas = compositionLocalOf<Map<Long, Persona>> { emptyMap() }

/** Tonos de un evento de otra persona en el tema actual. */
data class TonosPersona(val fuerte: Color, val sobreFuerte: Color, val suave: Color)

fun ColorPersona.tonos(c: Colores) =
    if (c.oscuro) TonosPersona(Color(fuerteNoche), Color(tintaNoche), Color(suaveNoche))
    else TonosPersona(Color(fuerteCoral), c.tinta, Color(suaveCoral))

/** La persona del evento, o null si es tuyo (o si la persona se borró). */
@Composable
fun personaDe(e: Evento): Persona? = e.persona?.let { LocalPersonas.current[it] }

/** Tonos del evento: los de su persona, o null si es tuyo (cada pantalla usa entonces sus colores de siempre). */
@Composable
fun tonosDe(e: Evento): TonosPersona? = personaDe(e)?.color?.tonos(LocalColores.current)

@Composable
private fun Punto(color: ColorPersona, tam: Int = 14) {
    Box(Modifier.size(tam.dp).clip(CircleShape).background(color.tonos(LocalColores.current).fuerte))
}

// ---------------------------------------------------------------- Ajustes > Personas

@Composable
fun SeccionPersonas(vm: AgendaViewModel) {
    val c = LocalColores.current
    var editando by remember { mutableStateOf<Persona?>(null) }
    Seccion("Personas")
    Text(
        "Para agendar eventos de otros (tu novia, tu familia) con su color. Si la frase nombra a la persona, " +
            "el evento queda a su nombre; también se elige a mano al editarlo. Se ven en las mismas pantallas " +
            "y en Google Calendar con el color más parecido.",
        style = MaterialTheme.typography.bodyMedium, color = c.tintaSuave,
    )
    if (vm.personas.isNotEmpty()) Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(c.bloque).padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        vm.personas.forEach { p ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { editando = p }.padding(vertical = 8.dp),
            ) {
                Punto(p.color, 16)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.nombre, style = MaterialTheme.typography.titleMedium, color = c.tinta)
                    Text(
                        if (p.apodos.isEmpty()) "Sin otros nombres" else "También: ${p.apodos.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall, color = c.tintaSuave,
                    )
                }
                Text("Editar", style = MaterialTheme.typography.labelLarge, color = c.acento)
            }
        }
    }
    OutlinedButton(onClick = { editando = Persona(0, "", color = Personas.colorLibre(vm.personas)) }) { Text("Agregar persona") }
    if (vm.mensajePersonas.isNotBlank()) Text(vm.mensajePersonas, style = MaterialTheme.typography.bodySmall, color = c.tintaSuave)
    editando?.let { p -> EditorPersona(vm, p) { editando = null } }
}

@Composable
private fun EditorPersona(vm: AgendaViewModel, p: Persona, onCerrar: () -> Unit) {
    val c = LocalColores.current
    val nueva = p.id == 0L
    var nombre by remember(p) { mutableStateOf(p.nombre) }
    var apodos by remember(p) { mutableStateOf(p.apodos.joinToString(", ")) }
    var color by remember(p) { mutableStateOf(p.color) }
    AlertDialog(
        onDismissRequest = onCerrar,
        containerColor = c.bloque,
        title = { Text(if (nueva) "Nueva persona" else "Editar persona", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(nombre, { nombre = it }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    apodos, { apodos = it }, label = { Text("Otros nombres") },
                    placeholder = { Text("catalina, mi novia") },
                    supportingText = { Text("Separados por coma. Cualquiera de estos en la frase la marca.") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Color", style = MaterialTheme.typography.titleSmall, color = c.tinta)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ColorPersona.entries.forEach { k ->
                        val sel = k == color
                        Box(
                            Modifier.size(36.dp).clip(CircleShape)
                                .border(if (sel) 3.dp else 0.dp, if (sel) c.tinta else Color.Transparent, CircleShape)
                                .padding(if (sel) 5.dp else 0.dp).clip(CircleShape)
                                .background(k.tonos(c).fuerte)
                                .clickable(role = Role.RadioButton, onClickLabel = k.nombre) { color = k },
                        )
                    }
                }
                Text(color.nombre, style = MaterialTheme.typography.bodySmall, color = c.tintaSuave)
            }
        },
        confirmButton = {
            Button(enabled = nombre.isNotBlank(), onClick = {
                vm.guardarPersona(p.copy(nombre = nombre.trim(), apodos = Personas.apodosDe(apodos), color = color))
                onCerrar()
            }) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (!nueva) TextButton(onClick = { vm.borrarPersona(p); onCerrar() }) { Text("Borrar", color = c.alerta) }
                TextButton(onClick = onCerrar) { Text("Cancelar", color = c.tintaSuave) }
            }
        },
    )
}

// ---------------------------------------------------------------- Editor de eventos

/** "De quién": Vos o una de las personas, como pastillas con su color. */
@Composable
fun ElegirPersona(personas: List<Persona>, elegida: Long?, onElegir: (Long?) -> Unit) {
    val c = LocalColores.current
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("De", style = MaterialTheme.typography.labelLarge, color = c.tintaSuave)
        (listOf<Persona?>(null) + personas).forEach { p ->
            val sel = p?.id == elegida
            val tonos = p?.color?.tonos(c)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clip(RoundedCornerShape(18.dp))
                    .background(if (sel) tonos?.suave ?: c.acentoSuave else Color.Transparent)
                    .border(1.dp, if (sel) Color.Transparent else c.regla, RoundedCornerShape(18.dp))
                    .clickable(role = Role.RadioButton) { onElegir(p?.id) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                if (p != null) {
                    Punto(p.color, 10)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    p?.nombre ?: "Vos", style = MaterialTheme.typography.labelMedium,
                    color = if (sel) c.tinta else c.tintaSuave,
                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                )
            }
        }
    }
}
