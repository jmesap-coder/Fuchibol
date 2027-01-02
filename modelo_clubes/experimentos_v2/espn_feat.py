"""Rating individual por posición (ESPN) y variables del once. Causal: para un partido del día D solo se usan
partidos de fecha < D. Acumuladores con decaimiento exponencial (por partido jugado)."""
import numpy as np, pandas as pd
from collections import defaultdict, Counter
LG2FD = {'eng.1':'E0','eng.2':'E1','eng.3':'E2','eng.4':'E3','sco.1':'SC0','ger.1':'D1','ger.2':'D2','ita.1':'I1','ita.2':'I2',
         'esp.1':'SP1','esp.2':'SP2','fra.1':'F1','fra.2':'F2','ned.1':'N1','bel.1':'B1','por.1':'P1','tur.1':'T1','gre.1':'G1',
         'aut.1':'AUT','den.1':'DEN','fin.1':'FIN','irl.1':'IRL','nor.1':'NOR','pol.1':'POL','rou.1':'ROM','rus.1':'RUS',
         'sui.1':'SUI','swe.1':'SWE','arg.1':'ARG','bra.1':'BRA','mex.1':'MEX','usa.1':'USA','chn.1':'CHN','jpn.1':'JAP'}
DEF = {'CD','CD-L','CD-R','LB','RB','SW','LWB','RWB','D'}
MID = {'CM','CM-L','CM-R','DM','LM','RM','AM','AM-L','AM-R','M','RCM','LCM','LDM','RDM'}
FWD = {'F','CF','CF-L','CF-R','LF','RF','RCF','LCF','LW','RW'}
def linea(pos):
    if pos == 'G': return 'G'
    if pos in DEF: return 'D'
    if pos in MID: return 'M'
    if pos in FWD: return 'F'
    return None

def mapear(M, F):
    """equipo ESPN (liga, id) -> equipo fd, por coincidencia de fecha y marcador."""
    M = M[M.lg.isin(LG2FD)].copy(); M['div'] = M.lg.map(LG2FD); M['date'] = pd.to_datetime(M.date)
    f = F[['div','date','home','away','hg','ag']]; rows = []
    for sh in (0, -1, 1):
        m = M.assign(date=M.date + pd.Timedelta(days=sh)).merge(f, on=['div','date'], suffixes=('', '_f'))
        m = m[(m.hg == m.hg_f) & (m.ag == m.ag_f)]
        rows.append(pd.concat([m[['div','h_id','home']].set_axis(['div','tid','team'], axis=1), m[['div','a_id','away']].set_axis(['div','tid','team'], axis=1)]).assign(w=1 if sh == 0 else .3))
    v = pd.concat(rows).groupby(['tid','team']).w.sum().reset_index()
    v['share'] = v.w / v.groupby('tid').w.transform('sum')
    b = v.sort_values('w').groupby('tid').tail(1); b = b[(b.share > .5) & (b.w >= 5)]
    b = b.sort_values('w').groupby('team').tail(1)
    mp = dict(zip(b.tid, b.team))
    # partido fd -> evento ESPN
    M['home'] = M.h_id.map(mp); M['away'] = M.a_id.map(mp)
    ev = {}
    for sh in (0, -1, 1):
        m = M.dropna(subset=['home','away']).assign(date=M.date + pd.Timedelta(days=sh)).merge(F[['date','home','away']].reset_index(), on=['date','home','away'])
        for r in m.itertuples(): ev.setdefault(r.index, r.eid)
    return mp, ev

