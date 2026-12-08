"""Corrida diaria: páginas oficiales de cada marca + guías de medios, extracción con LLM y guardado."""
from __future__ import annotations

import asyncio
import logging
from collections import defaultdict
from datetime import datetime

from . import db
from .config import CONFIG, cargar_config
from .extractor import extraer_promos
from .guias import buscar_notas
from .modelos import Promo
from .scraper import descargar_html, html_a_texto, partir_texto

log = logging.getLogger(__name__)


async def _leer(url: str, render: bool) -> list[str]:
    texto = html_a_texto(await descargar_html(url, render))
    log.info("%s -> %d caracteres", url, len(texto))
    return partir_texto(texto, CONFIG.max_chars_pedazo)


async def promos_oficiales(marca: str, info: dict, hoy) -> tuple[list[Promo], list[str]]:
    promos, errores = [], []
    for fuente in info.get("urls", []):
        try:
            for pedazo in await _leer(fuente["url"], fuente.get("render", False)):
                promos += await extraer_promos({marca: info}, pedazo, fuente["url"], hoy, "oficial")
        except Exception as e:  # noqa: BLE001 - una URL rota no frena a las demás
            log.exception("%s: falló %s", marca, fuente["url"])
            errores.append(f"{fuente['url']}: {e}")
    return promos, errores


async def promos_de_guias(conf: dict, marcas: dict[str, dict], hoy) -> tuple[dict[str, list[Promo]], list[str]]:
    por_marca: dict[str, list[Promo]] = defaultdict(list)
    errores: list[str] = []
    if not conf:
        return por_marca, errores
    for nota in await buscar_notas(conf, marcas, datetime.now(CONFIG.zona_horaria)):
        log.info("Guía: %s (%s) para %s", nota.titulo, nota.medio, sorted(nota.marcas))
        elegidas = {m: marcas[m] for m in sorted(nota.marcas)}
        try:
            for pedazo in await _leer(nota.url, False):
                for p in await extraer_promos(elegidas, pedazo, nota.url, hoy, nota.medio):
                    por_marca[p.marca].append(p)
        except Exception as e:  # noqa: BLE001
            log.exception("Falló la guía %s", nota.url)
            errores.append(f"{nota.url}: {e}")
    return por_marca, errores


def unir(oficiales: list[Promo], de_guias: list[Promo]) -> list[Promo]:
    """Oficiales primero; de las guías solo entra lo que no esté ya (misma marca, %, días y medio de pago)."""
    resultado: dict[tuple, Promo] = {}
    for p in oficiales + de_guias:
        resultado.setdefault(p.clave_igual(), p)
    return list(resultado.values())


async def correr(solo: list[str] | None = None) -> dict[str, str]:
    conf = cargar_config()
    marcas = {m: i for m, i in conf.get("marcas", {}).items() if not solo or m in solo}
    hoy = datetime.now(CONFIG.zona_horaria).date()

    de_guias, errores_guias = await promos_de_guias(conf.get("guias", {}), marcas, hoy)

    resultado: dict[str, str] = {}
    for marca, info in marcas.items():
        if not info.get("urls") and not info.get("palabras"):
            resultado[marca] = "sin fuentes (solo carga manual)"
            continue
        oficiales, errores = await promos_oficiales(marca, info, hoy)
        promos = unir(oficiales, de_guias.get(marca, []))
        if not promos:
            # Página vacía, sin guías nuevas o cambió el diseño: no borramos lo que había
            detalle = "; ".join(errores + errores_guias) or "No se encontraron promos"
            db.registrar_error(marca, f"{detalle}. Se mantienen las anteriores.")
            resultado[marca] = "0 promos (se mantienen las anteriores)"
            continue
        db.reemplazar_promos_scrapeadas(marca, promos)
        n_guias = sum(1 for p in promos if p.fuente != "oficial")
        resultado[marca] = f"{len(promos)} promos ({len(promos) - n_guias} oficiales, {n_guias} de guías)"
    return resultado


def correr_sync(solo: list[str] | None = None) -> dict[str, str]:
    return asyncio.run(correr(solo))
