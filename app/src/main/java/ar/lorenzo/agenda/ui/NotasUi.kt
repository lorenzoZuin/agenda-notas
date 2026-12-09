package ar.lorenzo.agenda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ar.lorenzo.agenda.data.Nota
import ar.lorenzo.agenda.texto.Formato
import ar.lorenzo.agenda.texto.Notas
import ar.lorenzo.agenda.texto.Renglon
import ar.lorenzo.agenda.texto.Tipo
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private val EsquinaNota = RoundedCornerShape(22.dp)

/** Fondo de la tarjeta: la General en el color de notas; las demás, en bloque neutro. */
@Composable
private fun fondoNota(n: Nota): Color = if (n.general) LocalColores.current.bloqueNotas else LocalColores.current.bloque

// ---------------------------------------------------------------- Pestaña Notas

/**
 * Notas estilo Keep, en dos columnas que se acomodan según el largo de cada una.
 * Arriba la General (a lo ancho), después las fijadas y después el resto, la última editada primero.
 */
@Composable
fun PantallaNotas(vm: AgendaViewModel) {
    val c = LocalColores.current
    val notas by vm.notas.collectAsState()
    var busqueda by rememberSaveable { mutableStateOf("") }
    val filtradas = notas.filter { Notas.coincide(it.titulo, it.texto, busqueda) }
    val general = filtradas.firstOrNull { it.general }
    val fijadas = filtradas.filter { !it.general && it.fijada }
    val otras = filtradas.filter { !it.general && !it.fijada }
    val ancho = StaggeredGridItemSpan.FullLine

    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalItemSpacing = 10.dp,
    ) {
        item(span = ancho) {
            Text(
                "Notas", style = MaterialTheme.typography.displayLarge.copy(fontSize = 44.sp, lineHeight = 48.sp),
                color = c.tinta, modifier = Modifier.padding(bottom = 2.dp),
            )
        }
        item(span = ancho) { Buscador(busqueda) { busqueda = it } }
        item(span = ancho) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BotonNueva("Nota", Icons.Default.Edit, Modifier.weight(1f)) { vm.editando = Edicion.nueva(Tipo.NOTA) }
                BotonNueva("Lista", Icons.AutoMirrored.Filled.List, Modifier.weight(1f)) { vm.editando = Edicion.nuevaLista() }
            }
        }
        general?.let { g -> item(key = "n${g.id}", span = ancho) { TarjetaNota(vm, g, maxRenglones = 12) } }
        if (fijadas.isNotEmpty()) {
            item(span = ancho) { EtiquetaGrupo("Fijadas") }
            items(fijadas, key = { "n${it.id}" }) { TarjetaNota(vm, it) }
            if (otras.isNotEmpty()) item(span = ancho) { EtiquetaGrupo("Otras") }
        }
        items(otras, key = { "n${it.id}" }) { TarjetaNota(vm, it) }
        if (filtradas.isEmpty()) item(span = ancho) {
            Vacio(if (busqueda.isBlank()) "Todavía no hay notas." else "Ninguna nota tiene «${busqueda.trim()}».")
        } else if (general != null && fijadas.isEmpty() && otras.isEmpty() && busqueda.isBlank()) item(span = ancho) {
            Vacio("Creá notas sueltas o listas, como la del súper, con los botones de arriba.")
        }
    }
}

@Composable
private fun Buscador(valor: String, onCambio: (String) -> Unit) {
    val c = LocalColores.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(18.dp)).background(c.bloque)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Search, null, Modifier.size(20.dp), tint = c.tintaSuave)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (valor.isEmpty()) Text("Buscar en las notas", style = MaterialTheme.typography.bodyLarge, color = c.tintaSuave)
            BasicTextField(
                valor, onCambio, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.tinta),
                cursorBrush = SolidColor(c.acento), modifier = Modifier.fillMaxWidth(),
            )
        }
        if (valor.isNotEmpty()) IconButton(onClick = { onCambio("") }) {
            Icon(Icons.Default.Close, "Borrar búsqueda", Modifier.size(18.dp), tint = c.tintaSuave)
        }
    }
}

