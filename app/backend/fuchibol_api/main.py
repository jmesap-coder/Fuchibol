"""Aplicación FastAPI de FUCHIBOL.

Ejecutar en desarrollo (desde app/backend):
    uvicorn fuchibol_api.main:app --reload
"""

from __future__ import annotations

import logging
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from fastapi.middleware.gzip import GZipMiddleware

from .ajustes import VERSION, Ajustes
from .modelos import RegistroModelos
from .routers import catalogo, historial, prediccion

logging.basicConfig(level=logging.INFO, format="%(levelname)s %(name)s: %(message)s")


def crear_app(ajustes: Ajustes | None = None, registro: RegistroModelos | None = None) -> FastAPI:
    """Crea la app. Si se pasa `registro` ya cargado (tests), no se vuelve a cargar."""
    ajustes = ajustes or Ajustes()

    @asynccontextmanager
    async def ciclo(app: FastAPI) -> AsyncIterator[None]:
        app.state.registro = registro or RegistroModelos(ajustes).cargar()
        yield

    app = FastAPI(
        title="FUCHIBOL API",
        version=VERSION,
        description="Predicciones de partidos de selecciones y clubes. No es un consejo de apuestas.",
        lifespan=ciclo,
    )
    app.add_middleware(
        CORSMiddleware,
        allow_origins=ajustes.cors_origenes,
        allow_origin_regex=ajustes.cors_regex,
        allow_methods=["GET", "POST"],
        allow_headers=["*"],
    )
    app.add_middleware(GZipMiddleware, minimum_size=1000)
    app.include_router(catalogo.router)
    app.include_router(prediccion.router)
    app.include_router(historial.router)
    return app


app = crear_app()
