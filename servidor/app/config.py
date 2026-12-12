"""Configuración leída de variables de entorno (o de un archivo .env)."""
from __future__ import annotations

import os
from dataclasses import dataclass, field
from pathlib import Path
from zoneinfo import ZoneInfo

import yaml

RAIZ = Path(__file__).resolve().parent.parent


def _cargar_env() -> None:
    env = RAIZ / ".env"
    if not env.exists():
        return
    for linea in env.read_text(encoding="utf-8").splitlines():
        linea = linea.strip()
        if not linea or linea.startswith("#") or "=" not in linea:
            continue
        k, v = linea.split("=", 1)
        os.environ.setdefault(k.strip(), v.strip().strip('"').strip("'"))


_cargar_env()


@dataclass(frozen=True)
class Config:
    zona_horaria: ZoneInfo = field(
        default_factory=lambda: ZoneInfo(os.getenv("ZONA_HORARIA", "America/Argentina/Cordoba"))
    )
    db_path: Path = field(default_factory=lambda: Path(os.getenv("DB_PATH", RAIZ / "promos.db")))
    fuentes_path: Path = field(
        default_factory=lambda: Path(os.getenv("FUENTES_PATH", RAIZ / "config" / "fuentes.yaml"))
    )
    # Token que el celular manda en el header X-Token. Vacío = sin autenticación.
    api_token: str = field(default_factory=lambda: os.getenv("API_TOKEN", ""))

    # LLM: "ollama" (local), "anthropic" o "gemini"
    llm_proveedor: str = field(default_factory=lambda: os.getenv("LLM_PROVEEDOR", "ollama"))
    ollama_url: str = field(default_factory=lambda: os.getenv("OLLAMA_URL", "http://localhost:11434"))
    ollama_modelo: str = field(default_factory=lambda: os.getenv("OLLAMA_MODELO", "qwen2.5:7b"))
    anthropic_api_key: str = field(default_factory=lambda: os.getenv("ANTHROPIC_API_KEY", ""))
    anthropic_modelo: str = field(
        default_factory=lambda: os.getenv("ANTHROPIC_MODELO", "claude-haiku-5-5")
    )
    gemini_api_key: str = field(default_factory=lambda: os.getenv("GEMINI_API_KEY", ""))
    gemini_modelo: str = field(default_factory=lambda: os.getenv("GEMINI_MODELO", "gemini-2.5-flash"))

    # Texto máximo que se le pasa al LLM por pedazo (caracteres)
    max_chars_pedazo: int = field(default_factory=lambda: int(os.getenv("MAX_CHARS_PEDAZO", "12000")))
    timeout_llm: float = field(default_factory=lambda: float(os.getenv("TIMEOUT_LLM", "300")))


CONFIG = Config()


def cargar_config(path: Path | None = None) -> dict:
    """fuentes.yaml completo: `marcas` y `guias`."""
    return yaml.safe_load((path or CONFIG.fuentes_path).read_text(encoding="utf-8")) or {}


def cargar_fuentes(path: Path | None = None) -> dict:
    """Solo las marcas (slug -> info)."""
    return cargar_config(path).get("marcas", {})
