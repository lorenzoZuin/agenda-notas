# Agenda — contexto del proyecto

App Android **personal** de Lorenzo (Córdoba, Argentina) para notas diarias, tareas y eventos,
capturados por **voz o texto**, con **IA local** en el celular. Todo el texto de la app y del código
está en castellano rioplatense. Comunicate con Lorenzo en español.

## Dispositivo y restricciones

- Celular: **Motorola Moto G72** (Helio G99: 2 núcleos A76 + 6 A55, ~5,7 GB de RAM, Android 13, API 33).
  La GPU no sirve para IA: el modelo corre en CPU.
- `minSdk 31`, `targetSdk 35`, solo `arm64-v8a`.
- Sin Play Store: el APK se instala a mano desde la release de GitHub.
- Preferencias de Lorenzo: diseño propio (no Material por defecto), **sin emojis** en la app,
  notas y tareas separadas, solo se guarda el texto (no el audio).

## Arquitectura

```
Captura (voz/texto) ─► Room: Captura(pendiente) ─► ProcesadorService (primer plano)
                                                     └► Procesador.interpretar()
                                                         ├─ DateParser   (reglas: fecha, hora, rangos)
                                                         ├─ Motor (IA)   (tipo | texto | lugar)
                                                         └─ Reglas       (ajustes y respaldo sin IA)
                                                     └► Repositorio.crear(): Nota / Tarea / Evento
```

| Paquete | Qué hay |
|---|---|
| `texto/` | `DateParser` (fecha, hora, rangos desde/hasta, a.m./p.m., limpieza del texto), `Reglas` (clasificación sin IA, lugar por "en …", prefijos), `Consultas` (rango, categorías e intención de una pregunta), `Respondedor` (respuesta en texto a consultas abiertas), `Notas` (listas con casillas en texto, renglones de la General, búsqueda), `Personas` (detecta en la frase a una persona de Ajustes por nombre o apodo, y `ColorPersona` con sus tonos y el color de Google) y `Formato`. **Kotlin puro, sin Android**: se testea en JVM. |
| `ia/` | `LlamaBridge` (JNI), `Motor` (descarga con DownloadManager, carga perezosa, prefijo en disco, libera la RAM a los 3 min sin uso), `Prompt` (instrucciones, gramática GBNF y lectura de la respuesta). |
| `proc/` | `Procesador` (interpretar + guardar), `ProcesadorService` (servicio en primer plano tipo dataSync), `Resumenes` (notificaciones de las 8:00 y las 20:00 con alarmas exactas), `Recordatorios` (aviso antes de cada evento con hora; una sola alarma exacta, la del próximo aviso). |
| `data/` | Room: `Nota`, `Tarea`, `Evento`, `Captura`. Fechas como *epoch day* (`Long`), horas como minutos desde medianoche (`Int`). Base v4 (`Evento.calId`, migración 1→2; `Evento.persona`, migración 2→3; notas estilo Keep y `Captura.renglon`, migración 3→4). `Repositorio` avisa cada alta, edición y baja de eventos a un `EspejoEventos`. |
| `cal/` | `Calendario` (espejo en el calendario del teléfono con `CalendarContract`), `Horario` (inicio/fin en ms) y `Avisos` (cuándo avisar cada evento); los dos últimos, Kotlin puro con tests. |
| `voz/` | `Dictado`: `SpeechRecognizer` en el dispositivo; si falta el idioma, reintenta con el estándar. |
| `ui/` | Compose: `Tema` (temas Coral y Noche), `Hoy` (pantalla principal en bloques), `AgendaVistas` (Agenda en lista, semana o mes; mantener apretado un evento muestra el detalle hasta soltar; en el mes, tocar un día solo lo elige y muestra abajo sus eventos, que se editan desde ahí; debajo, botón Evento para cargar en esa fecha; tocar un día vacío no abre nada), `NotasUi` (pestaña Notas en dos columnas con buscador, tarjetas y editor a pantalla completa), `Pantallas` (Ajustes, con la sección Servidor: dirección, token y marcas), `Novedades` (pestañas Noticias y Promos, y los bloques "Mejor promo de hoy" y "Noticias" de Hoy), `PersonasUi` (Ajustes > Personas, selector "De" del editor y `LocalPersonas` para pintar los eventos de otros), `Componentes` (barra de captura con botón "+" para cargar a mano un evento, tarea o nota sin IA; tarjetas, filas, editor), `AgendaViewModel`. |
| `srv/` | Cliente del servidor casero: `Modelos` (promos, noticias y `TextoPromo` con los textos de las tarjetas; Kotlin puro con tests) y `Servidor` (`GET /hoy` con `HttpURLConnection` + `org.json`, caché en `servidor_hoy.json`, se actualiza al abrir la app si pasaron 30 min o cambió el día). |
| `srv/` (evangelio) | `Evangelio` (`LectorEvangelio`: lee el HTML de Vatican News y guarda/lee la caché en texto plano; Kotlin puro con tests) y `Evangelios` (baja `vaticannews.va/es/evangelio-de-hoy/AAAA/MM/DD.html` directo desde el celular, sin el servidor casero; guarda los últimos 14 días en `evangelio/`). |
| `widget/` | Widgets Glance: `CapturaWidget` (barra delgada con "Dictar", "Escribir", "Tarea" y "Nota"; los dos últimos abren el editor para crear directo, sin IA; si el widget mide menos de 340 dp quedan solo los íconos) y `PendientesWidget` ("Tu día", 4×2: mosaico Bento de agenda, pendientes y la nota General (lo último anotado primero); solo salen los bloques con algo y se reparten el lugar según cuántas filas tiene cada uno: con tres, el más cargado va a lo ancho y los otros dos abajo; si no queda nada hoy, la agenda muestra el próximo día con eventos y su fecha como título; el círculo marca la tarea como hecha). Los dos siguen el tema de Ajustes con `PaletaWidget` (mismos roles que `Colores`). Se redibujan al cambiar tareas, eventos, notas o el tema, a las 8:00 y cada 30 min. |
| `act/` | `Actualizador`: Ajustes > Actualizar app. Lee la release `agenda` por la API de GitHub (build = número en el título "Agenda (build N)", igual al `versionCode`), baja `agenda.apk` al caché (sigue la redirección sin el token) y abre el instalador con un `FileProvider` (`${applicationId}.archivos`). |
| `diag/` | `Casos.kt`: 31 frases de referencia con el resultado esperado (las usan los tests y el diagnóstico de Ajustes). |
| `cpp/` | `llama_jni.cpp` + `CMakeLists.txt`. llama.cpp **fijado en `b12833`** (lo clona `scripts/fetch-llama.sh`). |

