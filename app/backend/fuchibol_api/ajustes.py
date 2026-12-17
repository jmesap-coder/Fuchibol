"""Configuración por variables de entorno (con valores por defecto para desarrollo local)."""

from __future__ import annotations

import os
from dataclasses import dataclass, field
from pathlib import Path

# app/backend/fuchibol_api/ajustes.py -> raíz del repositorio
_RAIZ_POR_DEFECTO = Path(__file__).resolve().parents[3]


def _lista(valor: str) -> list[str]:
    return [v.strip() for v in valor.split(",") if v.strip()]


@dataclass(frozen=True)
class Ajustes:
    # Carpeta que contiene modelo_elite/ y modelo_clubes/
    raiz_modelos: Path = field(
        default_factory=lambda: Path(os.environ.get("FUCHIBOL_RAIZ", _RAIZ_POR_DEFECTO))
    )
    # Orígenes permitidos para el frontend (separados por comas)
    cors_origenes: list[str] = field(
        default_factory=lambda: _lista(
            os.environ.get(
                "FUCHIBOL_CORS",
                "http://localhost:5173,http://127.0.0.1:5173,http://localhost:4173",
            )
        )
    )
    # Regex opcional de orígenes (p. ej. las vistas previas de Vercel)
    cors_regex: str | None = field(default_factory=lambda: os.environ.get("FUCHIBOL_CORS_REGEX") or None)

    @property
    def dir_elite(self) -> Path:
        return self.raiz_modelos / "modelo_elite"

    @property
    def dir_clubes(self) -> Path:
        return self.raiz_modelos / "modelo_clubes"


VERSION = "1.0.0"