class Estado:
    def __init__(self, decay=0.985, k_att=6.0, k_def=10.0, k_gk=60.0):
        self.decay, self.k_att, self.k_def, self.k_gk = decay, k_att, k_def, k_gk
        self.acc = defaultdict(lambda: np.zeros(8))   # min90, sot, sh, ast, defres*min90, gk_sf, gk_prev, n
        self.pos = defaultdict(Counter)
        self.tatt = defaultdict(lambda: 4.0)          # SOT a favor por partido del equipo (EWMA)
        self.prior = {'F': 1.2, 'M': 0.45, 'D': 0.2, 'G': 0.0}
        self.gsf = 0.0; self.gsv = 0.0
        self.prior_ast = {'F': 0.12, 'M': 0.1, 'D': 0.05, 'G': 0.0}
    def linea_de(self, p, pos):
        l = linea(pos)
        if l: return l
        c = self.pos.get(p)
        return c.most_common(1)[0][0] if c else 'M'
    def rating(self, p, pos):
        a = self.acc.get(p); l = self.linea_de(p, pos)
        if a is None: a = np.zeros(8)
        att = (a[1] + self.k_att * self.prior[l]) / (a[0] + self.k_att)
        ast = (a[3] + self.k_att * self.prior_ast[l]) / (a[0] + self.k_att)
        dfn = a[4] / (a[0] + self.k_def)             # residuo de tiros al arco concedidos por 90 (negativo = bueno)
        m = self.gsv / self.gsf if self.gsf else 0.7
        gk = (a[6] + self.k_gk * m) / (a[5] + self.k_gk) - m   # % de atajadas sobre la media, encogido
        return l, att, ast, dfn, gk
    def actualizar(self, partido, jug):
        """partido: dict con h_id, a_id, h_sot, a_sot, hg, ag; jug: filas jugador-partido."""
        hs, as_ = partido['h_sot'], partido['a_sot']
        ok = not (np.isnan(hs) or np.isnan(as_))
        conc = {partido['h_id']: as_, partido['a_id']: hs}
        opp_att = {partido['h_id']: self.tatt[partido['a_id']], partido['a_id']: self.tatt[partido['h_id']]}
        for r in jug:
            mins = (r['t1'] - r['t0']) / 90
            if mins <= 0: continue
            l = linea(r['pos'])
            if l: self.pos[r['pid']][l] += 1
            a = self.acc[r['pid']]; a *= self.decay
            a[0] += mins
            if not np.isnan(r['sot']): a[1] += r['sot']; a[2] += (r['sh'] if not np.isnan(r['sh']) else 0); a[3] += (r['ast'] if not np.isnan(r['ast']) else 0)
            if ok: a[4] += (conc[r['tid']] - opp_att[r['tid']]) * mins
            if r['pos'] == 'G' and not np.isnan(r['sf']) and r['sf'] > 0:
                a[5] += r['sf']; a[6] += r['sv']; self.gsf += r['sf']; self.gsv += r['sv']
            a[7] += 1
        if ok:
            self.tatt[partido['h_id']] = 0.95 * self.tatt[partido['h_id']] + 0.05 * hs
            self.tatt[partido['a_id']] = 0.95 * self.tatt[partido['a_id']] + 0.05 * as_

def resumen(E, xi):
    """xi: lista de (pid, pos). Fuerza del once por línea."""
    R = [E.rating(p, pos) for p, pos in xi]
    att = sum(r[1] for r in R); ast = sum(r[2] for r in R)
    d = [r[3] for r in R if r[0] == 'D']; g = [r[4] for r in R if r[0] == 'G']
    return att, ast, (np.mean(d) if d else 0.0), (g[0] if g else 0.0)

def construir(M, P, F, ev, **kw):
    E = Estado(**kw)
    M = M.copy(); M['date'] = pd.to_datetime(M.date); M = M.sort_values('date')
    P = P.sort_values(['eid', 't0']); PJ = {e: g.to_dict('records') for e, g in P.groupby('eid')}
    starts = defaultdict(list)
    q = pd.Series(ev).rename('eid').to_frame().join(F[['date']]); q = q.sort_values('date')
    ev_partido = {r.eid: r for r in M.itertuples()}
    out = {}; mi = M.itertuples(); cur = next(mi, None)
    for D, grp in q.groupby('date', sort=True):
        while cur is not None and cur.date < D:
            j = PJ.get(cur.eid, [])
            E.actualizar(dict(h_id=cur.h_id, a_id=cur.a_id, h_sot=cur.h_sot, a_sot=cur.a_sot), j)
            for tid in (cur.h_id, cur.a_id):
                starts[tid].append([(r['pid'], r['pos']) for r in j if r['tid'] == tid and r['st']])
            cur = next(mi, None)
        for i, r in grp.iterrows():
            m = ev_partido.get(r.eid)
            if m is None: continue
            j = PJ.get(r.eid, []); res = {}
            for lado, tid in (('h', m.h_id), ('a', m.a_id)):
                xi = [(x['pid'], x['pos']) for x in j if x['tid'] == tid and x['st']]
                prev = [s for s in starts[tid][-10:] if len(s) >= 10]
                if len(xi) < 10 or len(prev) < 5: continue
                cnt = Counter(p for s in prev for p, _ in s); pos_hab = {}
                for s in prev:
                    for p, ps in s: pos_hab[p] = ps
                usual = [(p, pos_hab[p]) for p, _ in cnt.most_common(11)]
                for nom, v in zip(('att','ast','def','gk'), resumen(E, xi)): res[f'x{nom}_{lado}'] = v
                for nom, v in zip(('att','ast','def','gk'), resumen(E, usual)): res[f'u{nom}_{lado}'] = v
            if len(res) == 16: out[i] = res
    return pd.DataFrame.from_dict(out, orient='index')
