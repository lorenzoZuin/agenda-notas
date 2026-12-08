import json
from datetime import datetime, timedelta, timezone

import pytest
from fastapi.testclient import TestClient

from app import db, noticias
from app.noticias import Grupo, Item, agrupar, armar, filtrar, items_de_feed

AHORA = datetime(2026, 12, 8, 12, tzinfo=timezone.utc)
CONF = {"horas": 30, "puntaje_minimo": 4, "maximo_por_categoria": 2, "grupos_por_llamada": 40,
        "excluir": {"urls": ["/deportes/"], "titulos": ["horoscopo", "futbol"]}}


def item(titulo, medio="Infobae", ambito="nacional", url=None, horas=1, resumen=""):
    return Item(titulo, url or f"https://x/{abs(hash(titulo + medio))}", resumen, medio, ambito,
                AHORA - timedelta(hours=horas))


RSS_GN = """<?xml version="1.0"?><rss version="2.0"><channel><title>t</title>
<item><title>El Senado aprobó el Presupuesto 2027 - Cadena 3</title>
<link>https://news.google.com/rss/articles/abc</link><pubDate>Tue, 08 Dec 2026 09:00:00 GMT</pubDate>
<description>&lt;a href="x"&gt;El Senado aprobó&lt;/a&gt; el texto</description></item>
</channel></rss>"""


def test_google_news_saca_el_medio_del_titulo_y_limpia_html():
    [i] = items_de_feed(RSS_GN, "Cadena 3", "nacional")
    assert i.titulo == "El Senado aprobó el Presupuesto 2027"
    assert i.resumen == "El Senado aprobó el texto"


def test_filtro_por_fecha_seccion_y_titulo():
    items = [
        item("Milei firmó el decreto de desregulación"),
        item("Boca ganó y es puntero", url="https://x/deportes/boca"),
        item("Horóscopo de hoy"),
        item("Noticia vieja", horas=40),  # más de 30 horas
    ]
    assert [i.titulo for i in filtrar(items, CONF, AHORA)] == ["Milei firmó el decreto de desregulación"]


def test_agrupar_misma_noticia_de_varios_medios():
    items = [
        item("El Senado aprobó el Presupuesto 2027 con cambios en Ganancias", "Infobae"),
        item("Presupuesto 2027: el Senado lo aprobó con cambios en Ganancias", "TN"),
        item("Terremoto de magnitud 7,8 sacude el sur de Chile", "Infobae", "internacional"),
    ]
    grupos = agrupar(items)
    assert sorted(len(g.items) for g in grupos) == [1, 2]


def test_armar_filtra_ordena_une_idiomas_y_limita():
    grupos = [
        Grupo([item("Terremoto de magnitud 7,8 en el sur de Chile", "Infobae", "internacional")]),
        Grupo([item("Magnitude 7.8 earthquake strikes southern Chile", "Reuters", "internacional")]),
        Grupo([item("El dólar oficial subió 2%", "Infobae")]),
        Grupo([item("Robaron una moto en Alta Córdoba", "Cadena 3")]),
        Grupo([item("El BCRA bajó la tasa", "TN")]),
        Grupo([item("Se aprobó el Presupuesto", "TN"), item("Senado: Presupuesto aprobado", "Infobae")]),
    ]
    ev = [
        {"puntaje": 5, "categoria": "internacional", "titulo": "Terremoto 7,8 en Chile", "resumen": "r", "igual_a": None},
        {"puntaje": 5, "categoria": "internacional", "titulo": "Earthquake", "resumen": "r", "igual_a": 0},
        {"puntaje": 4, "categoria": "economia", "titulo": "Sube el dólar", "resumen": "r", "igual_a": None},
        {"puntaje": 1, "categoria": "argentina", "titulo": "Moto", "resumen": "r", "igual_a": None},
        {"puntaje": 4, "categoria": "economia", "titulo": "Baja la tasa", "resumen": "r", "igual_a": None},
        {"puntaje": 4, "categoria": "argentina", "titulo": "Presupuesto aprobado", "resumen": "r", "igual_a": None},
    ]
    res = armar(grupos, ev, CONF)
    titulos = [n.titulo for n in res]
    assert "Moto" not in titulos
    assert titulos[0] == "Terremoto 7,8 en Chile"  # título en español, aunque Reuters también la tenga
    assert res[0].cobertura == 2 and {f.medio for f in res[0].fuentes} == {"Infobae", "Reuters"}
    # A igual puntaje, la que cubren más medios va primero
    assert titulos.index("Presupuesto aprobado") < titulos.index("Sube el dólar")


@pytest.mark.asyncio
async def test_flujo_completo_con_llm_simulado(monkeypatch, tmp_path):
    object.__setattr__(db.CONFIG, "db_path", tmp_path / "n.db")
    object.__setattr__(db.CONFIG, "api_token", "")

    async def feeds(conf):
        return [item("El Gobierno anunció un aumento de tarifas de luz"), item("Horóscopo de hoy")]

    async def llm(prompt, esquema):
        assert "Horóscopo" not in prompt
        return json.dumps({"noticias": [{"id": 0, "puntaje": 4, "categoria": "economia",
                                         "titulo": "Suben las tarifas de luz", "resumen": "El Gobierno anunció un aumento."}]})

    monkeypatch.setattr(noticias, "leer_feeds", feeds)
    monkeypatch.setattr(noticias, "_llamar_llm", llm)
    res = await noticias.armar_noticias(AHORA, CONF)
    db.guardar_noticias(noticias.a_json(res))

    from app.api import app
    r = TestClient(app).get("/hoy").json()
    assert [n["titulo"] for n in r["noticias"]] == ["Suben las tarifas de luz"]
    assert r["noticias"][0]["nombre_categoria"] == "Economía" and "promos" in r
