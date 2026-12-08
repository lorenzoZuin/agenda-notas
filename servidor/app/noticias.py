"""Noticias del día: RSS -> filtro -> agrupar la misma noticia -> LLM (puntaje, categoría, resumen) -> ranking.

Criterio de Lorenzo (dic 2026): solo lo que importa a nivel nacional, la economía argentina y lo grave
o decisivo a nivel internacional (desastres, revoluciones, protestas graves, decisiones de gobiernos,
instituciones y empresas grandes). Nada de policiales sueltos, farándula ni deportes.
"""
from __future__ import annotations

import hashlib
import json
import logging
import re
import unicodedata
from dataclasses import dataclass, field
from datetime import datetime, timedelta, timezone
from pathlib import Path

import feedparser
import httpx
import yaml
from bs4 import BeautifulSoup
from pydantic import BaseModel

from .config import RAIZ
from .extractor import _llamar_llm, _parsear_json
from .scraper import USER_AGENT

log = logging.getLogger(__name__)

CATEGORIAS = ["argentina", "economia", "internacional"]
NOMBRES_CATEGORIA = {"argentina": "Argentina", "economia": "Economía", "internacional": "Internacional"}


def cargar_conf(path: Path | None = None) -> dict:
    return yaml.safe_load((path or RAIZ / "config" / "noticias.yaml").read_text(encoding="utf-8")) or {}


# ---------------------------------------------------------------- modelos


@dataclass
class Item:
    titulo: str
    url: str
    resumen: str
    medio: str
    ambito: str
    publicada: datetime


@dataclass
class Grupo:
    items: list[Item] = field(default_factory=list)

    @property
    def medios(self) -> list[str]:
        return sorted({i.medio for i in self.items})

    @property
    def publicada(self) -> datetime:
        return max(i.publicada for i in self.items)


class Fuente(BaseModel):
    medio: str
    url: str
    titulo: str


class Noticia(BaseModel):
    id: str
    titulo: str
    resumen: str
    categoria: str
    nombre_categoria: str
    puntaje: int
    cobertura: int  # cuántos medios distintos la publicaron
    publicada: str
    fuentes: list[Fuente]


# ---------------------------------------------------------------- RSS


def _limpiar_html(html: str, largo: int = 400) -> str:
    texto = BeautifulSoup(html or "", "html.parser").get_text(" ")
    texto = re.sub(r"\s+", " ", texto).strip()
    return texto[:largo]


def items_de_feed(xml: str, medio: str, ambito: str) -> list[Item]:
    items = []
    for e in feedparser.parse(xml).entries:
        fecha = e.get("published_parsed") or e.get("updated_parsed")
        if not fecha or not e.get("link") or not e.get("title"):
            continue
        titulo = e.title.strip()
        # Google News agrega " - Medio" al final del título
        if "news.google.com" in e.link:
            titulo = re.sub(r"\s+-\s+[^-]{2,40}$", "", titulo)
        items.append(Item(
            titulo=titulo,
            url=e.link,
            resumen=_limpiar_html(e.get("summary", "")),
            medio=medio,
            ambito=ambito,
            publicada=datetime(*fecha[:6], tzinfo=timezone.utc),
        ))
    return items


async def leer_feeds(conf: dict) -> list[Item]:
    items: list[Item] = []
    async with httpx.AsyncClient(headers={"User-Agent": USER_AGENT}, follow_redirects=True, timeout=30) as cliente:
        for f in conf.get("feeds", []):
            try:
                r = await cliente.get(f["url"])
                r.raise_for_status()
                nuevos = items_de_feed(r.text, f["nombre"], f.get("ambito", "nacional"))
                log.info("%s (%s): %d notas", f["nombre"], f["url"], len(nuevos))
                items += nuevos
            except Exception:  # noqa: BLE001 - un feed caído no frena a los demás
                log.exception("Falló el feed %s", f["url"])
    return items


# ---------------------------------------------------------------- filtro y grupos


def _normal(texto: str) -> str:
    t = unicodedata.normalize("NFD", texto.lower())
    return "".join(c for c in t if unicodedata.category(c) != "Mn")


VACIAS = set(
    "el la los las un una unos unas de del al a en y o que por para con sin se su sus es son fue como mas "
    "pero ya lo le les tras ante sobre entre hasta desde este esta estos estas ese esa hay muy cual cuales "
    "the of to in and for on with at by from is are was were be as an it its that this after over into new".split()
)


def palabras(texto: str) -> set[str]:
    return {p for p in re.findall(r"[a-z0-9ñ]+", _normal(texto)) if len(p) > 2 and p not in VACIAS}


