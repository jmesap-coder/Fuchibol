"""Publica una versión de la app en GitHub Releases, de donde la bajan los teléfonos.

python3 -I herramientas/publicar_version.py --apk <Fuchibol.apk> --commit <sha ya subido> --novedad "..." [--novedad "..."] [--publicar]

Sin --publicar solo revisa el APK y muestra lo que subiría. Necesita gh, y apksigner y aapt2 del SDK de Android (en el PATH).
"""
import argparse, hashlib, json, pathlib, re, subprocess, sys, tempfile, urllib.error, urllib.request

REPO = "jmesap-coder/fuchibol"
PAQUETE = "com.fuchibol.app.nuevo"
# Huella de la firma de siempre. Con otra, Android rechazaría la actualización en todos los teléfonos.
FIRMA = "88f23bcab287dbae241f7a6ccb87a334b5d79955302b1d299437568e4fd747d3"


def correr(*a):
    r = subprocess.run(a, capture_output=True, text=True)
    if r.returncode: sys.exit(f"Falló {a[0]}: {r.stderr.strip()[-600:]}")
    return r.stdout


def publicada():
    try:
        with urllib.request.urlopen(f"https://github.com/{REPO}/releases/latest/download/version.json", timeout=30) as r: return json.load(r)
    except urllib.error.HTTPError as e:
        if e.code == 404: return None
        raise


p = argparse.ArgumentParser()
p.add_argument("--apk", required=True, type=pathlib.Path); p.add_argument("--commit", required=True)
p.add_argument("--novedad", action="append", required=True); p.add_argument("--publicar", action="store_true")
a = p.parse_args()

info = correr("aapt2", "dump", "badging", str(a.apk))
paquete, codigo, nombre = re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", info).groups()
minimo = re.search(r"(?:minSdkVersion|sdkVersion):'(\d+)'", info).group(1)
if paquete != PAQUETE: sys.exit(f"El paquete es {paquete}, no {PAQUETE}.")
if "application-debuggable" in info: sys.exit("Es una versión de depuración.")
if FIRMA not in re.findall(r"SHA-256 digest: (\w+)", correr("apksigner", "verify", "--print-certs", str(a.apk))): sys.exit("El APK no tiene la firma de siempre.")
if "assets/google-services.json" not in correr("unzip", "-l", str(a.apk)): sys.exit("Falta google-services.json: la pestaña Amigos quedaría escondida.")
antes = publicada()
if antes and int(codigo) <= antes["codigo"]: sys.exit(f"Ya está publicada la {antes['nombre']} (versionCode {antes['codigo']}); hay que subir el versionCode.")

etiqueta = f"v{nombre}"; datos = a.apk.read_bytes()
version = {"codigo": int(codigo), "nombre": nombre, "minSdk": int(minimo), "archivo": f"{etiqueta}/Fuchibol.apk",
           "sha256": hashlib.sha256(datos).hexdigest(), "tamano": len(datos), "novedades": a.novedad}
print(json.dumps(version, ensure_ascii=False, indent=2))
if not a.publicar: sys.exit("Revisado. No se publicó nada: falta --publicar.")

# Primero un borrador: los teléfonos no ven la versión hasta que los dos archivos están arriba.
cuerpo = "\n".join(f"- {n}" for n in a.novedad) + "\n\nPara instalarla, descarga `Fuchibol.apk` en un teléfono con Android 8 o más nuevo."
r = json.loads(correr("gh", "api", f"repos/{REPO}/releases", "-f", f"tag_name={etiqueta}", "-f", f"target_commitish={a.commit}", "-f", f"name=Fuchibol {nombre}", "-f", f"body={cuerpo}", "-F", "draft=true"))
with tempfile.TemporaryDirectory() as d:
    j = pathlib.Path(d, "version.json"); j.write_text(json.dumps(version, ensure_ascii=False), "utf-8")
    for n, f, t in (("Fuchibol.apk", a.apk, "application/vnd.android.package-archive"), ("version.json", j, "application/json")):
        correr("gh", "api", "-X", "POST", f"https://uploads.github.com/repos/{REPO}/releases/{r['id']}/assets?name={n}", "-H", f"Content-Type: {t}", "--input", str(f))
print(json.loads(correr("gh", "api", "-X", "PATCH", f"repos/{REPO}/releases/{r['id']}", "-F", "draft=false", "-f", "make_latest=true"))["html_url"])
