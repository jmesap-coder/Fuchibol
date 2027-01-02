# Reporte de análisis de Fuchibol · aplicación Android

**Fecha:** 31/12/2026  
**Alcance:** `android/` (app móvil), contrastada con `app/backend/` y los modelos de `modelo_clubes/` y `modelo_elite/`.  
**Commit analizado:** `22c551e`.  
**Naturaleza del análisis:** revisión estática del código y de los reportes del repositorio; no se ejecutó la app en un dispositivo ni se midió la red en vivo.

## 1. Resumen ejecutivo

La app Android es un **cliente autónomo**: descarga datos públicos directamente, predice dentro del teléfono y notifica localmente. No tiene servidor propio, cuentas, base de datos ni servicio de push remoto. En este repositorio, «serverless» describe esa decisión de arquitectura, no una plataforma de funciones en la nube.

Los pronósticos se apoyan en dos modelos estadísticos entrenados en Python:

- **Clubes:** regresión logística multinomial para el 1X2 y Poisson + Dixon-Coles para marcadores exactos, sobre un motor causal de Elo, ataque/defensa, forma, tiros a puerta y rating de mercado.
- **Selecciones:** regresión logística multinomial regularizada para el 1X2 y Poisson + Dixon-Coles para marcadores, con Elo, ratings de goles, forma, confederación y valor de mercado de la plantilla.

El teléfono **no carga los `.joblib`**: Python exporta los coeficientes y el estado a JSON y un motor Kotlin reproduce la inferencia. Hay pruebas de paridad numérica contra Python. Por tanto, «dejar los modelos en Python» admite dos interpretaciones muy distintas, y conviene separarlas antes de hablar de Rust: mantener Python para **entrenar/exportar** ya es la arquitectura actual; mantener Python para **inferir en cada petición del teléfono** obligaría a añadir un servicio y perdería la predicción sin conexión.

Los cinco cambios de UI/UX propuestos son: activación inicial, navegación por fecha, selector de equipos con recientes, enlaces para compartir pronósticos y transparencia sobre datos viejos o errores. Los cinco cambios de datos/API/persistencia son: acelerar el camino crítico de recolección y avisos, actualización incremental con checkpoint, salud y reintentos por fuente, identidad canónica de equipos y contrato versionado de modelos. El cambio de rendimiento solicitado es el **DAT-1**, que ataca el problema concreto de que un partido lento hoy puede retrasar los avisos de todos los demás.

---

## 2. Por qué es «serverless» y cómo se conecta con las fuentes

### 2.1 Qué significa aquí

En la app Android no hay una API de Fuchibol en medio. El flujo es:

```text
Teléfono
  ├─ assets/datos/        modelos exportados, historial y catálogo
  ├─ filesDir/fuentes/    descargas de fuentes públicas
  ├─ SharedPreferences    favoritos, pronósticos, ajustes y memoria de avisos
  ├─ WorkManager          actualización periódica cada 8 horas
  └─ AlarmManager → servicio en primer plano → NotificationManager
```

El pronóstico se calcula con el motor Kotlin de `motor/`; los datos se guardan en archivos locales; los avisos son notificaciones locales de Android. No hay login, sincronización entre teléfonos ni notificación enviada por un servidor.

Eso permite tres cosas valiosas: **predecir sin conexión**, no custodiar claves ni datos personales en un servidor y tener coste de infraestructura cero. También explica sus límites: cada teléfono descarga por su cuenta, no puede recibir un aviso remoto si el sistema no ejecuta sus alarmas/servicio y una mejora del modelo solo llega con una nueva versión de la APK.

La app web **sí tiene backend**: FastAPI + React, con modelos cargados en Python. Render puede apagar el servicio gratuito por inactividad, pero sigue siendo un servidor. No es la misma arquitectura que la app Android.

### 2.2 Fuentes y forma de conexión

La app se conecta por HTTPS a repositorios y portales públicos, sin claves. No hay un intermediario, un *message broker* ni una cola.

