# Fuchibol para Android

App nativa (Kotlin y Jetpack Compose) que predice partidos **dentro del teléfono**, sin servidor propio:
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
| ESPN (marcadores públicos, sin documentar) | Marcadores en vivo, horas de los partidos, Liga BetPlay y copas internacionales |

La Liga BetPlay y el Brasileirão usan la regresión general, con los tiros y córners de ESPN. Argentina no los usa porque en la prueba no mejoró. En las copas de Conmebol cuenta también la altura a la que sube el visitante. `herramientas/suramerica.py` prepara esos datos; los números están en `modelo_clubes/REPORTE.md`, versión 4. Este modelo es el esquema 2: la app 2.6 sigue con el suyo, el esquema 1.

## Copas internacionales

`motor/MotorCopas.kt` pone en una misma escala a clubes de ligas distintas: la fuerza en su liga, el nivel de su país y un ajuste propio por sus
resultados en copas. `herramientas/copas.py` lo entrena con 15.200 partidos desde 2016 y exporta `copas.json` y `copas.tsv`. En 2.900 partidos posteriores al
ajuste (julio de 2025 a diciembre de 2026) acertó el 55% y tuvo log-loss de 0,960, frente a 1,049 de repetir las frecuencias históricas.
`juego/Torneos.kt` arma grupos, llaves y chances; `juego/Puestos.kt` guarda a qué lleva cada puesto de cada liga, y hay que revisarlo cuando cambien los reglamentos.

```
FUCHIBOL_VOLCAR=/tmp/elo.tsv FUCHIBOL_BAJADO=<descargas> gradle :app:testDebugUnitTest --tests '*VolcarTest*'
python3 -I herramientas/copas.py --espn <marcadores de copas> --ligas <marcadores de ligas> --elo /tmp/elo.tsv
```

## Copas nacionales

`MotorNacional` (en el mismo archivo) usa el Elo de liga de cada club, un nivel típico por país para los que vienen de más abajo y un ajuste por club.
`herramientas/nacionales.py` lo entrena con 12.500 partidos y exporta `nacionales.json` y `nacionales.tsv`. En 2.259 partidos de julio de 2025 a
diciembre de 2026 acertó el 56% y tuvo log-loss de 0,939, frente a 1,066. En la Copa de Portugal no mejora a las frecuencias históricas.
Orden: `enlaces.py` (después de `espn.py`), `copas.py` y `nacionales.py`. ESPN no publica las copas de Bélgica, Turquía, Grecia, Japón ni Suiza, entre otras.

```
python3 -I herramientas/nacionales.py --espn <marcadores de copas nacionales> --elo /tmp/elo.tsv
```

## Buscador de competiciones

`juego/Buscador.kt` encuentra ligas y copas por nombre, país, apodo o equipo que las juega; `ui/BuscarTabla.kt` es el menú. Las tablas con estrella quedan a la mano en Competiciones.

## Pronósticos y torneos

La app tiene tres pestañas: Partidos, Pronósticos y Competiciones. Pronósticos reúne el partido suelto, la simulación de torneos, los marcadores propios y los aciertos.
`juego/Simulacion.kt` arma ligas, copas, un mundial de 48 y torneos con equipos elegidos, y los juega fecha por fecha desde hoy o desde cero. Quien usa la
app puede fijar cualquier marcador de la fecha que sigue. Las probabilidades de ser campeón salen de repetir el torneo 600 veces desde donde va.

## Datos que vienen dentro de la app

`herramientas/semilla_resultados.py` guarda en `semilla/resultados.csv` los resultados posteriores al modelo con sus tiros al arco, sin cuotas. Conviene correrlo
antes de cada versión. Si a una liga le faltan resultados de partidos que ya debieron jugarse, el pronóstico lo avisa.

## Cuando una fuente falla

`datos/Fuentes.kt` reintenta hasta tres veces lo que puede ser pasajero (sin conexión, 429, 5xx) y respeta la espera que pida el sitio. Si un sitio no
contesta nada, deja de insistir por esa vez. Lo que no llegó se pide solo, sin lo demás, a los diez minutos si se abre la app o a los 15, 30 y 60 en segundo plano.
`Control` (en `datos/Salud.kt`) revisa cada archivo antes de reemplazar el anterior: si cambió de formato, o trae menos del 70% de los resultados
que ya había, se conserva el viejo (lo segundo se acepta si dura una semana). `Salud` guarda cuándo respondió cada fuente; se ve en Ajustes y, si
falla ESPN o pasó un día sin actualizar, también en Partidos. `DescargaTest` lo prueba con un servidor de mentira.

