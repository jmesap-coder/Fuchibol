# FUCHIBOL · app web

Aplicación web sobre los dos modelos del repositorio: [`modelo_elite`](../modelo_elite) (selecciones) y
[`modelo_clubes`](../modelo_clubes) (clubes). Calcula la probabilidad de victoria, empate y derrota, los
marcadores más probables y explica en lenguaje sencillo por qué el modelo piensa lo que piensa.

**La app no reentrena ni modifica los modelos.** Carga los `.joblib` tal como están y los usa para predecir.

> Probabilidades estimadas por modelos estadísticos. **No es un consejo de apuestas.**

| Inicio | Predicción |
| --- | --- |
| ![Inicio](docs/capturas/inicio.png) | ![Predicción](docs/capturas/prediccion.png) |
| **Mapa de marcadores y explicación** | **En el móvil** |
| ![Mapa de calor y factores](docs/capturas/mapa-y-factores.png) | <img src="docs/capturas/prediccion-movil.png" alt="Predicción en el móvil" width="300"> |
| **Equipo** | **Cara a cara** |
| ![Equipo](docs/capturas/equipo.png) | ![Cara a cara](docs/capturas/cara-a-cara.png) |
| **Ligas (modo claro)** | **Acerca del modelo** |
| ![Ligas](docs/capturas/ligas-claro.png) | ![Acerca del modelo](docs/capturas/acerca.png) |

## Pantallas

- **Inicio.** Selector Selecciones/Clubes, buscador con autocompletado (bandera o escudo), sede
  (local, neutral o visitante) y torneo. En clubes se pueden añadir cuotas para afinar con el mercado.
- **Predicción.** Barra 1X2 animada, goles esperados, mapa de calor de marcadores de 0-0 a 5-5, los 5
  marcadores más probables, alerta de empate, nivel de confianza y los factores que más pesan (Elo,
  forma, valor de mercado, localía, cara a cara). La predicción vive en la URL: se puede compartir.
- **Equipo.** Forma reciente, evolución del Elo (2, 5, 10 años o todo) y últimos partidos.
- **Cara a cara.** Balance histórico, comparación de los dos equipos, Elo de ambos e historial directo.
- **Ligas.** Las 38 ligas de clubes y, en cada una, los equipos ordenados por fuerza estimada.
- **Acerca del modelo.** Métricas de la prueba final, calibración, el empate y los límites, tomados
  de los `REPORTE.md`.

Modo oscuro por defecto y modo claro; diseño para móvil primero; navegable con teclado y lector de
pantalla (auditado con axe-core).

---

## Arrancar en Windows (sin Docker)

Requisitos: **Python 3.11 o superior** (probado con 3.12) y **Node.js 22** (o 20.19+).

1. Clona el repositorio y entra en la carpeta:

   ```powershell
   git clone https://github.com/jmesap-coder/Fuchibol.git
   cd Fuchibol
   ```

2. Instala las dependencias (la primera vez tarda unos minutos). Doble clic en **`app\instalar.bat`**, o:

   ```powershell
   .\app\instalar.bat
   ```

   Crea el entorno virtual `app\backend\.venv`, instala los paquetes de Python y ejecuta `npm ci`.

3. Arranca la app. Doble clic en **`app\iniciar.bat`**, o:

   ```powershell
   .\app\iniciar.bat
   ```

   Levanta el backend en <http://127.0.0.1:8000> (documentación interactiva en `/docs`), espera a que
   carguen los modelos (unos 3 s), levanta el frontend y abre <http://localhost:5173> en el navegador.
   **Ctrl+C** detiene los dos.

### Con VS Code

1. Abre la **carpeta raíz del repositorio** (no `app/`) y acepta instalar las extensiones recomendadas.
2. Si no lo hiciste antes: *Terminal → Ejecutar tarea… → FUCHIBOL: instalar*.
3. *Terminal → Ejecutar tarea… → **FUCHIBOL: iniciar todo***. Abre dos terminales: backend con recarga
   automática y frontend.
4. Para depurar: pestaña *Ejecutar y depurar* → **FUCHIBOL completo (depurar)** (puntos de interrupción
   en Python y en el navegador Edge).
5. *Terminal → Ejecutar tarea de prueba* ejecuta todas las comprobaciones (lint, tipos, tests y build).

### En macOS o Linux (o a mano)

```bash
# Backend
cd app/backend
python3 -m venv .venv && source .venv/bin/activate
pip install -r requirements-dev.txt
uvicorn fuchibol_api.main:app --reload --port 8000

# Frontend (otra terminal)
cd app/frontend
npm ci
npm run dev        # http://localhost:5173
```

En desarrollo, Vite reenvía `/api/*` al backend local, así que no hay que configurar nada más.

## Con Docker

```bash
docker compose up --build
```

