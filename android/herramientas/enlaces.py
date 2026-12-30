"""Enlaces id de la fuente -> club de la app que no salen de los calendarios de liga: ascensos y descensos viejos y las
divisiones de Escocia que la fuente no sigue. Revisados a mano. Se suman a assets/datos/espn.json.  python3 -I enlaces.py"""
import json, os
E = '''ARG 7 Colon Santa Fe|10374 Patronato|10162 Temperley|2635 Arsenal Sarandi|2636 Olimpo Bahia Blanca|17814 San Martin T.|2741 Quilmes|6 Chacarita Juniors
BRA 10357 Atletico GO|6154 America MG|3395 Goias|3459 Ponte Preta|9971 Criciuma|17313 Cuiaba|9966 Avai|3453 Parana|7531 CSA
COL 9773 Patriotas|5482 Atletico Huila
ENG 278 Morecambe|3110 Maidstone|354 Bury|316 Macclesfield|3109 Brackley Town|4489 Oxford City|2588 Guiseley|640 Ebbsfleet|3829 Chorley|293 Dover Athletic|7156 Maidenhead|321 Torquay|20747 King\x92s Lynn|3828 Braintree Town|19261 Havant & Waterlooville|292 Chester|3226 Weymouth|9280 Truro
ESP 4515 Mirandes|10629 Cultural Leonesa|5419 Cartagena|91 Zaragoza|5413 Huesca|11121 Alcorcon|5463 Ponferradina|7206 Logrones|100 Numancia|7266 Lugo|4492 Gimnastic|9028 Rayo Majadahonda|5460 Fuenlabrada|12587 Amorebieta|8448 Ferrol|20229 Ibiza|15961 Lorca|16741 Extremadura UD|17884 Reus Deportiu
FRA 2927 Caen|159 Bordeaux|6732 Valenciennes|3335 Amiens|173 Bastia|11880 Chambly|7721 Quevilly Rouen|7730 Nimes|17483 Orleans|7718 Concarneau|6990 Niort|7707 Ajaccio GFCO|2995 Chateauroux|6992 Tours|2503 Ajaccio|11312 Martigues
GER 9707 Fortuna Dusseldorf|11017 Regensburg|6392 Sandhausen|128 Hansa Rostock|6367 Ingolstadt|3769 Wehen|3849 Erzgebirge Aue|3308 Duisburg|17491 Wurzburger Kickers|15710 Ulm|9867 Preussen Munster
ITA 4056 Spezia|3943 Cittadella|3240 Salernitana|3958 Spal|116 Perugia|108 Brescia|3290 Pescara|10435 Alessandria|11140 FeralpiSalo|8683 Cosenza|18348 Pordenone|106 Bari|3175 Ternana|3173 Crotone|3942 Reggiana|3954 Novara|11126 Carpi|11128 Trapani|238 Chievo|2926 Livorno|4054 Foggia|3995 Pro Vercelli|117 Reggina
NED 154 Vitesse|3708 Heracles|155 Waalwijk|5291 Almere City|141 NAC Breda|2727 Volendam|149 Roda|3707 FC Emmen|144 Graafschap
POR 12706 Tondela|20740 Farense|20995 Vizela|3719 Portimonense|22064 AVS|3519 Belenenses|5308 Setubal|12705 Chaves|3713 Pacos Ferreira|2256 Boavista|3717 Feirense
SCO 251 Ross County|419 Elgin|7166 Annan Athletic|415 Dumbarton|408 Forfar|2832 Edinburgh City|2500 Airdrie Utd|409 Hamilton|255 Clyde|406 Queen of Sth|417 Stirling|403 Alloa|407 Stranraer|413 Brechin|2613 Cove Rangers|414 Montrose|416 Peterhead|421 East Fife|410 Cowdenbeath|420 Albion Rvs|17582 East Kilbride|18018 Kelty Hearts|18015 Spartans|10605 Bonnyrigg Rose|412 Berwick'''
f = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../app/src/main/assets/datos/')
d = json.load(open(f + 'espn.json')); clubes = json.load(open(f + 'clubes.json'))['equipos']; clubes = {c if isinstance(c, str) else c[0] for c in clubes}; malos = []
for l in E.split('\n'):
    p, r = l[:3], l[4:]
    for x in r.split('|'):
        i, n = x.split(' ', 1); k = p + '|' + n
        if k not in clubes: malos.append(k); continue
        d['equipos'].setdefault(i, k)
print('no están en el modelo:', malos, len(d['equipos']))
d['equipos'] = dict(sorted(d['equipos'].items(), key=lambda x: int(x[0])))
json.dump(d, open(f + 'espn.json', 'w'), ensure_ascii=False, separators=(',', ':'))
