import pytest


def test_historial_seleccion(cliente, registro):
    d = cliente.get("/historial/Colombia", params={"limite": 10}).json()
    assert d["equipo"]["nombre"] == "Colombia"
    assert len(d["partidos"]) == 10
    fechas = [p["fecha"] for p in d["partidos"]]
    assert fechas == sorted(fechas, reverse=True)
    assert d["forma"] == [p["resultado"] for p in d["partidos"][:5]]
    r = d["resumen"]
    assert r["ganados"] + r["empatados"] + r["perdidos"] == 10
    # la serie termina con el Elo actual del modelo, en la fecha final de los datos
    assert d["serie_elo"][-1] == {
        "fecha": "2026-11-17",
        "elo": pytest.approx(registro.equipo("seleccion", "Colombia").elo),
    }
    assert len({p["fecha"] for p in d["serie_elo"]}) == len(d["serie_elo"])
    assert d["total_partidos"] > 600


def test_resultado_coherente_con_goles(cliente):
    for p in cliente.get("/historial/Argentina", params={"limite": 50}).json()["partidos"]:
        esperado = (
            "G"
            if p["goles_favor"] > p["goles_contra"]
            else "E"
            if p["goles_favor"] == p["goles_contra"]
            else "P"
        )
        assert p["resultado"] == esperado


def test_condicion_de_sede_en_selecciones(cliente):
    partidos = cliente.get("/historial/Qatar", params={"limite": 200}).json()["partidos"]
    assert {p["condicion"] for p in partidos} <= {"local", "visitante", "neutral"}
    # en el Mundial 2022 Catar jugó en casa
    mundial = [
        p for p in partidos if p["competicion"] == "Copa Mundial de la FIFA" and p["fecha"].startswith("2022")
    ]
    assert mundial and all(p["condicion"] == "local" for p in mundial)


def test_historial_club_deduce_el_tipo(cliente):
    d = cliente.get("/historial/ENG|Arsenal", params={"limite": 5}).json()
    assert d["equipo"]["tipo"] == "club"
    assert d["partidos"][0]["competicion"] == "Premier League"
    assert d["partidos"][0]["rival"]["bandera"] == "gb-eng"
    assert len(d["serie_elo"]) <= 401


def test_serie_elo_respeta_los_anios(cliente):
    corta = cliente.get("/historial/Spain", params={"anios": 2}).json()["serie_elo"]
    larga = cliente.get("/historial/Spain", params={"anios": 20}).json()["serie_elo"]
    assert corta[0]["fecha"] >= "2024-11-01"
    assert len(larga) > len(corta)


def test_historial_equipo_inexistente(cliente):
    assert cliente.get("/historial/Atlantis").status_code == 404
    assert cliente.get("/historial/Colombia", params={"limite": 0}).status_code == 422


def test_h2h(cliente):
    d = cliente.get("/h2h", params={"local": "Argentina", "visitante": "Brazil", "limite": 5}).json()
    r = d["resumen"]
    assert r["partidos"] > 100
    assert r["ganados_local"] + r["empates"] + r["ganados_visitante"] == r["partidos"]
    assert len(d["partidos"]) == 5
    assert all(p["rival"]["id"] == "Brazil" for p in d["partidos"])
    claves = {c["clave"]: c for c in d["comparacion"]}
    assert claves["elo"]["mejor"] == (
        "local" if claves["elo"]["local"] > claves["elo"]["visitante"] else "visitante"
    )
    gc = claves["gc"]
    if gc["local"] != gc["visitante"]:
        assert gc["mejor"] == ("local" if gc["local"] < gc["visitante"] else "visitante")
    assert len(d["forma_local"]) == 5


def test_h2h_simetrico(cliente):
    a = cliente.get("/h2h", params={"local": "ESP|Real Madrid", "visitante": "ESP|Barcelona"}).json()[
        "resumen"
    ]
    b = cliente.get("/h2h", params={"local": "ESP|Barcelona", "visitante": "ESP|Real Madrid"}).json()[
        "resumen"
    ]
    assert a["partidos"] == b["partidos"]
    assert a["ganados_local"] == b["ganados_visitante"]
    assert a["goles_local"] == b["goles_visitante"]


def test_h2h_sin_partidos_y_errores(cliente):
    d = cliente.get("/h2h", params={"local": "Tonga", "visitante": "Iceland"}).json()
    assert d["resumen"]["partidos"] == 0 and d["partidos"] == []
    assert cliente.get("/h2h", params={"local": "Spain", "visitante": "Spain"}).status_code == 422
    assert cliente.get("/h2h", params={"local": "Spain", "visitante": "Atlantis"}).status_code == 404
