from datetime import datetime, time
from zoneinfo import ZoneInfo

import pytest
from fastapi.testclient import TestClient

from app import db
from app.extractor import _normalizar, _parsear_json
from app.modelos import Promo
from app.ranking import aplica, promos_de_hoy
from app.scraper import html_a_texto, partir_texto

TZ = ZoneInfo("America/Argentina/Cordoba")
MIERCOLES = datetime(2026, 12, 9, 12, 0, tzinfo=TZ)
JUEVES_MADRUGADA = datetime(2026, 12, 10, 3, 0, tzinfo=TZ)


def promo(**kw) -> Promo:
    base = dict(marca="shell", titulo="x", porcentaje=10)
    base.update(kw)
    return Promo(**base)


def test_dia_de_la_semana():
    p = promo(dias_semana=[2])  # miércoles
    assert aplica(p, MIERCOLES)
    assert not aplica(p, datetime(2026, 12, 10, 12, tzinfo=TZ))


def test_vigencia():
    p = promo(vigencia_hasta="2026-12-08")
    assert not aplica(p, MIERCOLES)


def test_franja_nocturna_cruza_medianoche():
    p = promo(marca="ypf", dias_semana=[2], hora_desde=time(22), hora_hasta=time(6))
    assert aplica(p, JUEVES_MADRUGADA, considerar_hora=True)  # madrugada del miércoles a la noche
    assert not aplica(p, MIERCOLES, considerar_hora=True)      # mediodía, fuera de franja
    assert aplica(p, MIERCOLES, considerar_hora=False)         # vista del día: se muestra igual


def test_orden_por_porcentaje_y_tope():
    a = promo(titulo="a", porcentaje=10, tope=5000)
    b = promo(titulo="b", porcentaje=25, tope=3000)
    c = promo(titulo="c", porcentaje=10)  # sin tope, gana a "a"
    assert [p.titulo for p in promos_de_hoy([a, b, c], MIERCOLES)] == ["b", "c", "a"]


def test_filtro_por_marca():
    ps = [promo(marca="shell"), promo(marca="ypf", titulo="y")]
    assert [p.marca for p in promos_de_hoy(ps, MIERCOLES, {"ypf"})] == ["ypf"]


def test_normalizar_salida_llm():
    crudo = '```json\n{"promos":[{"titulo":"10% V-Power","porcentaje":10,"tope":4000,' \
            '"dias":["miércoles"],"hora_desde":"0","hora_hasta":"6:00","canal":"todos",' \
            '"vigencia_hasta":"2026-12-31"},{"titulo":"3 cuotas","dias":[]}]}\n```'
    items = _parsear_json(crudo)["promos"]
    p = _normalizar(items[0], "shell", "u")
    assert p.dias_semana == [2] and p.hora_desde == time(0) and p.canal is None
    assert _normalizar(items[1], "shell", "u") is None  # sin porcentaje ni monto


def test_html_a_texto_conserva_alt_y_saca_scripts():
    html = "<html><script>x=1</script><body><nav>menu</nav><p>Promo  20%</p>" \
           "<img alt='25% los jueves con MODO'></body></html>"
    t = html_a_texto(html)
    assert "Promo 20%" in t and "25% los jueves con MODO" in t and "x=1" not in t and "menu" not in t


def test_partir_texto():
    texto = "\n".join(f"linea {i}" for i in range(1000))
    pedazos = partir_texto(texto, 500)
    assert len(pedazos) > 1 and all(len(p) <= 600 for p in pedazos)


@pytest.fixture
def cliente(tmp_path):
    # Config es inmutable a propósito; en los tests la pisamos directo
    object.__setattr__(db.CONFIG, "db_path", tmp_path / "t.db")
    object.__setattr__(db.CONFIG, "api_token", "secreto")
    from app.api import app
    return TestClient(app)


def test_api_flujo_completo(cliente):
    db.reemplazar_promos_scrapeadas("shell", [promo(titulo="10% V-Power", dias_semana=[2], tope=4000)])
    r = cliente.post("/promos/manual", headers={"X-Token": "secreto"},
                     json={"marca": "la-celeste", "titulo": "15% en facturas", "porcentaje": 15})
    assert r.status_code == 200

    assert cliente.get("/promos/hoy").status_code == 401
    r = cliente.get("/promos/hoy?fecha=2026-12-09", headers={"X-Token": "secreto"})
    datos = r.json()
    assert [d["titulo"] for d in datos] == ["15% en facturas", "10% V-Power"]
    assert datos[1]["nombre_marca"] == "Shell" and datos[1]["rubro"] == "combustible"

    # El jueves la de Shell no aplica
    r = cliente.get("/promos/hoy?fecha=2026-12-10", headers={"X-Token": "secreto"})
    assert [d["marca"] for d in r.json()] == ["la-celeste"]

    # Un scrapeo nuevo de Shell no borra las manuales
    db.reemplazar_promos_scrapeadas("shell", [])
    r = cliente.get("/promos/hoy?fecha=2026-12-09", headers={"X-Token": "secreto"})
    assert [d["marca"] for d in r.json()] == ["la-celeste"]

    marcas = cliente.get("/marcas", headers={"X-Token": "secreto"}).json()
    assert {m["marca"] for m in marcas} >= {"ypf", "shell", "carrefour", "farmacity", "la-celeste"}


