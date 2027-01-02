# Modelo de predicción de partidos de clubes (Europa y Suramérica)

Mismo rigor que el modelo de selecciones (`modelo_elite/`), pero rehecho para ligas de clubes. Todo lo que aparece aquí fue ejecutado; los números salen de `results/`.

## Versión 4 (1 ene 2027): Suramérica

Solo cambia Suramérica; las otras 37 ligas dan exactamente los mismos pronósticos que la v3. `clubes_v3.joblib` sigue intacto y esta versión es `modelos/clubes_v4.joblib`. Sigue sin usar cuotas. Selección con 2015-2023 y prueba con jul 2023 – dic 2026. Tiros, tiros a puerta y córners vienen de ESPN.

| Competición | Partidos de prueba | Log-loss antes | Log-loss ahora | Acierto antes | Acierto ahora | z |
|---|---|---|---|---|---|---|
| BetPlay, frente a lo que traía la app (jun 2025 – dic 2026) | 670 | 1,0331 | 1,0160 | 45,4% | 49,0% | −3,3 |
| Brasileirão | 1.380 | 1,0155 | 1,0103 | 49,5% | 50,4% | −2,0 |
| Libertadores, Sudamericana y Recopa, con altura | 1.014 | 1,0104 | 0,9945 | | | −3,4 |
| Argentina con tiros (no entra) | 1.848 | 1,0639 | 1,0666 | 43,1% | 43,1% | +1,0 |

- **BetPlay:** pasa de su regresión propia a la general. La mayor parte de la mejora viene de ese cambio. Sumar los tiros, por sí solo, da −0,0038 en 1.519 partidos (z −1,4), así que su aporte en Colombia es probable, pero no está demostrado.
- **Argentina:** los tiros mejoraban en la selección y empeoraron en la prueba. Se queda como estaba.
- **Altura en copas:** cuenta lo que sube el visitante por encima de 1.500 m. ESPN ubica mal algunos estadios (Guayaquil en Quito, Sucre en Cochabamba) y se corrigieron a mano.
- **Sin mejora confirmada, no entran:** altura dentro de la liga, distancia de viaje, descanso contando copas, partidos acumulados y recalibración regional.
- **Mercado:** sigue siendo mejor en Argentina y Brasil, por unos 0,017 de log-loss.

Los experimentos están en `suramerica/` y el paso a la app, en `android/herramientas/suramerica.py`.

## Versión 3 (31 dic 2026): modelo SIN cuotas

**Pedido:** el modelo no debe usar cuotas de apuestas para predecir, ni siquiera las de partidos anteriores (el rating de mercado de v2). Las cuotas quedan solo como referencia para evaluar. Punto de partida: v1.

**Qué se volvió a medir contra v1** (selección 2014–2022; `results/v3_seleccion_sin_cuotas.csv`, `experimentos_v2/exp10.py`):

| Variable | Δ log-loss frente a v1 (partidos cubiertos) | ¿Entra? |
|---|---|---|
| Once titular de Transfermarkt (valor y rotación) | −0,0020 (p < 0,001; 14 ligas europeas) | No: no hay vía al teléfono (ESPN da los onces, pero no los valores, y el dataset terminó en julio de 2026) |
| Valor de la plantilla | −0,0005 (p = 0,04) | No: misma razón |
| Plus-minus por jugador | −0,0003 (p = 0,28) | No |
| Edad del once | 0,0000 | No |
| Rating por posición de ESPN (previo / con once) | +0,0005 / +0,0005 | No (empeora) |
| Rating por posición de Fantasy, Premier (previo / con once) | +0,0051 / +0,0031 | No (empeora) |
| **Ratings de tiros totales y córners** | **−0,0011 en todas las ligas** (2010–2022, p < 0,001) | **Sí** |

**v3 = v1 + ratings Poisson online de tiros totales y de córners** (clase `RatingConteo` en `clubes/features.py`, el mismo esquema que el de tiros a puerta). Ninguna variable usa cuotas. ESPN trae tiros totales y córners (`totalShots`, `wonCorners`), así que el teléfono puede mantenerlos al día.

**Prueba final 2023–2026** (28.679 partidos). Esta prueba ya se usó para evaluar v1 y v2, así que no es del todo virgen para v3. La decisión, sin embargo, se tomó solo con la selección.

| Modelo | Log-loss | Brier | Acierto | Acierto bal. | ECE |
|---|---|---|---|---|---|
| v1 (sin cuotas) | 1,0164 | 0,6091 | 48,9% | 42,2% | 0,005 |
| **v3 (sin cuotas)** | **1,0147** | **0,6081** | **49,3%** | **42,5%** | **0,004** |
| v2 (cuotas de partidos anteriores) | 1,0079 | 0,6033 | 49,9% | 43,2% | 0,003 |
| Bet365 (cuotas del propio partido) | 1,0025 | 0,5996 | 50,2% | 43,3% | 0,006 |

