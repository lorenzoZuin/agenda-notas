"""Guías de medios: notas tipo "descuentos en nafta de diciembre" sacadas de RSS.

Por cada marca se eligen las notas más nuevas cuyo título nombra la marca (o su rubro)
y habla de descuentos. Cada nota se lee una sola vez y el LLM extrae, de una pasada,
las promos de todas las marcas que la eligieron.
"""
from __future__ import annotations

import logging
import re
import unicodedata
from dataclasses import dataclass, field
from datetime import datetime, timedelta, timezone

import feedparser
import httpx

from . import db
from .scraper import USER_AGENT

log = logging.getLogger(__name__)


@dataclass
class Nota:
    titulo: str
    url: str
    publicada: datetime
    medio: str
    marcas: set[str] = field(default_factory=set)


def _normal(texto: str) -> str:
    sin_tildes = unicodedata.normalize("NFD", texto.lower())
    return "".join(c for c in sin_tildes if unicodedata.category(c) != "Mn")


def _tiene_palabra(titulo: str, palabras: list[str]) -> bool:
    t = _normal(titulo)
    return any(re.search(rf"\b{re.escape(_normal(p))}\b", t) for p in palabras)


def notas_de_feed(xml: str, medio: str) -> list[Nota]:
    feed = feedparser.parse(xml)
    notas = []
    for e in feed.entries:
        fecha = e.get("published_parsed") or e.get("updated_parsed")
        if not fecha or not e.get("link") or not e.get("title"):
            continue
        notas.append(Nota(e.title.strip(), e.link, datetime(*fecha[:6], tzinfo=timezone.utc), medio))
    return notas


def es_de_promos(n: Nota, conf: dict) -> bool:
    return _tiene_palabra(n.titulo, conf.get("palabras_promo", []))


def elegir_notas(notas: list[Nota], marcas: dict[str, dict], conf: dict, ahora: datetime) -> list[Nota]:
    """Asigna a cada marca sus notas más nuevas y devuelve las notas a leer (sin repetir)."""
    limite = ahora - timedelta(days=conf.get("dias_max", 35))
    por_marca = conf.get("notas_por_marca", 2)
    palabras_promo = conf.get("palabras_promo", [])

    unicas: dict[str, Nota] = {}
    for n in sorted(notas, key=lambda n: n.publicada, reverse=True):
        if n.publicada >= limite and _tiene_palabra(n.titulo, palabras_promo):
            unicas.setdefault(n.url.split("?")[0], n)

    elegidas: dict[str, Nota] = {}
    for slug, info in marcas.items():
        palabras = info.get("palabras") or []
        if not palabras:
            continue
        candidatas = [n for n in unicas.values() if _tiene_palabra(n.titulo, palabras)]
        for n in candidatas[:por_marca]:
            nota = elegidas.setdefault(n.url, n)
            nota.marcas.add(slug)
    return sorted(elegidas.values(), key=lambda n: n.publicada, reverse=True)


async def buscar_notas(conf: dict, marcas: dict[str, dict], ahora: datetime) -> list[Nota]:
    """Lee los feeds, guarda las notas de promos que encuentra y elige entre todas las guardadas.

    Los RSS traen solo los últimos días y las guías del mes salen a principio de mes: por eso
    se guardan, para seguir usándolas mientras tengan menos de `dias_max` días.
    """
    notas: list[Nota] = []
    async with httpx.AsyncClient(headers={"User-Agent": USER_AGENT}, follow_redirects=True, timeout=30) as cliente:
        for feed in conf.get("feeds", []):
            for url in feed.get("urls", []):
                try:
                    r = await cliente.get(url)
                    r.raise_for_status()
                    notas += notas_de_feed(r.text, feed.get("nombre", url))
                except Exception:  # noqa: BLE001 - un feed caído no frena a los demás
                    log.exception("Falló el feed %s", url)
    db.guardar_guias([(n.url, n.titulo, n.medio, n.publicada.isoformat()) for n in notas if es_de_promos(n, conf)])
    desde = (ahora - timedelta(days=conf.get("dias_max", 35))).astimezone(timezone.utc).isoformat()
    guardadas = [
        Nota(f["titulo"], f["url"], datetime.fromisoformat(f["publicada"]), f["medio"])
        for f in db.guias_desde(desde)
    ]
    return elegir_notas(guardadas, marcas, conf, ahora)
