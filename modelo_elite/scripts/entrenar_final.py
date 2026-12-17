"""FASE 6: entrena el modelo definitivo con todo el histórico y lo guarda."""
import sys, os; sys.path.insert(0, '.')
from futbol.sistema import Predictor, imprimir
os.makedirs('modelos', exist_ok=True)
pr = Predictor.entrenar('data/results.csv'); pr.guardar('modelos/predictor.joblib')
print('Modelo guardado. Datos hasta', pr.motor.ultima_fecha.date())
for a, b, kw in [('Colombia', 'Argentina', dict(neutral=True)), ('Spain', 'France', dict(neutral=True)),
                 ('Colombia', 'Brazil', dict(pais_sede='Colombia', torneo='FIFA World Cup qualification')),
                 ('Morocco', 'Portugal', dict(neutral=True))]:
    imprimir(pr.predecir(a, b, **kw)); print()
