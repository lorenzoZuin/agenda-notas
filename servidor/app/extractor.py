"""Extracción de promos desde texto con un LLM (Ollama local, Anthropic o Gemini)."""
from __future__ import annotations

import asyncio
import copy
import json
import logging
import re
from datetime import date

import httpx
from pydantic import ValidationError

from .config import CONFIG
from .modelos import DIAS, Promo

log = logging.getLogger(__name__)

# Esquema simple para el LLM: todo texto/número, sin tipos raros.
ESQUEMA_LLM = {
    "type": "object",
    "properties": {
        "promos": {
            "type": "array",
            "items": {
                "type": "object",
                "properties": {
                    "marca": {"type": "string"},
                    "titulo": {"type": "string"},
                    "descripcion": {"type": "string"},
                    "porcentaje": {"type": ["number", "null"]},
                    "monto_fijo": {"type": ["number", "null"]},
                    "tope": {"type": ["number", "null"]},
                    "tope_periodo": {"type": ["string", "null"], "enum": ["por_compra", "diario", "semanal", "mensual", None]},
                    "dias": {"type": "array", "items": {"type": "string", "enum": DIAS}},
                    "hora_desde": {"type": ["string", "null"]},
                    "hora_hasta": {"type": ["string", "null"]},
                    "vigencia_desde": {"type": ["string", "null"]},
                    "vigencia_hasta": {"type": ["string", "null"]},
                    "medio_pago": {"type": ["string", "null"]},
                    "condicion": {"type": ["string", "null"]},
                    "canal": {"type": ["string", "null"], "enum": ["tienda", "online", "app", "todos", None]},
                    "productos": {"type": ["string", "null"]},
                },
                "required": ["marca", "titulo", "dias"],
            },
        }
    },
    "required": ["promos"],
}

INSTRUCCIONES = """Sos un extractor de promociones de comercios argentinos.
Te paso {origen}. Hoy es {hoy} ({dia_hoy}).

Devolvé SOLO un JSON con la forma {{"promos": [...]}} con cada promoción de descuento o reintegro
que aparezca en el texto para estos comercios (marca: nombre):
{marcas}

Reglas:
- Solo promos de esos comercios. Ignorá las de otros comercios aunque aparezcan en el texto.
- marca: el identificador de la lista de arriba (ej. "{ejemplo}").
- Solo promos que estén escritas en el texto. No inventes ni completes con lo que sabés.
- titulo: corto y claro, ej. "10% en V-Power pagando con Shell Box".
- porcentaje: número sin el signo % (ej. 20). Si es un monto fijo en pesos, usá monto_fijo.
- tope: monto en pesos sin puntos ni signo (ej. "$10.000" -> 10000). tope_periodo si lo dice.
- dias: días de la semana en que aplica, en minúscula y sin tilde (lunes, martes, miercoles, jueves, viernes, sabado, domingo). Si aplica todos los días o no lo dice, devolvé [].
- hora_desde / hora_hasta: formato HH:MM si la promo tiene franja horaria (ej. carga nocturna).
- vigencia_desde / vigencia_hasta: formato AAAA-MM-DD si aparecen fechas. Si dice "diciembre" sin año, usá el año de hoy.
- medio_pago: con qué hay que pagar (ej. "App YPF", "MODO", "Visa crédito BBVA", "Mercado Pago").
- condicion: letra chica importante (ej. "solo cuentas sueldo", "no acumulable", "mayores de 60").
- canal: tienda, online, app o todos.
- Ignorá cuotas sin interés que no tengan descuento, y textos legales sin promo concreta.
- Si no hay ninguna promo, devolvé {{"promos": []}}.

TEXTO:
{texto}
"""


async def extraer_promos(
    marcas: dict[str, dict], texto: str, url: str, hoy: date, fuente: str = "oficial",
) -> list[Promo]:
    """Extrae las promos de `marcas` (slug -> info de fuentes.yaml) que haya en `texto`."""
    if fuente == "oficial":
        info = next(iter(marcas.values()))
        origen = f"el texto de la página oficial de {info.get('nombre')} ({info.get('rubro', '')})"
    else:
        origen = f"una nota de {fuente} sobre descuentos"
    prompt = INSTRUCCIONES.format(
        origen=origen,
        marcas="\n".join(f"- {slug}: {i.get('nombre', slug)} ({i.get('rubro', '')})" for slug, i in marcas.items()),
        ejemplo=next(iter(marcas)),
        hoy=hoy.isoformat(),
        dia_hoy=DIAS[hoy.weekday()],
        texto=texto,
    )
    esquema = copy.deepcopy(ESQUEMA_LLM)
    esquema["properties"]["promos"]["items"]["properties"]["marca"]["enum"] = list(marcas)
    crudo = await _llamar_llm(prompt, esquema)
    return promos_desde_json(crudo, marcas, url, fuente)


def promos_desde_json(crudo: str, marcas: dict[str, dict], url: str, fuente: str) -> list[Promo]:
    datos = _parsear_json(crudo)
    unica = next(iter(marcas)) if len(marcas) == 1 else None
    promos: list[Promo] = []
    for item in datos.get("promos", []) if isinstance(datos, dict) else []:
        if not isinstance(item, dict):
            continue
        marca = str(item.get("marca") or unica or "").strip().lower()
        if marca not in marcas:
            continue
        p = _normalizar(item, marca, url)
        if p is not None:
            promos.append(p.model_copy(update={"fuente": fuente}))
    return promos


