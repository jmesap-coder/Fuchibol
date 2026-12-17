# Experimentos v2 (datos gratuitos adicionales)

Scripts exactos con los que se midió cada fuente nueva (ver la sección v2 de `REPORTE.md`).
Se ejecutaron sobre las variables del motor v1 (`results/F_v1.pkl` = `construir(cargar())` con el motor anterior,
sin `mkr_d`); los cachés intermedios van en `experimentos_v2/cache/` y no se incluyen.

Datos externos necesarios (no incluidos por tamaño):
- `data/transfermarkt/{games,game_lineups,player_valuations,players}.csv.gz`:
  https://github.com/dcaribou/transfermarkt-datasets (descarga directa en el README del repositorio; snapshot hasta 6-jul-2026).
- `data/EloRatings.csv`: https://github.com/xgabora/Club-Football-Match-Data-2000-2025 (ClubElo).

Orden: `tm_map.py` (mapeo de clubes) → `run_tm.py` (plantillas, once titular, calendario) → `mk_rating.py` (rating de
mercado y ClubElo) → `extra2.py` (rotación, goles del mercado) → `exp1.py`, `exp2.py`, `exp3.py` (selección 2010/14-2022)
→ `exp_test.py` (prueba final 2023-2026). Los logs están en `results/v2_*.log`.

Lo que sobrevivió (rating de mercado de partidos anteriores) está integrado en `clubes/features.py` (`RatingMercado`)
y no necesita ningún dato externo: sale de las cuotas que ya trae `Matches.csv`.