@Composable
private fun BotonNueva(texto: String, icono: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalColores.current
    Row(
        modifier.height(46.dp).clip(RoundedCornerShape(16.dp)).background(c.acentoSuave)
            .clickable(onClickLabel = "Nueva ${texto.lowercase()}", onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icono, null, Modifier.size(18.dp), tint = c.acento)
        Spacer(Modifier.width(8.dp))
        Text(texto, style = MaterialTheme.typography.labelLarge, color = c.acento, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun EtiquetaGrupo(texto: String) {
    Text(
        texto, style = MaterialTheme.typography.titleSmall, color = LocalColores.current.tintaSuave,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp),
    )
}

/** Tarjeta de una nota: título, y el texto o los renglones de la lista (se pueden tildar sin abrirla). */
@Composable
fun TarjetaNota(vm: AgendaViewModel, n: Nota, maxRenglones: Int = 8) {
    val c = LocalColores.current
    Column(
        Modifier.fillMaxWidth().clip(EsquinaNota).background(fondoNota(n))
            .clickable(onClickLabel = "Abrir la nota") { vm.editando = Edicion(Tipo.NOTA, n.id) }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (n.titulo.isNotBlank() || n.fijada) Row(verticalAlignment = Alignment.Top) {
            Text(
                n.titulo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.tinta,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            if (n.fijada) Icon(Icons.Default.Star, "Fijada", Modifier.padding(start = 4.dp).size(14.dp), tint = c.tintaSuave)
        }
        CuerpoNota(vm, n, maxRenglones)
    }
}

/** El contenido de una nota en una tarjeta (lo usan la pestaña Notas y el bloque de Hoy). */
@Composable
fun CuerpoNota(vm: AgendaViewModel, n: Nota, maxRenglones: Int) {
    val c = LocalColores.current
    val estilo = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp)
    if (n.texto.isBlank()) {
        Text(
            if (n.general) "Lo que anotes o dictes como nota aparece acá." else "Nota vacía",
            style = estilo, color = c.tintaSuave,
        )
        return
    }
    if (!n.lista) {
        Text(n.texto, style = estilo, color = c.tinta, maxLines = maxRenglones, overflow = TextOverflow.Ellipsis)
        return
    }
    val renglones = Notas.leer(n.texto)
    val pendientes = renglones.withIndex().filter { !it.value.hecho }
    val hechos = renglones.size - pendientes.size
    pendientes.take(maxRenglones).forEach { (i, r) ->
        Row(verticalAlignment = Alignment.Top) {
            Casilla(r.hecho, Modifier.padding(top = 1.dp)) {
                val nuevos = renglones.toMutableList().also { it[i] = r.copy(hecho = true) }
                vm.guardarNotaYa(n.copy(texto = Notas.escribir(nuevos)))
            }
            Spacer(Modifier.width(8.dp))
            Text(r.texto, style = estilo, color = c.tinta, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    val resto = pendientes.size - maxRenglones
    val pie = listOfNotNull(
        if (resto > 0) "y $resto más" else null,
        when (hechos) {
            0 -> null
            1 -> "1 tildado"
            else -> "$hechos tildados"
        },
    )
    if (pie.isNotEmpty()) Text(pie.joinToString(", "), style = MaterialTheme.typography.labelSmall, color = c.tintaSuave)
    if (pendientes.isEmpty()) Text("Todo tildado", style = estilo, color = c.tintaSuave)
}

/** Casilla cuadrada de los renglones de una lista. */
@Composable
private fun Casilla(hecho: Boolean, modifier: Modifier = Modifier, tamanio: Int = 16, onCambio: (Boolean) -> Unit) {
    val c = LocalColores.current
    val forma = RoundedCornerShape(4.dp)
    Box(
        modifier.size(tamanio.dp).clip(forma)
            .background(if (hecho) c.tinta else Color.Transparent)
            .border(1.5.dp, if (hecho) c.tinta else c.tintaSuave, forma)
            .toggleable(value = hecho, role = Role.Checkbox, onValueChange = onCambio),
        contentAlignment = Alignment.Center,
    ) {
        if (hecho) Icon(Icons.Default.Check, "Tildado", Modifier.size((tamanio - 4).dp), tint = c.bloque)
    }
}

// ---------------------------------------------------------------- Editor de notas

/** Renglón de la lista mientras se edita: con una clave fija para no perder el foco al reordenar. */
private data class RenglonEditable(val clave: Long, val texto: String, val hecho: Boolean)

/**
 * Editor a pantalla completa, como en Keep: título arriba, cuerpo o lista abajo. Guarda solo
 * (al ratito de dejar de escribir y al salir); no hay botón Guardar. Una nota nueva vacía no se guarda.
 */
@Composable
fun EditorNota(vm: AgendaViewModel, e: Edicion) {
    val c = LocalColores.current
    var base by remember(e) { mutableStateOf<Nota?>(null) }
    var id by remember(e) { mutableLongStateOf(e.id) }
    var titulo by remember(e) { mutableStateOf("") }
    var cuerpo by remember(e) { mutableStateOf("") }
    var lista by remember(e) { mutableStateOf(e.lista) }
    var fijada by remember(e) { mutableStateOf(false) }
    val renglones = remember(e) { mutableStateListOf<RenglonEditable>() }
    var proximaClave by remember(e) { mutableLongStateOf(1L) }
    var enfocar by remember(e) { mutableStateOf<Long?>(null) }
    var confirmarBorrar by remember(e) { mutableStateOf(false) }
    val focoCuerpo = remember(e) { FocusRequester() }

    fun nuevaClave() = proximaClave++
    fun cargarRenglones(texto: String) {
        renglones.clear()
        Notas.leer(texto).forEach { renglones += RenglonEditable(nuevaClave(), it.texto, it.hecho) }
    }
    fun textoLista() = Notas.escribir(renglones.map { Renglon(it.texto, it.hecho) })
    fun actual(): Nota? = base?.copy(
        id = id, titulo = titulo.trim(), texto = if (lista) textoLista() else cuerpo.trimEnd(), lista = lista, fijada = fijada,
    )
    fun cerrar() {
        val n = actual()
        if (n == null) vm.editando = null else vm.cerrarNota(n)
    }

    LaunchedEffect(e) {
        val n = if (e.esNueva) Nota(texto = "", lista = e.lista) else vm.nota(e.id) ?: Nota(texto = "")
        titulo = n.titulo
        lista = n.lista
        fijada = n.fijada
        if (n.lista) cargarRenglones(n.texto) else cuerpo = n.texto
        // Una lista nueva arranca con un renglón vacío, listo para escribir.
        if (e.esNueva && e.lista) nuevaClave().also { renglones += RenglonEditable(it, "", false); enfocar = it }
        base = n
        if (e.esNueva && !e.lista) runCatching { focoCuerpo.requestFocus() }
    }

    // Guardado automático al ratito de dejar de escribir.
    val firma = listOf(titulo, cuerpo, lista, fijada, renglones.toList())
    LaunchedEffect(firma) {
        val n = actual() ?: return@LaunchedEffect
        delay(800)
        vm.guardarNota(n)?.let { id = it }
    }

    Dialog(
        onDismissRequest = { cerrar() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val n = base
        Column(Modifier.fillMaxSize().background(fondoNota(n ?: Nota(texto = ""))).systemBarsPadding().imePadding()) {
            // Barra de arriba: volver, fijar, lista/texto y borrar.
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { cerrar() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver", tint = c.tinta) }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { fijada = !fijada }) {
                    Icon(
                        if (fijada) Icons.Default.Star else Icons.Outlined.Star,
                        if (fijada) "Desfijar" else "Fijar arriba", tint = if (fijada) c.acento else c.tinta,
                    )
                }
                TextButton(onClick = {
                    if (lista) {
                        cuerpo = Notas.aTexto(textoLista())
                        renglones.clear()
                    } else {
                        cargarRenglones(Notas.aLista(cuerpo))
                        if (renglones.isEmpty()) nuevaClave().also { renglones += RenglonEditable(it, "", false); enfocar = it }
                    }
                    lista = !lista
                }) {
                    Text(if (lista) "Pasar a texto" else "Hacer lista", color = c.tinta, style = MaterialTheme.typography.labelLarge)
                }
                if (n != null && !n.general && id != Edicion.NUEVO) IconButton(onClick = { confirmarBorrar = true }) {
                    Icon(Icons.Default.Delete, "Borrar la nota", tint = c.tinta)
                }
            }
            if (n == null) return@Column
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 12.dp, bottom = 24.dp),
            ) {
                Campo(
                    titulo, { titulo = it }, if (n.general) Notas.TITULO_GENERAL else "Título",
                    MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), Modifier.padding(end = 8.dp),
                )
                Spacer(Modifier.height(12.dp))
                if (!lista) {
                    Campo(
                        cuerpo, { cuerpo = it }, if (n.general) "Anotá lo que quieras tener a mano" else "Nota",
                        MaterialTheme.typography.bodyLarge, Modifier.padding(end = 8.dp).focusRequester(focoCuerpo), unaLinea = false,
                    )
                } else {
                    EditorLista(
                        renglones = renglones, enfocar = enfocar, onEnfocado = { enfocar = null },
                        nuevaClave = { nuevaClave() }, onEnfocar = { enfocar = it },
                    )
                }
            }
            Text(
                editadaTexto(n.editadaEn).let { if (n.general) "Nota General. $it" else it },
                style = MaterialTheme.typography.labelSmall, color = c.tintaSuave,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            )
        }
        if (confirmarBorrar) AlertDialog(
            onDismissRequest = { confirmarBorrar = false },
            containerColor = c.bloque,
            title = { Text("¿Borrar la nota?") },
            text = { Text(titulo.ifBlank { "La nota" } + " se borra para siempre.") },
            confirmButton = { TextButton(onClick = { confirmarBorrar = false; vm.borrarNota(id) }) { Text("Borrar", color = c.alerta) } },
            dismissButton = { TextButton(onClick = { confirmarBorrar = false }) { Text("Cancelar", color = c.tintaSuave) } },
        )
    }
}

private fun editadaTexto(ms: Long): String {
    if (ms <= 0L) return ""
    val t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    val hoy = LocalDate.now()
    val hora = Formato.hora(t.hour * 60 + t.minute)
    return if (t.toLocalDate() == hoy) "Editada a las $hora" else "Editada: ${Formato.dia(t.toLocalDate(), hoy)}, $hora"
}

/** Campo de texto sin borde (como en Keep), con su texto de ayuda cuando está vacío. */
@Composable
private fun Campo(
    valor: String, onCambio: (String) -> Unit, ayuda: String, estilo: TextStyle, modifier: Modifier = Modifier,
    unaLinea: Boolean = true, keyboardActions: KeyboardActions = KeyboardActions.Default, imeAction: ImeAction = ImeAction.Default,
) {
    val c = LocalColores.current
    Box(modifier.fillMaxWidth()) {
        if (valor.isEmpty()) Text(ayuda, style = estilo, color = c.tintaSuave)
        BasicTextField(
            valor, onCambio, textStyle = estilo.copy(color = c.tinta), cursorBrush = SolidColor(c.acento),
            singleLine = unaLinea,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = imeAction),
            keyboardActions = keyboardActions,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * La lista mientras se edita: pendientes arriba, "Agregar" y los tildados abajo.
 * "Siguiente" en el teclado crea un renglón nuevo debajo, como en Keep.
 */
@Composable
private fun EditorLista(
    renglones: MutableList<RenglonEditable>,
    enfocar: Long?,
    onEnfocado: () -> Unit,
    nuevaClave: () -> Long,
    onEnfocar: (Long) -> Unit,
) {
    val c = LocalColores.current
    fun indice(clave: Long) = renglones.indexOfFirst { it.clave == clave }
    fun agregarDespues(clave: Long?) {
        val nuevo = RenglonEditable(nuevaClave(), "", false)
        val i = clave?.let { indice(it) } ?: -1
        // Sin referencia, va al final de los pendientes (antes de los tildados).
        val donde = if (i >= 0) i + 1 else renglones.indexOfFirst { it.hecho }.let { if (it < 0) renglones.size else it }
        renglones.add(donde, nuevo)
        onEnfocar(nuevo.clave)
    }

    @Composable
    fun Fila(r: RenglonEditable) {
        val foco = remember(r.clave) { FocusRequester() }
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            Casilla(r.hecho, tamanio = 20) { hecho ->
                val i = indice(r.clave)
                if (i >= 0) {
                    renglones.removeAt(i)
                    val actualizado = r.copy(hecho = hecho)
                    // Al tildar baja con los tildados; al destildar vuelve al final de los pendientes.
                    if (hecho) renglones.add(actualizado)
                    else renglones.add(renglones.indexOfFirst { it.hecho }.let { if (it < 0) renglones.size else it }, actualizado)
                }
            }
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                if (r.texto.isEmpty()) Text("Elemento", style = MaterialTheme.typography.bodyLarge, color = c.tintaSuave)
                BasicTextField(
                    r.texto,
                    { nuevo ->
                        val i = indice(r.clave)
                        if (i >= 0) {
                            // Pegar varias líneas crea varios renglones.
                            val partes = nuevo.split("\n")
                            renglones[i] = renglones[i].copy(texto = partes.first())
                            partes.drop(1).reversed().forEach { p -> renglones.add(i + 1, RenglonEditable(nuevaClave(), p, r.hecho)) }
                        }
                    },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = if (r.hecho) c.tintaSuave else c.tinta,
                        textDecoration = if (r.hecho) TextDecoration.LineThrough else null,
                    ),
                    cursorBrush = SolidColor(c.acento),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { agregarDespues(r.clave) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(foco),
                )
            }
            IconButton(onClick = { indice(r.clave).takeIf { it >= 0 }?.let { renglones.removeAt(it) } }) {
                Icon(Icons.Default.Close, "Quitar", Modifier.size(18.dp), tint = c.tintaSuave)
            }
        }
        if (enfocar == r.clave) LaunchedEffect(r.clave) {
            runCatching { foco.requestFocus() }
            onEnfocado()
        }
    }

    val pendientes = renglones.filter { !it.hecho }
    val hechos = renglones.filter { it.hecho }
    pendientes.forEach { r -> androidx.compose.runtime.key(r.clave) { Fila(r) } }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { agregarDespues(pendientes.lastOrNull()?.clave) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Add, null, Modifier.size(20.dp), tint = c.tintaSuave)
        Spacer(Modifier.width(12.dp))
        Text("Agregar elemento", style = MaterialTheme.typography.bodyLarge, color = c.tintaSuave)
    }
    if (hechos.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (hechos.size == 1) "1 tildado" else "${hechos.size} tildados",
                style = MaterialTheme.typography.titleSmall, color = c.tintaSuave, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { renglones.removeAll { it.hecho } }) {
                Text("Borrar tildados", color = c.tintaSuave, style = MaterialTheme.typography.labelMedium)
            }
        }
        hechos.forEach { r -> androidx.compose.runtime.key(r.clave) { Fila(r) } }
    }
}