- v3 frente a v1: −0,0017 (IC 95% −0,0024 a −0,0010, p < 0,001). En Europa, −0,0019. En Suramérica no cambia, porque allí football-data no trae tiros ni córners. ESPN sí los tiene, así que es una mejora pendiente si se reentrena con esos datos.
- Alerta de empate: el umbral, fijado en 2010–17, es 0,29. Con ella, precisión de empates 30%, recall 26% y F1-macro 0,43.
- Sin cuotas no hay forma de acercarse más al mercado con datos gratuitos: lo que le falta al modelo es la información que las casas de apuestas reúnen cerca del partido.
- Auditoría (`results/v3_auditoria.json`): cambiar los tiros y córners de un partido no altera sus propias variables, solo las posteriores. Todo lo demás también se verificó.
- Casos de paridad para la app: `results/v3_paridad_200.csv` (variables y probabilidades de 200 partidos recientes de 22 ligas).
- Modelos guardados: `clubes.joblib` = `clubes_v3.joblib` (v3), `clubes_v2.joblib` y `clubes_v1.joblib`.

## Versión 2 (diciembre 2026): datos gratuitos adicionales

Objetivo: mejorar el modelo sin pagar por API-Football. Probé siete fuentes o variables nuevas con el mismo protocolo: selección en 2010–2022 (o 2014–2022 donde los datos empiezan en 2012), y una única evaluación en la prueba intocada de jul 2023 a sep 2026. Solo se quedó lo que mejoró de forma significativa en selección. Todo lo de esta sección fue ejecutado; los logs están en `results/v2_*`.

### Qué se probó

| Fuente / variable | Datos | Selección: Δ log-loss | ¿Se queda? |
|---|---|---|---|
| **Rating de mercado de partidos anteriores** (`mkr_d`) | Cuotas que ya trae `Matches.csv` | **−0,0080** (todas las ligas, p < 0,001) | **Sí** |
| Once titular: valor y rotación frente a la plantilla | Transfermarkt `game_lineups` + tasaciones (14 ligas, 2012–2026) | −0,0012 sobre el anterior, solo en partidos cubiertos | No (en la prueba no aporta, ver abajo) |
| Titulares habituales en el once | Transfermarkt | −0,0001 adicional | No |
| Valor de mercado de la plantilla | Transfermarkt `player_valuations` | −0,0005 sin el rating de mercado; +0,0001 con él | No |
| Calendario con copas y torneos europeos | Transfermarkt `games` | +0,0001 (empeora) | No |
| Goles totales implícitos en la cuota Over/Under | `Matches.csv` | −0,0001 (p = 0,09) | No |
| ClubElo (incluye copas y Europa) | `EloRatings.csv` del mismo repositorio | +0,0001 | No |
| xG (Understat) | — | No se pudo probar: la web bloquea descargas automáticas | — |

**Rating de mercado** (`clubes/features.py`, clase `RatingMercado`): es un Elo que, en lugar de moverse con el resultado, se mueve hacia lo que el mercado esperaba de cada partido ya jugado (P(local) + P(empate)/2 según las cuotas de cierre). Así resume información que el mercado conocía y los resultados no muestran: lesiones, fichajes, cambios de entrenador, rendimiento subyacente. Es causal: para cada partido se lee el rating y solo **después** se actualiza con sus cuotas. Las cuotas del propio partido nunca entran en sus variables (verificado en la auditoría). K = 200 se eligió en selección entre {20, 40, 80, 130, 200, 320}.

**Alineaciones gratuitas:** el dataset de Transfermarkt trae los onces titulares de 14 ligas europeas desde 2012. Con ellos construí el valor del once (tasaciones anteriores al partido) y la rotación frente a la plantilla habitual. En selección aportó −0,0012 en los partidos cubiertos, pero en la prueba final la ganancia fue −0,0003 (IC 95% −0,0013 a +0,0008, p = 0,62). El valor de mercado de un jugador es una medida pobre de su ausencia: el rating de mercado ya captura casi todo. Por eso no entra en el sistema. Esto también responde a la pregunta sobre pagar por API-Football: las alineaciones medidas solo por valor de mercado no bastan. Haría falta medir la calidad de cada jugador con datos de rendimiento.

### Prueba final intocada (jul 2023 – sep 2026, 28.679 partidos)

