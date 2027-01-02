"""Prepara un modelo nuevo para que los teléfonos lo bajen solos, sin otro APK.

    python publicar_modelo.py --clave <modelo_privada.pem> [--version AAAAMMDDNN]

Correrlo al final: exportar.py, espn.py, enlaces.py, copas.py, nacionales.py, semilla_resultados.py, suramerica.py y las pruebas de Android.
Toma lo que quedó en assets/datos, lo comprime con los casos de paridad y lo deja firmado en modelo_app/. Los teléfonos lo ven cuando
llega a main. Si el código de motor/ o datos/ tuvo que cambiar para entender los archivos, sube ESQUEMA aquí y en Paquetes.kt: los
teléfonos con la app anterior siguen con su modelo hasta instalar el APK nuevo.
"""
import argparse, base64, datetime, hashlib, json, subprocess, tempfile, zipfile
from pathlib import Path

ESQUEMA = 2
AQUI = Path(__file__).resolve().parent; RAIZ = AQUI.parents[1]
DATOS = AQUI.parent / 'app/src/main/assets/datos'; PARIDAD = AQUI.parent / 'app/src/test/resources/paridad'; SALIDA = RAIZ / 'modelo_app'

ap = argparse.ArgumentParser(); ap.add_argument('--clave', required=True); ap.add_argument('--version', type=int)
A = ap.parse_args(); SALIDA.mkdir(exist_ok=True)
sobre = SALIDA / 'manifiesto.json'
previos = json.loads(json.loads(sobre.read_text('utf8'))['contenido'])['paquetes'] if sobre.exists() else []
ultima = max([p['version'] for p in previos], default=0)
version = A.version or max(int(datetime.date.today().strftime('%Y%m%d')) * 100 + 1, ultima + 1)
if version <= ultima: raise SystemExit(f'La versión {version} no es mayor que la publicada ({ultima}): los teléfonos la ignorarían.')
datetime.datetime.strptime(str(version // 100), '%Y%m%d')   # la app muestra la fecha
(DATOS / 'paquete.json').write_text(json.dumps(dict(esquema=ESQUEMA, version=version)) + '\n', 'utf8')

clubes = json.loads((PARIDAD / 'recientes.json').read_text('utf8')); sel = json.loads((PARIDAD / 'selecciones.json').read_text('utf8'))['antes'][:60]
prueba = dict(dia=(datetime.date(2026, 12, 15) - datetime.date(1970, 1, 1)).days, clubes=clubes, selecciones=sel)   # el día es el de exportar.py
archivo = SALIDA / f'datos-{ESQUEMA}.zip'
with zipfile.ZipFile(archivo, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    def poner(nombre, b): i = zipfile.ZipInfo(nombre, (2020, 1, 1, 0, 0, 0)); i.compress_type = zipfile.ZIP_DEFLATED; z.writestr(i, b)
    for f in sorted(DATOS.rglob('*')):
        if f.is_file(): poner(f.relative_to(DATOS).as_posix(), f.read_bytes())
    poner('prueba.json', json.dumps(prueba, ensure_ascii=False, separators=(',', ':')).encode())

# se conserva el último de cada esquema, para quien no ha actualizado la app
paquetes = [p for p in previos if p['esquema'] != ESQUEMA] + [dict(esquema=ESQUEMA, version=version, archivo=archivo.name, bytes=archivo.stat().st_size, sha256=hashlib.sha256(archivo.read_bytes()).hexdigest())]
contenido = json.dumps(dict(paquetes=paquetes), ensure_ascii=False)
with tempfile.NamedTemporaryFile() as t:
    t.write(contenido.encode()); t.flush()
    firma = subprocess.run(['openssl', 'dgst', '-sha256', '-sign', A.clave, t.name], check=True, capture_output=True).stdout
sobre.write_text(json.dumps(dict(contenido=contenido, firma=base64.b64encode(firma).decode()), ensure_ascii=False, indent=1) + '\n', 'utf8')
print(version, archivo, archivo.stat().st_size // 1024, 'KB')
