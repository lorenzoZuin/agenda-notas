# Servidor de la Agenda: promos y noticias del día

Corre en el servidor casero (`ssh lolo@192.168.0.24`). Todos los días junta las promos de cada marca y
las noticias importantes, las procesa con un LLM y las guarda en SQLite. La app pide `GET /hoy` y recibe
todo junto: promos ordenadas de mejor a peor y noticias por bloque (Argentina, Economía, Internacional).

```
timer 05:40 ─► páginas oficiales (httpx / Playwright) ─┐
           └─► guías de medios (RSS de iProfesional) ──┴─► texto ─► LLM ─► SQLite ─► FastAPI ─► app
```

## De dónde salen las promos

Las páginas oficiales casi no publican las promos en texto (dic 2026): Shell y Carrefour las cargan con
JavaScript, ServiClub no lista descuentos de combustible y Farmacity no tiene una página de promos. Por
eso hay dos fuentes, configuradas en `config/fuentes.yaml`:

1. **Oficiales**: las `urls` de cada marca. Si una promo aparece acá y en una guía, queda la oficial.
2. **Guías de medios**: notas como "Descuentos en nafta de diciembre" que se buscan en los RSS de
   iProfesional. Una nota sirve para una marca si el título nombra su rubro o la marca (`palabras`) y
   además habla de descuentos (`palabras_promo`). Se leen las 2 más nuevas por marca, de los últimos 35 días.

Los RSS traen solo los últimos 4 o 5 días, así que el servidor **guarda las guías que encuentra** y las
sigue usando hasta que cumplen 35 días. Para sumar una que ya salió del RSS (por ejemplo, al instalarlo):

```bash
python -m app.cli agregar-guia "https://www.iprofesional.com/energia/470736-descuentos-en-nafta-todas-las-promos-en-estaciones-para-diciembre" \
  "Descuentos en nafta: todas las promos en estaciones para diciembre" --fecha 2026-12-01
```

Cada promo guarda su `fuente` ("oficial", "iProfesional" o "manual") y su `fuente_url`.

## Noticias

Configuradas en `config/noticias.yaml`. Dos veces por día (06:15 y 18:15):

1. Lee los RSS de Infobae (política, economía, América), TN, Cadena 3 y, para el mundo, Reuters, BBC World
   y NYT World. Cadena 3 y Reuters no tienen RSS propio: se leen con una búsqueda de Google News por sitio.
2. Descarta las notas de más de 30 horas y las de deportes, policiales y espectáculos (por URL y título).
3. Junta la misma noticia de distintos medios por parecido de títulos.
4. El LLM le pone a cada una un puntaje del 1 al 5 con el criterio de Lorenzo (5: desastres, guerras,
   protestas graves; 4: decisiones de gobierno, medidas económicas, empresas grandes; 1-2: policiales,
   farándula, deportes), una categoría, y un título y resumen en español hechos **solo** con el título y la
   bajada del RSS. También marca la misma noticia en otro idioma, para unirla.
5. Quedan las de puntaje 4 o 5, hasta 5 por bloque, ordenadas por puntaje, cuántos medios la cubren y
   lo más nuevo. Cada noticia trae los links a todos los medios que la publicaron.

```bash
python -m app.cli noticias          # las arma y las guarda
python -m app.cli noticias --ver    # muestra las guardadas
```

## Instalación

```bash
ssh lolo@192.168.0.24
git clone https://github.com/lorenzoZuin/agenda-notas.git ~/agenda-notas
cd ~/agenda-notas/servidor
python3 -m venv .venv && . .venv/bin/activate
pip install -r requirements.txt
playwright install --with-deps chromium     # pide sudo para las librerías del sistema
cp .env.example .env && nano .env           # API_TOKEN y el LLM
python -m pytest -q
```

Para actualizar: `cd ~/agenda-notas && git pull`, y `sudo systemctl restart promos-api`.

### LLM

- **Ollama local** (por defecto): `ollama pull qwen2.5:7b`. Si el servidor no da para 7B, poné en
  `OLLAMA_URL` la IP de la laptop. Si a la hora del scrapeo está apagada, falla y quedan las promos del
  día anterior; se puede relanzar con `POST /scrapear`.
