"""Vérifie que les « meilleurs » tiercés/couplés repérés ne sont pas vraiment au-dessus de 100 % (2e tirage indépendant)."""
import random, sys
import numpy as np
import sim_chevaux as S

rnd = random.Random(int(sys.argv[1]) if len(sys.argv) > 1 else 3)
ec = S.ecurie(rnd)
res = {'couple': [], 'tierce': []}
for r in range(12):
    champ = rnd.sample(ec, 8)
    terrain = rnd.choice(S.TERRAINS)
    g, p, cp, tc = S.estime(champ, terrain, rnd, S.N_COTES if hasattr(S, 'N_COTES') else 200000)
    _, _, vcp, vtc = S.estime(champ, terrain, rnd, 1000000)
    cand = []
    for a in range(8):
        for b in range(8):
            for c in range(8):
                if len({a, b, c}) < 3: continue
                t = (a, b, c)
                pe = S.lisse(tc.get(t, 0.0), S.harville_tierce(g, t), 200000)
                k = S.cote(pe, 'tierce', 200000)
                cand.append((k * vtc.get(t, 0.0), k, t))
    cand.sort(reverse=True)
    _, _, _, v2 = S.estime(champ, terrain, rnd, 3000000)
    for ev, k, t in cand[:3]:
        res['tierce'].append((ev, k * v2.get(t, 0.0), k))
    cand = []
    for a in range(8):
        for b in range(a + 1, 8):
            pe = S.lisse(cp.get((a, b), 0.0), S.harville_couple(g, a, b), 200000)
            k = S.cote(pe, 'couple', 200000)
            cand.append((k * vcp.get((a, b), 0.0), k, (a, b)))
    cand.sort(reverse=True)
    _, _, v3, _ = S.estime(champ, terrain, rnd, 3000000)
    for ev, k, t in cand[:3]:
        res['couple'].append((ev, k * v3.get(t, 0.0), k))
for kind, l in res.items():
    print(kind, 'retour apparent moyen %.1f %%, re-mesuré %.1f %%, max re-mesuré %.1f %%' % (
        100 * np.mean([x[0] for x in l]), 100 * np.mean([x[1] for x in l]), 100 * max(x[1] for x in l)))