## Decisiones (y por qué)

- **Modelo: Qwen3.5 2B Q4_K_M** (`unsloth/Qwen3.5-2B-GGUF`), **el único** (`MODELO` en `ia/Motor.kt`). Acertó
  18/18 en tipo, contra 9/10 de Qwen3.5 0.8B, que además copiaba los ejemplos del prompt. Usa ~2,7 GB de RAM.
  En dic 2026 se sacó el 0.8B y el selector de modelo para pasarle la app a amigos: Ajustes muestra un solo
  bloque (descargar/borrar) y al arrancar se borran los `.gguf` y prefijos de otros modelos.
- **2 hilos**: en el G72 fue lo más rápido (mediana 5,6 s y 5,3 tok/s, contra 6,2 s con 4 hilos y
  6,8 s con 6). Con más hilos entran los núcleos lentos y frenan a todos.
- **La IA solo decide `tipo|texto|lugar`** (formato corto, ~12 tokens en vez de ~22 del JSON),
  restringido con gramática GBNF. **Fecha y hora las resuelve `DateParser`** con reglas: la IA se
  equivocaba ("las cuatro de la tarde" → 14:00, "pasado mañana" → mañana) y las reglas aciertan 29/29.
- **Regla fija**: si tiene hora o fecha de fin, es evento (la IA a veces decía "nota" o "tarea").
- **Prefijo del prompt en disco**: procesar las instrucciones cuesta ~16-25 s en el G72. Se guarda el
  estado de llama.cpp tras el system prompt (`nativeSavePrefix`/`nativeLoadPrefix`, por modelo y hash
  del prompt) y se restaura en cada frase (~5 ms). Qwen3.5 es híbrido (recurrente), así que no admite
  recortar la caché KV: por eso se usa un checkpoint de estado y no el prefijo común de la caché.