def filtrar(items: list[Item], conf: dict, ahora: datetime) -> list[Item]:
    limite = ahora - timedelta(hours=conf.get("horas", 30))
    ex = conf.get("excluir", {})
    urls_ex = [u.lower() for u in ex.get("urls", [])]
    tit_ex = [_normal(t) for t in ex.get("titulos", [])]
    vistos: set[str] = set()
    elegidos = []
    for i in items:
        clave = i.url.split("?")[0]
        if i.publicada < limite or clave in vistos:
            continue
        if any(u in i.url.lower() for u in urls_ex):
            continue
        t = _normal(i.titulo)
        if any(re.search(rf"\b{re.escape(x)}\b", t) for x in tit_ex):
            continue
        vistos.add(clave)
        elegidos.append(i)
    return elegidos


def agrupar(items: list[Item], umbral: float = 0.34) -> list[Grupo]:
    """Junta la misma noticia de distintos medios por parecido de títulos (Jaccard de palabras).

    No junta entre idiomas (eso lo hace el LLM con `igual_a`).
    """
    grupos: list[tuple[Grupo, set[str]]] = []
    for i in sorted(items, key=lambda x: x.publicada, reverse=True):
        p = palabras(i.titulo + " " + i.resumen[:120])
        mejor, valor = None, 0.0
        for g, pg in grupos:
            inter = len(p & pg)
            if inter < 3:
                continue
            j = inter / len(p | pg)
            if j > valor:
                mejor, valor = (g, pg), j
        if mejor and valor >= umbral:
            mejor[0].items.append(i)
            mejor[1].update(p)
        else:
            grupos.append((Grupo([i]), p))
    return [g for g, _ in grupos]


# ---------------------------------------------------------------- LLM

ESQUEMA = {
    "type": "object",
    "properties": {
        "noticias": {
            "type": "array",
            "items": {
                "type": "object",
                "properties": {
                    "id": {"type": "integer"},
                    "puntaje": {"type": "integer", "minimum": 1, "maximum": 5},
                    "categoria": {"type": "string", "enum": CATEGORIAS},
                    "titulo": {"type": "string"},
                    "resumen": {"type": "string"},
                    "igual_a": {"type": ["integer", "null"]},
                },
                "required": ["id", "puntaje", "categoria", "titulo", "resumen"],
            },
        }
    },
    "required": ["noticias"],
}

INSTRUCCIONES = """Sos el editor de un resumen diario de noticias para una persona de Córdoba, Argentina.
Hoy es {hoy}. Te paso noticias numeradas (título, medio y bajada). Para CADA una devolvé:

- puntaje de 1 a 5 según cuánto importa:
  5: desastres naturales graves, guerras, golpes o revoluciones, protestas masivas o violentas,
     cambios de gobierno, atentados con muchas víctimas.
  4: decisiones del Gobierno nacional, el Congreso, la Justicia federal o la Corte; medidas económicas
     de Argentina (dólar, inflación, tarifas, impuestos, salarios, jubilaciones, BCRA, FMI);
     decisiones grandes de empresas o instituciones (despidos masivos, cierres, inversiones grandes);
     hechos internacionales con impacto global (elecciones de países grandes, sanciones, acuerdos).
  3: política y economía de menor alcance, provincias, internas partidarias, declaraciones sin decisión.
  1-2: policiales individuales, farándula, deportes, notas de color, servicios, consejos, opinión.
- categoria: "argentina" (política y sociedad nacional), "economia" (economía argentina) o
  "internacional" (lo que pasa fuera de Argentina, aunque lo cuente un medio argentino).
- titulo: en español rioplatense neutro, claro y sin sensacionalismo, máximo 90 caracteres.
- resumen: 1 o 2 oraciones en español con lo esencial, SOLO con datos que estén en el título o la bajada.
  No opines, no adjetives, no agregues contexto que no esté.
- igual_a: si es la misma noticia que otro id de esta lista (por ejemplo, en otro idioma), ese id; si no, null.

Devolvé SOLO un JSON {{"noticias": [...]}} con un elemento por cada id.

NOTICIAS:
{lista}
"""


def _lista_para_llm(grupos: list[Grupo]) -> str:
    lineas = []
    for n, g in enumerate(grupos):
        i = g.items[0]
        medios = ", ".join(g.medios)
        bajada = f" | {i.resumen[:280]}" if i.resumen else ""
        lineas.append(f"[{n}] {i.titulo} ({medios}){bajada}")
    return "\n".join(lineas)


