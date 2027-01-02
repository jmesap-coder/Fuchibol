"""Saca de una letra variable los seis archivos que usa la app (res/font), solo con los signos que hacen falta.

python3 -I herramientas/letras.py --letra <variable.ttf> --destino app/src/main/res/font

Necesita fontTools. La letra es Source Serif 4, de github.com/google/fonts (ofl/sourceserif4), con licencia SIL OFL.
"""
import argparse, pathlib
from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

p = argparse.ArgumentParser(); p.add_argument("--letra", required=True); p.add_argument("--destino", required=True, type=pathlib.Path); a = p.parse_args()
# el tamaño óptico: trazos firmes para leer en pequeño y más finos y contrastados para cifras y títulos
CORTES = {"texto_400": (400, 14), "texto_500": (500, 14), "texto_600": (600, 14), "texto_700": (700, 14), "cifra_500": (500, 28), "cifra_700": (700, 28)}
SIGNOS = [*range(0x20, 0x7F), *range(0xA0, 0x250), *range(0x2B0, 0x300), *range(0x1E00, 0x1F00), *range(0x2010, 0x2028), 0x2030, 0x2032, 0x2033, 0x2039, 0x203A, 0x2044, 0x20AC, 0x2116, 0x2122, 0x2190, 0x2191, 0x2192, 0x2193, 0x2212, 0x2248, 0x2260, 0x2264, 0x2265]
for nombre, (peso, optico) in CORTES.items():
    f = TTFont(a.letra); ejes = {x.axisTag for x in f["fvar"].axes}
    f = instancer.instantiateVariableFont(f, {k: v for k, v in {"wght": peso, "opsz": optico, "wdth": 75 if nombre.startswith("cifra") else 90, "GRAD": 0}.items() if k in ejes})
    o = subset.Options(); o.layout_features = ["kern", "mark", "mkmk", "ccmp", "locl", "liga", "tnum", "lnum"]; o.name_IDs = [0, 1, 2, 3, 4, 5, 6, 13, 14]; o.hinting = False
    s = subset.Subsetter(o); s.populate(unicodes=SIGNOS); s.subset(f)
    # la caja de cada línea viene muy alta para una pantalla: sin esto, las listas se estiran
    u = f["head"].unitsPerEm; h, x = f["hhea"], f["OS/2"]; h.ascent = x.sTypoAscender = x.usWinAscent = round(.92 * u); x.usWinDescent = round(.25 * u); h.descent = x.sTypoDescender = -x.usWinDescent; h.lineGap = x.sTypoLineGap = 0
    f.save(a.destino / f"{nombre}.ttf"); print(nombre, (a.destino / f"{nombre}.ttf").stat().st_size)
