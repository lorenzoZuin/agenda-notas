# Servidor de la Agenda: promos del día

Corre en el servidor casero (`ssh lolo@192.168.0.24`). Todos los días a la madrugada junta las promos
de cada marca, las convierte en datos con un LLM y las guarda en SQLite. La app pide `GET /promos/hoy`
y recibe las promos del día ordenadas de mejor a peor. Más adelante se suman las noticias.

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
sudo systemctl enable --now promos-api.service promos-scrape.timer
curl http://localhost:8077/salud
```

## API

Todas las rutas, salvo `/salud`, piden el header `X-Token: <API_TOKEN>`. La documentación interactiva
está en `http://192.168.0.24:8077/docs` y el esquema en `/openapi.json` (de ahí se genera el cliente Kotlin).

| Método | Ruta | Para qué |
|---|---|---|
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