| Modelo | Log-loss | Brier | RPS | Acierto | Acierto bal. | ECE |
|---|---|---|---|---|---|---|
| Bet365 (cuotas del propio partido) | 1,0025 | 0,5996 | 0,2039 | 50,2% | 43,3% | 0,006 |
| **v2: multinomial + rating de mercado** | **1,0079** | **0,6033** | **0,2055** | **49,9%** | **43,2%** | **0,003** |
| v2 + once titular (no elegido) | 1,0078 | 0,6032 | 0,2055 | 49,9% | 43,2% | 0,002 |
| v1 (modelo anterior) | 1,0164 | 0,6091 | 0,2083 | 48,9% | 42,2% | 0,005 |

- v2 frente a v1: **−0,0085** (IC 95% −0,0099 a −0,0071, p < 0,001). Es la mayor mejora del proyecto, mayor que todas las variables del motor v1 juntas frente al Elo solo (−0,0044).
- **La brecha con Bet365 baja de 0,0139 a 0,0054** (IC 0,0041 a 0,0067): se cierra el 61%. El mercado sigue siendo mejor, porque conoce la información del día del partido.
- Mejora en todas las regiones: Europa −0,0077; Suramérica −0,0103 (p = 0,004). Por temporada: 1,0078 / 1,0073 / 1,0083 / 1,0126 (2026/27 son solo las primeras jornadas).
- Calibración (`results/v2_test_calibracion.csv`): cuando dice 16%, ocurre 16,1%; 34% → 34,0%; 54,5% → 54,1%; 74% → 75%. Empates: 28,4% → 29,1%; 31% → 31,6%.
- Empates (`results/v2_test_empate.csv`): el umbral de la alerta, reelegido en 2010–17 con el modelo v2, sigue en 0,285. Con la alerta: precisión 30%, recall 33%, F1 31,5%, F1-macro 0,44 (v1: 0,43).
- Con cuotas del propio partido: mezclar mercado y modelo v2 (pesos ajustados en selección) da 1,00202 en la prueba, igual que el mercado afinado (1,00203). Se mantiene la opción de cuotas tal como estaba.

### Intento posterior: rating por jugador (diciembre 2026)

Probé si medir el rendimiento de cada jugador mejora el modelo v2. Datos: Transfermarkt, 80.500 partidos de 2012–2026 (liga, copas y Europa) con onces, cambios, expulsiones y minuto de cada gol (`game_events`). Las dos variantes son causales y se midieron en la selección 2014–2022 (`experimentos_v2/jugadores*.py`, `exp4.py`, `exp5.py`, logs `results/v2_exp4_*` y `v2_exp5_*`):

1. **Plus-minus ajustado online:** cada partido se parte en tramos con los mismos 22 jugadores en cancha. El rating de cada jugador aprende la diferencia de goles de su equipo mientras está en cancha, descontando a compañeros y rivales. Probé 5 combinaciones de tasa de aprendizaje y encogimiento.
2. **Rating de mercado por jugador:** el rating de mercado de v2, pero repartido entre los 11 titulares de cada partido con cuotas. Si el mercado valora menos a un equipo cuando falta un jugador, ese jugador queda valorado.

Con cada rating construí la fuerza del once titular, la del once habitual (los 11 que más jugaron en los 10 partidos anteriores) y las bajas (once titular menos once habitual).

**Resultado:** ninguna variante mejora al v2. La mejor ("bajas" con el rating de mercado por jugador) da −0,0002 en los partidos cubiertos (IC 95% −0,0006 a +0,0002, p = 0,36). Varias empeoran un poco. Como nada pasó la selección, la prueba final no se tocó y el sistema sigue igual.

Por qué no funciona: con 80 mil partidos y goles tan escasos, el rating de cada jugador es muy ruidoso. Además, el rating de mercado del equipo ya recoge casi todo lo que se sabe de la plantilla. Lo que le falta al modelo frente a las casas de apuestas es información del día (once confirmado, estado físico), y esa información no puede aprenderse bien desde datos históricos gratuitos. Para que los jugadores aporten harían falta métricas por jugador más ricas que los goles, como xG, xA o acciones por partido. Ninguna fuente gratuita accesible desde aquí las trae para tantas ligas y temporadas.

### Intento posterior 2: rating individual por posición (ESPN + Fantasy Premier League) y edad

Después probé un rating basado en lo que hace cada jugador, según su posición (`experimentos_v2/espn_*.py`, `fpl.py`, `edad_xi.py`, `exp6`–`exp9`):

