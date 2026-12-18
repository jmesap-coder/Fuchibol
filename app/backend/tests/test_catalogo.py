from fuchibol_api import catalogo


def test_salud(cliente):
    r = cliente.get("/salud")
    assert r.status_code == 200
    d = r.json()
    assert d["estado"] == "ok"
    assert d["modelos"]["selecciones"]["datos_hasta"] == "2026-11-17"
    assert d["modelos"]["clubes"]["datos_hasta"] == "2026-09-03"
    assert d["modelos"]["selecciones"]["n_equipos"] > 200
    assert d["modelos"]["clubes"]["n_equipos"] > 1000


def test_equipos_selecciones_en_espanol_con_bandera(cliente):
    r = cliente.get("/equipos", params={"tipo": "seleccion", "q": "espa"})
    assert r.status_code == 200
    eq = r.json()["equipos"][0]
    assert eq["nombre"] == "España"
    assert eq["nombre_modelo"] == "Spain"
    assert eq["bandera"] == "es"
    assert eq["confederacion"] == "UEFA"
    assert eq["fifa"] is True


def test_busqueda_sin_tildes_y_por_nombre_en_ingles(cliente):
    por_es = cliente.get("/equipos", params={"tipo": "seleccion", "q": "japon"}).json()["equipos"]
    por_en = cliente.get("/equipos", params={"tipo": "seleccion", "q": "Japan"}).json()["equipos"]
    assert por_es[0]["id"] == por_en[0]["id"] == "Japan"


def test_equipos_clubes_con_liga_y_pais(cliente):
    r = cliente.get("/equipos", params={"tipo": "club", "q": "arsenal"})
    eqs = r.json()["equipos"]
    arsenal = next(e for e in eqs if e["id"] == "ENG|Arsenal")
    assert arsenal["liga"] == "E0"
    assert arsenal["liga_nombre"] == "Premier League"
    assert arsenal["pais"] == "Inglaterra"
    assert arsenal["bandera"] == "gb-eng"
    assert arsenal["activo"] is True


def test_filtro_por_liga_devuelve_solo_esa_liga(cliente):
    eqs = cliente.get("/equipos", params={"liga": "SP1", "limite": 100}).json()["equipos"]
    assert 15 <= len(eqs) <= 24
    assert {e["liga"] for e in eqs} == {"SP1"}
    assert [e["elo"] for e in eqs] == sorted((e["elo"] for e in eqs), reverse=True)


def test_solo_activos_excluye_historicas(cliente):
    activos = cliente.get("/equipos", params={"tipo": "seleccion", "q": "yugoslavia"}).json()
    todos = cliente.get(
        "/equipos", params={"tipo": "seleccion", "q": "yugoslavia", "solo_activos": False}
    ).json()
    assert activos["total"] == 0
    assert todos["total"] >= 1


def test_validacion_de_parametros(cliente):
    assert cliente.get("/equipos", params={"tipo": "otro"}).status_code == 422
    assert cliente.get("/equipos", params={"limite": 0}).status_code == 422


def test_ligas(cliente):
    ligas = cliente.get("/ligas").json()
    codigos = {l["codigo"] for l in ligas}
    assert {"E0", "SP1", "BRA", "ARG"} <= codigos
    e0 = next(l for l in ligas if l["codigo"] == "E0")
    assert e0["n_equipos"] == 20
    assert e0["region_nombre"] == "Europa"
    assert e0["datos_hasta"] == "2026-08-31"


def test_torneos_con_importancia_del_modelo(cliente):
    t = {x["codigo"]: x for x in cliente.get("/torneos").json()}
    assert t["FIFA World Cup"]["importancia"] == 5
    assert t["Copa América"]["importancia"] == 4
    assert t["Friendly"]["importancia"] == 0
    assert t["Friendly"]["nombre"] == "Amistoso"


def test_catalogo_todas_las_selecciones_fifa_activas_tienen_bandera(registro):
    sin_bandera = [
        f.id
        for f in registro.equipos
        if f.tipo == "seleccion" and f.confederacion and f.activo and not f.bandera
    ]
    # Zanzíbar juega torneos de la CAF pero no tiene código ISO de bandera
    assert sin_bandera == ["Zanzibar"]
    assert len([s for s in catalogo.SELECCIONES.values() if s.fifa]) >= 205


def test_filtro_por_pais_para_clubes(cliente):
    eqs = cliente.get("/equipos", params={"tipo": "club", "pais": "ESP", "q": "real", "limite": 50}).json()[
        "equipos"
    ]
    assert eqs and all(e["id"].startswith("ESP|") for e in eqs)
