"""Configuración final, elegida SOLO con validación 2014-2021 (ver results/ y REPORTE.md)."""
from .models import Multinomial, PoissonDC, TODAS, DERIV, EMPATE, CALENDARIO, H2H

PARAMS_MOTOR = dict(k_scale=1.0, home_adv=100.0, goal_lr=0.03)   # fase 4a
INICIO_TRAIN = '1985-01-01'
MIN_PREV = 10            # ambos equipos con >= 10 partidos previos
VIDA_MEDIA = 16          # años (peso temporal), fase 4d
W_AMISTOSO = 1.0         # fase 4d
# variables: se quitan los grupos que no aportaron en la ablación (h2h, tendencia de empates, calendario)
VARIABLES = [c for c in TODAS + DERIV if c not in EMPATE + CALENDARIO + H2H]
# v2: valor de mercado de la plantilla (Transfermarkt), log del top-23 de cada selección + indicador.
# Validación 2014-21: -0,0020 de log-loss (p<0,001); prueba 2022-26: -0,0031 (p<0,001). Ver REPORTE, sección v2.
VALOR = ['lsv_h', 'lsv_a', 'svok_h', 'svok_a']
VARIABLES_V2 = VARIABLES + VALOR
POISSON_COLS = ('ppg10', 'gd10', 'gf10', 'ga10', 'res10', 'exp', 'wc', 'conf_UEFA', 'conf_CONMEBOL',
                'conf_CONCACAF', 'conf_CAF', 'conf_AFC', 'conf_OFC')


def miembros():
    # 1X2: logística multinomial regularizada. Marcadores: Poisson + Dixon-Coles (reescalado al 1X2).
    return {'multinomial_red': Multinomial(VARIABLES_V2, C=0.01), 'poisson_dc_red': PoissonDC(cols_lado=POISSON_COLS)}


PESOS_ENSAMBLE = {'multinomial_red': 1.0}   # el ensamble no mejoró en el chequeo anidado (fase 5)
UMBRAL_EMPATE = 0.28                         # regla de decisión opcional (fase 5, validación)