- **ESPN** (API pública del sitio, 15 ligas descargadas desde 2012; usada también por la app). Por jugador trae tiros, tiros al arco, goles, asistencias, faltas, atajadas y tiros recibidos. No trae quites ni pases: vienen en cero, y la API detallada exigiría unas 25 consultas por partido. Rating por posición, por 90 minutos, con decaimiento y encogimiento hacia la media de la posición:
  - delanteros y medios: tiros al arco y asistencias;
  - defensas: tiros al arco que recibe el equipo con él en cancha, descontando la fuerza ofensiva del rival;
  - arqueros: porcentaje de atajadas sobre la media.
- **Fantasy Premier League** (histórico de vaastav/Fantasy-Premier-League, 2016–2026, solo Premier). Por posición: amenaza ofensiva (delanteros), creatividad (medios) y puntos de bonificación, que suman quites, despejes e intercepciones (defensas y arqueros).
- **Edad media del once** (fechas de nacimiento de Transfermarkt).
- **Tiros al arco por equipo** de ESPN para las ligas en las que football-data no los publica (Argentina, Brasil, México, Rumania).

Con cada rating calculé el pronóstico previo (once habitual: los 11 que más jugaron en los 10 partidos anteriores) y el pronóstico con el once confirmado (fuerza del once y bajas frente al habitual).

| Prueba (selección, Δ log-loss frente a v2) | Partidos | Δ | IC 95% |
|---|---|---|---|
| ESPN, pronóstico previo | 15.913 | +0,0009 | +0,0004 a +0,0015 |
| ESPN, con once confirmado | 15.913 | +0,0008 | +0,0003 a +0,0015 |
| ESPN, previo + bajas | 15.913 | +0,0013 | +0,0006 a +0,0021 |
| Fantasy, con once confirmado (Premier) | 2.210 | +0,0025 | −0,0009 a +0,0059 |
| Fantasy, previo + bajas (Premier) | 2.210 | +0,0072 | +0,0022 a +0,0128 |
| Edad media del once | 32.121 | −0,0001 | −0,0006 a +0,0003 |
| Tiros al arco de ESPN en ARG, BRA, MEX, ROU | 12.439 | −0,0001 | −0,0005 a +0,0002 |

Ninguna variante mejora. Las de jugadores empeoran: añaden ruido. Los ratings por jugador son coherentes (la suma del once se correlaciona 0,44 con la diferencia de goles), pero se correlacionan 0,9 con el rating de mercado del equipo, que predice mejor (0,48). Las "bajas" no tienen relación medible con el resultado una vez descontado el modelo (|r| < 0,012). Como nada pasó la selección, la prueba final no se tocó y el sistema sigue siendo v2.

### Qué cambia en el uso

- Nada en la forma de llamar al sistema. `predecir` usa el rating de mercado que el equipo tenía tras su último partido con cuotas. `actualizar` lo sigue actualizando con las cuotas de los CSV de football-data, que ya las traen.
- Si un CSV nuevo viene sin cuotas, el rating de mercado se queda congelado en el último valor conocido (las demás variables siguen actualizándose).
- El modelo anterior se conserva como `modelos/clubes_v1.joblib`.
- Reproducir v2: `scripts/v2_seleccion_y_prueba.py` → `entrenar_final.py` → `fase7_auditoria.py` (ahora también comprueba que las cuotas del propio partido no influyen en sus variables). Los experimentos con datos externos están en `experimentos_v2/`.

## Resumen (versión 1)

- **Datos:** 238.854 partidos de 38 ligas (2000 – 3 sep 2026), con cuotas de Bet365 en el 99%. Europa completa hasta septiembre de 2026; **Argentina y Brasil solo hasta diciembre de 2024** (la fuente no tiene más). No hay Colombia, Libertadores ni Champions en la fuente.
- **Modelo final:** logística multinomial sobre un motor de ratings causal (Elo con localía por liga, ratings ofensivo/defensivo de goles y de **tiros a puerta**, pi-ratings, forma ajustada por rival, contexto de liga), más Poisson + Dixon-Coles para los marcadores exactos.
- **Prueba final intocada (jul 2023 – sep 2026, 28.679 partidos):** log-loss **1,0164**, Brier 0,609, acierto 48,9%, calibración casi perfecta (ECE 0,005).
  - Mejora significativa sobre el Elo solo (−0,0044, p < 0,001), sobre las frecuencias por liga (−0,059) y sobre tu enfoque anterior (Random Forest) aplicado a clubes (−0,025, p < 0,001).
  - **No supera a las casas de apuestas:** Bet365 logra log-loss 1,0026 y 50,2% de acierto. Mezclar el modelo con las cuotas no aporta nada: el peso óptimo del modelo es 0.
