"""Modelo de una promoción. Es el mismo formato que consume el celular."""
from __future__ import annotations

import hashlib
from datetime import date, time

from pydantic import BaseModel, Field, field_validator

DIAS = ["lunes", "martes", "miercoles", "jueves", "viernes", "sabado", "domingo"]


class Promo(BaseModel):
    marca: str = Field(description="Slug de la marca, ej. 'ypf'")
    titulo: str = Field(description="Resumen corto, ej. '10% en V-Power'")
    descripcion: str = ""
    porcentaje: float | None = Field(None, description="Porcentaje de descuento o reintegro")
    monto_fijo: float | None = Field(None, description="Descuento fijo en pesos, si no es porcentaje")
    tope: float | None = Field(None, description="Tope de reintegro en pesos")
    tope_periodo: str | None = Field(None, description="por_compra, diario, semanal, mensual")
    # 0 = lunes ... 6 = domingo. Vacío = todos los días.
    dias_semana: list[int] = Field(default_factory=list)
    hora_desde: time | None = None
    hora_hasta: time | None = None
    vigencia_desde: date | None = None
    vigencia_hasta: date | None = None
    medio_pago: str | None = Field(None, description="Ej. 'App YPF', 'MODO', 'Visa BBVA'")
    condicion: str | None = Field(None, description="Letra chica relevante")
    canal: str | None = Field(None, description="tienda, online, app")
    productos: str | None = Field(None, description="Ej. 'V-Power', 'toda la compra'")
    fuente_url: str | None = None
    # "oficial", el nombre del medio de la guía (ej. "iProfesional") o "manual"
    fuente: str | None = None
    manual: bool = False

    @field_validator("dias_semana")
    @classmethod
    def _dias_validos(cls, v: list[int]) -> list[int]:
        return sorted({d for d in v if 0 <= d <= 6})

    def clave_igual(self) -> tuple:
        """Dos promos con esta clave igual son la misma aunque el título cambie (oficial vs guía)."""
        medio = (self.medio_pago or "").lower().replace("app ", "").strip()
        return (self.marca, self.porcentaje, self.monto_fijo, tuple(self.dias_semana), medio)

    def calcular_id(self) -> str:
        clave = "|".join(
            str(x)
            for x in (
                self.marca,
                self.titulo.lower().strip(),
                self.porcentaje,
                self.monto_fijo,
                self.medio_pago,
                self.dias_semana,
                self.hora_desde,
                self.vigencia_hasta,
            )
        )
        return hashlib.sha1(clave.encode()).hexdigest()[:16]


class PromoHoy(Promo):
    """Promo con datos extra para mostrar en la app."""

    id: str
    nombre_marca: str
    rubro: str | None = None
    paquete_android: str | None = None
    actualizada: str | None = None


class EstadoMarca(BaseModel):
    marca: str
    nombre: str
    rubro: str | None
    ultima_ok: str | None
    ultimo_error: str | None
    cantidad_promos: int
