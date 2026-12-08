"""API que consume el celular.

Levantar con:  uvicorn app.api:app --host 0.0.0.0 --port 8077
"""
from __future__ import annotations

import asyncio
from datetime import datetime

from fastapi import BackgroundTasks, Depends, FastAPI, Header, HTTPException, Query

from . import db
from .config import CONFIG, cargar_fuentes
from .modelos import EstadoMarca, Promo, PromoHoy
from .noticias import Noticia, a_json, armar_noticias
from .pipeline import correr
from .ranking import promos_de_hoy
from pydantic import BaseModel

app = FastAPI(title="Servidor de la Agenda", version="0.2.0")
_corriendo = asyncio.Lock()
_corriendo_noticias = asyncio.Lock()


class NoticiasHoy(BaseModel):
    actualizadas: str | None
    noticias: list[Noticia]


class Hoy(BaseModel):
    """Todo lo del día en un solo pedido: lo que baja la app a la mañana."""

    fecha: str
    promos: list[PromoHoy]
    noticias: list[Noticia]
    noticias_actualizadas: str | None


def verificar_token(x_token: str | None = Header(default=None)) -> None:
    if CONFIG.api_token and x_token != CONFIG.api_token:
        raise HTTPException(status_code=401, detail="Token inválido")


def _enriquecer(pid: str, p: Promo, actualizada: str, fuentes: dict) -> PromoHoy:
    info = fuentes.get(p.marca, {})
    return PromoHoy(
        **p.model_dump(),
        id=pid,
        nombre_marca=info.get("nombre", p.marca),
        rubro=info.get("rubro"),
        paquete_android=info.get("paquete_android"),
        actualizada=actualizada,
    )


@app.get("/salud")
def salud() -> dict:
    return {"ok": True, "hora": datetime.now(CONFIG.zona_horaria).isoformat(timespec="seconds")}


@app.get("/marcas", response_model=list[EstadoMarca], dependencies=[Depends(verificar_token)])
def marcas() -> list[EstadoMarca]:
    fuentes = cargar_fuentes()
    estado = db.estado_corridas()
    return [
        EstadoMarca(
            marca=m,
            nombre=info.get("nombre", m),
            rubro=info.get("rubro"),
            ultima_ok=estado.get(m, {}).get("ultima_ok"),
            ultimo_error=estado.get(m, {}).get("ultimo_error"),
            cantidad_promos=estado.get(m, {}).get("cantidad", 0),
        )
        for m, info in fuentes.items()
    ]


def _promos(marcas: str | None, ahora: bool, fecha: str | None) -> list[PromoHoy]:
    momento = datetime.now(CONFIG.zona_horaria)
    if fecha:
        try:
            momento = datetime.fromisoformat(fecha).replace(hour=12, tzinfo=CONFIG.zona_horaria)
        except ValueError as e:
            raise HTTPException(400, "fecha debe ser AAAA-MM-DD") from e
    filtro = {m.strip() for m in marcas.split(",") if m.strip()} if marcas else None
    filas = db.todas_las_promos()
    por_obj = {id(p): (pid, act) for pid, p, act in filas}
    elegidas = promos_de_hoy([p for _, p, _ in filas], momento, filtro, considerar_hora=ahora)
    fuentes = cargar_fuentes()
    resultado = []
    for p in elegidas:
        pid, actualizada = por_obj[id(p)]
        resultado.append(_enriquecer(pid, p, actualizada, fuentes))
    return resultado


@app.get("/promos/hoy", response_model=list[PromoHoy], dependencies=[Depends(verificar_token)])
def promos_hoy(
    marcas: str | None = Query(None, description="Slugs separados por coma, ej. ypf,shell"),
    ahora: bool = Query(False, description="true = solo las que aplican en este momento (respeta horarios)"),
    fecha: str | None = Query(None, description="AAAA-MM-DD para ver otro día"),
) -> list[PromoHoy]:
    return _promos(marcas, ahora, fecha)


@app.get("/noticias/hoy", response_model=NoticiasHoy, dependencies=[Depends(verificar_token)])
def noticias_hoy() -> NoticiasHoy:
    datos, actualizadas = db.ultimas_noticias()
    return NoticiasHoy(actualizadas=actualizadas, noticias=[Noticia.model_validate(d) for d in datos])


@app.get("/hoy", response_model=Hoy, dependencies=[Depends(verificar_token)])
def hoy(marcas: str | None = Query(None, description="Slugs separados por coma, ej. ypf,shell")) -> Hoy:
    datos, actualizadas = db.ultimas_noticias()
    return Hoy(
        fecha=datetime.now(CONFIG.zona_horaria).date().isoformat(),
        promos=_promos(marcas, False, None),
        noticias=[Noticia.model_validate(d) for d in datos],
        noticias_actualizadas=actualizadas,
    )


@app.post("/promos/manual", dependencies=[Depends(verificar_token)])
def cargar_manual(promo: Promo) -> dict:
    return {"id": db.guardar_manual(promo)}


@app.delete("/promos/{pid}", dependencies=[Depends(verificar_token)])
def borrar(pid: str) -> dict:
    if not db.borrar_promo(pid):
        raise HTTPException(404, "No existe")
    return {"borrada": pid}


@app.post("/scrapear", dependencies=[Depends(verificar_token)])
async def scrapear(tareas: BackgroundTasks, marca: str | None = None) -> dict:
    """Dispara un scrapeo manual en segundo plano (además del diario)."""
    if _corriendo.locked():
        return {"estado": "ya hay un scrapeo en curso"}

    async def _tarea():
        async with _corriendo:
            await correr([marca] if marca else None)

    tareas.add_task(_tarea)
    return {"estado": "iniciado", "marca": marca or "todas"}


@app.post("/noticias/actualizar", dependencies=[Depends(verificar_token)])
async def actualizar_noticias(tareas: BackgroundTasks) -> dict:
    """Vuelve a armar las noticias en segundo plano (además de las corridas del timer)."""
    if _corriendo_noticias.locked():
        return {"estado": "ya se están actualizando"}

    async def _tarea():
        async with _corriendo_noticias:
            noticias = await armar_noticias(datetime.now(CONFIG.zona_horaria))
            if noticias:
                db.guardar_noticias(a_json(noticias))

    tareas.add_task(_tarea)
    return {"estado": "iniciado"}
