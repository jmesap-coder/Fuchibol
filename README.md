# Fuchibol ⚽

Modelos para predecir partidos de fútbol (probabilidades 1X2 y marcadores exactos).

## App web

La carpeta [`app/`](app) tiene una app web (FastAPI + React) sobre los dos modelos: predicción 1X2,
mapa de calor de marcadores, explicación de cada predicción, historial de equipos, cara a cara, ligas y
las métricas de los reportes. Instrucciones, despliegue gratuito y API en [`app/README.md`](app/README.md).

![FUCHIBOL](app/docs/capturas/prediccion.png)

En Windows: `app\instalar.bat` una vez y luego `app\iniciar.bat` → <http://localhost:5173>.
Con Docker: `docker compose up --build` → <http://localhost:8080>.

> Probabilidades estimadas por modelos estadísticos. **No es un consejo de apuestas.**

## App Android

La carpeta [`android/`](android) tiene la app para teléfono. Predice sin servidor y se actualiza sola. Detalles en [`android/README.md`](android/README.md).

La carpeta [`web/`](web) tiene la versión para iPhone: una página que se agrega a la pantalla de inicio. Detalles en [`web/README.md`](web/README.md).

## Modelos

| Carpeta | Qué es | Paquete | Datos | Reporte |
| --- | --- | --- | --- | --- |
| [`modelo_elite/`](modelo_elite) | Modelo de **selecciones nacionales** | `futbol/` | `data/results.csv` (resultados internacionales) + `data/valor_selecciones.csv` (valor de mercado) | [`REPORTE.md`](modelo_elite/REPORTE.md) |
| [`modelo_clubes/`](modelo_clubes) | Modelo de **clubes** (Europa y Suramérica) | `clubes/` | `data/Matches.csv` (Football-Data.co.uk + ClubElo, 2000–2026) | [`REPORTE.md`](modelo_clubes/REPORTE.md) |

Cada `REPORTE.md` explica el diagnóstico, las metodologías probadas, el backtesting, la prueba final, la auditoría y las limitaciones del modelo.

Las dos carpetas siguen la misma estructura:

- `futbol/` o `clubes/`: el paquete con datos, variables, modelos, evaluación y el sistema final (`sistema.py`).
- `data/`: datos de entrada.
- `modelos/`: modelo entrenado listo para usar (`.joblib`).
- `scripts/`: scripts de cada fase (diagnóstico, ajuste, selección, prueba final, auditoría) y `entrenar_final.py`.
- `results/`: métricas, logs y predicciones fuera de muestra (`oof/`) de cada fase.
- `notebooks/`: notebook para Google Colab.
- `REPORTE.md`: el reporte completo del modelo.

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

La sede se indica con `pais_sede='...'` o con `neutral=True/False` (`False` = el local juega en casa). `top_marcadores` controla cuántos marcadores exactos se devuelven. El resultado `r` también trae `matriz_marcadores` (11×11, suma 1), el Elo de cada equipo y `alerta_empate`.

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
n = pr.actualizar('data/results.csv')                  # solo los partidos nuevos; actualiza Elo, forma, ratings...
n = pr.actualizar('data/results.csv', reentrenar=True)  # reajusta los modelos (~1 vez al mes)
pr.guardar('modelos/predictor.joblib')
```

### Reproducir el reporte

Semilla 42 en todos los modelos aleatorios. Orden de los scripts (desde `modelo_elite/`):

1. v1: `scripts/fase1_diagnostico.py` → `fase4a_motor.py` → `fase4b_candidatos.py` → `fase4c_v4.py` → `fase4d_ajustes.py` → `fase4e_reducido.py` → `fase5_seleccion.py` → `entrenar_final.py` → `fase7_auditoria.py`.
2. v2 (valor de mercado): `scripts/v2_valor_mercado.py` recalcula `data/valor_selecciones.csv`. Necesita los archivos de [Transfermarkt](https://github.com/dcaribou/transfermarkt-datasets), que no están en el repositorio. Para predecir no hacen falta, porque el modelo guardado ya trae la tabla.

El modelo anterior se conserva como `modelos/predictor_v1.joblib`.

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

`liga` es el código de división de Football-Data (`E0`, `SP1`, `D1`, `I1`, `ARG`, `BRA`...). El local juega en su estadio. Devuelve `p_local`, `p_empate`, `p_visitante`, el resultado más probable, los goles esperados, los 5 marcadores más probables, `alerta_empate`, el Elo y avisos. Si un nombre no existe, sugiere los más parecidos (por ejemplo, "Flamengo" → "Flamengo RJ"). Si se pasan `cuotas` decimales (local, empate, visitante), la probabilidad final sale del mercado y también se devuelve la del modelo para comparar.

### Reentrenar el modelo final

```bash
cd modelo_clubes
python scripts/entrenar_final.py
```

Entrena con todo `data/Matches.csv` usando la configuración v2 (multinomial con todas las variables y el rating de mercado), guarda `modelos/clubes.joblib` y escribe `results/predicciones_ejemplo.txt`.

### Actualizar con partidos nuevos

Con CSVs descargados de [football-data.co.uk](https://www.football-data.co.uk/):

```python
s.actualizar(['E0.csv', 'BRA.csv'])   # formato principal o "new" de football-data
s.guardar('modelos/clubes.joblib')
```

`actualizar` elimina duplicados, avisa de equipos sin historial (ascendidos o nombres mal escritos), reconstruye el motor (unos 30 s) y reentrena. Si un CSV viene sin cuotas, el rating de mercado se queda en el último valor conocido.

### Reproducir el reporte

Desde `modelo_clubes/`:

1. v1: `scripts/fase1_diagnostico.py` → `fase3_tuning_motor.py` → `fase4_candidatos.py` → `fase5_seleccion.py` → `fase5b_empates_mercado.py` → `fase6_prueba_final.py` → `entrenar_final.py` → `fase7_auditoria.py`.
2. v2: `scripts/v2_seleccion_y_prueba.py` → `entrenar_final.py` → `fase7_auditoria.py`.

El modelo anterior se conserva como `modelos/clubes_v1.joblib`.

### Experimentos v2

`experimentos_v2/` tiene los scripts con los que se midieron fuentes de datos adicionales (Transfermarkt, ClubElo). Necesitan datos externos que no están en el repositorio; el orden de ejecución y las fuentes están en [`experimentos_v2/README.md`](modelo_clubes/experimentos_v2/README.md). Lo que se conservó ya está integrado en `clubes/features.py` y no necesita datos externos.

### Notebook

`notebooks/Modelo_Clubes_Colab.ipynb`: versión para Google Colab.
