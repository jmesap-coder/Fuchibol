/**
 * Cifras de la prueba final de cada modelo, copiadas de los reportes del repositorio:
 * - Selecciones: modelo_elite/REPORTE.md (sección «Versión 2» y «Fase 5») y
 *   modelo_elite/results/v2_valor_mercado.csv
 * - Clubes: modelo_clubes/REPORTE.md (sección «Versión 2» y «Fase 6») y
 *   modelo_clubes/results/v2_test_metricas.csv, v2_test_calibracion.csv
 * Si se reentrenan los modelos, hay que actualizar este archivo.
 */

export interface FilaMetricas {
  modelo: string
  acierto: number
  logloss: number
  brier: number
  ece: number
  destacado?: boolean
  referencia?: boolean
}

export interface PuntoCalibracion {
  predicha: number
  real: number
  n: number
}

export interface DatosModelo {
  clave: 'selecciones' | 'clubes'
  titulo: string
  enfoque: string
  datos: string
  prueba: { periodo: string; partidos: number }
  metricas: FilaMetricas[]
  calibracion: { puntos: PuntoCalibracion[]; nota: string }
  empate: string
  destacados: { titulo: string; valor: string; detalle: string }[]
  limitaciones: string[]
}

export const MODELOS: DatosModelo[] = [
  {
    clave: 'selecciones',
    titulo: 'Selecciones',
    enfoque:
      'Regresión logística multinomial regularizada sobre un motor de variables causal: Elo con localía y margen de goles, ratings ofensivo y defensivo, forma ajustada por rival, confederación, experiencia y, desde la versión 2, el valor de mercado de las 23 figuras de cada plantilla. Los marcadores exactos salen de un modelo de Poisson con corrección de Dixon-Coles, reescalado para que coincida con el 1X2.',
    datos: '50.093 partidos internacionales (1872 – 17 nov 2026) y 656.000 tasaciones de Transfermarkt.',
    prueba: { periodo: '2022 – 2026', partidos: 5210 },
    metricas: [
      {
        modelo: 'FUCHIBOL v2 (con valor de plantilla)',
        acierto: 0.6115,
        logloss: 0.8544,
        brier: 0.5014,
        ece: 0.011,
        destacado: true,
      },
      { modelo: 'FUCHIBOL v1', acierto: 0.6119, logloss: 0.8575, brier: 0.5032, ece: 0.008 },
      { modelo: 'Solo Elo', acierto: 0.606, logloss: 0.872, brier: 0.512, ece: 0.011 },
      { modelo: 'Random Forest anterior (v4, sin fuga)', acierto: 0.579, logloss: 0.907, brier: 0.536, ece: 0.018 },
      {
        modelo: 'Frecuencias (sin modelo)',
        acierto: 0.478,
        logloss: 1.048,
        brier: 0.631,
        ece: 0.003,
        referencia: true,
      },
    ],
    calibracion: {
      puntos: [
        { predicha: 0.054, real: 0.057, n: 2280 },
        { predicha: 0.152, real: 0.145, n: 2786 },
        { predicha: 0.251, real: 0.259, n: 3662 },
        { predicha: 0.339, real: 0.337, n: 2326 },
        { predicha: 0.449, real: 0.466, n: 1089 },
        { predicha: 0.55, real: 0.54, n: 928 },
        { predicha: 0.648, real: 0.62, n: 835 },
        { predicha: 0.749, real: 0.738, n: 764 },
        { predicha: 0.847, real: 0.86, n: 635 },
        { predicha: 0.94, real: 0.948, n: 325 },
      ],
      nota: 'Tabla por tramos del reporte (modelo v1, ECE 0,008). La versión 2 tiene ECE 0,011: sigue muy bien calibrada.',
    },
    empate:
      'El empate está bien calibrado (cuando el modelo dice 33 %, ocurre en torno al 33 %), pero casi nunca es el resultado más probable. La alerta de empate se activa si P(empate) ≥ 28 % (umbral fijado en validación): detecta el 41 % de los empates con una precisión del 30 %.',
    destacados: [
      { titulo: 'Acierto', valor: '61,2 %', detalle: 'prueba 2022–2026' },
      { titulo: 'Mundial 2026', valor: '68,3 %', detalle: 'de acierto en 104 partidos' },
      { titulo: 'Mejora sobre el Elo', valor: '−0,014', detalle: 'de log-loss (p < 0,001)' },
    ],
    limitaciones: [
      'Solo usa resultados y valor de mercado: no conoce alineaciones, lesiones ni cambios de entrenador.',
      'Las tasaciones terminan el 6 de julio de 2026; después se usan las últimas disponibles.',
      'Los Mundiales son más difíciles que la media y sus muestras son pequeñas (64 o 104 partidos).',
      'La fase del torneo se estima y las eliminatorias cuentan el resultado a 120 minutos (los penales cuentan como empate).',
      'La confederación de cada selección es fija, deducida de los torneos regionales que juega.',
    ],
  },
  {
    clave: 'clubes',
    titulo: 'Clubes',
    enfoque:
      'Regresión logística multinomial sobre un motor de ratings causal: Elo con localía por liga, ratings ofensivo y defensivo de goles y de tiros a puerta, pi-ratings, forma ajustada por rival, contexto de liga y, desde la versión 2, un rating de mercado que aprende de las cuotas de los partidos anteriores. Los marcadores salen de Poisson con Dixon-Coles.',
    datos: '238.854 partidos de 38 ligas (2000 – 3 sep 2026), con cuotas de cierre en el 99 %.',
    prueba: { periodo: 'jul 2023 – sep 2026', partidos: 28679 },
    metricas: [
      {
        modelo: 'Casa de apuestas (Bet365)',
        acierto: 0.502,
        logloss: 1.0025,
        brier: 0.5996,
        ece: 0.006,
        referencia: true,
      },
      {
        modelo: 'FUCHIBOL v2 (con rating de mercado)',
        acierto: 0.499,
        logloss: 1.0079,
        brier: 0.6033,
        ece: 0.003,
        destacado: true,
      },
      { modelo: 'FUCHIBOL v1', acierto: 0.489, logloss: 1.0164, brier: 0.6091, ece: 0.005 },
      { modelo: 'Solo Elo', acierto: 0.488, logloss: 1.0208, brier: 0.6121, ece: 0.005 },
      { modelo: 'Random Forest (estilo anterior)', acierto: 0.456, logloss: 1.0411, brier: 0.6257, ece: 0.014 },
      {
        modelo: 'Frecuencias por liga (sin modelo)',
        acierto: 0.435,
        logloss: 1.0752,
        brier: 0.6506,
        ece: 0.008,
        referencia: true,
      },
    ],
    calibracion: {
      puntos: [
        { predicha: 0.07, real: 0.0625, n: 1968 },
        { predicha: 0.16, real: 0.161, n: 9381 },
        { predicha: 0.259, real: 0.262, n: 34722 },
        { predicha: 0.341, real: 0.34, n: 17220 },
        { predicha: 0.447, real: 0.443, n: 10723 },
        { predicha: 0.545, real: 0.541, n: 6623 },
        { predicha: 0.644, real: 0.644, n: 3234 },
        { predicha: 0.743, real: 0.754, n: 1518 },
        { predicha: 0.839, real: 0.838, n: 585 },
        { predicha: 0.916, real: 0.905, n: 63 },
      ],
      nota: 'Modelo v2 en la prueba final (ECE 0,003).',
    },
    empate:
      'Los empates están bien calibrados, pero rara vez son lo más probable: la probabilidad de empate casi nunca pasa del 38 %. La alerta se activa con P(empate) ≥ 28,5 % (umbral fijado en 2010–2017): precisión del 30 % y recall del 33 %.',
    destacados: [
      {
        titulo: 'Brecha con el mercado',
        valor: '61 % menos',
        detalle: 'la v2 cierra el 61 % de la distancia con Bet365',
      },
      { titulo: 'Mejora v2 sobre v1', valor: '−0,0085', detalle: 'de log-loss (p < 0,001)' },
      { titulo: 'Calibración', valor: 'ECE 0,003', detalle: 'cuando dice 54 %, ocurre el 54 %' },
    ],
    limitaciones: [
      'Argentina y Brasil solo tienen datos hasta diciembre de 2024; Europa, hasta el 3 de septiembre de 2026.',
      'No están Colombia, Chile, Uruguay, la Libertadores, la Champions ni las copas nacionales.',
      'Solo predice partidos de liga: cada país tiene su propia escala de Elo, así que no compara clubes de países distintos.',
      'No conoce lesiones, alineaciones, fichajes ni cambios de entrenador: esa es la mayor parte de la brecha con el mercado.',
      'Las casas de apuestas siguen siendo algo mejores, porque conocen la información del día del partido.',
    ],
  },
]

export const GLOSARIO = [
  {
    termino: 'Acierto',
    definicion: 'Porcentaje de partidos en los que el resultado más probable según el modelo fue el que ocurrió.',
  },
  {
    termino: 'Log-loss',
    definicion:
      'Penaliza dar poca probabilidad a lo que ocurrió. Es la métrica principal: premia probabilidades honestas, no solo acertar. Más bajo es mejor.',
  },
  {
    termino: 'Brier',
    definicion: 'Error cuadrático entre las probabilidades y lo que pasó (0 sería perfecto). Más bajo es mejor.',
  },
  {
    termino: 'ECE (calibración)',
    definicion:
      'Diferencia media entre lo que el modelo dice y lo que ocurre. Un ECE de 0,01 significa que, cuando dice 60 %, ocurre en torno al 59–61 %.',
  },
  {
    termino: 'Prueba final intocada',
    definicion:
      'Partidos que no se usaron para nada durante el desarrollo: se evaluaron una sola vez al final, como se usaría el modelo en la realidad.',
  },
]