| Fuente | Uso en la app | Forma de acceso |
| --- | --- | --- |
| [football-data.co.uk](https://www.football-data.co.uk/) | Resultados, próximos partidos y cuotas de 38 ligas | CSV por temporada/división en `football-data.co.uk`; peticiones condicionales con `ETag`/`Last-Modified` |
| [datasets/football-datasets](https://github.com/datasets/football-datasets) | Copia diaria de las cinco ligas grandes | CSV desde GitHub; se solapa con football-data y sirve como segunda vía |
| [openfootball/football.json](https://github.com/openfootball/football.json) | Calendarios y resultados de temporada | JSON desde GitHub |
| [martj42/international_results](https://github.com/martj42/international_results) | Resultados de selecciones | Un CSV histórico; la app solo lee las filas recientes |
| [ESPN](https://site.api.espn.com/apis/site/v2/sports/soccer) | Marcadores en vivo, goles, rojas, penaltis, horas, BetPlay, copas, fichas y estadísticas | API pública no documentada; `scoreboard`, `scoreboard/{id}` y `summary?event=` |
| [Transfermarkt](https://github.com/dcaribou/transfermarkt-datasets) | Valor de mercado de selecciones **en el entrenamiento** | No se consulta en tiempo de ejecución; el valor queda dentro de `selecciones.json` |
| Modelos e historial | Coeficientes, Elo, ataque/defensa, forma, catálogo | Generados por `herramientas/exportar.py` y empaquetados en `assets/datos/` |

El detalle está en [Fuentes.kt](android/app/src/main/java/com/fuchibol/app/datos/Fuentes.kt#L17-L64). Las fuentes se descubren en `lista(hoy)`, se descargan en paralelo con un límite de 5 peticiones simultáneas y se guardan en `filesDir/fuentes`; si el archivo ya existe se envían `If-None-Match` e `If-Modified-Since` para recibir solo lo que cambió ([Fuentes.kt:66](android/app/src/main/java/com/fuchibol/app/datos/Fuentes.kt#L66-L98)). Después, `Fuentes.leer()` y `Estado.construir()` rehacen en memoria el estado del modelo y lo entregan a Compose.

Con la configuración vigente y un primer arranque sin archivos previos, la lista llega a **209 peticiones** (incluye mes a mes las copas y los horarios de ESPN). Muchas responderán `304` en ciclos posteriores, pero la lista sigue siendo el punto de partida del ciclo.

### 2.3 Actualización y avisos

- Al abrir la app, `MainActivity.onStart()` llama a `actualizar()`. Si la versión de datos coincide y la última descarga tiene menos de 3 horas, no vuelve a molestar a las fuentes ([App.kt:125](android/app/src/main/java/com/fuchibol/app/App.kt#L125-L137)).
- Un `WorkManager` periódico intenta actualizar cada **8 horas**, con red requerida ([App.kt:44](android/app/src/main/java/com/fuchibol/app/App.kt#L44-L48)).
- Para los partidos seguidos se programa una alarma exacta un minuto antes. Al sonar, se inicia un servicio en primer plano que consulta una versión liviana cada **5 segundos por wifi / 8 por datos móviles**, y el detalle cada **20 / 40 segundos** ([Seguidor.kt:199](android/app/src/main/java/com/fuchibol/app/vivo/Seguidor.kt#L199-L230)).
- La comparación con la lectura anterior decide qué aviso mostrar: goles, penaltis, rojas, inicio/final. La notificación sale con `NotificationManagerCompat`, no con FCM/Firebase ([Seguidor.kt:236](android/app/src/main/java/com/fuchibol/app/vivo/Seguidor.kt#L236-L247)). Por eso no hay «push» en el sentido estricto: es un aviso local disparado por el propio teléfono.

Para que exista push real con la app cerrada, hace falta un emisor con credenciales de FCM y, por tanto, un backend (aunque sea una función serverless). Sin él, la única vía es el servicio local/alarma que ya existe, y el sistema operativo puede limitarla.

---

## 3. Qué modelos se usan para pronosticar

| Ámbito | Modelo final para 1X2 | Modelo para marcadores | Datos y artefacto |
| --- | --- | --- | --- |
| Clubes, ligas | Regresión logística multinomial sobre variables causales | Dos regresiones de Poisson + corrección Dixon-Coles; la matriz se reescala para que su 1X2 coincida con el del clasificador | `modelo_clubes/modelos/clubes.joblib`; en el teléfono, `clubes.json` |
| Selecciones | Regresión logística multinomial regularizada (C=0,01) | Poisson + Dixon-Coles reescalado al 1X2 | `modelo_elite/modelos/predictor.joblib`; en el teléfono, `selecciones.json` |
| Colombia (Liga BetPlay) | Regresión logística propia, con `elo_d` y `log_lam` como variables, entrenada aparte | El mismo esquema Poisson/Dixon-Coles | `clubes.json`, sección `colombia`; se entrenó con datos posteriores a mayo de 2025 |
| Copas internacionales y nacionales | Modelo de fuerzas tipo Poisson; no usa el clasificador de ligas | Poisson con fuerza por club, nivel por país y ajuste por resultados de copa | `copas.json` y `nacionales.json`, con sus parámetros calibrados |

Detalles relevantes:

- **No hay redes neuronales, LLM ni inferencia remota.** El modelo final es deliberadamente simple. LightGBM, logit ordinal y ensambles se probaron, pero no superaron de forma significativa a la logística multinomial y se descartaron para no añadir complejidad ([REPORTE de clubes](modelo_clubes/REPORTE.md#L52-L56)).
- El motor de variables de clubes incluye Elo con localía por liga, ataque/defensa de goles, ataque/defensa de tiros a puerta, forma ajustada por rival, un rating de mercado construido con cuotas anteriores y contexto de liga. El de selecciones incluye Elo, ratings de goles, forma, confederación, experiencia y valor de mercado de la plantilla.
- **Desempeño declarado en los reportes:** clubes v2, log-loss 1,0079 y 49,9 % de acierto en 28.679 partidos de prueba; selecciones, log-loss 0,857 y 61,2 % de acierto en 5.210 partidos. Son estimaciones estadísticas, no recomendaciones de apuesta.
- El teléfono no reentrena los coeficientes. Aplica resultados nuevos y actualiza Elo, ataque, defensa, forma y demás estado; los coeficientes exportados permanecen fijos hasta que se entrene y exporte de nuevo.
- La paridad entre Python y Kotlin está cubierta por `ParidadTest`: compara probabilidades, goles esperados, Elo y la matriz de marcadores con tolerancia de 1e-6 ([ParidadTest.kt](android/app/src/test/java/com/fuchibol/app/ParidadTest.kt#L15-L60)).
- Los avisos en vivo no usan el modelo: goles, rojas y penaltis salen de ESPN. El modelo solo interviene en el «pronóstico del día» previo al partido.

Limitaciones que condicionan cualquier mejora futura: no hay alineaciones, lesiones ni fichajes en el modelo final; la cobertura histórica de Argentina y Brasil en el entrenamiento se queda en diciembre de 2024, aunque la app incorpora resultados posteriores mediante su motor; y algunas fuentes, especialmente ESPN, no tienen contrato público ni SLA.

---

## 4. Los 10 cambios

**Esfuerzo:** S = pequeño, M = medio, L = grande. Es una estimación relativa, no una promesa de calendario. Los cinco primeros son UI/UX; los cinco siguientes son datos, APIs, persistencia o arquitectura de backend. La app móvil no tiene backend propio: en esa segunda lista, «back» significa la capa de datos/API que hoy vive en el teléfono o en el backend web si se decide centralizar.

### 4.1 UI/UX

#### UI-1 · Convertir el primer arranque en una activación útil

**Hoy:** la app arranca con favoritos vacíos y `avisos = false` ([App.kt:55](android/app/src/main/java/com/fuchibol/app/App.kt#L55-L68)). No hay una pantalla de inicio que explique lo más valioso: elegir equipos y recibir avisos. El permiso de notificaciones solo se pide cuando se toca una campana o un interruptor en Ajustes, y si el usuario lo deniega de forma permanente no hay un camino claro a los ajustes del sistema ([Avisos.kt:33](android/app/src/main/java/com/fuchibol/app/ui/Avisos.kt#L33-L49)).

**Cambio:** un onboarding corto, opcional y saltable de tres pasos: 1) elegir 1-3 equipos o selecciones; 2) explicar qué se avisará y pedir el permiso con contexto; 3) ofrecer una notificación de prueba. Añadir en Inicio una tarjeta persistente «Elige tus equipos y activa avisos» mientras no haya favoritos. Si el permiso está denegado permanentemente, mostrar un botón a los ajustes de notificación del sistema, no volver a pedirlo en bucle.

**Impacto:** descubre la función diferencial de la app y reduce los avisos perdidos por falta de permiso.  
**Esfuerzo:** M.

#### UI-2 · Navegar por fecha y filtrar, en vez de recorrer 270 días

**Hoy:** Partidos solo permite moverse por una tira horizontal de días entre −150 y +120 días respecto a hoy ([Partidos.kt:46](android/app/src/main/java/com/fuchibol/app/ui/Partidos.kt#L46-L56)). No hay selector de calendario, botón «Hoy», búsqueda por equipo ni filtro «solo mis equipos». Para consultar un partido de la semana pasada o de dentro de dos meses hay que deslizar una tira muy larga.

**Cambio:** un botón «Hoy» y un icono de calendario que abra un selector de fecha; mostrar la fecha elegida en la cabecera; recordar la última fecha visitada. Añadir chips de filtro «Todos / Mis equipos / Con campana» y una acción «ir al próximo partido de mis equipos». En un partido concreto, permitir saltar a su fecha desde el detalle.

**Impacto:** es probablemente la mayor fricción de uso diario. Reduce gestos y hace navegable el calendario completo.  
**Esfuerzo:** S-M.

#### UI-3 · Selector de equipos con recientes, favoritos y búsqueda global

**Hoy:** al abrir el selector, la lista depende de una liga preseleccionada (`COL` por defecto salvo que ya haya rival) y de una fila horizontal con todas las competiciones. Para encontrar un club de otra liga hay que recordar en cuál juega, desplazar la fila o empezar a escribir; la búsqueda global sí existe, pero solo cuando ya hay texto ([Predecir.kt:121](android/app/src/main/java/com/fuchibol/app/ui/Predecir.kt#L121-L143)).

**Cambio:** añadir secciones «Recientes», «Favoritos» y «Todos»; guardar los últimos equipos consultados; ofrecer la búsqueda global desde el primer foco; y mostrar una sugerencia de la liga del rival ya elegido. Mantener el selector por liga como acceso secundario, no como puerta de entrada.

**Impacto:** reduce el tiempo hasta una predicción y hace que los equipos habituales estén a un toque.  
**Esfuerzo:** S.

#### UI-4 · Compartir un pronóstico con enlace, no solo con texto

**Hoy:** se puede compartir un pronóstico únicamente desde el detalle de un partido, y se comparte texto plano sin enlace ([Partido.kt:48](android/app/src/main/java/com/fuchibol/app/ui/Partido.kt#L48-L52)). En la pantalla principal de Predecir no hay acción de compartir. La app ya sabe abrir un partido desde un `Intent` cuando se pulsa un aviso, pero no lo aprovecha para enlaces externos.

**Cambio:** añadir «Compartir» en la pantalla de predicción y generar un enlace al partido concreto (App Link o *deep link* con *fallback* web). Al abrirlo, restaurar equipos, sede, torneo y fecha, no solo abrir la pestaña. Es reutilizable el mismo mecanismo de `MainActivity.PARTIDO` que ya usan las notificaciones. Si el proyecto no tiene aún una URL web pública, usar un esquema propio mientras se decide el dominio.

**Impacto:** convierte una captura en distribución; además prepara la app para campañas, notas de prensa y enlaces desde la web.  
**Esfuerzo:** M.

#### UI-5 · Decir con claridad de cuándo son los datos y qué falló

**Hoy:** el estado de datos solo se ve en Ajustes, como «Última revisión: ...» ([JugarYAjustes.kt:94](android/app/src/main/java/com/fuchibol/app/ui/JugarYAjustes.kt#L94-L101)). El detalle de una predicción no muestra la fecha hasta la que llegan los datos. Si falla una fuente pero otras responden, la app apenas lo refleja; si falla todo, Partidos muestra un texto genérico. Y un fallo al abrir los datos locales propone «Reinstala la app» ([Aplicacion.kt:30](android/app/src/main/java/com/fuchibol/app/ui/Aplicacion.kt#L30-L33)), que no es una acción de recuperación razonable.

**Cambio:** mostrar «Datos hasta dd/mm» por competición, una insignia de frescura en la predicción y un aviso cuando la fecha de referencia tenga más de X días. Si hay fallo parcial, indicar «actualizado parcialmente» y qué competiciones quedaron atrasadas. Sustituir «Reinstala la app» por «Reintentar» y un mensaje con diagnóstico básico; añadir un estado vacío con acción en vez de un callejón sin salida.

**Impacto:** confianza y soporte. El usuario entiende si el pronóstico usa datos de ayer o de hace un mes, y deja de culpar a la app por un dato viejo.  
**Esfuerzo:** M.

### 4.2 Datos, APIs y persistencia

#### DAT-1 · Acelerar el camino crítico de recolección y avisos (cambio de rendimiento solicitado)

**Hoy:** la recolección y los avisos tienen dos cuellos de botella distintos.

1. **Actualización masiva:** `Fuentes.bajar()` lanza todas las peticiones y espera a que terminen todas antes de rehacer el estado ([Fuentes.kt:66](android/app/src/main/java/com/fuchibol/app/datos/Fuentes.kt#L66-L70)). La primera carga puede llegar a 209 peticiones con un límite de 5 simultáneas. No hay prioridad entre «lo que el usuario necesita ahora» y «lo que puede esperar».
2. **Avisos en vivo:** `traer()` lanza una petición por partido seguido y espera con `awaitAll` a la más lenta antes de llamar a `contar()` ([Seguidor.kt:209](android/app/src/main/java/com/fuchibol/app/vivo/Seguidor.kt#L209-L250)). Un partido con una petición colgada puede retrasar el aviso de gol de todos los demás hasta el timeout (hasta 15 s de lectura). Además, los penaltis que no son gol y las revisiones del VAR solo aparecen en el detalle, que se pide cada 20/40 s; por diseño, esos avisos pueden llegar tarde.

**Cambio:** separar el trabajo en una **vía rápida** y una **vía de fondo**, y desacoplar la entrega de avisos de la recuperación de todos los partidos.

- Al abrir la app, mostrar primero el estado guardado y lanzar en segundo plano la actualización completa. En la vía rápida, pedir primero los partidos de hoy, los equipos favoritos y las competiciones activas; dejar el resto para la cola de fondo.
- En vivo, lanzar una corrutina por partido y consumir las respuestas con un `Channel`/`select`: el primer partido que responda se compara y notifica sin esperar a los demás. Poner un timeout corto (por ejemplo, 3 s) a la lectura liviana y reintentar en el siguiente ciclo, sin bloquear el resto.
- Reducir la ventana del detalle mientras el partido está activo (por ejemplo, 10-15 s en wifi y solo para los partidos en juego) y volver al ritmo actual cuando el partido está en descanso o terminado. Idealmente, pedir el detalle en cuanto el marcador cambie, no solo por calendario.
- Si hay varios partidos seguidos de la misma liga, evaluar una petición agrupada por liga/día frente a N peticiones individuales, eligiendo la que menos transferencia use. No aumentar a ciegas la concurrencia: aplicar límite por host y respetar `Retry-After`.
- Mantener la deduplicación por `Memoria` y la generación de avisos actual, pero pasarla a un **registro local de eventos pendientes** de forma que un fallo de notificación no se convierta en un aviso perdido ni duplicado.

**El límite del «sin servidor»:** con el proceso cerrado, Android puede no ejecutar el servicio local. Para push real, fiable y con la app cerrada hace falta un emisor FCM. Eso exige un backend con credenciales (puede ser una función serverless o un servicio Rust) y una suscripción por dispositivo. No es posible tener a la vez «cero backend» y push remoto real. La mejora local propuesta no cambia la arquitectura; la vía FCM sería un segundo carril, opcional, para quien acepte ese coste.

**Impacto:** el aviso de gol deja de depender del partido más lento y del timeout; los penaltis/VAR tienen una ventana menor; la primera pantalla puede mostrarse antes y la actualización completa deja de ser bloqueante. Es el cambio con mejor relación impacto/esfuerzo para la queja de velocidad.  
**Esfuerzo:** M en la parte local; M-L si se añade FCM y su emisor.

#### DAT-2 · Actualización incremental con checkpoint, en vez de reconstruir todo

**Hoy:** cada vez que se anota un final nuevo en vivo, `porIncorporar` sube y se vuelve a llamar a `Estado.construir()` ([App.kt:116](android/app/src/main/java/com/fuchibol/app/App.kt#L116-L134)). Esa función lee los archivos descargados, procesa el historial precalculado y reproduce en orden los resultados del estado del modelo ([Estado.kt:85](android/app/src/main/java/com/fuchibol/app/datos/Estado.kt#L85-L195)). Con 48.134 filas de historial en los recursos y varios miles de resultados de fuentes, no es gratis. Hacerlo tras cada final, y no solo tras una actualización completa, castiga CPU y batería justo cuando el teléfono está siguiendo un partido.

**Cambio:** guardar un **checkpoint serializado** del estado procesado (modelo, Elo, ratings, historial, hashes de fuente) y un registro de eventos posteriores. Al arrancar o recibir un final, cargar el checkpoint y aplicar solo lo nuevo; hacer una reconstrucción completa periódica o cuando cambie el esquema/modelo, para reconciliar correcciones tardías. Puede ser un archivo comprimido versionado; si se prefiere una base, SQLite/Room es útil para el registro de eventos y metadatos, no para consultar los 48.000 partidos del historial local.

**Impacto:** menos tiempo de CPU y menos batería por actualización; la app responde antes tras un final. También hace más viable mantener el modelo local y el modo offline.  
**Esfuerzo:** M-L.

#### DAT-3 · Salud de fuentes, reintentos y degradación explícita

**Hoy:** cada petición se envuelve en `runCatching` y un fallo se convierte en `-1` ([Fuentes.kt:67](android/app/src/main/java/com/fuchibol/app/datos/Fuentes.kt#L67-L98)). El resumen solo cuenta códigos 200/304 y `Sincro.SIN_RED` si no hubo ninguno. No se distingue «sin internet», «404 porque cambió la URL», «429 por exceso de peticiones» o «el JSON cambió de formato». Si una fuente falla y las demás responden, la app puede considerarse actualizada con una competición atrasada sin avisar.

**Cambio:** registrar por fuente el último éxito, código HTTP, bytes, filas parseadas, errores y ETag; reintentar con espera exponencial y `Retry-After`; limitar por host; y usar una fuente primaria con *fallback* explícito en vez de descargar siempre las dos copias de las cinco ligas grandes. Exponer esa salud en el diagnóstico y en la UI de frescura. Una tabla SQLite de fuentes o un JSON local es suficiente; no hace falta un servicio externo.

**Impacto:** detecta temprano un cambio de API o una fuente caída, evita datos viejos silenciosos y ahorra peticiones redundantes. Es la contrapartida técnica de UI-5.  
**Esfuerzo:** M.

#### DAT-4 · Identidad canónica de equipos entre fuentes

**Hoy:** un club se identifica por `PAIS|Nombre` y las fuentes se traducen con alias y normalización de texto ([Partidos.kt:70](android/app/src/main/java/com/fuchibol/app/datos/Partidos.kt#L70-L80)). Cuando no hay coincidencia se crea una clave nueva. Existen parches manuales como `RENOMBRADOS` para tres equipos ([Partidos.kt:224](android/app/src/main/java/com/fuchibol/app/datos/Partidos.kt#L224)). ESPN tiene sus propios IDs y se traducen mediante `espn.json`, pero las ligas de otras fuentes dependen de nombres. Un cambio de nombre, una transliteración o un ascendido pueden fragmentar el historial y hacer que un equipo empiece con ratings nuevos.

**Cambio:** crear una tabla canónica con un ID estable por club/selección y alias por proveedor (`source`, `source_id`, `alias`, vigencia). Usar ese ID en el motor, el historial, la clave de partido, la exportación y las pruebas. Migrar los assets actuales con una tabla de equivalencias y verificar que un mismo club no genera dos entradas. No es necesario convertir todo a una base de datos relacional; lo importante es que la identidad no dependa de la ortografía.

**Impacto:** continuidad del Elo y de los ratings a través de renombres, ascensos y descensos; menos duplicados; base sana para una futura API Rust y para compartir catálogo entre web y móvil.  
**Esfuerzo:** L (requiere migración y pruebas de datos).

#### DAT-5 · Contrato versionado y modelo independiente de la APK

**Hoy:** los JSON de modelos se generan con `herramientas/exportar.py` y se empaquetan en la APK. El motor Kotlin depende de la forma exacta de esos archivos (muchas claves y arrays posicionales) y no hay un manifiesto con versión de esquema. La versión visible es la de la app (`VERSION = 10`, `versionCode = 10`) ([App.kt:84](android/app/src/main/java/com/fuchibol/app/App.kt#L84), [build.gradle.kts:23](android/app/build.gradle.kts#L23)). Un reentrenamiento que cambie el export exige publicar una APK nueva, y una APK vieja puede leer un paquete incompatible sin aviso.

**Cambio:** añadir un `manifest.json` con `schemaVersion`, `modelVersion`, fecha de entrenamiento, versión mínima de la app, hashes y tamaño. Validar al cargar y fallar con un mensaje claro si no hay compatibilidad. Opcionalmente, publicar un «paquete de modelo» firmado (JSON + metadatos) en un CDN o en GitHub Releases para actualizar sin esperar a la tienda, manteniendo el paquete incluido en la APK como *fallback*. El entrenamiento y la exportación siguen en Python; Rust, si se usa, consume el mismo contrato.

**Impacto:** iteración más rápida y segura del modelo, rollback sencillo y compatibilidad explícita entre versiones. También permite que web, Android y un futuro servicio compartan una misma definición.  
**Esfuerzo:** M-L.

---

## 5. ¿Se puede rehacer el backend con Rust y dejar los modelos en Python?

### 5.1 Primero: ¿qué «back» se quieres rehacer?

Hay dos realidades distintas en el repositorio:

1. **App Android:** no tiene backend. La inferencia se ejecuta en Kotlin, a partir de coeficientes exportados. No hay servicio que sustituir por Rust. Si se le añade un backend, no es un *rewrite*: es una arquitectura nueva, y habría que decidir si el pronóstico sigue siendo local (offline) o pasa a depender de la red.
2. **App web:** sí tiene un backend FastAPI que carga los `.joblib`, expone `/predecir`, `/equipos`, `/ligas`, etc., y cachea predicciones. Ese sí se puede escribir en Rust.

### 5.2 Respuesta corta

**Sí, es posible, con una condición: no intentes portar la inferencia a Rust si los modelos deben seguir ejecutándose en Python.** La opción recomendable es mantener Python como servicio de modelos y usar Rust para todo lo demás: API, recolección, caché, validación, identidad canónica, base de datos y despacho de notificaciones. La otra opción —un Rust que llame a Python en proceso (PyO3) o un Python importado como librería— es técnicamente posible, pero añade empaquetado, GIL y complejidad de despliegue sin ventajas claras para este tamaño.

No hay forma razonable de que Rust lea un `.joblib` directamente: ese formato es un pickle de Python con clases de scikit-learn. Rust puede ejecutar un modelo exportado a ONNX, pero eso ya no sería «el modelo en Python» en tiempo de ejecución. El modelo final —logística multinomial + Poisson— es lo bastante simple para portarlo, pero habría que mantener paridad con Python, versiones de coeficientes y pruebas; es trabajo de ingeniería que no mejora la calidad del pronóstico.

### 5.3 Arquitectura viable recomendada

```text
Android / Web
      │  HTTPS/JSON
      ▼
Rust (Axum/Tokio)
  ├─ API, validación, versionado de contrato
  ├─ recolección y normalización de fuentes
  ├─ caché de respuestas y predicciones
  ├─ base de datos (fuentes, suscripciones, tokens FCM)
  └─ despacho FCM
      │  HTTP/gRPC local o una cola
      ▼
Servicio Python de inferencia
  ├─ carga los .joblib
  ├─ ejecuta Predictor / Sistema
  └─ devuelve JSON con el contrato acordado
```

La web actual ya está muy cerca de la parte Python: los modelos se cargan una vez, hay una caché LRU de 512 predicciones y una petición repetida cuesta unos milisegundos. Rust no haría más rápida esa inferencia. En cambio, sí puede ordenar y acelerar la ingestión de muchas fuentes, la caché de datos y el despacho de avisos, que es donde está el trabajo real.

### 5.4 Qué se gana y qué se paga

**A favor de Rust:**

- Concurrencia real y control de timeouts por petición, ideal para 200 fuentes y para no bloquear avisos.
- Binario pequeño, consumo de memoria bajo para la capa API y compilación estática.
- Un lugar natural para la cola de eventos, la salud de fuentes, los IDs canónicos y FCM.
- Si se centraliza la recolección, se elimina la descarga repetida de 209 fuentes por cada teléfono y se puede servir un paquete normalizado o un delta.

**En contra:**

- Si Python sigue siendo el servicio de inferencia, el proceso Python y sus 290-330 MB de memoria (según el [README de la app](app/README.md#L212-L215)) siguen existiendo. Rust no los elimina.
- Dos servicios que desplegar, versionar, monitorizar y arrancar. Los arranques en frío y los límites de memoria pueden ser peores que ahora, sobre todo en planes gratuitos.
- La app Android perdería su independencia si las predicciones pasaran a depender del servicio. Para conservar el modo offline habría que mantener el motor Kotlin y usar el backend solo para datos, modelos y notificaciones.
- El backend web actual es pequeño. El coste de migración puede superar la ganancia si el objetivo es solo «poner Rust».

### 5.5 Recomendación práctica

1. **No rehacer el motor de la app móvil en Rust.** Ya funciona en Kotlin, está probado contra Python y no es el cuello de botella. Mantenerlo es la decisión correcta para el producto actual.
2. **Si se quiere un backend central**, empezar por un servicio Python de inferencia con el mismo contrato JSON que ya usa la app, y delante un gateway Rust. El gateway puede encargarse de la recolección y de FCM. Mantener la app con predicción local y usar el backend como optimización opcional.
3. **No portar la matemática a Rust** salvo que se mida una necesidad concreta de latencia o que se quiera eliminar el runtime Python. En ese caso, exportar a ONNX o reimplementar con pruebas de paridad, pero asumir que ya no se cumple «modelos en Python» en inferencia.
4. **Separar los significados de «dejar los modelos en Python»:** si significa *entrenamiento y artefactos*, ya se cumple y se puede conservar; si significa *inferencia en producción*, el teléfono actual no lo cumple (usa Kotlin) y habría que aceptar un servicio online.

Un backend Rust es una buena solución para **recolectar, normalizar, cachear y empujar**; no es una solución mágica para la precisión, ni una forma de conservar la app offline si se decide que la inferencia sea central. Si el objetivo real es el push fiable con la app cerrada, Rust + FCM es un camino coherente; si el objetivo es solo velocidad de la app actual, los cambios locales DAT-1 y DAT-2 son más rentables.

---

## 6. Orden recomendado y cómo medir

### Fase 0 · Medir antes de tocar

Instrumentar, sin cambiar el producto:

- tiempo entre el evento de ESPN (el `wallclock` que ya usa `herramientas/medir_demora.py`) y la notificación mostrada, con percentiles P50/P95;
- tiempo de `Fuentes.bajar()`, número de fuentes OK/304/error y bytes por ciclo;
- duración y frecuencia de `Estado.construir()`;
- tasa de concesión del permiso de notificaciones y de activación de favoritos.

### Fase 1 · Lo que más se nota

- **DAT-1** en su parte local (eliminar `awaitAll` del camino de avisos, timeouts cortos y detalle adaptativo).
- **UI-1** (favoritos + permiso + prueba).
- **UI-2** (fecha y filtros).

### Fase 2 · Fiabilidad y coste

- **DAT-3** (salud de fuentes y reintentos).
- **DAT-2** (checkpoint y actualización incremental).
- **UI-3** (recientes/búsqueda) y **UI-5** (frescura y errores).

### Fase 3 · Producto y plataforma

- **DAT-4** (IDs canónicos) y **DAT-5** (contrato y paquetes de modelo).
- **UI-4** (deep links).
- Solo si el producto exige avisos con la app cerrada o sincronización multi-dispositivo: FCM + gateway Rust + servicio Python de inferencia.

No conviene empezar por Rust. Primero hay que medir el camino crítico y corregir los cuellos de botella locales; después se sabrá si el siguiente límite es realmente la arquitectura y no el `awaitAll` de turno.

---

## 7. Alcance y observaciones finales

- El análisis es estático: se revisaron el código Kotlin, los scripts de exportación, el backend FastAPI, los `.joblib` referenciados y los reportes de los modelos. No se ejecutaron la app, sus pruebas instrumentadas ni una campaña de red real. Las cifras de rendimiento de los modelos provienen de los reportes del repositorio.
- El conteo de 209 peticiones en el primer ciclo se deriva de la lógica de `Fuentes.lista()` con la fecha de análisis (31/12/2026) y sin archivos previos; no es un número fijo para siempre. Con la caché y los `304`, el número de descargas reales baja.
- No se modificó ningún archivo de la app. Este documento es una propuesta priorizada, no un registro de cambios implementados.
- La app sigue siendo un ejemplo coherente de cliente autónomo: el mayor valor está en la combinación de predicción local, datos públicos y avisos; el mayor riesgo está en la fragilidad de esas fuentes y en la falta de un push remoto real. Las propuestas intentan reducir ese riesgo sin convertirla en una app dependiente de servidor.
