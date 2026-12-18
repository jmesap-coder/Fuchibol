"""Los modelos se cargan una sola vez para toda la sesión de tests (≈6 s)."""

import pytest
from fastapi.testclient import TestClient

from fuchibol_api.ajustes import Ajustes
from fuchibol_api.main import crear_app
from fuchibol_api.modelos import RegistroModelos


@pytest.fixture(scope="session")
def registro() -> RegistroModelos:
    return RegistroModelos(Ajustes()).cargar()


@pytest.fixture(scope="session")
def cliente(registro: RegistroModelos):
    with TestClient(crear_app(registro=registro)) as c:
        yield c