Abre <http://localhost:8080> (la API queda también en <http://localhost:8000/docs>). nginx sirve el
frontend y reenvía `/api` al backend.

> El `docker-compose.yml` y los dos `Dockerfile` están escritos pero **no se han probado** en este
> equipo (no tiene Docker). Lo que sí se comprobó: la API funciona con solo los archivos que copia la
> imagen (código de cada modelo, sus `.joblib` y el historial precalculado: unos 5 MB).

---

## Estructura

```
app/
├── backend/                     FastAPI
│   ├── fuchibol_api/
│   │   ├── main.py              crea la app (CORS, gzip, routers)
│   │   ├── modelos.py           carga los dos modelos una sola vez y el catálogo de equipos
│   │   ├── prediccion.py        predicción, matriz de marcadores, confianza y explicación
│   │   ├── historial.py         últimos partidos, Elo en el tiempo y cara a cara
│   │   ├── catalogo.py          nombres en español, banderas, torneos
│   │   ├── esquemas.py          modelos Pydantic de entrada y salida
│   │   └── routers/             /salud /equipos /ligas /torneos /predecir /historial /h2h
│   ├── datos/                   historial precalculado (csv.gz)
│   ├── scripts/precalcular_historial.py
│   ├── tests/                   pytest (40 tests)
│   └── Dockerfile
├── frontend/                    React + Vite + TypeScript + Tailwind + shadcn/ui
│   ├── src/
│   │   ├── paginas/             Inicio, Predicción, Equipo, Cara a cara, Ligas, Acerca
│   │   ├── components/          selector de equipos, gráficos (Recharts), predicción, ui/ (shadcn)
│   │   ├── hooks/consultas.ts   llamadas a la API con TanStack Query
│   │   └── lib/                 cliente de la API, tipos, formato, datos de los reportes
│   ├── scripts/                 e2e con teclado y auditoría de accesibilidad
│   ├── Dockerfile, nginx.conf, vercel.json
├── scripts/                     instalar.ps1, iniciar.ps1, comprobar.ps1
├── instalar.bat, iniciar.bat
└── docs/capturas/
```

## API

Documentación interactiva en <http://127.0.0.1:8000/docs>.

| Método | Ruta | Para qué |
| --- | --- | --- |
| GET | `/salud` | Estado de la API y fecha hasta la que llegan los datos de cada modelo |
| GET | `/equipos?tipo=club&q=madrid&liga=SP1` | Buscar selecciones o clubes (sin tildes, en español o inglés) |
| GET | `/ligas` | Las 38 ligas de clubes |
| GET | `/torneos` | Torneos de selecciones e importancia que les da el modelo |
| POST | `/predecir` | Predicción completa de un partido |
| GET | `/historial/{equipo}?tipo=seleccion` | Últimos partidos, forma y evolución del Elo |
| GET | `/h2h?local=…&visitante=…&tipo=…` | Comparación e historial directo |

Ejemplo:

```bash
curl -X POST http://127.0.0.1:8000/predecir -H "Content-Type: application/json" \
  -d '{"tipo":"seleccion","local":"Colombia","visitante":"Argentina","sede":"neutral","torneo":"FIFA World Cup"}'
```

```json
{
  "probabilidades": { "local": 0.177, "empate": 0.286, "visitante": 0.537 },
  "resumen": "Argentina es favorito: gana en el 54 % de los escenarios. …",
  "goles_esperados": { "local": 0.85, "visitante": 1.59 },
  "matriz_marcadores": [[0.101, 0.128, …], …],
  "top_marcadores": [{ "marcador": "1-1", "probabilidad": 0.135 }, …],
  "alerta_empate": true,
  "confianza": { "nivel": "media", … },
  "factores": [{ "clave": "forma", "titulo": "Forma reciente", "texto": "…", "favorece": "visitante", … }, …]
}
```

Los clubes se identifican como `PAÍS|Nombre` (por ejemplo `ESP|Real Madrid`), porque cada país tiene su
propia escala de Elo y solo se predicen partidos entre clubes del mismo país.

### Cómo funciona por dentro

- **Una sola carga.** Los dos `.joblib` se cargan al arrancar (unos 2 s) y se reutilizan en cada
  petición. Las predicciones se guardan en una caché LRU: repetir un partido cuesta unos 3 ms.
- **Mismos números que los modelos.** `/predecir` llama a `Predictor.predecir` y a `Sistema.predecir`;
  los tests comprueban que la API devuelve exactamente lo mismo que una llamada directa.
- **Explicación sin tocar los modelos.** Para explicar una predicción, la API lee las variables que el
  propio modelo calculó para ese partido (Elo, forma, valor de mercado, localía…) y las traduce a frases.
