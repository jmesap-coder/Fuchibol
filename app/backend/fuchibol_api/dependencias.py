"""Dependencias compartidas por los routers."""

from __future__ import annotations

from fastapi import HTTPException, Request

from .modelos import RegistroModelos


def registro(request: Request) -> RegistroModelos:
    reg: RegistroModelos | None = getattr(request.app.state, "registro", None)
    if reg is None or not reg.cargado:
        raise HTTPException(status_code=503, detail="Los modelos todavía se están cargando.")
    return reg
