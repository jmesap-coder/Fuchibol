# Fuchibol ⚽

Modelos para predecir partidos de fútbol (probabilidades 1X2 y marcadores exactos).

| Carpeta | Qué es | Paquete | Datos |
| --- | --- | --- | --- |
| [`modelo_elite/`](modelo_elite) | Modelo de **selecciones nacionales** | `futbol/` | `data/results.csv` (resultados internacionales) + `data/valor_selecciones.csv` (valor de mercado) |
| [`modelo_clubes/`](modelo_clubes) | Modelo de **clubes** (38 ligas) | `clubes/` | `data/Matches.csv` (Football-Data.co.uk + ClubElo, 2000–2026) |

Las dos carpetas siguen la misma estructura:

- `futbol/` o `clubes/`: el paquete con datos, variables, modelos, evaluación y el sistema final (`sistema.py`).
- `data/`: datos de entrada.
- `modelos/`: modelo entrenado listo para usar (`.joblib`).
- `scripts/`: scripts de cada fase (diagnóstico, ajuste, selección, prueba final, auditoría) y `entrenar_final.py`.
- `results/`: métricas, logs y predicciones fuera de muestra (`oof/`) de cada fase.
- `notebooks/`: notebook para Google Colab.

## Requisitos

Python 3 con:

```bash
pip install numpy pandas scipy scikit-learn lightgbm joblib
```

Todos los comandos se ejecutan **desde dentro de la carpeta del modelo** (los scripts usan rutas relativas como `data/...` y `modelos/...`).

---

## modelo_elite: selecciones

### Predecir con el modelo ya entrenado

```python
from futbol.sistema import Predictor, imprimir

pr = Predictor.cargar('modelos/predictor.joblib')
imprimir(pr.predecir('Colombia', 'Argentina', neutral=True))
imprimir(pr.predecir('Colombia', 'Brazil', pais_sede='Colombia',
                     torneo='FIFA World Cup qualification'))
```

La sede se indica con `pais_sede='...'` o con `neutral=True/False` (`False` = el local juega en casa). `top_marcadores` controla cuántos marcadores exactos se devuelven.

Si `Predictor.cargar` falla por una versión distinta de scikit-learn, se reentrena (unos 30 s):

```python
pr = Predictor.entrenar('data/results.csv'); pr.guardar('modelos/predictor.joblib')
```

### Reentrenar el modelo final

```bash
cd modelo_elite
python scripts/entrenar_final.py
```

Guarda `modelos/predictor.joblib` e imprime predicciones de ejemplo.

### Actualizar con partidos nuevos

Descarga el `results.csv` más reciente en `data/` y ejecuta:

```python
n = pr.actualizar('data/results.csv')                  # solo actualiza Elo, forma, ratings...
n = pr.actualizar('data/results.csv', reentrenar=True)  # reajusta los modelos (~1 vez al mes)
pr.guardar('modelos/predictor.joblib')
```

### Notebook

`notebooks/Modelo_Elite_Colab.ipynb`: sube la carpeta `modelo_elite` a Colab o a Drive. Incluye predicción, actualización y la reproducción del backtesting (opcional, unos 40 min en Colab).

---

## modelo_clubes: clubes

### Predecir con el modelo ya entrenado

```python
from clubes.sistema import Sistema

s = Sistema.cargar('modelos/clubes.joblib')
s.predecir('Arsenal', 'Chelsea', liga='E0')
s.predecir('Real Madrid', 'Barcelona', liga='SP1')
s.predecir('Arsenal', 'Chelsea', liga='E0', cuotas=(1.75, 3.9, 4.6))  # combina con el mercado
```

`liga` es el código de división de Football-Data (`E0`, `SP1`, `D1`, `I1`, `ARG`, `BRA`...). El local juega en su estadio. Si se pasan `cuotas` decimales (local, empate, visitante), la probabilidad final sale del mercado y también se devuelve la del modelo para comparar.

### Reentrenar el modelo final

```bash
cd modelo_clubes
python scripts/entrenar_final.py
```

Entrena con todo `data/Matches.csv` usando la configuración v2 (multinomial con todas las variables y el rating de mercado), guarda `modelos/clubes.joblib` y escribe `results/predicciones_ejemplo.txt`.

### Actualizar con partidos nuevos

Con CSVs descargados de [football-data.co.uk](https://www.football-data.co.uk/):

```python
s.actualizar(['nuevos/E0.csv'])
s.guardar('modelos/clubes.joblib')
```

### Experimentos v2

`experimentos_v2/` tiene los scripts con los que se midieron fuentes de datos adicionales (Transfermarkt, ClubElo). Necesitan datos externos que no están en el repositorio; el orden de ejecución y las fuentes están en [`experimentos_v2/README.md`](modelo_clubes/experimentos_v2/README.md). Lo que se conservó ya está integrado en `clubes/features.py` y no necesita datos externos.

### Notebook

`notebooks/Modelo_Clubes_Colab.ipynb`: versión para Google Colab.
