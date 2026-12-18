# Imagen del backend. Se construye desde la RAÍZ del repositorio, porque necesita
# el código y los .joblib de modelo_elite/ y modelo_clubes/:
#   docker build -f app/backend/Dockerfile -t fuchibol-api .
FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1 \
    PIP_DISABLE_PIP_VERSION_CHECK=1 \
    FUCHIBOL_RAIZ=/srv

# LightGBM necesita la biblioteca OpenMP
RUN apt-get update \
    && apt-get install -y --no-install-recommends libgomp1 \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /srv/app/backend
COPY app/backend/requirements.txt .
RUN pip install -r requirements.txt

# Solo lo que se usa al predecir (unos 5 MB): el código y los modelos entrenados.
# Los CSV de datos solo hacen falta para reentrenar.
COPY modelo_elite/futbol /srv/modelo_elite/futbol
COPY modelo_elite/modelos /srv/modelo_elite/modelos
COPY modelo_clubes/clubes /srv/modelo_clubes/clubes
COPY modelo_clubes/modelos /srv/modelo_clubes/modelos
COPY app/backend/fuchibol_api ./fuchibol_api
COPY app/backend/datos ./datos

RUN useradd --create-home fuchibol
USER fuchibol

EXPOSE 8000
HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=3 \
    CMD python -c "import os, urllib.request; urllib.request.urlopen(f'http://127.0.0.1:{os.environ.get(\"PORT\", 8000)}/salud', timeout=4)"

# Render y Railway indican el puerto en $PORT
CMD ["sh", "-c", "exec uvicorn fuchibol_api.main:app --host 0.0.0.0 --port ${PORT:-8000} --proxy-headers --forwarded-allow-ips='*'"]