## Actualizar el modelo sin otro APK

La app pregunta una vez al día si en `modelo_app/` de la rama main hay un modelo más nuevo. Solo lo acepta si trae la firma correcta, es del mismo
esquema y, ya en el teléfono, da los mismos pronósticos que Python en casos de ejemplo. Si después falla al cargarlo, vuelve al que trae la app.
Se publican juntos los modelos, el estado de los equipos, el historial y los resultados recientes.

```
python3 -I herramientas/publicar_modelo.py --clave <modelo_privada.pem>   # después de exportar.py y los demás
gradle :app:testDebugUnitTest --tests '*PaquetesTest*' --tests '*ParidadTest*'
```

Sirve para reentrenar el mismo modelo. Si usa un dato nuevo o cambia el código de `motor/`, hay que subir `ESQUEMA` y sacar otro APK. La clave privada no se
sube al repositorio; sin ella no se pueden publicar modelos para las apps ya instaladas. El recuento de aciertos del modelo empieza de nuevo
en la fecha de cierre del nuevo entrenamiento.

## Versiones nuevas de la app

Al abrirse, como mucho cada seis horas, la app lee `version.json` de la última publicación de GitHub Releases (`datos/Versiones.kt`). Si el `versionCode` es mayor que el suyo, lo avisa en
Partidos y en Ajustes (`ui/Actualizar.kt`), baja el APK, comprueba que llegó completo y se lo pasa al instalador de Android, que pide confirmar y solo acepta la misma firma.
La última versión está siempre en https://github.com/jmesap-coder/fuchibol/releases/latest/download/Fuchibol.apk.

Para publicar: sube `versionCode` y `versionName`, pasa todas las pruebas, arma el APK firmado y con `google-services.json`, sube el commit y corre:

```
python3 -I herramientas/publicar_version.py --apk app/build/outputs/apk/release/app-release.apk --rama <rama> --carpeta <destino> --novedad "Qué cambió"
```

Deja un zip con `Fuchibol.apk` y `version.json` en la carpeta y da un enlace ya lleno: se descomprime, se arrastran ahí los dos archivos y se publica.
Van en zip para que el computador no los renombre. Desde la 3.8, la app los encuentra aunque cambien de nombre.
Desde ese momento les llega a todos los que tengan la app. La app mira la publicación marcada como "latest": si algún día se publica otra cosa en Releases, no debe quedar con esa marca.
Además, `AvisoVersion.kt` pregunta cada tres horas aunque la app esté cerrada y manda una notificación, una sola vez por versión y no si la tarjeta ya se vio. Se apaga en Ajustes.
Existe desde la 4.0: a quien tenga una anterior le sale la tarjeta al abrir la app.
`VersionesTest` lo prueba con un GitHub de mentira.

## Alineaciones y cuotas

`vivo/Onces.kt` lee el once confirmado de ESPN y lo compara con los últimos 8 partidos de liga del equipo: es habitual quien arrancó en al menos el 60%.
Los onces ya vistos quedan guardados. El segundo pronóstico sale de las cuotas de la misma fuente, repartiendo el margen de la casa en proporción, y no toca el
del modelo: usar puntajes por jugador se probó aparte y empeoró los aciertos. Se guarda lo que decían las cuotas antes de las alineaciones para mostrar el cambio.

## Horas de los partidos

`Fuentes.HORARIOS` pide a ESPN el calendario del mes de cada liga, porque las otras fuentes casi nunca traen la hora. Solo se guarda la hora confirmada; si no
la hay, se muestra una raya. También entran así los partidos que faltaban en los otros calendarios.

## Avisos en vivo

`vivo/Seguidor.kt` busca los partidos de hoy y mañana de los equipos favoritos o marcados con la campana, y pone una alarma exacta un minuto
antes del primero. La alarma inicia un servicio en primer plano que se apaga al terminar. Cada 5 segundos
(8 con datos móviles) pide una versión liviana del partido, de 2 KB, y cada 20 o 40 el detalle completo, que trae los penaltis; `fundir` junta las dos.
Cada partido tiene su propio `vivo/Vigia.kt`: si la fuente se demora con uno, los avisos de los demás no esperan, y el detalle de un partido tampoco frena
su marcador. `VigiaTest` lo prueba con un reloj simulado. `vivo/Vivo.kt` compara cada lectura con lo ya contado y decide los avisos; `VivoTest` lo prueba con partidos reales.
`herramientas/espn.py` relaciona los equipos de ESPN con los de la app. Hay que correrlo después de `exportar.py`.