async def evaluar(grupos: list[Grupo], conf: dict, hoy: str) -> list[dict]:
    """Devuelve, por grupo, el dict del LLM (o None si no vino)."""
    por_llamada = conf.get("grupos_por_llamada", 40)
    resultado: list[dict | None] = [None] * len(grupos)
    for inicio in range(0, len(grupos), por_llamada):
        lote = grupos[inicio:inicio + por_llamada]
        crudo = await _llamar_llm(INSTRUCCIONES.format(hoy=hoy, lista=_lista_para_llm(lote)), ESQUEMA)
        datos = _parsear_json(crudo)
        for d in datos.get("noticias", []) if isinstance(datos, dict) else []:
            if not isinstance(d, dict):
                continue
            try:
                n = int(d.get("id"))
            except (TypeError, ValueError):
                continue
            if 0 <= n < len(lote):
                igual = d.get("igual_a")
                d["igual_a"] = inicio + int(igual) if isinstance(igual, int) and 0 <= igual < len(lote) and igual != n else None
                resultado[inicio + n] = d
    return resultado


# ---------------------------------------------------------------- armado final


def armar(grupos: list[Grupo], evaluaciones: list[dict | None], conf: dict) -> list[Noticia]:
    minimo = conf.get("puntaje_minimo", 4)
    maximo = conf.get("maximo_por_categoria", 5)

    # Unir los grupos que el LLM marcó como la misma noticia (ej. Reuters en inglés + Infobae)
    destino = list(range(len(grupos)))

    def raiz(k: int) -> int:
        while destino[k] != k:
            k = destino[k]
        return k

    for k, ev in enumerate(evaluaciones):
        if ev and ev.get("igual_a") is not None:
            a, b = raiz(k), raiz(ev["igual_a"])
            if a != b:
                destino[max(a, b)] = min(a, b)

    unidos: dict[int, list[int]] = {}
    for k in range(len(grupos)):
        unidos.setdefault(raiz(k), []).append(k)

    noticias: list[Noticia] = []
    for principal, miembros in unidos.items():
        evs = [evaluaciones[m] for m in miembros if evaluaciones[m]]
        if not evs:
            continue
        # La evaluación del miembro en español manda en título y resumen; el puntaje, el más alto
        ev = next((evaluaciones[m] for m in miembros if evaluaciones[m] and grupos[m].items[0].ambito == "nacional"), evs[0])
        puntaje = max(int(e.get("puntaje", 0)) for e in evs)
        categoria = ev.get("categoria") if ev.get("categoria") in CATEGORIAS else "argentina"
        if puntaje < minimo:
            continue
        items = [i for m in miembros for i in grupos[m].items]
        fuentes, medios = [], set()
        for i in sorted(items, key=lambda x: x.publicada, reverse=True):
            if i.medio not in medios:
                medios.add(i.medio)
                fuentes.append(Fuente(medio=i.medio, url=i.url, titulo=i.titulo))
        noticias.append(Noticia(
            id=hashlib.sha1(fuentes[0].url.encode()).hexdigest()[:16],
            titulo=str(ev.get("titulo") or items[0].titulo).strip()[:120],
            resumen=str(ev.get("resumen") or "").strip()[:400],
            categoria=categoria,
            nombre_categoria=NOMBRES_CATEGORIA[categoria],
            puntaje=puntaje,
            cobertura=len(medios),
            publicada=max(i.publicada for i in items).isoformat(),
            fuentes=fuentes,
        ))

    # Orden: puntaje, después cuántos medios la cubren, después la más nueva
    noticias.sort(key=lambda n: (n.puntaje, n.cobertura, n.publicada), reverse=True)
    elegidas, por_cat = [], {c: 0 for c in CATEGORIAS}
    for n in noticias:
        if por_cat[n.categoria] < maximo:
            por_cat[n.categoria] += 1
            elegidas.append(n)
    return elegidas


async def armar_noticias(ahora: datetime, conf: dict | None = None) -> list[Noticia]:
    conf = conf or cargar_conf()
    items = filtrar(await leer_feeds(conf), conf, ahora)
    grupos = agrupar(items)
    log.info("Noticias: %d notas en %d grupos", len(items), len(grupos))
    evaluaciones = await evaluar(grupos, conf, ahora.date().isoformat())
    return armar(grupos, evaluaciones, conf)


def a_json(noticias: list[Noticia]) -> str:
    return json.dumps([n.model_dump() for n in noticias], ensure_ascii=False)
