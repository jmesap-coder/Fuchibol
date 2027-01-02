# Fuchibol web

Partidos, pronósticos y la polla para quien tiene iPhone, sin pasar por la App Store. Se abre en Safari y se agrega a la pantalla de inicio.

## Cómo funciona

1. `datos/` compila el código de la app de Android (`motor/`, `datos/` y `juego/`) y escribe los pronósticos en archivos JSON. Por eso dan lo mismo.
2. `armar.sh` junta la página (`app/`), las banderas de Android, esos datos y a qué Firebase se conecta.
3. `.github/workflows/web.yml` lo repite cada hora y lo publica en GitHub Pages.
4. La página pide a ESPN los marcadores en vivo y habla directo con Firebase para la polla, con los mismos grupos y las mismas reglas de Android.

football-data.co.uk no deja que lo lean desde un navegador, por eso las fuentes se bajan en GitHub y no en el teléfono.

## Qué hay que activar

- En GitHub: Settings > Pages > Source: GitHub Actions.
- En Google Cloud > Credenciales, en el cliente web del proyecto de Firebase: la página como origen de JavaScript y como URI de redireccionamiento (esta última con la barra final).

GitHub apaga las tareas programadas de un repositorio público que pasa 60 días sin cambios. Se vuelven a prender en la pestaña Actions.

## Probarla en el computador

```
cd web/datos && gradle installDist && build/install/datos/bin/datos ../fuentes /tmp/datos && cd ..
sh armar.sh /tmp/datos sitio [google-services.json]
python3 -m http.server -d sitio
```

Sin `google-services.json` la polla queda escondida. Al cambiar los datos de un grupo hay que cambiarlos a la vez en `app/polla.js` y en `polla/` de Android.

## Lo que todavía no tiene

Avisos de gol, tablas y competiciones, simulador, pronóstico de un partido cualquiera, alineaciones y estadísticas.