- **Historial precalculado.** Reconstruir el histórico al arrancar llevaría unos 50 s y 700 MB, demasiado
  para un servidor gratuito. `scripts/precalcular_historial.py` lo calcula una vez y lo guarda en
  `backend/datos/` (4 MB); al terminar comprueba que el Elo final coincide con el del modelo guardado.
  **Vuelve a ejecutarlo si actualizas los datos o los `.joblib`** (desde `app/backend`):

  ```powershell
  .venv\Scripts\python scripts\precalcular_historial.py
  ```

  Si se reentrenan los modelos, actualiza también las métricas de `frontend/src/lib/datosModelo.ts`.

## Calidad

| Comando | Qué hace |
| --- | --- |
| `app\scripts\comprobar.ps1` | Todo lo de abajo excepto e2e y a11y |
| `ruff check . && ruff format --check .` (backend) | Lint y formato de Python |
| `pytest` (backend) | 40 tests de la API |
| `npm run lint`, `npm run format:check`, `npm run typecheck` | ESLint, Prettier y TypeScript |
| `npm test` | 28 tests de componentes y páginas (Vitest + Testing Library) |
| `npm run e2e` | Flujo completo solo con teclado en un navegador real (app levantada) |
| `npm run a11y` | Auditoría axe-core de las 9 pantallas en modo oscuro y claro (app levantada) |

`e2e` y `a11y` usan Microsoft Edge (`CANAL=chrome` para usar Chrome).

---

## Desplegar gratis

El frontend va a **Vercel** y el backend a **Render** (o **Railway**). El backend usa unos 290 MB de
memoria (pico de 330 MB), por debajo de los 512 MB del plan gratuito de Render.

### 1. Backend en Render

1. Entra en <https://render.com> con tu cuenta de GitHub.
2. **New → Blueprint** y elige este repositorio. Render lee [`render.yaml`](../render.yaml) y crea el
   servicio `fuchibol-api` (Python 3.12, plan gratuito, comprobación de salud en `/salud`).
3. Te pedirá el valor de `FUCHIBOL_CORS`: pon la URL que tendrá el frontend en Vercel, por ejemplo
   `https://fuchibol.vercel.app` (si aún no la sabes, déjala vacía y complétala en el paso 3).
4. Espera a que termine el despliegue (unos 5 minutos) y comprueba
   `https://fuchibol-api.onrender.com/salud` (el nombre exacto aparece en el panel de Render).

> En el plan gratuito, Render apaga el servicio tras 15 minutos sin visitas. La primera petición
> después puede tardar un minuto en responder mientras arranca; las siguientes son inmediatas.

### 2. Frontend en Vercel

1. Entra en <https://vercel.com> con tu cuenta de GitHub → **Add New… → Project** → importa este
   repositorio.
2. En **Root Directory** elige `app/frontend`. Vercel detecta Vite y usa [`vercel.json`](frontend/vercel.json)
   (que hace que las rutas como `/ligas/E0` funcionen al recargar).
3. En **Environment Variables** añade `VITE_API_URL` con la URL del backend, sin barra final:
   `https://fuchibol-api.onrender.com`.
4. **Deploy**.

### 3. Conectar los dos

En Render → `fuchibol-api` → **Environment**, pon en `FUCHIBOL_CORS` la URL final de Vercel (varias
separadas por comas) y guarda. `FUCHIBOL_CORS_REGEX` ya acepta las vistas previas de Vercel de un
proyecto llamado `fuchibol` (`https://fuchibol…vercel.app`); si tu proyecto se llama distinto, ajústala.

### Alternativa: backend en Railway

1. <https://railway.com> → **New Project → Deploy from GitHub repo** → este repositorio.
2. Railway usa [`railway.json`](../railway.json), que construye `app/backend/Dockerfile`.
3. En **Variables** añade `FUCHIBOL_CORS` con la URL de Vercel, y en **Settings → Networking** genera un
   dominio público. Usa esa URL como `VITE_API_URL` en Vercel.

Railway no apaga el servicio por inactividad, pero su plan gratuito es un crédito mensual limitado.

### Variables de entorno

| Variable | Dónde | Para qué | Por defecto |
| --- | --- | --- | --- |
| `FUCHIBOL_CORS` | backend | Orígenes permitidos, separados por comas | `http://localhost:5173,…` |
| `FUCHIBOL_CORS_REGEX` | backend | Regex de orígenes permitidos (vistas previas) | ninguno |
| `FUCHIBOL_RAIZ` | backend | Carpeta que contiene `modelo_elite/` y `modelo_clubes/` | raíz del repositorio |
| `PORT` | backend (Docker) | Puerto (lo fijan Render y Railway) | `8000` |
| `VITE_API_URL` | frontend (al compilar) | URL pública del backend | `/api` |
| `VITE_PROXY_BACKEND` | frontend (desarrollo) | A dónde reenvía Vite `/api` | `http://127.0.0.1:8000` |
