import sys, glob, os; sys.path.insert(0,'.'); import pandas as pd
from experimentos_v2.espn_parse import parse
from experimentos_v2.espn_feat import mapear, construir
F = pd.read_pickle('results/F.pkl'); Xs = []
import subprocess; LISTO = set(subprocess.run('grep -h listo data/espn/log*.txt', shell=True, capture_output=True, text=True).stdout.split()) - {'listo'}
for f in sorted(glob.glob('data/espn/*.jsonl.gz')):
    lg = os.path.basename(f).split('.jsonl')[0]
    if lg not in LISTO: continue
    M, P = parse(f)
    if len(M) == 0: print(lg, 'vacío'); continue
    mp, ev = mapear(M, F)
    if not ev: print(lg, 'sin cruce'); continue
    X = construir(M, P, F, ev); print(lg, len(M), len(ev), len(X), flush=True); Xs.append(X)
pd.concat(Xs).to_pickle('experimentos_v2/cache/ESPN.pkl')
