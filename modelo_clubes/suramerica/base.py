import sys; sys.path.insert(0,'/home/user/fuchibol/modelo_clubes')
import pandas as pd
from clubes.data import cargar; from clubes.features import construir
F,_=construir(cargar('/home/user/fuchibol/modelo_clubes/data/Matches.csv')); F.to_pickle('/tmp/w/F.pkl'); print(len(F))