Cada partido tiene su propio grupo de notificaciones (`partido-<id>`): el marcador, que se actualiza en silencio, y sus avisos. El marcador del primer
partido ocupa el aviso fijo que Android exige al servicio; cuando termina, el siguiente toma su lugar. Tocar un aviso abre ese partido.

Un gol anulado dice por qué: la fuente solo cuenta que el VAR lo quitó, pero anota en el mismo momento la infracción de ese equipo (fuera de lugar, mano o falta), y de ahí
lo saca `LectorVivo.motivo`. En 27 anulados reales se encontró en 25. Si llega después que el marcador, corrige el aviso sin sonar.

## Lesiones

Solo de los equipos favoritos, con un interruptor en Ajustes (`clases`, bit 32).

- **En el partido:** se avisa cuando la fuente dice que el cambio fue por lesión, o si cambian a alguien menos de cuatro minutos después de atenderlo. A quien atienden y sigue jugando, no.
- **Por fuera:** ESPN tiene un campo de lesiones, pero viene vacío en fútbol. `AvisoLesiones.kt` revisa cada media hora las noticias de ESPN en español de cada equipo y, cada hora, Google Noticias.
  `vivo/Lesiones.kt` busca en los titulares a los jugadores del plantel y descarta regresos, tocayos y rumores. Avisa si lo afirma ESPN, si coinciden dos medios, o si uno nombra
  al jugador completo y al equipo. Tocar el aviso abre la noticia.

La primera revisión de un equipo solo toma nota de quién ya estaba lesionado. Cada lesión se avisa una vez; la siguiente del mismo jugador cuenta como nueva tras 21 días sin noticias.
Si ya se avisó en el partido, solo se vuelve a avisar con lo publicado seis horas después, que suele ser el diagnóstico. Google responde 503 a quien pregunta mucho: en ese caso se descansa dos horas.
`LesionesTest` usa titulares reales; con `FUCHIBOL_RED=1` muestra qué diría hoy ESPN para varios equipos.

## Finales

`datos/Finales.kt` guarda los marcadores finales que se ven en ESPN y con ellos cierra los partidos, los pronósticos y las tablas sin esperar a las
fuentes de resultados, que tardan días. Al abrir la app se piden solo los días con partidos que ya debieron terminar. Cuando llega la fuente de
siempre manda ella, y como el estado se rehace completo, nada se cuenta dos veces.

## Resumen y estadísticas de un partido

`vivo/Ficha.kt` arma el relato (goles, asistencias, cambios, tarjetas, penaltis y revisiones del VAR) y las estadísticas de los dos equipos;
`ui/Ficha.kt` los muestra. Se piden al abrir un partido empezado, cada 15 segundos mientras se juega, y los terminados quedan guardados.
En partidos de liga se busca primero el id en la lista del día. Las ligas menores traen menos estadísticas, o ninguna.
`FichaRedTest` (con `FUCHIBOL_RED=1`, después de `RedTest`) comprueba partidos ya jugados de cada liga y copa.

## Tabla en vivo

Cada partido tiene una pestaña Tabla con las posiciones de su liga o de su grupo; en las eliminatorias de una copa es Llaves. Ahí y en Competiciones, junto a cada equipo que
juega va su marcador parcial, con sus goles primero, y la tabla queda como si los partidos terminaran así: puntos, diferencia, orden y puestos que sube o baja.
`juego/EnJuego.kt` saca los parciales de la última lectura de la fuente; `tabla` y `campana` los suman. La proyección y las probabilidades siguen saliendo solo de partidos terminados.
`EnJuegoTest` comprueba que la tabla en vivo es la misma que queda al terminar.

## Aspecto

`ui/Tema.kt` define los colores (superficies neutras y el verde como único acento), la letra y los tamaños; `ui/Piezas.kt`, la cancha, las
camisetas y los controles. El amarillo se reserva para tarjetas y advertencias.

## La polla con amigos

Tú > Amigos: cada quien entra con Google, crea un grupo o entra con un código, y sus marcadores valen para todos los grupos que siguen esa competición.
Solo aparece si está `app/src/main/assets/google-services.json`, el archivo que entrega Firebase para el paquete `com.fuchibol.app.nuevo`. No se sube al repositorio.
La cuenta es opcional: sin entrar, la app funciona completa y no habla con Firebase.

