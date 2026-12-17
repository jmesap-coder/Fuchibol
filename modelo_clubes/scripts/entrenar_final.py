"""Entrena el sistema definitivo con TODOS los datos y lo guarda en modelos/clubes.joblib."""
import sys, json, warnings; sys.path.insert(0, '.'); warnings.filterwarnings('ignore')
from clubes.sistema import Sistema

emp = json.load(open('results/v2_empate.json'))   # umbral fijado en 2010-17 con el modelo v2
# v2: multinomial con TODAS + rating de mercado de partidos anteriores (ver REPORTE, sección v2)
cfg = {'miembros': {'multinomial': {'tipo': 'Multinomial', 'cols': 'TODAS_MK', 'kw': {'C': 1.0}}},
       'pesos': {'multinomial': 1.0}, 'T': 1.0,
       'umbral_empate': emp['umbral_empate'],
       'potencia_mercado': emp['potencia_mercado'], 'version': 2}
json.dump(cfg, open('results/v2_config.json', 'w'), indent=1)
s = Sistema(cfg).entrenar('data/Matches.csv')
s.guardar('modelos/clubes.joblib')
print('datos hasta', s.ultima_fecha.date(), '| partidos', s.n_partidos)
ej = [('Arsenal', 'Chelsea', 'E0'), ('Real Madrid', 'Barcelona', 'SP1'), ('Bayern Munich', 'Dortmund', 'D1'),
      ('Inter', 'Milan', 'I1'), ('Boca Juniors', 'River Plate', 'ARG'), ('Flamengo RJ', 'Palmeiras', 'BRA'), ('Flamengo', 'Palmeiras', 'BRA')]
with open('results/predicciones_ejemplo.txt', 'w') as f:
    for h, a, l in ej:
        try:
            r = s.predecir(h, a, l)
        except KeyError as e:
            r = str(e)
        print(r); f.write(str(r) + '\n')
    r = s.predecir('Arsenal', 'Chelsea', 'E0', cuotas=(1.75, 3.9, 4.6))
    print('con cuotas:', r); f.write('con cuotas (1.75, 3.9, 4.6): ' + str(r) + '\n')