# ---------------------------------------------------------------- guías y fuentes

from datetime import timezone  # noqa: E402

from app.extractor import promos_desde_json  # noqa: E402
from app.guias import elegir_notas, notas_de_feed  # noqa: E402
from app.pipeline import unir  # noqa: E402

RSS = """<?xml version="1.0"?><rss version="2.0"><channel><title>iProfesional</title>
<item><title>Descuentos en nafta: cómo ahorrar hasta 30% en diciembre en YPF y Shell</title>
<link>https://www.iprofesional.com/energia/1-nafta-diciembre</link><pubDate>Mon, 01 Dec 2026 10:00:00 -0300</pubDate></item>
<item><title>Farmacias: las mejores promociones bancarias de diciembre</title>
<link>https://www.iprofesional.com/finanzas/2-farmacias</link><pubDate>Tue, 02 Dec 2026 10:00:00 -0300</pubDate></item>
<item><title>Descuentos en nafta de octubre</title>
<link>https://www.iprofesional.com/energia/3-viejo</link><pubDate>Wed, 01 Oct 2026 10:00:00 -0300</pubDate></item>
<item><title>El dólar blue hoy</title>
<link>https://www.iprofesional.com/finanzas/4-dolar</link><pubDate>Thu, 04 Dec 2026 10:00:00 -0300</pubDate></item>
</channel></rss>"""

MARCAS = {
    "ypf": {"nombre": "YPF", "rubro": "combustible", "palabras": ["ypf", "nafta"]},
    "shell": {"nombre": "Shell", "rubro": "combustible", "palabras": ["shell", "nafta"]},
    "farmacity": {"nombre": "Farmacity", "rubro": "farmacia", "palabras": ["farmacity", "farmacias"]},
    "la-celeste": {"nombre": "La Celeste", "palabras": []},
}
CONF = {"dias_max": 35, "notas_por_marca": 2, "palabras_promo": ["descuentos", "promociones", "ahorrar"]}


def test_elegir_notas_de_guias():
    ahora = datetime(2026, 12, 8, 12, tzinfo=timezone.utc)
    notas = elegir_notas(notas_de_feed(RSS, "iProfesional"), MARCAS, CONF, ahora)
    por_url = {n.url.rsplit("/", 1)[1]: n.marcas for n in notas}
    # La de octubre es vieja, la del dólar no habla de descuentos
    assert por_url == {"1-nafta-diciembre": {"ypf", "shell"}, "2-farmacias": {"farmacity"}}


def test_extraccion_de_guia_con_varias_marcas():
    crudo = '{"promos":[{"marca":"ypf","titulo":"6% de noche con la App","porcentaje":6,"dias":[],' \
            '"hora_desde":"00:00","hora_hasta":"06:00"},' \
            '{"marca":"shell","titulo":"10% V-Power","porcentaje":10,"dias":["miercoles"]},' \
            '{"marca":"axion","titulo":"10% en Quantium","porcentaje":10,"dias":["lunes"]}]}'
    ps = promos_desde_json(crudo, {"ypf": {}, "shell": {}}, "u", "iProfesional")
    assert [(p.marca, p.fuente) for p in ps] == [("ypf", "iProfesional"), ("shell", "iProfesional")]


def test_oficial_gana_a_la_guia():
    oficial = promo(titulo="Miércoles V-Power", dias_semana=[2], medio_pago="App Shell Box", fuente="oficial")
    guia = promo(titulo="10% en V-Power los miércoles", dias_semana=[2], medio_pago="Shell Box", fuente="iProfesional")
    otra = promo(titulo="20% con Personal Pay", porcentaje=20, medio_pago="Personal Pay", fuente="iProfesional")
    assert [p.fuente for p in unir([oficial], [guia, otra])] == ["oficial", "iProfesional"]


def test_guias_guardadas_sobreviven_al_rss(tmp_path):
    object.__setattr__(db.CONFIG, "db_path", tmp_path / "g.db")
    db.guardar_guias([("https://x/1", "Descuentos en nafta de diciembre", "iProfesional", "2026-12-01T13:00:00+00:00"),
                      ("https://x/2", "Descuentos en nafta de octubre", "iProfesional", "2026-10-01T13:00:00+00:00")])
    db.guardar_guias([("https://x/1", "otro título", "iProfesional", "2026-12-05T13:00:00+00:00")])  # no pisa
    filas = db.guias_desde("2026-11-03T00:00:00+00:00")
    assert [(f["url"], f["titulo"]) for f in filas] == [("https://x/1", "Descuentos en nafta de diciembre")]
