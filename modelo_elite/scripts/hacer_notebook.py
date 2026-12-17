"""Genera notebooks/Modelo_Elite_Colab.ipynb: usa el paquete futbol/ y los resultados guardados."""
import json, os
cells = []
md = lambda s: cells.append(dict(cell_type='markdown', metadata={}, source=s))
code = lambda s: cells.append(dict(cell_type='code', metadata={}, execution_count=None, outputs=[], source=s))
md("""# Modelo de élite — predicción de partidos de selecciones
Este notebook usa el paquete `futbol/` (sube la carpeta `modelo_elite` a Colab o a Drive).
Explicación completa, diagnóstico y resultados: `REPORTE.md`.

1. Predicción con el modelo ya entrenado.
2. Actualizar con partidos nuevos.
3. Reproducir el backtesting (opcional, ~40 min en Colab).""")
code("""import os, sys
# En Colab: sube/monta la carpeta y ajusta la ruta
RAIZ = '/content/modelo_elite' if os.path.exists('/content/modelo_elite') else os.path.abspath('..')
os.chdir(RAIZ); sys.path.insert(0, RAIZ)
!pip -q install lightgbm joblib
from futbol.sistema import Predictor, imprimir""")
md("## 1. Predecir partidos")
code("""try:
    pr = Predictor.cargar('modelos/predictor.joblib')
except Exception as e:      # versión distinta de scikit-learn: se reentrena (~30 s)
    print('Reentrenando desde results.csv:', e)
    pr = Predictor.entrenar('data/results.csv'); pr.guardar('modelos/predictor.joblib')
imprimir(pr.predecir('Colombia', 'Argentina', neutral=True))
print()
imprimir(pr.predecir('Colombia', 'Brazil', pais_sede='Colombia', torneo='FIFA World Cup qualification'))""")
code("""r = pr.predecir('Spain', 'France', neutral=True, top_marcadores=10)
{k: v for k, v in r.items() if k != 'matriz_marcadores'}""")
md("## 2. Actualizar con partidos nuevos\nDescarga el `results.csv` más reciente. Los partidos ya vistos se ignoran. `reentrenar=True` vuelve a ajustar los modelos (recomendado ~1 vez al mes).")
code("""import urllib.request
urllib.request.urlretrieve('https://raw.githubusercontent.com/martj42/international_results/master/results.csv', 'data/results.csv')
n = pr.actualizar('data/results.csv', reentrenar=False)
print(n, 'partidos nuevos incorporados; datos hasta', pr.motor.ultima_fecha.date())
pr.guardar('modelos/predictor.joblib')""")
md("## 3. Resultados del backtesting (precalculados en `results/`)")
code("""import pandas as pd
T = pd.read_csv('results/fase5_metricas.csv')
cols = ['modelo', 'n', 'acc', 'bal_acc', 'logloss', 'brier', 'rps', 'ece', 'f1_emp', 'rec_emp']
T[T.conjunto == 'Prueba 2022-26 (todos)'][cols].sort_values('logloss').round(4)""")
code("""pd.read_csv('results/fase5_comparaciones.csv', index_col=0).round(5)""")
code("""pd.read_csv('results/fase5_calibracion.csv')""")
md("""### Reproducir todo desde cero (opcional)
```
!python scripts/fase1_diagnostico.py
!python scripts/fase4a_motor.py
!python scripts/fase4b_candidatos.py
!python scripts/fase4c_v4.py
!python scripts/fase4d_ajustes.py
!python scripts/fase4e_reducido.py
!python scripts/fase5_seleccion.py
!python scripts/entrenar_final.py
!python scripts/fase7_auditoria.py
```""")
os.makedirs('notebooks', exist_ok=True)
json.dump(dict(cells=cells, metadata=dict(kernelspec=dict(name='python3', display_name='Python 3', language='python')),
               nbformat=4, nbformat_minor=5), open('notebooks/Modelo_Elite_Colab.ipynb', 'w'), ensure_ascii=False, indent=1)