- `polla/Nube.kt` habla con las cuentas y Firestore por su interfaz web. `polla/Amigos.kt` guarda lo último en el teléfono, sube lo pendiente y baja lo nuevo.
  `polla/Polla.kt` arma la tabla: cada teléfono la calcula con los resultados que ya tiene, así que no hay puntos que alterar en la nube.
- `firebase/firestore.rules` son las reglas que hay que publicar en Firestore. Nadie ve un marcador ajeno ni cambia el suyo desde la hora de inicio guardada. Esa
  hora la ponen los miembros, así que un miembro con la app modificada podría correrla antes del partido. Por eso el servidor anota cuándo llegó cada marcador y la tabla
  no cuenta los que llegaron después de la hora real.
- El pronóstico del modelo es el que tenía el teléfono de la primera persona que puso marcador en ese partido.
- La foto del grupo, de 384 por 384 y unos 30 KB, va dentro de Firestore porque Cloud Storage pide el plan de pago. Está en un documento aparte que cada teléfono baja solo cuando cambia.
- Al salir de un grupo o borrar la cuenta se borran los marcadores de esa persona.

`PollaReglasTest` juega una polla entera con tres teléfonos contra los emuladores de Firebase y prueba las trampas:

```
cd firebase && firebase emulators:start --only auth,firestore --project demo-fuchibol
FUCHIBOL_FIREBASE=1 gradle :app:testDebugUnitTest --tests '*Polla*'
```

## Widgets

Hay dos para la pantalla de inicio: `WidgetPartidos` (el partido que importa de tus equipos, y los que siguen si hay espacio) y `WidgetPolla` (la tabla de un grupo; la flecha pasa al siguiente).
Se ponen desde Ajustes o desde el selector del teléfono. Sus nombres de clase no pueden cambiar: Android borraría los que la gente ya puso.

- `widget/Resumen.kt` decide qué se muestra y lo guarda en `widgets.json`, para poder dibujar sin abrir los modelos, que tarda segundos.
- `widget/Dibujo.kt` elige la forma según el tamaño. Android no deja usar ahí la letra de la app: se usa la angosta del teléfono.
- `widget/Widgets.kt` los mantiene al día. Con la app o el seguimiento en vivo despiertos, cada cambio se dibuja enseguida. Si no, una alarma suena en el próximo cambio y cada dos
  minutos durante un partido; no despierta el teléfono, así que con la pantalla apagada no consulta nada. Dos horas después de un partido del grupo se vuelve a mirar la tabla.

`WidgetsTest` los infla como lo hace la pantalla de inicio, en varios tamaños, y revisa que ningún texto se corte. Con `FUCHIBOL_RED=1` usa escudos reales. Las imágenes del selector
(`w_vista_*.webp`) salen de su prueba `vistas`.

## Partidos pasados

Tocar un resultado en la ficha de un equipo, en Equipos o en "Entre ellos" abre ese partido. `Estado.partidoDe` lo encuentra o, si es anterior a lo que la app sigue, lo arma.
Arriba va lo que decía el modelo antes de jugarse (`Estado.registroDe`) y debajo, el relato de la fuente. Hay dos clases de pronóstico:

- Lo posterior al entrenamiento lo calcula el teléfono antes de incorporar cada resultado.
- Lo anterior viene en `previos.tsv`: `herramientas/previos.py` lo reconstruye desde julio de 2024 con modelos ajustados solo con partidos previos. La app avisa que se calculó
  después y no lo cuenta en los aciertos. En las copas nacionales empieza en julio de 2025. Hay que correrlo cada vez que se reentrene, después de los demás.

Los de selecciones se buscan en ESPN por nombre y día. `PasadosTest` recorre el camino completo; con `FUCHIBOL_RED=1` usa partidos reales.

## Recuento de aciertos

`juego/Aciertos.kt` cuenta los aciertos del modelo y los de la persona por mes, en total y por liga o torneo; `ui/Aciertos.kt` los muestra en Tu juego.
Los del modelo salen solo de partidos posteriores al entrenamiento, con el pronóstico de antes de jugarse.

## Compilar

Requiere JDK 21, el SDK de Android 36 y Gradle 8.14.

```
gradle :app:testDebugUnitTest
gradle :app:assembleRelease
```

Para firmar, crea `firma.properties` en esta carpeta con `almacen`, `alias` y `clave`. No se sube al repositorio.
Sin ese archivo se firma con la clave de depuración. Para actualizar una app ya instalada hay que usar siempre la misma firma.

## Créditos

Letra Archivo (SIL OFL), íconos Material Symbols (Apache 2.0), banderas de flag-icons (MIT). Las probabilidades son estimaciones, no consejos de apuestas.
