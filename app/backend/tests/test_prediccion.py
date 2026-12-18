import math

import pytest

from fuchibol_api.prediccion import CacheLRU, confianza
from fuchibol_api.routers.prediccion import cache

SEL = {
    "tipo": "seleccion",
    "local": "Colombia",
    "visitante": "Brazil",
    "sede": "local",
    "torneo": "FIFA World Cup qualification",
}
CLUB = {"tipo": "club", "local": "ENG|Arsenal", "visitante": "ENG|Chelsea"}


def _post(cliente, cuerpo, estado=200):
    r = cliente.post("/predecir", json=cuerpo)
    assert r.status_code == estado, r.text
    return r.json()


def _coherente(d):
    p = d["probabilidades"]
    assert math.isclose(p["local"] + p["empate"] + p["visitante"], 1, abs_tol=1e-3)
    m = d["matriz_marcadores"]
    assert len(m) == 6 and all(len(f) == 6 for f in m)
    assert math.isclose(sum(map(sum, m)) + d["prob_fuera_matriz"], 1, abs_tol=2e-3)
    assert len(d["top_marcadores"]) == 5
    tops = [t["probabilidad"] for t in d["top_marcadores"]]
    assert tops == sorted(tops, reverse=True)
    lados = {"local": p["local"], "empate": p["empate"], "visitante": p["visitante"]}
    assert d["resultado_mas_probable"] == max(lados, key=lados.get)
    assert d["factores"] and d["resumen"]


def test_seleccion_igual_que_el_predictor(cliente, registro):
    d = _post(cliente, SEL)
    r = registro.elite.predecir(
        "Colombia", "Brazil", pais_sede="Colombia", torneo="FIFA World Cup qualification"
    )
    assert d["probabilidades"]["local"] == pytest.approx(r["p_local"])
    assert d["probabilidades"]["empate"] == pytest.approx(r["p_empate"])
    assert d["alerta_empate"] == r["alerta_empate"]
    assert d["contexto"] == "Eliminatorias al Mundial"
    assert d["local"]["nombre"] == "Colombia" and d["visitante"]["nombre"] == "Brasil"
    _coherente(d)


def test_club_igual_que_el_sistema(cliente, registro):
    d = _post(cliente, CLUB)
    r = registro.clubes.predecir("Arsenal", "Chelsea", "E0")
    assert d["probabilidades"]["local"] == pytest.approx(r["p_local"])
    assert d["probabilidades"]["visitante"] == pytest.approx(r["p_visitante"])
    assert d["top_marcadores"][0]["marcador"] == r["marcadores"][0][0]
    assert d["contexto"] == "Premier League (Inglaterra)"
    assert d["avisos"]  # los datos de la liga terminan hace más de 30 días
    assert all("E0" not in x for x in d["avisos"]), "los avisos deben usar el nombre de la liga"
    assert any("Premier League" in x for x in d["avisos"])
    _coherente(d)


def test_club_con_cuotas_usa_el_mercado(cliente, registro):
    d = _post(cliente, {**CLUB, "cuotas": [1.75, 3.9, 4.6]})
    r = registro.clubes.predecir("Arsenal", "Chelsea", "E0", cuotas=(1.75, 3.9, 4.6))
    assert d["probabilidades"]["local"] == pytest.approx(r["p_local"])
    assert d["p_modelo_sin_cuotas"]["local"] == pytest.approx(r["p_modelo_sin_cuotas"][0])
    assert any(f["clave"] == "cuotas" for f in d["factores"])


def test_sede_cambia_la_prediccion(cliente):
    neutral = _post(cliente, {**SEL, "sede": "neutral"})["probabilidades"]["local"]
    en_casa = _post(cliente, SEL)["probabilidades"]["local"]
    fuera = _post(cliente, {**SEL, "sede": "visitante"})["probabilidades"]["local"]
    assert fuera < neutral < en_casa


def test_explicacion_de_la_localia(cliente):
    f = {x["clave"]: x for x in _post(cliente, SEL)["factores"]}
    assert f["localia"]["favorece"] == "local"
    assert {"elo", "forma", "valor", "localia"} <= set(f)
    n = {x["clave"]: x for x in _post(cliente, {**SEL, "sede": "neutral"})["factores"]}
    assert n["localia"]["favorece"] == "ninguno"


def test_favorito_claro_tiene_confianza_alta(cliente):
    d = _post(
        cliente,
        {
            "tipo": "seleccion",
            "local": "Spain",
            "visitante": "San Marino",
            "sede": "local",
            "torneo": "UEFA Euro qualification",
        },
    )
    assert d["probabilidades"]["local"] > 0.85
    assert d["confianza"]["nivel"] == "alta"
    assert d["resultado_mas_probable"] == "local"


@pytest.mark.parametrize(
    ("cuerpo", "estado"),
    [
        ({**SEL, "visitante": "Atlantis"}, 404),
        ({**CLUB, "visitante": "ENG|Equipo Inventado"}, 404),
        ({**SEL, "visitante": "Colombia"}, 422),
        ({**SEL, "torneo": "Copa Inventada"}, 422),
        ({**CLUB, "visitante": "ESP|Barcelona"}, 422),
        ({**CLUB, "liga": "SP1"}, 422),
        ({**CLUB, "sede": "neutral"}, 422),
        ({**CLUB, "cuotas": [0.9, 3, 4]}, 422),
        ({**SEL, "cuotas": [2, 3, 4]}, 422),
        ({"tipo": "club", "local": "ENG|Arsenal"}, 422),
    ],
)
def test_errores(cliente, cuerpo, estado):
    r = cliente.post("/predecir", json=cuerpo)
    assert r.status_code == estado
    assert "detail" in r.json()


def test_sugerencia_si_el_equipo_no_existe(cliente):
    r = cliente.post("/predecir", json={**CLUB, "visitante": "ENG|Chelsee"})
    assert r.status_code == 404
    assert "ENG|Chelsea" in r.json()["detail"]


def test_cache_reutiliza_predicciones(cliente):
    cuerpo = {**CLUB, "local": "ENG|Liverpool", "visitante": "ENG|Everton"}
    _post(cliente, cuerpo)
    antes = cache.aciertos
    _post(cliente, cuerpo)
    assert cache.aciertos == antes + 1


def test_cache_lru_descarta_lo_mas_antiguo():
    c = CacheLRU(maximo=2)
    for k in "abc":
        c.obtener(k, lambda k=k: k.upper())
    assert list(c._datos) == ["b", "c"]


def test_confianza():
    assert confianza([1 / 3, 1 / 3, 1 / 3])["nivel"] == "baja"
    assert confianza([1 / 3, 1 / 3, 1 / 3])["puntuacion"] == pytest.approx(0, abs=1e-6)
    assert confianza([0.7, 0.2, 0.1])["nivel"] == "alta"
    assert confianza([0.7, 0.2, 0.1], poca_historia=True)["nivel"] == "media"
    assert confianza([0.5, 0.3, 0.2])["nivel"] == "media"
    assert confianza([0.46, 0.4, 0.14])["nivel"] == "baja"
