"""Comandos de consola.

  python -m app.cli scrapear            # todas las marcas (lo que corre el timer diario)
  python -m app.cli scrapear ypf shell  # solo algunas
  python -m app.cli probar carrefour    # muestra el texto que ve el LLM, sin guardar nada
  python -m app.cli probar carrefour --llm   # además muestra las promos extraídas
  python -m app.cli guias               # qué notas de las guías se leerían y para qué marcas
  python -m app.cli agregar-guia URL "Título" [--medio iProfesional] [--fecha 2026-12-02]
                                        # suma a mano una guía que ya no está en el RSS
  python -m app.cli noticias            # arma las noticias del día y las guarda
  python -m app.cli noticias --ver      # muestra las guardadas
  python -m app.cli hoy                 # lista las promos de hoy en la consola
"""
from __future__ import annotations

import argparse
import asyncio
import logging
from datetime import datetime

from . import db
from .config import CONFIG, cargar_config, cargar_fuentes
from .extractor import extraer_promos
from .guias import buscar_notas
from .modelos import DIAS
from .noticias import a_json, armar_noticias
from .pipeline import correr_sync
from .ranking import promos_de_hoy
from .scraper import descargar_html, html_a_texto, partir_texto


async def _probar(marca: str, con_llm: bool) -> None:
    info = cargar_fuentes().get(marca)
    if not info:
        raise SystemExit(f"No existe la marca '{marca}' en fuentes.yaml")
    hoy = datetime.now(CONFIG.zona_horaria).date()
    for fuente in info.get("urls", []):
        print(f"\n=== {fuente['url']} (render={fuente.get('render', False)}) ===")
        texto = html_a_texto(await descargar_html(fuente["url"], fuente.get("render", False)))
        print(f"{len(texto)} caracteres. Primeros 3000:\n")
        print(texto[:3000])
        if con_llm:
            print("\n--- Promos extraídas ---")
            for pedazo in partir_texto(texto, CONFIG.max_chars_pedazo):
                for p in await extraer_promos({marca: info}, pedazo, fuente["url"], hoy, "oficial"):
                    print("-", p.model_dump_json(exclude_none=True))


async def _guias() -> None:
    conf = cargar_config()
    notas = await buscar_notas(conf.get("guias", {}), conf.get("marcas", {}), datetime.now(CONFIG.zona_horaria))
    if not notas:
        print("No hay notas recientes que coincidan. Revisá los feeds y las palabras en fuentes.yaml.")
    for n in notas:
        print(f"{n.publicada:%d/%m}  {n.medio:<13} {', '.join(sorted(n.marcas)):<28} {n.titulo}\n{'':>7}{n.url}")


def _hoy() -> None:
    ahora = datetime.now(CONFIG.zona_horaria)
    promos = promos_de_hoy([p for _, p, _ in db.todas_las_promos()], ahora)
    print(f"Promos para hoy, {DIAS[ahora.weekday()]} {ahora:%d/%m}:\n")
    for p in promos:
        valor = f"{p.porcentaje:g}%" if p.porcentaje else f"${p.monto_fijo:,.0f}"
        tope = f" (tope ${p.tope:,.0f})" if p.tope else ""
        franja = f" [{p.hora_desde:%H:%M}-{p.hora_hasta:%H:%M}]" if p.hora_desde and p.hora_hasta else ""
        print(f"{valor:>6}  {p.marca:<10} {p.titulo}{tope}{franja}  - {p.medio_pago or ''}  [{p.fuente or ''}]")


def main() -> None:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    parser = argparse.ArgumentParser(prog="promos")
    sub = parser.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("scrapear")
    s.add_argument("marcas", nargs="*")
    p = sub.add_parser("probar")
    p.add_argument("marca")
    p.add_argument("--llm", action="store_true")
    sub.add_parser("guias")
    g = sub.add_parser("agregar-guia")
    g.add_argument("url")
    g.add_argument("titulo", help="Tiene que nombrar el rubro o la marca y hablar de descuentos")
    g.add_argument("--medio", default="iProfesional")
    g.add_argument("--fecha", help="AAAA-MM-DD; por defecto, hoy")
    n = sub.add_parser("noticias")
    n.add_argument("--ver", action="store_true", help="Solo mostrar las guardadas")
    sub.add_parser("hoy")
    args = parser.parse_args()

    if args.cmd == "scrapear":
        for marca, res in correr_sync(args.marcas or None).items():
            print(f"{marca}: {res}")
    elif args.cmd == "probar":
        asyncio.run(_probar(args.marca, args.llm))
    elif args.cmd == "agregar-guia":
        fecha = datetime.fromisoformat(args.fecha) if args.fecha else datetime.now()
        fecha = fecha.replace(hour=12, tzinfo=CONFIG.zona_horaria)
        db.guardar_guias([(args.url, args.titulo, args.medio, fecha.isoformat())])
        print("Guardada. Corré `python -m app.cli guias` para ver a qué marcas le toca.")
    elif args.cmd == "guias":
        asyncio.run(_guias())
    elif args.cmd == "noticias":
        if not args.ver:
            noticias = asyncio.run(armar_noticias(datetime.now(CONFIG.zona_horaria)))
            if noticias:
                db.guardar_noticias(a_json(noticias))
            else:
                print("No salió ninguna noticia (¿falló el LLM o los feeds?): se mantienen las anteriores.")
        datos, cuando = db.ultimas_noticias()
        print(f"Noticias guardadas ({cuando}):\n")
        for d in datos:
            medios = ", ".join(f["medio"] for f in d["fuentes"])
            print(f"[{d['puntaje']}] {d['nombre_categoria']:<13} {d['titulo']}  ({medios})\n{'':>18}{d['resumen']}\n")
    elif args.cmd == "hoy":
        _hoy()


if __name__ == "__main__":
    main()