- LightGBM, el modelo ordinal, Dixon-Coles y los ensambles empatan con la logística (diferencias ≤ 0,0004, no significativas o irrelevantes). Me quedo con el más simple.
- **Empates:** bien calibrados, pero casi nunca son el resultado más probable (P(empate) máxima ≈ 0,38). La "alerta de empate" (umbral 0,285, fijado en validación) sube el recall de empates de 0,1% a 32% con precisión del 30%.

## Fase 1. Diagnóstico

### 1.1 Qué se puede reutilizar del modelo de selecciones

Tu proyecto anterior era de selecciones nacionales: sus datos y variables (Mundial, confederación, amistosos) no aplican a clubes. Lo que sí se trasladó es la metodología que funcionó: motor de variables causal, validación walk-forward, log-loss como métrica principal, benchmarks y auditoría de fugas. También traslado tus errores de entonces como cosas a evitar: h2h con el propio resultado, split aleatorio, `class_weight='balanced'` y RF con `min_samples_leaf=2`. Para medir lo que costaban, hay un modelo "estilo v4" en la prueba final.

### 1.2 Fuente de datos

- football-data.co.uk está bloqueado en mi entorno. Usé su espejo en GitHub [xgabora/Club-Football-Match-Data-2000-2025](https://github.com/xgabora/Club-Football-Match-Data-2000-2025), que trae los mismos resultados y cuotas de football-data.
- Cobertura por liga en `results/fase1_ligas.csv`. Las 22 ligas europeas "clásicas" tienen datos desde 2000. Las 16 "extra" (ARG, BRA, MEX, USA, JAP, CHN y 10 europeas menores) arrancan en 2012 y terminan en dic 2024.
- **Tiros a puerta:** completos en Inglaterra (4 divisiones), Escocia (1.ª), Alemania, Francia, Italia y España (1.ª), y parciales desde ~2017 en otras. No hay en ninguna liga extra, tampoco en Argentina y Brasil.
- **Limpieza:** 4 partidos sin resultado eliminados, 0 duplicados. Los equipos se identifican por país + nombre, porque hay nombres repetidos entre países (Rangers, Arsenal...).
- **Columnas precalculadas del dataset** (`Form3Home`, `HomeElo`): `Form3` es causal (coincide en el 99,3% con los 3 partidos anteriores), pero no las uso. Calculo todo con mi propio motor para tener control total. `HomeElo` (ClubElo) no existe para las ligas extra.
- **Localía:** la victoria local en Europa bajó de 47,7% (2000) a 43–44% (2015–2026), con un mínimo de 41,3% en 2020/21 (estadios vacíos por COVID). Por eso la ventaja de localía se aprende online por liga y no es una constante.
- **Empates:** 26,5% global, con mucha variación entre ligas: 30–32% en Italia B, Francia 2, España 2 y Argentina, y 22–23% en Escocia 3–4.

## Fase 2. Metodologías: qué se probó y por qué

| Enfoque | ¿Se implementó? | Razón |
|---|---|---|
| Elo (localía por liga, margen de goles, regresión entre temporadas, ascensos/descensos) | Sí: variable y benchmark | El mejor resumen individual de fuerza |
| Ratings Poisson online de goles (ataque/defensa) | Sí | Equivalente dinámico de Dixon-Coles con decaimiento, causal por construcción |
| Ratings Poisson online de **tiros a puerta** | Sí | Menos ruido que los goles; detecta equipos con suerte. Aporta −0,0014 de log-loss (p < 0,001) |
| Pi-ratings (Constantinou y Fenton, 2013) | Sí | Rating separado de local y de visitante, diseñado para fútbol de clubes |
| Logística multinomial | Sí (final) | Con 200 mil partidos y señal débil, un modelo lineal bien especificado es difícil de batir y sale calibrado |
| Logit ordinal | Sí | Estructura natural de las 3 clases. Empata con la multinomial |
| Poisson + Dixon-Coles | Sí (marcadores) | Da marcadores exactos y goles esperados |
| LightGBM | Sí | Para buscar no linealidades. No encontró ninguna que importe |
| Ensambles (log-lineal con pesos optimizados) | Sí | Ganan ≤ 0,0003: no compensan la complejidad |
| Random Forest estilo v4 | Sí, como referencia | Para medir tu enfoque anterior en clubes |
| LSTM/GRU | No | Los ratings online ya son un resumen secuencial óptimo de la historia. Una RNN tendría que reaprenderlos con mucho menos sesgo inductivo. La convergencia de 6 familias distintas en el mismo log-loss indica que el techo es la información disponible, no el algoritmo |
| Bayesiano jerárquico completo (MCMC) | No | Los ratings online son una aproximación de filtro (tipo Kalman) a un modelo dinámico jerárquico. Un MCMC sobre 239 mil partidos no aportaría precisión y sería mucho más lento |
| Cuotas como variable | No (solo benchmark) | El modelo debe ser independiente del mercado. Se usan para comparar y como opción en la predicción |

## Fase 3. Ingeniería de variables (`clubes/features.py`)

Un único recorrido cronológico. Para cada partido se **leen** las variables (solo pasado) y **después** se actualiza el estado con el resultado. Un equipo juega como mucho un partido por día, así que el orden dentro del día no permite fugas.

| Grupo | Variables | Detalle |
|---|---|---|
| Elo | `elo_d`, `abs_elo_d` | K=14 con multiplicador log(1+margen). Localía aprendida por liga. Regresión del 10% a la media de la liga al empezar temporada. Recién llegados: media de la liga − 120. Ascendido −80 / descendido +80 |
| Goles | `log_lam`, `lam_tot`, `abs_log_lam` | Goles esperados de local y visitante con ratings Poisson online y media y localía por liga |
| Tiros a puerta | `log_sot`, `sot_ok` | Lo mismo con tiros a puerta. Faltante → 0 más indicador de disponibilidad |
| Pi-ratings | `pi_gd` | Diferencia de goles esperada |
| Forma | `forma_d`, `gd5_d`, `ppg_d` | Forma = EWMA de (puntos reales − esperados por Elo), es decir, ajustada por rival |
| Empates | `drawr`, `lg_draw`, `abs_elo_d`, `abs_log_lam`, `lam_tot` | Tasa de empates reciente del equipo y de la liga. Equipos parejos y partidos de pocos goles empatan más |
| Calendario | `rest_d`, `n30_d` | Días de descanso y partidos en 30 días (**solo partidos de liga**: el dataset no tiene copas ni torneos europeos) |
| Contexto | `lg_home`, `lg_goles`, `nivel`, `inicio_temp`, `asc_d`, `sam` | Localía y goles recientes de la liga, división, primeras jornadas, ascendido/descendido |
| H2H | `h2h_gd` | Diferencia de goles de los últimos 6 cruces (5 años), estrictamente anteriores |

Hiperparámetros del motor ajustados en 2 rondas (`scripts/fase3_tuning_motor.py`, `results/fase3_tuning*.log`), solo con temporadas ≤ 2019/20. Las mejoras fueron pequeñas (≈0,0005 en total): el motor es robusto a sus parámetros.

## Fase 4. Backtesting walk-forward (selección: 2010/11 – 2022/23)

Para cada temporada T (julio T – junio T+1) se entrena con todos los partidos anteriores al 1 de julio de T (desde 2004, con peso temporal de vida media 6 años) y se predice la temporada completa. Solo entran partidos en los que ambos equipos tienen ≥ 10 partidos previos y la liga ≥ 300. Son 13 temporadas y unos 200 mil partidos fuera de muestra (`results/fase5_metricas.csv`).

| Modelo | Log-loss | Brier | Acierto | ECE |
|---|---|---|---|---|
| Ensamble multinomial + DC + LightGBM | 1,0180 | 0,6102 | 49,1% | 0,001 |
| **Multinomial (todas las variables)** | **1,0185** | **0,6105** | **49,1%** | 0,004 |
| Poisson + Dixon-Coles | 1,0187 | 0,6106 | 49,0% | 0,003 |
| LightGBM (7 hojas, lento) | 1,0189 | 0,6107 | 49,0% | 0,004 |
| Logit ordinal | 1,0193 | 0,6110 | 49,1% | 0,003 |
| Multinomial sin tiros a puerta | 1,0197 | 0,6114 | 49,0% | 0,005 |
| LightGBM (15 hojas) | 1,0199 | 0,6113 | 49,0% | 0,005 |
| Elo solo (ordinal) | 1,0227 | 0,6133 | 48,8% | 0,003 |
| Frecuencias por liga | 1,0933 | 0,6486 | 44,2% | 0,007 |

Comparaciones pareadas (2018–22, periodo no usado para fijar pesos; `results/fase5_comparaciones.csv`):
- Multinomial vs Elo: −0,0047 (IC 95% −0,0055 a −0,0039).
- Con tiros vs sin tiros: −0,0014 (p < 0,001).
- LightGBM vs multinomial: +0,0003 (p = 0,26).
- Ensamble con LightGBM vs sin él: −0,0002 (significativo, pero irrelevante en la práctica).

## Fase 5. Selección, empates y mercado

**Arquitectura elegida:** multinomial con todas las variables para el 1X2, y Poisson + Dixon-Coles para los marcadores. La matriz de marcadores se reescala para que sus sumas por resultado coincidan exactamente con el 1X2 final. El ensamble con LightGBM gana 0,0003 de log-loss (≈0,03%) a cambio de triplicar la complejidad, y el encargo pedía no añadir complejidad que no rinde.

**Empates** (`results/fase5_calibracion_empate.csv`, `fase5_regla_empate.csv`):
- Calibración: cuando el modelo dice 18%, ocurre 18,0%; cuando dice 29%, ocurre 28,9%; cuando dice 33%, ocurre 32,7%.
- El problema no es de calibración sino estructural: P(empate) casi nunca pasa de 0,35, mientras que el favorito suele superar 0,40. Esto también le pasa al mercado (recall de empates 0,3%).
- No se alteran las probabilidades. Se ofrece una regla de decisión aparte, la **alerta de empate**: predecir empate si P(empate) ≥ 0,285, con el umbral elegido en 2010–17 maximizando el F1-macro.
- Tu enfoque de `class_weight='balanced'` también sube el recall de empates, pero a costa de descalibrar: en la prueba final el RF estilo v4 empeora el log-loss en +0,025.

**Mercado** (`results/fase5_empate_mercado.json`, `fase5_por_liga.csv`):
- Bet365 es mejor que el modelo en todas las ligas. La brecha mediana por liga es de 0,013. Es mínima en Turquía, Italia B, España 2 y Alemania 2 (0,001–0,005) y máxima en ligas con pocos datos y sin tiros (China 0,06, Finlandia 0,04, Rumania y Suecia 0,03).
- En la mezcla óptima mercado + modelo el peso del modelo es 0. Lo único que mejora las cuotas es "afinarlas" con una potencia de 1,07, que corrige el sesgo favorito-sorpresa. Ganancia: −0,0005.
- **Conclusión:** el mercado ya incorpora todo lo que el modelo sabe, más información que no está en los datos (lesiones, alineaciones, fichajes, motivación). Con estos datos **no hay ventaja para apostar**. La función de predicción acepta cuotas opcionales y entonces usa el mercado afinado.

## Fase 6. Prueba final intocada (jul 2023 – sep 2026)

Nada de lo anterior usó estos partidos. Cada temporada se predice con un modelo reentrenado solo con el pasado, igual que se usaría en producción (`results/fase6_*`).

| Modelo | n | Log-loss | Brier | RPS | Acierto | Acierto bal. | ECE | F1 empate |
|---|---|---|---|---|---|---|---|---|
| Mercado (Bet365) | 28.679 | 1,0026 | 0,5997 | 0,2039 | 50,2% | 43,3% | 0,006 | 0,005 |
| Ensamble con LightGBM | 28.679 | 1,0161 | 0,6090 | 0,2082 | 49,0% | 42,2% | 0,003 | 0,001 |
| **Modelo final** | 28.679 | **1,0164** | **0,6091** | **0,2083** | **48,9%** | **42,2%** | **0,005** | 0,002 |
| Poisson + Dixon-Coles | 28.679 | 1,0167 | 0,6094 | 0,2084 | 49,0% | 42,3% | 0,003 | 0,000 |
| Elo solo | 28.679 | 1,0208 | 0,6121 | 0,2096 | 48,8% | 42,0% | 0,005 | 0,000 |
| Estilo v4 (RF balanced) | 28.679 | 1,0411 | 0,6257 | 0,2142 | 45,6% | 42,4% | 0,014 | 0,225 |
| Frecuencias por liga | 28.679 | 1,0752 | 0,6506 | 0,2282 | 43,5% | 33,3% | 0,008 | 0 |
| Siempre local | 28.679 | — | 1,1292 | — | 43,5% | 33,3% | — | 0 |

Por región: Europa (25.542 partidos) log-loss 1,0139 frente a 1,0013 del mercado. Suramérica (ARG + BRA, jul 2023 – dic 2024, 1.221 partidos) log-loss 1,0482 frente a 1,0314 del mercado, con calibración peor (ECE 0,019): menos historial, sin tiros y ligas más parejas.

Por temporada, el log-loss del modelo es estable: 1,0174 / 1,0147 / 1,0168 / 1,0144. No se degrada con el tiempo.

Calibración global (`fase6_test_calibracion.csv`): cuando dice 16%, ocurre 16,5%; 34% → 34,2%; 54,5% → 53,4%; 74% → 75%.

Matriz de confusión (argmax y alerta de empate):

| | pred L | pred E | pred V | | pred L | pred E | pred V |
|---|---|---|---|---|---|---|---|
| real L | 10.068 | 7 | 2.412 | | 7.697 | 3.148 | 1.642 |
| real E | 5.243 | 8 | 2.313 | | 3.487 | **2.419** | 1.658 |
| real V | 4.662 | 6 | 3.960 | | 3.056 | 2.515 | 3.057 |

Con la alerta de empate: precisión de empates 30%, recall 32%, F1 31%, F1-macro 0,43 (antes 0,36). El acierto global baja de 48,9% a 45,9%. Es un compromiso que eliges tú según el uso.

Comparaciones pareadas en la prueba (`fase6_test_comparaciones.csv`):

| A vs B | Δ log-loss | IC 95% | p |
|---|---|---|---|
| Final vs Elo solo | −0,0044 | [−0,0056, −0,0033] | < 0,001 |
| Final vs estilo v4 | −0,0247 | [−0,0275, −0,0220] | < 0,001 |
| Final vs Dixon-Coles | −0,0004 | [−0,0009, 0,0001] | 0,14 |
| Ensamble vs final | −0,0003 | [−0,0006, 0,0000] | 0,10 |
| Final vs mercado | +0,0139 | [0,0121, 0,0156] | < 0,001 |

## Fase 7. Auditoría (`results/fase7_auditoria.json`)

- **Causalidad:** las variables calculadas con los datos truncados en 2010 y en 2019 son idénticas a las calculadas con todo el histórico. Ningún dato futuro entra en el pasado.
- **Resultado propio:** cambiar el marcador de un partido (a 9-0) no cambia sus propias variables ni las anteriores, y sí cambia las posteriores.
- **Reproducibilidad:** motor, multinomial y LightGBM producen resultados idénticos al repetirlos (semilla 42). Las probabilidades suman 1 (error < 1e−15).
- **Separación:** prueba = 1 jul 2023 – 3 sep 2026. Hiperparámetros, pesos, umbral de empate y potencia de mercado se fijaron con datos anteriores.
- **Sistema guardado:** carga, predice de forma determinista y sus probabilidades suman 1.

## Uso (`clubes/sistema.py`)

```python
from clubes.sistema import Sistema
s = Sistema.cargar('modelos/clubes.joblib')
s.predecir('Arsenal', 'Chelsea', liga='E0')
# -> p_local, p_empate, p_visitante, resultado_mas_probable, goles_esperados,
#    5 marcadores más probables, alerta_empate, Elo, avisos
s.predecir('Arsenal', 'Chelsea', liga='E0', cuotas=(1.75, 3.9, 4.6))   # usa el mercado afinado
s.actualizar(['E0.csv', 'BRA.csv'])   # CSV de football-data.co.uk (formato principal o "new")
s.guardar('modelos/clubes.joblib')
```

- Si un nombre no existe, la función sugiere los más parecidos (p. ej. "Flamengo" → "Flamengo RJ").
- `actualizar` acepta los CSV tal cual se descargan de football-data.co.uk, elimina duplicados, avisa de equipos sin historial (ascendidos o nombres mal escritos), reconstruye el motor (≈30 s) y reentrena.
- Reproducir todo: `scripts/fase1_diagnostico.py` → `fase3_tuning_motor.py` → `fase4_candidatos.py` → `fase5_seleccion.py` → `fase5b_empates_mercado.py` → `fase6_prueba_final.py` → `entrenar_final.py` → `fase7_auditoria.py`.

## Limitaciones

1. **Suramérica desactualizada:** ARG y BRA terminan en dic 2024. Para predecir partidos actuales hay que descargar `https://www.football-data.co.uk/new/ARG.csv` y `BRA.csv` y pasarlos a `actualizar`. Europa termina el 3 sep 2026 (también conviene actualizar).
2. **Faltan ligas:** Colombia, Chile, Uruguay, Libertadores, Sudamericana, Champions y copas nacionales no están en la fuente. Sin copas, los días de descanso solo cuentan partidos de liga y no hay forma de comparar la fuerza entre países.
3. **Solo partidos de liga:** el sistema no sirve tal cual para partidos entre ligas (p. ej. Champions o Libertadores), porque cada país tiene su propia escala de Elo.
4. **Sin información de plantilla:** lesiones, alineaciones, fichajes y cambios de entrenador no están en los datos. Esa es la mayor parte de la brecha con el mercado.
5. **El empate sigue siendo difícil de "acertar":** el modelo sabe cuándo es más probable, pero rara vez es lo más probable. Es una propiedad del fútbol, no un fallo del modelo (al mercado le pasa igual).