async def _llamar_llm(prompt: str, esquema: dict) -> str:
    if CONFIG.llm_proveedor == "anthropic":
        return await _llamar_anthropic(prompt)
    if CONFIG.llm_proveedor == "gemini":
        return await _llamar_gemini(prompt, esquema)
    return await _llamar_ollama(prompt, esquema)


async def _llamar_gemini(prompt: str, esquema: dict) -> str:
    if not CONFIG.gemini_api_key:
        raise RuntimeError("Falta GEMINI_API_KEY")
    url = (
        "https://generativelanguage.googleapis.com/v1beta/models/"
        f"{CONFIG.gemini_modelo}:generateContent"
    )
    cuerpo = {
        "contents": [{"role": "user", "parts": [{"text": prompt}]}],
        "generationConfig": {
            "temperature": 0,
            "responseMimeType": "application/json",
            # Sin el esquema, Gemini a veces omite campos (ej. "id" de las noticias)
            "responseJsonSchema": esquema,
        },
    }
    async with httpx.AsyncClient(timeout=CONFIG.timeout_llm) as cliente:
        for intento in range(4):
            r = await cliente.post(
                url, headers={"x-goog-api-key": CONFIG.gemini_api_key}, json=cuerpo
            )
            # El plan gratis limita pedidos por minuto: esperar y reintentar
            if r.status_code in (429, 503) and intento < 3:
                await asyncio.sleep(20 * (intento + 1))
                continue
            r.raise_for_status()
            break
    partes = r.json()["candidates"][0]["content"]["parts"]
    return "".join(p.get("text", "") for p in partes)


async def _llamar_ollama(prompt: str, esquema: dict) -> str:
    async with httpx.AsyncClient(timeout=CONFIG.timeout_llm) as cliente:
        r = await cliente.post(
            f"{CONFIG.ollama_url.rstrip('/')}/api/chat",
            json={
                "model": CONFIG.ollama_modelo,
                "messages": [{"role": "user", "content": prompt}],
                "format": esquema,
                "stream": False,
                "options": {"temperature": 0, "num_ctx": 16384},
            },
        )
        r.raise_for_status()
        return r.json()["message"]["content"]


async def _llamar_anthropic(prompt: str) -> str:
    if not CONFIG.anthropic_api_key:
        raise RuntimeError("Falta ANTHROPIC_API_KEY")
    async with httpx.AsyncClient(timeout=CONFIG.timeout_llm) as cliente:
        r = await cliente.post(
            "https://api.anthropic.com/v1/messages",
            headers={
                "x-api-key": CONFIG.anthropic_api_key,
                "anthropic-version": "2023-06-01",
                "content-type": "application/json",
            },
            json={
                "model": CONFIG.anthropic_modelo,
                "max_tokens": 4096,
                "temperature": 0,
                "messages": [{"role": "user", "content": prompt}],
            },
        )
        r.raise_for_status()
        return "".join(b.get("text", "") for b in r.json()["content"])


def _parsear_json(crudo: str) -> dict:
    try:
        return json.loads(crudo)
    except json.JSONDecodeError:
        m = re.search(r"\{.*\}", crudo, re.S)
        if m:
            try:
                return json.loads(m.group(0))
            except json.JSONDecodeError:
                pass
    log.warning("El LLM no devolvió JSON válido: %s", crudo[:300])
    return {"promos": []}


def _hora(v) -> str | None:
    if not v or not isinstance(v, str):
        return None
    m = re.match(r"^\s*(\d{1,2})(?::(\d{2}))?", v)
    if not m:
        return None
    h, mi = int(m.group(1)), int(m.group(2) or 0)
    if h == 24:
        h = 0
    return f"{h:02d}:{mi:02d}" if 0 <= h < 24 and 0 <= mi < 60 else None


def _fecha(v) -> str | None:
    if not v or not isinstance(v, str):
        return None
    try:
        return date.fromisoformat(v.strip()[:10]).isoformat()
    except ValueError:
        return None


def _dias(v) -> list[int]:
    if not isinstance(v, list):
        return []
    normal = {d: i for i, d in enumerate(DIAS)}
    normal.update({"miércoles": 2, "sábado": 5})
    return [normal[d.lower().strip()] for d in v if isinstance(d, str) and d.lower().strip() in normal]


def _normalizar(item: dict, marca: str, url: str) -> Promo | None:
    if not isinstance(item, dict) or not item.get("titulo"):
        return None
    canal = item.get("canal")
    try:
        p = Promo(
            marca=marca,
            titulo=str(item["titulo"]).strip()[:120],
            descripcion=str(item.get("descripcion") or "").strip()[:500],
            porcentaje=item.get("porcentaje"),
            monto_fijo=item.get("monto_fijo"),
            tope=item.get("tope"),
            tope_periodo=item.get("tope_periodo"),
            dias_semana=_dias(item.get("dias")),
            hora_desde=_hora(item.get("hora_desde")),
            hora_hasta=_hora(item.get("hora_hasta")),
            vigencia_desde=_fecha(item.get("vigencia_desde")),
            vigencia_hasta=_fecha(item.get("vigencia_hasta")),
            medio_pago=item.get("medio_pago"),
            condicion=item.get("condicion"),
            canal=None if canal == "todos" else canal,
            productos=item.get("productos"),
            fuente_url=url,
        )
    except ValidationError as e:
        log.info("Promo descartada (%s): %s", e.error_count(), item)
        return None
    # Una promo sin porcentaje ni monto no sirve para ordenar ni mostrar
    if p.porcentaje is None and p.monto_fijo is None:
        return None
    if p.porcentaje is not None and not (0 < p.porcentaje <= 100):
        return None
    return p