- **"Consulta" de la IA se revisa**: solo vale si la frase pregunta algo (signo, "qué tengo", "decime si"…)
  y no empieza con un pedido de guardar (agendá, anotá, guardá, recordame). Si no, clasifican las reglas.
  Caso real: "agenda recibida rochi el 18 de diciembre" salía como consulta. Con "agendá" + fecha es evento.
- **Consultas abiertas con reglas, no con IA**: `Consultas` detecta la intención (días libres, días ocupados,
  "cuándo es X", "cuántos…", "lo próximo" o listar) y `Respondedor` arma una frase exacta ("Del sábado 12 al
  viernes 18 de diciembre tenés 3 días libres: …"). El 2B en el G72 tardaría en leer la agenda y se equivoca
  contando días. Rangos: "del/desde el/entre el X al/y el Y", meses ("en enero", "este mes"); sin fecha, 7 días.
- **Respaldo sin IA**: si no hay modelo, `Reglas` clasifica (29/29 en tipo y lugar en los tests).
- **Voz**: `es-AR` no tiene paquete sin conexión; `es-US` anda bien. Por defecto: es-US, offline.
- **Servicio en primer plano** para la IA: sin él, Android frena la app con la pantalla apagada
  (una frase llegó a tardar 195 s).
- **Fin con solo hora = mismo día** que el inicio; si la hora de fin es anterior ("de 22 a 2"), al día siguiente.
- **Google Calendar en un solo sentido** (app → calendario): se escribe con `CalendarContract` en el
  calendario elegido del teléfono y Android lo sincroniza con la cuenta, sin OAuth. Sin hora = todo el
  día (UTC, de medianoche a medianoche); sin fin = 1 hora. Si el evento ya no existe en el calendario
  (lo borraron allá) o se cambió de calendario, se vuelve a crear. Lo editado en Google no vuelve.
- **Actualizar desde la app**: el repo es público, así que la API de GitHub se consulta sin token (60
  pedidos por hora). Si vuelve a ser privado, se crea un token de solo lectura como secreto de Actions
  `AGENDA_TOKEN_LECTURA` y CI lo mete en `BuildConfig.TOKEN_ACTUALIZAR`. Android pide una vez permitir
  "Instalar apps desconocidas".
- **Sin nada que recordar no hay notificación** (dic 2026): el resumen de la noche no sale si mañana no hay eventos;
  el de la mañana, si hoy no hay eventos ni tareas pendientes. "Probar" lo avisa con un Toast.
- **Eventos de otras personas** (dic 2026): en Ajustes > Personas se carga nombre, otros nombres ("catalina, mi novia")
  y un color de 5 (Salvia, Mar, Uva, Mostaza, Grafito). Si la frase de un evento nombra a alguien (palabra entera,
  sin tildes; gana la forma más larga), el evento queda a su nombre (`Evento.persona` = id, que no cambia al
  renombrar). En el editor se elige a mano ("De: Vos / Cata"). Se ven en las mismas pantallas con su color y "de Cata";
  en Google Calendar con la clave de color de evento más parecida. Al agregar una persona, los eventos sin dueño
  que ya la nombraban pasan a ser suyos; al borrarla vuelven a ser tuyos. Las personas se guardan en las preferencias.
- **Tareas sin fecha** (dic 2026): se sacó la pestaña Tareas; las pendientes viven en Hoy (bloque a lo ancho,
  la más nueva primero, las primeras 7 y "Ver todas", y "Ver hechas" para deshacer). Si algo tiene día y hora, es un
  evento. Si la frase de una tarea trae fecha, se escribe al final del texto con la fecha completa
  (`Formato.textoTarea`: "pagar la luz (para el martes 15 dic)") y `Tarea.dia` queda en null; la columna sigue en la
  tabla para no migrar la base. Las tareas viejas con fecha se convierten igual al abrir la app
  (`Repositorio.quitarFechasDeTareas`). El editor no muestra "Cuándo" para tareas, el mes ya no las lista, el widget
  muestra todas las pendientes y el resumen de la mañana solo dice cuántas quedan.
- **Servidor casero** (`servidor/`, dic 2026): Python + FastAPI + SQLite en `lolo@192.168.0.24`, ver
  `servidor/README.md`. Junta promos de páginas oficiales y de guías de medios (RSS de iProfesional; las
  oficiales casi no traen promos en texto), las extrae con un LLM y las sirve en `GET /promos/hoy`. Después
  se suman las noticias. Pestañas de la app: Hoy, Agenda, Notas, Noticias, Promos y Ajustes. Hoy muestra la mejor
  promo y los 3 titulares solo si hay datos. Tocar una promo abre la app de la marca (`paquete_android`, sin
  `<queries>`: `startActivity` con paquete explícito no lo necesita), o su ficha en Play Store, o la fuente.
  `res/xml/red.xml` permite HTTP sin cifrar porque el servidor está en la red local o en Tailscale.
  Los cambios en `servidor/` no disparan el CI del APK (`paths-ignore`).
- **Notas estilo Keep** (dic 2026): las notas ya no son de un día. Cada una tiene título y es texto libre o lista
  con casillas (se guarda en `texto` como "[ ] leche" / "[x] pan", ver `texto/Notas.kt`), y se puede fijar arriba.
  Hay una sola **General** (`Nota.general`), que no se borra: sale en Hoy (después de Pendientes) y en el widget, y
  ahí caen como renglón al final las frases que la IA clasifica como nota (`Repositorio.anotarEnGeneral`; la
  captura guarda el renglón en `Captura.renglon` para deshacerlo o convertirlo sin tocar el resto). Pestañas:
  Hoy, Agenda, Notas, Noticias, Promos y Ajustes. El editor guarda solo (a los 0,8 s de dejar de escribir y al
  salir); una nota nueva se reconoce por `creadaEn` para no duplicarla. Las notas de antes (las que quedan con
  `editadaEn = 0` tras la migración) se juntan en la General con su fecha al abrir la app (`prepararNotas`).
  El mes de Agenda ya no muestra notas.
- **Evangelio del día** (dic 2026): bloque en Hoy debajo de la nota General, para el día elegido (también al
  pasar a otro día). Sale de Vatican News en castellano: se baja la página del día y se toma la sección
  `<h2>Evangelio del Día</h2>` (párrafos del `div.section__content` siguiente) y el día litúrgico
  (`.indicazioneLiturgica span`). El primer párrafo suele ser "Lectura del santo evangelio según…" y el
  siguiente la cita ("Mateo 11, 11-15"); los domingos a veces viene solo la cita. Dos `<br>` seguidos cortan
  párrafo. Va directo desde el celular (HTTPS público, anda fuera de casa) y no por el servidor casero.
  Cerrado muestra 5 renglones; tocarlo lo abre entero; "Vatican News" abre la página.
- Si el día de la semana no coincide con la fecha ("jueves 8 de diciembre" y era martes) se avisa en la tarjeta.

## Identidad visual (ver `ui/Tema.kt`)

Estilo **Bento**: la pantalla se arma con bloques de color de esquinas redondeadas (22 dp), sin
bordes ni sombras. Lorenzo lo eligió entre varias propuestas (lienzo "Agenda: 5 direcciones de diseño").
Dos temas, que se eligen en Ajustes > Apariencia (Claro, Oscuro o Según el teléfono; por defecto, el teléfono):

Cada tema sale de **un solo tono y sus vecinos** (esquema análogo), con los bloques de color a la misma
luminosidad y saturación medidas en OKLCH. Un solo color fuerte por tema; la alerta es el único tono de
afuera de la familia. Contraste: tinta 12:1 sobre cualquier bloque, tinta suave 5:1.

- **Coral** (claro), Space Grotesk, base coral 36°: fondo crema `#F6F1ED`, bloques blancos, tinta `#1B1B1B`,
  fecha en coral `#F2643F`, acento rojo ladrillo `#C2421F`, eventos en durazno `#FDD8CD`, pendientes en
  arena `#FEDFB9` y notas en rosa `#FCD3E1`.
- **Noche** (oscuro), Sora, base violeta 286°: fondo `#0E0D14`, bloques `#181822` (grafito teñido de violeta),
  tinta `#EEEEF5`, fecha en violeta `#7C5CFF`, acento lavanda `#B3A6FF`, eventos en violeta `#2B2751`,
  pendientes en índigo `#1A2B49` y notas en ciruela `#38213F`.
- Antes Noche mezclaba violeta, verde y bordó, y Coral, coral con amarillo y celeste: no pegaban (dic 2026).
- Widget de captura: solo "Dictar" va en color (el destacado); Escribir, Tarea y Nota, en bloque neutro.

**Logo** "hoja que escucha": hoja de calendario negra `#1B1B1B` con un micrófono coral, sobre fondo coral
`#F2643F` (`ic_launcher_fg`, con versión de un color para íconos temáticos y notificaciones).

Los colores van por rol en `Colores` (`fondo`, `bloque`, `acento`, `destacado`, `bloqueTareas`, …), nunca
fijos en las pantallas. Hoy (`ui/Hoy.kt`): arriba el bloque de la fecha con el número grande, al lado
"Ahora sigue" y la franja del día (8 a 22, con los eventos como bloques y una marca de la hora actual);
debajo la agenda, pendientes, la nota General, el evangelio del día, mejor promo y titulares, cada uno a lo ancho. Fuentes variables en `res/font` (peso por variación).
Evitar: emojis, etiquetas en mayúsculas, separadores " · ", sombras, bordes en los bloques y colores
dinámicos del sistema.

## Compilar, probar y publicar

- **CI** (`.github/workflows/build.yml`), en cada push a `main`: clona llama.cpp, corre
  `testReleaseUnitTest`, compila `assembleRelease` y publica `agenda.apk` en la release **`agenda`**.
  Firma con `agenda.keystore` (llave fija de esta app personal: permite actualizar sin perder datos).
- **Desde una sesión de Claude en la nube** no hay Android SDK ni Maven de Google: no se puede
  compilar el APK localmente. Se pushea a `main` y se espera el run por la API de GitHub; los logs
  se pueden bajar con `GET /repos/lorenzoZuin/agenda-notas/actions/jobs/{job_id}/logs`.
- La lógica de `texto/`, `ia/Prompt.kt` y `diag/` es Kotlin puro: se puede compilar y probar en JVM
  sin Android. Gradle trae `kotlin-compiler-embeddable` en `/opt/gradle/lib` si no hay `kotlinc`.
- El código nativo se puede compilar en x86 contra llama.cpp (con el `jni.h` del JDK) y probar
  desde Java con un GGUF diminuto de pesos aleatorios armado con `gguf-py` + `models/ggml-vocab-qwen2.gguf`.
- Hugging Face no es accesible desde la nube: los modelos los baja el celular.
- No se pueden pushear tags: el prototipo de rendimiento quedó en la **rama `spike`**.
- Las releases las crea CI con `gh release`.

## Pruebas en el celular (Moto G72, Qwen3.5 2B)

- 2 hilos: tipo 28/29, fecha 29/29, hora 29/29, lugar 29/29; mediana 5,6 s, máximo 7,8 s (formato JSON).
- El formato corto `tipo|texto|lugar` **todavía no se midió en el celular** (Lorenzo aún no bajó el
  modelo en la app nueva). El diagnóstico de Ajustes corre las 29 frases y muestra el estado del modelo.

## Pendiente

- [ ] Medir en el celular la IA con el formato corto (diagnóstico con el modelo descargado).
- [x] Sincronizar eventos con Google Calendar (Ajustes > Google Calendar). Falta probarlo en el celular.
- [ ] Backup: Auto Backup de Android a Google Drive más exportar/importar en JSON.
- [ ] Usar un modelo más grande en la PC por la red local (Ollama). Opciones: laptop Lenovo LOQ con
      16 GB y Nvidia (falta saber el modelo de placa) o un servidor siempre prendido.
      Orden previsto: laptop → servidor → celular. El servidor casero no sirve para esto: Celeron G3930,
      2 núcleos, sin AVX, 7,6 GB de RAM.
- [x] Instalar el servidor casero (12 dic 2026, LLM con Gemini gratis): ver "Estado de la instalación" en `servidor/README.md`.
- [x] Recordatorios por evento (Ajustes > Recordatorios: No, 10 min, 30 min o 1 hora; por defecto 30). Falta probarlo en el celular.
