"""Descarga de páginas y limpieza a texto plano."""
from __future__ import annotations

import re

import httpx
from bs4 import BeautifulSoup

USER_AGENT = (
    "Mozilla/5.0 (Linux; Android 14; moto g72) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
)


async def descargar_html(url: str, render: bool) -> str:
    if render:
        return await _descargar_con_navegador(url)
    async with httpx.AsyncClient(
        headers={"User-Agent": USER_AGENT, "Accept-Language": "es-AR,es;q=0.9"},
        follow_redirects=True,
        timeout=30,
    ) as cliente:
        r = await cliente.get(url)
        r.raise_for_status()
        return r.text


async def _descargar_con_navegador(url: str) -> str:
    try:
        from playwright.async_api import async_playwright
    except ImportError as e:  # pragma: no cover
        raise RuntimeError(
            "Esta fuente necesita Playwright: pip install playwright && playwright install chromium"
        ) from e

    async with async_playwright() as pw:
        navegador = await pw.chromium.launch(headless=True)
        try:
            pagina = await navegador.new_page(user_agent=USER_AGENT, locale="es-AR")
            await pagina.goto(url, wait_until="load", timeout=60_000)
            # Algunos sitios (Carrefour, Farmacity) nunca llegan a networkidle
            # por analytics/chat abiertos: esperar un rato, sin fallar.
            try:
                await pagina.wait_for_load_state("networkidle", timeout=10_000)
            except Exception:
                pass
            # Bajar hasta el final para que carguen las secciones perezosas
            for _ in range(6):
                await pagina.mouse.wheel(0, 2500)
                await pagina.wait_for_timeout(700)
            return await pagina.content()
        finally:
            await navegador.close()


def html_a_texto(html: str) -> str:
    sopa = BeautifulSoup(html, "html.parser")
    for tag in sopa(["script", "style", "noscript", "svg", "iframe", "header", "nav", "footer", "form"]):
        tag.decompose()

    # Conservar el texto alternativo de imágenes: muchas promos son banners
    for img in sopa.find_all("img"):
        alt = (img.get("alt") or "").strip()
        img.replace_with(f" [{alt}] " if alt else " ")

    texto = sopa.get_text("\n")
    lineas = [re.sub(r"\s+", " ", l).strip() for l in texto.splitlines()]
    lineas = [l for l in lineas if l]

    # Sacar líneas repetidas consecutivas (menús, carruseles duplicados)
    limpias: list[str] = []
    vistas: set[str] = set()
    for l in lineas:
        if l in vistas and len(l) < 80:
            continue
        vistas.add(l)
        limpias.append(l)
    return "\n".join(limpias)


def partir_texto(texto: str, max_chars: int) -> list[str]:
    """Parte en pedazos respetando líneas, con un poco de solapamiento."""
    if len(texto) <= max_chars:
        return [texto]
    lineas = texto.split("\n")
    pedazos, actual, largo = [], [], 0
    for l in lineas:
        if largo + len(l) + 1 > max_chars and actual:
            pedazos.append("\n".join(actual))
            actual = actual[-5:]  # solapamiento para no cortar una promo al medio
            largo = sum(len(x) + 1 for x in actual)
        actual.append(l)
        largo += len(l) + 1
    if actual:
        pedazos.append("\n".join(actual))
    return pedazos
