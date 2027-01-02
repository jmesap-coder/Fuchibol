#!/bin/sh
# Junta la web lista para publicar: las pantallas, las banderas de la app de Android, los datos y a qué Firebase se conecta.
# Uso: armar.sh <carpeta de datos> <carpeta de salida> [google-services.json]
set -eu
aqui=$(cd "$(dirname "$0")" && pwd)
mkdir -p "$2/banderas" "$2/datos"
cp -R "$aqui/app/." "$2/"
cp "$aqui"/../android/app/src/main/assets/banderas/*.webp "$2/banderas/"
cp -R "$1/." "$2/datos/"
# el mismo archivo que lleva la app de Android; no está en el repositorio. Sin él, la polla queda escondida
if [ -n "${3:-}" ] && [ -s "$3" ]; then
  python3 -I - "$3" "$2/firebase.json" <<'PY'
import json, sys
o = json.load(open(sys.argv[1])); c = o["client"][0]
web = next(x["client_id"] for x in c["oauth_client"] if x["client_type"] == 3)
json.dump({"proyecto": o["project_info"]["project_id"], "clave": c["api_key"][0]["current_key"], "cliente": web}, open(sys.argv[2], "w"))
PY
else
  echo '{}' > "$2/firebase.json"
fi
