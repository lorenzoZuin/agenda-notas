"""Qué promos aplican en un momento dado y en qué orden mostrarlas."""
from __future__ import annotations

from datetime import datetime, time

from .modelos import Promo


def aplica(p: Promo, momento: datetime, considerar_hora: bool = True) -> bool:
    hoy = momento.date()
    if p.vigencia_desde and hoy < p.vigencia_desde:
        return False
    if p.vigencia_hasta and hoy > p.vigencia_hasta:
        return False
    if p.dias_semana and momento.weekday() not in p.dias_semana:
        # Franja que cruza la medianoche (ej. 22 a 6): la madrugada pertenece al día anterior
        if not (_cruza_medianoche(p) and considerar_hora and (momento.weekday() - 1) % 7 in p.dias_semana
                and momento.time() < p.hora_hasta):
            return False
    if considerar_hora and p.hora_desde and p.hora_hasta:
        return _en_franja(momento.time(), p.hora_desde, p.hora_hasta)
    return True


def _cruza_medianoche(p: Promo) -> bool:
    return bool(p.hora_desde and p.hora_hasta and p.hora_desde > p.hora_hasta)


def _en_franja(t: time, desde: time, hasta: time) -> bool:
    if desde <= hasta:
        return desde <= t < hasta
    return t >= desde or t < hasta


def puntaje(p: Promo) -> tuple:
    """Mayor porcentaje primero; a igual porcentaje, mayor tope (sin tope = mejor)."""
    pct = p.porcentaje or 0
    tope = float("inf") if p.tope is None else p.tope
    fijo = p.monto_fijo or 0
    return (pct, tope if pct else fijo)


def promos_de_hoy(promos: list[Promo], momento: datetime, marcas: set[str] | None = None,
                  considerar_hora: bool = False) -> list[Promo]:
    """Por defecto muestra todo lo del día (incluye la promo nocturna aunque sea de mañana)."""
    elegidas = [
        p for p in promos
        if (not marcas or p.marca in marcas) and aplica(p, momento, considerar_hora)
    ]
    return sorted(elegidas, key=puntaje, reverse=True)