- **Anthropic**: `LLM_PROVEEDOR=anthropic` y la API key. Son pocas páginas por día: el costo es muy bajo.

## Probar las fuentes

```bash
python -m app.cli probar shell              # el texto que ve el LLM de la página oficial
python -m app.cli probar shell --llm        # y las promos que extrae
python -m app.cli guias                     # qué guías se leerían y para qué marcas
python -m app.cli scrapear && python -m app.cli hoy
```

## Ponerlo en marcha

```bash
sudo cp deploy/*.service deploy/*.timer /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now promos-api.service promos-scrape.timer noticias.timer
curl http://localhost:8077/salud
```

## Estado de la instalación (12 dic 2026)

Instalado y andando en el servidor (`server`, Ubuntu 24.04, `192.168.0.24`, Tailscale `100.106.22.11`):

- Repo en `~/agenda-notas` (remoto por **SSH**: el servidor no tiene credenciales HTTPS), venv en
  `servidor/.venv` (Python 3.11 de pyenv), `.env` con `API_TOKEN` (Lorenzo lo tiene cargado en la app).
- **LLM: Google Gemini, plan gratis** (`LLM_PROVEEDOR=gemini`, `gemini-2.5-flash`). Sin API de Anthropic, y
  el servidor no sirve para Ollama (Celeron G3930, 2 núcleos, **sin AVX**, 7,6 GB de RAM). A Gemini se le
  pasa el esquema JSON (`responseJsonSchema`): sin eso omitía el `id` de las noticias. Si responde 429/503
  (límite por minuto) se reintenta.
- systemd: `promos-api.service`, `promos-scrape.timer` (05:40) y `noticias.timer` (06:15 y 18:15) habilitados.
  ufw: 8077 abierto solo para `192.168.0.0/24`.
- Fuentes: shell, carrefour y farmacity traen promos; ypf y la-celeste no tienen URLs (guías y carga manual).
- `playwright install --with-deps` no se corrió con sudo; Chromium arranca igual.
- Noticias: después de puntuar, se unen las repetidas entre lotes, se leen las notas elegidas (JSON-LD
  `articleBody` o párrafos; NYT y los links de Google News no se pueden leer) y el LLM reescribe título
  (hecho y dato principal, sin clickbait) y una oración de resumen con conclusiones o números.

## API

Todas las rutas, salvo `/salud`, piden el header `X-Token: <API_TOKEN>`. La documentación interactiva
está en `http://192.168.0.24:8077/docs` y el esquema en `/openapi.json` (de ahí se genera el cliente Kotlin).

| Método | Ruta | Para qué |
|---|---|---|
| GET | `/hoy` | Todo lo del día en un pedido: `promos`, `noticias` y `noticias_actualizadas`. `marcas=ypf,shell` |
| GET | `/noticias/hoy` | Las últimas noticias armadas |
| POST | `/noticias/actualizar` | Volver a armar las noticias en segundo plano |
| GET | `/promos/hoy` | Promos de hoy ordenadas. `marcas=ypf,shell`, `ahora=true` (respeta franjas horarias), `fecha=AAAA-MM-DD` |
| GET | `/marcas` | Estado de cada marca: último scrapeo bien hecho, último error y cantidad de promos |
| POST | `/promos/manual` | Cargar una promo a mano (La Celeste). No se borra con los scrapeos |
| DELETE | `/promos/{id}` | Borrar una promo |
| POST | `/scrapear?marca=shell` | Relanzar el scrapeo en segundo plano |

`dias_semana` va de 0 (lunes) a 6 (domingo); vacío = todos los días. `paquete_android` es para abrir la
app de la marca al tocar la promo (verificar los nombres en Play Store).

## Cómo se comporta

- Cada scrapeo bien hecho reemplaza las promos de esa marca. Si falla o no encuentra nada, se mantienen
  las anteriores y el error queda en `/marcas`.
- Orden: mayor porcentaje primero; si empatan, mayor tope (sin tope va primero).
- Las franjas que cruzan la medianoche (22 a 6) cuentan la madrugada como parte del día anterior.
- Los cambios en `servidor/` no disparan el CI del APK.

## Acceso desde fuera de casa

Tailscale en el servidor y en el celular, y la app apunta a la IP de Tailscale. No hace falta abrir puertos.
