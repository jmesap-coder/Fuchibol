# Fuchibol para Android

App nativa (Kotlin y Jetpack Compose) que predice partidos **dentro del teléfono**. No usa servidor ni claves:
trae los dos modelos del repositorio y descarga los resultados nuevos por su cuenta.

## Cómo funciona

1. `herramientas/exportar.py` pasa los modelos entrenados y su estado (Elo, ataque, defensa, forma) a `app/src/main/assets/datos/`.
2. `motor/` repite en Kotlin los cálculos de `modelo_clubes` y `modelo_elite`. `ParidadTest` los compara con Python.
3. `datos/Fuentes.kt` baja resultados y calendarios; el motor aplica los partidos nuevos en orden y se pone al día.
4. `Actualizador` lo repite cada 8 horas cuando hay internet, y también al abrir la app.

| Fuente | Qué aporta |
| --- | --- |
| football-data.co.uk | Resultados y próximos partidos de 38 ligas |
| datasets/football-datasets | Copia diaria de las 5 ligas grandes |
| openfootball/football.json | Calendarios de temporada |
| martj42/international_results | Selecciones |
| ESPN (marcadores públicos, sin documentar) | Marcadores en vivo y Liga BetPlay |

La Liga BetPlay tiene su propia regresión, entrenada con openfootball/south-america hasta mayo de 2025. De ahí en adelante los resultados vienen de ESPN.

## Avisos en vivo

`vivo/Seguidor.kt` busca los partidos de hoy y mañana de los equipos favoritos o marcados con la campana, y pone una alarma exacta un minuto
antes del primero. La alarma inicia un servicio en primer plano que consulta cada 20 segundos (40 con datos móviles) y se apaga al terminar.
`vivo/Vivo.kt` compara cada lectura con lo ya contado y decide los avisos; `VivoTest` lo prueba con partidos reales.
`herramientas/espn.py` relaciona los equipos de ESPN con los de la app. Hay que correrlo después de `exportar.py`.

## Compilar

Requiere JDK 21, el SDK de Android 36 y Gradle 8.14.

```
gradle :app:testDebugUnitTest
gradle :app:assembleRelease
```

Para firmar, crea `firma.properties` en esta carpeta con `almacen`, `alias` y `clave`. No se sube al repositorio.
Sin ese archivo se firma con la clave de depuración. Para actualizar una app ya instalada hay que usar siempre la misma firma.

## Créditos

Letra Saira (SIL OFL), banderas de flag-icons (MIT). Las probabilidades son estimaciones, no consejos de apuestas.
