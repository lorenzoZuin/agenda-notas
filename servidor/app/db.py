"""Persistencia en SQLite.

Cada scrapeo exitoso de una marca reemplaza sus promos scrapeadas (es una foto
del día). Si el scrapeo falla, quedan las de la última vez que salió bien, así
el celular nunca se queda sin datos por un error puntual. Las promos cargadas a
mano no se tocan.
"""
from __future__ import annotations

import json
import sqlite3
from contextlib import contextmanager
from datetime import datetime
from pathlib import Path

from .config import CONFIG
from .modelos import Promo

ESQUEMA = """
CREATE TABLE IF NOT EXISTS promos (
    id          TEXT PRIMARY KEY,
    marca       TEXT NOT NULL,
    manual      INTEGER NOT NULL DEFAULT 0,
    datos       TEXT NOT NULL,
    actualizada TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_promos_marca ON promos(marca);

CREATE TABLE IF NOT EXISTS guias (
    url       TEXT PRIMARY KEY,
    titulo    TEXT NOT NULL,
    medio     TEXT NOT NULL,
    publicada TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS noticias (
    clave       TEXT PRIMARY KEY,   -- siempre 'ultimas': se guarda la última tanda completa
    datos       TEXT NOT NULL,
    actualizada TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS corridas (
    marca      TEXT PRIMARY KEY,
    ultima_ok  TEXT,
    ultimo_error TEXT,
    error_en   TEXT
);
"""


@contextmanager
def conexion(path: Path | None = None):
    con = sqlite3.connect(path or CONFIG.db_path)
    con.row_factory = sqlite3.Row
    try:
        con.executescript(ESQUEMA)
        yield con
        con.commit()
    finally:
        con.close()


def _ahora() -> str:
    return datetime.now(CONFIG.zona_horaria).isoformat(timespec="seconds")


def reemplazar_promos_scrapeadas(marca: str, promos: list[Promo], path: Path | None = None) -> None:
    ahora = _ahora()
    with conexion(path) as con:
        con.execute("DELETE FROM promos WHERE marca = ? AND manual = 0", (marca,))
        for p in promos:
            con.execute(
                "INSERT OR REPLACE INTO promos (id, marca, manual, datos, actualizada) VALUES (?, ?, 0, ?, ?)",
                (p.calcular_id(), marca, p.model_dump_json(), ahora),
            )
        con.execute(
            "INSERT INTO corridas (marca, ultima_ok) VALUES (?, ?) "
            "ON CONFLICT(marca) DO UPDATE SET ultima_ok = excluded.ultima_ok",
            (marca, ahora),
        )


def registrar_error(marca: str, error: str, path: Path | None = None) -> None:
    with conexion(path) as con:
        con.execute(
            "INSERT INTO corridas (marca, ultimo_error, error_en) VALUES (?, ?, ?) "
            "ON CONFLICT(marca) DO UPDATE SET ultimo_error = excluded.ultimo_error, error_en = excluded.error_en",
            (marca, error[:500], _ahora()),
        )


def guardar_manual(promo: Promo, path: Path | None = None) -> str:
    promo = promo.model_copy(update={"manual": True, "fuente": "manual"})
    pid = promo.calcular_id()
    with conexion(path) as con:
        con.execute(
            "INSERT OR REPLACE INTO promos (id, marca, manual, datos, actualizada) VALUES (?, ?, 1, ?, ?)",
            (pid, promo.marca, promo.model_dump_json(), _ahora()),
        )
    return pid


def borrar_promo(pid: str, path: Path | None = None) -> bool:
    with conexion(path) as con:
        return con.execute("DELETE FROM promos WHERE id = ?", (pid,)).rowcount > 0


def todas_las_promos(path: Path | None = None) -> list[tuple[str, Promo, str]]:
    with conexion(path) as con:
        filas = con.execute("SELECT id, datos, actualizada FROM promos").fetchall()
    return [(f["id"], Promo.model_validate(json.loads(f["datos"])), f["actualizada"]) for f in filas]


def estado_corridas(path: Path | None = None) -> dict[str, dict]:
    with conexion(path) as con:
        filas = con.execute("SELECT * FROM corridas").fetchall()
        cuentas = dict(con.execute("SELECT marca, COUNT(*) FROM promos GROUP BY marca").fetchall())
    estado = {f["marca"]: dict(f) for f in filas}
    for marca, n in cuentas.items():
        estado.setdefault(marca, {"marca": marca})["cantidad"] = n
    return estado


def guardar_guias(notas: list[tuple[str, str, str, str]], path: Path | None = None) -> None:
    """(url, titulo, medio, publicada ISO). Las ya guardadas no cambian."""
    with conexion(path) as con:
        con.executemany("INSERT OR IGNORE INTO guias (url, titulo, medio, publicada) VALUES (?, ?, ?, ?)", notas)


def guias_desde(desde_iso: str, path: Path | None = None) -> list[sqlite3.Row]:
    with conexion(path) as con:
        return con.execute("SELECT * FROM guias WHERE publicada >= ? ORDER BY publicada DESC", (desde_iso,)).fetchall()


def guardar_noticias(datos_json: str, path: Path | None = None) -> None:
    with conexion(path) as con:
        con.execute(
            "INSERT OR REPLACE INTO noticias (clave, datos, actualizada) VALUES ('ultimas', ?, ?)",
            (datos_json, _ahora()),
        )


def ultimas_noticias(path: Path | None = None) -> tuple[list[dict], str | None]:
    with conexion(path) as con:
        fila = con.execute("SELECT datos, actualizada FROM noticias WHERE clave = 'ultimas'").fetchone()
    if not fila:
        return [], None
    return json.loads(fila["datos"]), fila["actualizada"]
