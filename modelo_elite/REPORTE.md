# Modelo de élite para predicción de partidos de selecciones

Proyecto rehecho desde cero. Datos: [martj42/international_results](https://github.com/martj42/international_results) (50.093 partidos, 1872 – 17 nov 2026). Todo lo que aparece aquí fue ejecutado; los números salen de `results/`.

## Versión 2 (diciembre 2026): valor de mercado de las plantillas

Objetivo: mejorar el modelo con datos gratuitos, antes de pagar por una API. Fuente: [dcaribou/transfermarkt-datasets](https://github.com/dcaribou/transfermarkt-datasets) (656.000 tasaciones de 41.500 jugadores, 2004 – 6 jul 2026). Todo fue ejecutado (`scripts/v2_valor_mercado.py`, `results/v2_valor_mercado.csv`).

**Variable nueva** (`futbol/valor_mercado.py`): el día 1 de cada mes se suma el valor de los 23 jugadores más caros de cada nacionalidad. Para cada jugador se usa su última tasación con fecha **anterior** a ese día y de menos de 12 meses (así se excluyen retirados). Cada partido usa la instantánea de su mes, que solo contiene tasaciones anteriores. El modelo recibe el logaritmo del valor de cada selección y un indicador de disponibilidad (cuando hay menos de 11 jugadores tasados, se imputa y el indicador vale 0). Hay datos para el 65–68% de los partidos desde 2014. Faltan sobre todo selecciones pequeñas, cuyos jugadores juegan en ligas que Transfermarkt no cubre en este dataset.

| Conjunto | Modelo | n | Log-loss | Brier | RPS | Acierto | ECE |
|---|---|---|---|---|---|---|---|
| Validación 2014–21 | v1 | 7.122 | 0,8630 | 0,5069 | 0,1682 | 60,4% | 0,005 |
| Validación 2014–21 | **v2 (+ valor de plantilla)** | 7.122 | **0,8609** | **0,5057** | **0,1676** | **60,8%** | 0,007 |
| Prueba 2022–26 | v1 | 5.210 | 0,8575 | 0,5032 | 0,1674 | 61,2% | 0,008 |
| Prueba 2022–26 | **v2** | 5.210 | **0,8544** | **0,5014** | **0,1666** | 61,2% | 0,011 |
| Prueba, solo oficiales | v1 | 3.862 | 0,8479 | 0,4967 | 0,1661 | 61,9% | 0,010 |
| Prueba, solo oficiales | **v2** | 3.862 | **0,8457** | **0,4952** | **0,1654** | 61,9% | 0,012 |

- La decisión se tomó en validación: −0,0020 de log-loss (IC 95% −0,0032 a −0,0009, p < 0,001).
- En la prueba intocada se confirma: **−0,0031** (IC −0,0045 a −0,0014, p < 0,001). En partidos oficiales: −0,0022 (p = 0,01).
- Mundial 2026 (104 partidos): acierto 66,3% → 68,3%, log-loss 0,820 → 0,816. Mundial 2022: 51,6% → 53,1%.
- La calibración empeora un poco (ECE 0,008 → 0,011), pero sigue siendo buena, y log-loss y Brier, que ya penalizan la mala calibración, mejoran.
- **Limitación:** las tasaciones terminan el 6 jul 2026. Para predicciones posteriores se usan las últimas disponibles (con menos de 12 meses). Si el dataset se actualiza, basta con recalcular `data/valor_selecciones.csv` con `scripts/v2_valor_mercado.py`. El sistema guardado ya trae la tabla, así que no necesita los archivos de Transfermarkt para predecir.
- La nacionalidad es la de Transfermarkt hoy (`country_of_citizenship`), no la de cada fecha. Los cambios de selección son raros, pero es una pequeña fuente de error.
- El modelo anterior se conserva como `modelos/predictor_v1.joblib`. La forma de usar `Predictor` no cambia.

## Resumen (versión 1)

- **Tu v4 tenía fuga de datos** (head-to-head con el propio resultado y split aleatorio). Su 80% en Qatar 2022 baja a 48% con validación honesta.
- **Modelo final:** logística multinomial regularizada sobre un motor de variables causal (Elo con localía y margen de goles, ratings ofensivo/defensivo online, forma ajustada por rival, confederación, experiencia), más Poisson + Dixon-Coles para marcadores exactos.
- **Prueba final intocada 2022–2026 (5.210 partidos):** 61,2% de acierto, log-loss 0,857, Brier 0,503, calibración casi perfecta (ECE 0,008). Mejora significativa sobre el Elo solo (p < 0,001) y sobre tu RF v4 (log-loss 0,907, p < 0,001).
- LightGBM, redes, Extra Trees y ensambles empataron con el modelo lineal: no aportan con estos datos, así que me quedo con el más simple.
- El empate está bien calibrado (cuando dice 33%, ocurre ~33%), pero casi nunca es el resultado más probable. Por eso hay una "alerta de empate" opcional que sube el recall de empates de 3% a 41%.

## Fase 1. Diagnóstico de la v4 (Random Forest y Red Neuronal)

Reproduje tus features en `futbol/legacy.py` (misma lógica que `calcular_elo_dinamico`, `get_team_stats` y `head_to_head`) y medí cada problema. Los números están en `results/fase1_v4.json`.

### 1.1 Fuga de datos (el problema principal)

| Problema | Dónde | Efecto medido |
|---|---|---|
| `head_to_head()` no filtra por fecha | celda 6 (entrenamiento) y backtest 2026 (`construir_features(..., df_hist_full, ...)`) | El h2h de cada partido incluye **su propio resultado** y partidos futuros. Era la 2.ª variable más importante del RF. |
| `train_test_split` aleatorio | celda 7 | Partidos de 2022–2026 en entrenamiento; los 64 partidos de Qatar 2022 se usan para entrenar **y** para "backtesting". |
| `StandardScaler` ajustado antes del split | celda 7 | Fuga menor (irrelevante en RF, real en la red). |

Con tu esquema exacto (split aleatorio + h2h con fuga) obtengo **78% en Qatar 2022** (tu notebook: 79,7%). Con h2h limpio pero split aleatorio, 81%: el modelo simplemente recuerda esos partidos (log-loss de entrenamiento 0,32 contra 0,84 fuera de muestra). Entrenando solo con partidos anteriores al torneo, el mismo RF baja a 48%.

### 1.2 Otros problemas metodológicos

- **Elo**: K=32 fijo para todo (amistoso = final de Mundial), sin ventaja de localía, sin margen de goles. El modelo tiene que "re-aprender" la localía con `neutral`.
- **Muestra de entrenamiento**: solo 6.936 partidos (torneos élite desde 2010) cuando hay ~35.000 partidos útiles desde 1985 (ambos equipos con 10+ partidos previos). Pocas muestras para una red de 128.000 parámetros.
- **Pesos por torneo** (Mundial ×5, con remuestreo con reemplazo en la red): pocos partidos repetidos muchas veces = sobreajuste a esos partidos.
- **`class_weight='balanced'` + pesos de empate ×1,2**: obliga al modelo a predecir más empates a costa de **probabilidades descalibradas**. En la red el log-loss fuera de muestra se dispara (ver Fase 5).
- **RF con `min_samples_leaf=2`**: memoriza (log-loss train 0,32 / test 0,84).
- **Métrica**: se optimiza y reporta accuracy. Para una app de probabilidades importan log-loss, Brier y calibración.
- **Asimetría local/visitante**: en cancha neutral el "local" es solo el orden en la lista, pero el modelo da probabilidades distintas a A–B y B–A. `experiencia_mundial` solo existe para el local.
- **h2h por defecto 2,5** cuando no hay enfrentamientos (valor arbitrario que el árbol puede usar como señal) y solo cuenta victorias del local.
- **Simulación determinista**: el empate de eliminatoria se resuelve con Elo y cada partido con argmax; no hay Monte Carlo, así que no da probabilidades de campeón.
- **Fase del torneo**: `tipo_torneo_copa_mundo` vale 1 siempre en predicción, y en entrenamiento solo distingue Mundial/no Mundial.

### 1.3 ¿Qué variables de la v4 aportan?

Importancia por permutación (cuánto empeora el log-loss al barajar la variable) en validación temporal 2018–2021 (`results/fase1_importancia_v4.csv`):

- Aporta de verdad: `diferencia_elo` (más de la mitad de toda la señal), los Elo individuales, goles recibidos recientes y forma ponderada.
- Aportan ≈0 o empeoran: rachas, `victorias_ultimos_5`, `empates_ultimos_5`, `goles_favor_vs_contra_local`, `elo_promedio`, `promedio_goles_ultimos_5_local`.
- Redundantes (correlación > 0,85): `forma_ponderada` con `victorias_5` y `victorias_10`; goles recibidos en 5 y 10 partidos.
- La importancia "MDI" del RF (la que mostraba tu notebook) sobrevalora variables continuas con muchos cortes posibles (p.ej. `goles_favor_vs_contra`), por eso no sirve para seleccionar variables.

## Fase 2. Metodologías evaluadas y por qué

| Enfoque | ¿Se implementó? | Razón |
|---|---|---|
| Elo (estilo eloratings: K por torneo, margen de goles, localía) | Sí, como variable y como benchmark | Es el mejor resumen individual de fuerza para selecciones; K y localía calibrados en validación. |
| Ratings ofensivo/defensivo online (Poisson dinámico) | Sí, como variables `xg_h`, `xg_a` | Equivalente online de un Dixon-Coles con decaimiento temporal; causal por construcción y barato. |
| Logística multinomial regularizada | Sí | Con ~35k partidos y señal débil, un modelo lineal bien regularizado suele ser difícil de batir y está bien calibrado. |
| Logit ordinal (visitante < empate < local) | Sí | Estructura natural de las 3 clases: el empate es la franja central, crece cuando los equipos están parejos. |
| Poisson + Dixon-Coles | Sí | Da marcadores exactos y goles esperados (necesario para la app) y una vía distinta de modelar el empate. |
| Modelo de dos etapas (¿empate? → ¿quién gana?) | Sí | Pedido explícito para el problema del empate. |
| Gradient Boosting (LightGBM) | Sí | Captura no linealidades e interacciones. XGBoost y CatBoost no se probaron por separado: con esta señal y tamaño se comportan como LightGBM y el LightGBM ya no superó al lineal. |
| Random Forest / Extra Trees | Sí | Comparación directa con tu v4. |
| MLP | Sí (scikit-learn) | Comparación con tu red. |
| LSTM / GRU | No | Las secuencias por selección son cortas e irregulares (~10 partidos/año, con meses sin jugar). Los ratings online ya resumen la historia temporal de forma más eficiente; una RNN con ~35k ejemplos y esta señal sobreajustaría. |
| Bayesiano jerárquico completo (MCMC) | No | Sería lo más elegante para el modelo de goles, pero re-ajustarlo año por año en el backtesting es muy costoso. Los ratings online son una aproximación tipo filtro (similar a un filtro de Kalman) con la misma idea. Es la mejora natural siguiente (ver limitaciones). |
| Ensamble / stacking | Sí, con regla previa | Pesos optimizados solo en validación y adoptado solo si mejora en un chequeo anidado. |

## Fase 3. Ingeniería de características (`futbol/features.py`)

**Principio:** un único recorrido cronológico. Para cada partido se calculan las variables con el estado acumulado y **después** se actualiza el estado con el resultado. La misma función genera las variables para entrenar y para predecir partidos futuros, así que no hay diferencias entre entrenamiento y producción. La auditoría (Fase 7) lo comprueba automáticamente.

| Grupo | Variables | ¿Se queda? (ablación, Fase 4) |
|---|---|---|
| Fuerza | Elo con localía (`elo_diff`), nivel medio (`elo_mean`), goles esperados por ratings ofensivo/defensivo online (`xg_h`, `xg_a`), `log_xg_ratio`, `xg_total`, `abs_elo_diff` | Sí (es el núcleo) |
| Forma | puntos y diferencia de goles en 3/5/10 partidos, goles a favor/en contra (10), **forma ajustada por rival** (resultado real menos el esperado por Elo), Elo medio de los rivales enfrentados, rendimiento por rol (local/neutral/visitante, EWMA), rendimiento contra rivales más fuertes | Sí (+0,0010 log-loss) |
| Contexto | localía real (`venue`: +1 local en casa, −1 si el "visitante" juega en su país, 0 neutral), importancia del torneo (0–5), misma confederación, fase eliminatoria (estimada por nº de partido en el torneo) | Sí (+0,0006) |
| Experiencia | log(partidos jugados), partidos de Mundial, nº de partido dentro del torneo | Sí (+0,0015) |
| Confederación | one-hot de la confederación de cada equipo | Sí (+0,0025: el Elo no compara bien entre confederaciones) |
| Tendencia de empates | % de empates en últimos 20 | **No** (no aporta) |
| Calendario | días de descanso, partidos en 30 y 365 días | **No** (no aporta) |
| Enfrentamientos directos | diferencia de goles media en últimos 5 (15 años), nº de partidos | **No** (no aporta una vez que hay Elo y forma) |

Valores faltantes: equipos sin historial reciben NaN y se imputan con la mediana de entrenamiento; además se exige que ambos equipos tengan 10+ partidos previos para entrenar y evaluar. Al predecir un equipo desconocido, el sistema lanza un error en lugar de inventar.

**Simetría:** cada partido de entrenamiento se duplica invirtiendo los equipos (y el signo de la localía). Así "local" deja de ser una etiqueta con significado propio y en cancha neutral P(A gana | A–B) = P(A gana | B–A) (diferencia medida: 0,0001).

## Fase 4. Experimentación (backtesting walk-forward)

**Esquema:** para cada año Y se entrena con todos los partidos anteriores al 1 de enero de Y (desde 1985, con peso temporal) y se predicen todos los partidos de Y.
- **Validación (selección de modelos e hiperparámetros): 2014–2021**, 7.122 partidos.
- **Prueba final intocada: 2022–2026**, 5.210 partidos (incluye Mundial 2022 y Mundial 2026). No se usó para ninguna decisión.

Ajustes hechos solo con validación:
- Elo: K ×1,0 y localía 100 puntos (probados K ×0,6/1,0/1,4 y localía 70/100/130). Ratings de goles: tasa 0,03 (probadas 0,01–0,10).
- Peso temporal con vida media de 16 años (probadas 4, 8, 16 y sin decaimiento); amistosos con peso 1 (probados 0,25/0,5/1).
- Regularización: logística C=0,01 (probadas 0,003–1). LightGBM: 7 hojas, 300 árboles (probados 5–31 hojas, 200–600 árboles); los modelos más complejos fueron peores (la rejilla completa de LightGBM se corrió en la primera versión; tras la corrección de la Fase 7 se re-evaluaron la mejor configuración y una más regularizada).

Validación 2014–2021 (menor es mejor en log-loss y Brier):

| Modelo | Log-loss | Brier | Accuracy |
|---|---|---|---|
| Logística multinomial (variables reducidas) | **0,863** | **0,507** | 60,4% |
| LightGBM | 0,864 | 0,508 | 60,5% |
| Poisson + Dixon-Coles | 0,865 | 0,509 | 59,9% |
| Dos etapas | 0,865 | 0,508 | 60,4% |
| MLP | 0,866 | 0,509 | 60,3% |
| Logit ordinal | 0,866 | 0,508 | 60,2% |
| Extra Trees | 0,867 | 0,509 | 60,3% |
| Solo Elo (logit ordinal) | 0,880 | 0,517 | 59,7% |
| Tu Random Forest v4 (sin fuga) | 0,922 | 0,545 | 56,5% |
| Tu red neuronal v4 (aprox.) | 1,647 | 0,731 | 49,2% |
| Frecuencias (sin modelo) | 1,047 | 0,630 | 47,7% |

## Fase 5. Selección y prueba final

**Regla fijada antes de mirar la prueba:** el ensamble solo se adopta si, con pesos ajustados en 2014–2017, supera al mejor modelo individual en 2018–2021 con p < 0,05. Resultado: diferencia +0,0003 a favor del modelo individual (IC 95% −0,0020 a +0,0026, p = 0,77). **El ensamble no se adopta: modelo final = logística multinomial regularizada** (1X2) + Poisson-Dixon-Coles para los marcadores exactos (reescalados para que coincidan con el 1X2).

### Resultados en la prueba final 2022–2026

| Modelo | Partidos | Accuracy | Bal. acc. | Log-loss | Brier | ECE |
|---|---|---|---|---|---|---|
| **Modelo final** | 5.210 | 61,2% | 51,6% | **0,857** | **0,503** | 0,008 |
| Solo Elo | 5.210 | 60,6% | 50,6% | 0,872 | 0,512 | 0,011 |
| Tu RF v4 (sin fuga, mismo backtesting) | 5.210 | 57,9% | 50,6% | 0,907 | 0,536 | 0,018 |
| Tu red v4 (aprox.) | 5.210 | 51,8% | 47,7% | 1,917 | 0,717 | 0,181 |
| Clase mayoritaria / frecuencias | 5.210 | 47,8% | 33,3% | 1,048 | 0,631 | 0,003 |

Por subconjunto (modelo final / solo Elo / tu RF v4):

| Conjunto | Accuracy | Log-loss |
|---|---|---|
| Partidos oficiales (sin amistosos), n=3.862 | 61,9% / 61,3% / 58,2% | 0,848 / 0,862 / 0,900 |
| Mundiales y torneos continentales, n=533 | 56,8% / 57,4% / 55,5% | 0,926 / 0,939 / 0,955 |
| Mundial 2022, n=64 | 51,6% / 54,7% / 48,4% | 1,097 / 1,072 / 1,120 |
| Mundial 2026, n=104 | 66,3% / 64,4% / 63,5% | 0,820 / 0,855 / 0,877 |

**Comparaciones estadísticas** (log-loss por partido en prueba, bootstrap pareado de 5.000 réplicas):
- Modelo final vs solo Elo: −0,0142 (IC 95% −0,0192 a −0,0092), p < 0,001. **Valor predictivo adicional real sobre el Elo.**
- Modelo final vs tu RF v4: −0,049 (IC −0,058 a −0,041), p < 0,001.
- Modelo final vs LightGBM, Poisson-DC y MLP: diferencias de ±0,001, no significativas (p = 0,44 a 0,91). Con estos datos, los modelos más complejos no aportan nada sobre el lineal.
- Nota honesta: en la prueba el ensamble sí quedó algo mejor (0,0025, p = 0,001). No lo adopto porque eso sería elegir con la prueba. Si en la próxima actualización de validación lo confirma, sería el primer cambio a considerar.

### Las tres clases y el empate

Calibración del empate en prueba (cuando el modelo dice X% de empate, ¿cuánto ocurre?):

| P(empate) predicha | Partidos | Media predicha | Frecuencia real |
|---|---|---|---|
| < 15% | 1.080 | 9,7% | 9,3% |
| 15–20% | 758 | 17,7% | 16,1% |
| 20–25% | 1.003 | 22,5% | 24,6% |
| 25–30% | 1.241 | 27,5% | 28,9% |
| 30–35% | 940 | 32,1% | 31,0% |
| > 35% | 188 | 36,5% | 33,0% |

El modelo **sí identifica cuándo un empate es probable** (pasa de 9% a 33% real), pero el empate casi nunca es el resultado individual más probable: incluso en los partidos más parejos rara vez supera a la suma de victorias de ambos lados. Por eso con argmax el recall de empate es 3%. Esto no es un fallo del modelo, es la estructura del fútbol (lo mismo ocurre en las cuotas de las casas).

Para la app hay dos reglas de decisión (las probabilidades no cambian):

| Regla (prueba 2022–26) | Accuracy | Bal. acc. | F1 macro | Recall empate | Precisión empate | F1 empate |
|---|---|---|---|---|---|---|
| Argmax | 61,2% | 51,6% | 0,469 | 3,2% | 34,9% | 0,059 |
| "Alerta de empate" si P(empate) ≥ 0,28 (umbral elegido en validación) | 56,4% | 52,6% | 0,530 | 40,8% | 29,9% | 0,345 |

Reporte por clase con argmax: Local P 0,637 / R 0,861 / F1 0,732; Empate P 0,349 / R 0,032 / F1 0,059; Visitante P 0,579 / R 0,655 / F1 0,614.
Con alerta de empate: Local 0,696 / 0,688 / 0,692; Empate 0,299 / 0,408 / 0,345; Visitante 0,652 / 0,482 / 0,554.

Matriz de confusión (prueba, argmax), filas = real:

| | pred. Local | pred. Empate | pred. Visitante |
|---|---|---|---|
| Local | 2.142 | 38 | 309 |
| Empate | 719 | 38 | 424 |
| Visitante | 499 | 33 | 1.008 |

Estrategias evaluadas para el empate: multiclase (logística), logit ordinal (el empate como franja central), modelo de goles Poisson + Dixon-Coles (ρ corrige 0-0 y 1-1), modelo de dos etapas y regla de umbral. El modelo de dos etapas da algo más de recall de empate con argmax (F1 0,087), pero peor log-loss. **No se usan pesos de clase**: inflan los empates a costa de descalibrar todas las probabilidades (es lo que le pasa a tu red v4).

### Calibración global (prueba)

| Probabilidad predicha | n | Media predicha | Frecuencia real |
|---|---|---|---|
| 0–10% | 2.280 | 5,4% | 5,7% |
| 10–20% | 2.786 | 15,2% | 14,5% |
| 20–30% | 3.662 | 25,1% | 25,9% |
| 30–40% | 2.326 | 33,9% | 33,7% |
| 40–50% | 1.089 | 44,9% | 46,6% |
| 50–60% | 928 | 55,0% | 54,0% |
| 60–70% | 835 | 64,8% | 62,0% |
| 70–80% | 764 | 74,9% | 73,8% |
| 80–90% | 635 | 84,7% | 86,0% |
| 90–100% | 325 | 94,0% | 94,8% |

ECE = 0,008: cuando el modelo dice 70%, ocurre ~70% de las veces. No hizo falta calibración posterior.

## Fase 6. Sistema final

```
modelo_elite/
  futbol/            paquete: data.py, features.py (motor causal), models.py, evaluate.py,
                     legacy.py (tu v4 reproducida), config.py (configuración elegida), sistema.py
  scripts/           una por fase: fase1_diagnostico, fase4a..4e, fase5_seleccion,
                     entrenar_final, fase7_auditoria, hacer_notebook
  modelos/predictor.joblib   modelo entrenado con todo el histórico (hasta 17-nov-2026)
  results/           métricas, predicciones fuera de muestra de cada modelo, logs
  notebooks/Modelo_Elite_Colab.ipynb
```

Uso:
```python
from futbol.sistema import Predictor, imprimir
pr = Predictor.cargar('modelos/predictor.joblib')
r = pr.predecir('Colombia', 'Brazil', pais_sede='Colombia', torneo='FIFA World Cup qualification')
imprimir(r)
# Colombia vs Brazil  (sede: Colombia; datos hasta 2026-11-17)
#   1: 32.6%   X: 34.6%   2: 32.7%   -> Empate  [empate probable]
#   Goles esperados: 1.24 - 1.18
#   Marcadores: 1-1 (16.5%), 0-0 (11.4%), 0-1 (9.1%), 1-0 (8.0%), 1-2 (8.0%)
```
`r` también trae `matriz_marcadores` (11×11, suma 1), Elo de cada equipo y `alerta_empate`.

Actualizar: `pr.actualizar('data/results.csv')` incorpora solo los partidos nuevos (idempotente) y deja el mismo estado que reconstruir desde cero; `reentrenar=True` reajusta los modelos (recomendado ~1 vez al mes). Reentrenar todo desde cero tarda ~25 s: `Predictor.entrenar('data/results.csv')`.

Reproducibilidad: semilla 42 en todos los modelos aleatorios; los scripts de `scripts/` reproducen cada tabla de este reporte.

## Fase 7. Auditoría (`scripts/fase7_auditoria.py`, salida en `results/fase7_auditoria.log`)

Las 12 comprobaciones pasan:
1–3. Las variables de todos los partidos anteriores a 2018-06-14, 2022-11-20 y 2026-06-11 son idénticas si se calculan con el histórico completo o cortado en esa fecha: **ninguna variable usa información futura**.
4–5. Cambiar el resultado de un partido no cambia sus propias variables, pero sí las de partidos posteriores.
6. Dos corridas del backtesting dan probabilidades idénticas.
7–8. Las tres probabilidades suman 1 y la matriz de marcadores suma 1.
9–10. Simetría en cancha neutral (diferencia 0,0001) y la localía favorece al equipo en casa.
11–12. `actualizar()` equivale a reconstruir todo y no duplica partidos.

Además: la prueba 2022–2026 se calculó en el mismo recorrido pero no intervino en ninguna decisión (regla de selección fijada antes). Durante la auditoría encontré y corregí un error propio: la primera versión entrenaba con un signo equivocado de `log_xg_ratio` en los partidos invertidos y daba probabilidades distintas para A–B y B–A. Todos los resultados de este reporte son posteriores a la corrección (los anteriores están en `results/oof_v1_bug/` solo como registro).

## Por qué el modelo final es superior a las alternativas

1. **Supera a todos los benchmarks con significancia estadística** fuera de muestra: al Elo solo, a tus dos modelos v4 y al modelo sin información.
2. **Ningún modelo más complejo lo supera** de forma significativa (LightGBM, MLP, Poisson, ensamble en validación). Ante empate técnico, el más simple generaliza mejor, es más estable al reentrenar y más fácil de auditar.
3. **Probabilidades confiables**: ECE 0,008 en la prueba, calibrado también en la clase empate.
4. Lo que realmente mejora sobre la v4 no es el algoritmo sino: eliminar la fuga, un Elo bien construido, ratings de goles, forma ajustada por rival, confederación, entrenar con 35k partidos en vez de 7k, no distorsionar las probabilidades con pesos de clase y evaluar con log-loss.

## Limitaciones

- **Techo de los datos**: solo hay resultados. Sin alineaciones, lesiones, valor de mercado de los planteles, cambios de DT ni cuotas, ningún algoritmo va mucho más allá de ~61% de acierto y log-loss ~0,85. Esas fuentes son la mejora con mayor impacto esperado.
- **Muestras pequeñas en Mundiales**: 64 o 104 partidos no permiten distinguir modelos (en Qatar 2022, un Mundial con muchas sorpresas, ningún modelo superó claramente a no tener modelo).
- **Los Mundiales son más difíciles** que el promedio (log-loss 0,93 vs 0,86) y el modelo está entrenado sobre todo tipo de partidos; un ajuste específico para torneos finales es una línea de trabajo.
- **Fase del torneo** estimada (nº de partido en el torneo), porque el dataset no la trae. Las eliminatorias se cuentan con el resultado de 120 minutos (empate si fue a penales).
- **Confederación** asignada por los torneos regionales que juega cada selección (estática).
- **Tu red v4** se reprodujo en scikit-learn (misma arquitectura 192-160-96, pesos de clase y remuestreo), no en PyTorch con BatchNorm y dropout. El orden de magnitud del problema (probabilidades extremas por los pesos de clase) es robusto, pero el número exacto no es idéntico al de tu notebook. El RF v4 sí es una réplica fiel.
- No incluye todavía simulación Monte Carlo de torneos (probabilidad de campeón); es directa de construir sobre `predecir()` y la matriz de marcadores.
- XGBoost y CatBoost no se probaron por separado (LightGBM representa a la familia).
