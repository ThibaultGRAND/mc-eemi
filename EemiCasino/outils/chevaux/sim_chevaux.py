"""Simulation de la course de chevaux du casino (EemiCasino, CHEVAUX.md).

Même modèle que le futur Hippodrome.java : on tire une course, on calcule les cotes d'après N courses simulées,
puis on mesure le retour au joueur réel (avec un 2e tirage indépendant = « vraie » loi).

usage : python -I sim_chevaux.py [graine]
"""
import math
import random
import sys

import numpy as np

L = 260.0           # longueur de la course (blocs, 1 tour de piste + bout de ligne droite)
SEG = 13            # segments de 20 blocs : le rythme de chaque cheval change à chaque segment
TERRAINS = ('sec', 'souple', 'lourd')

# Paramètres (config « chevaux.modele.* »)
V_BASE, V_GAIN = 7.6, 0.55       # vitesse de pointe (blocs/s) = V_BASE + V_GAIN * vitesse/100
DEPART_PERTE = (1.0, 0.5)       # secondes perdues au départ = a - b * depart/100
FATIGUE_DEBUT = 0.55            # la fatigue commence à 55 % de la course
FATIGUE_MAX = 0.06              # perte de vitesse en fin de course pour endurance 0 (0 pour 100)
FORME = 0.015                   # forme du jour -3..+3 -> +-3 %
TERRAIN = 0.015                 # terrain préféré +2 %, terrain opposé -2 %
BRUIT = 0.045                   # écart type du rythme par segment
INCIDENT = 0.03
JOUR = 0.012                    # écart type de la « forme de la course » (toute la course)                # chance par course d'être gêné (un segment à -8 %)

RETOUR = {'gagnant': 0.97, 'place': 0.96, 'couple': 0.96, 'tierce': 0.90}
PRUDENCE = {'gagnant': 2, 'place': 2, 'couple': 2, 'tierce': 3}   # écarts types retirés à la proba estimée
COTE_MAX = {'gagnant': 150, 'place': 25, 'couple': 500, 'tierce': 2000}


def ecurie(rnd, n=16):
    """16 chevaux : stats 40..95, une préférence de terrain."""
    out = []
    for i in range(n):
        out.append({
            'nom': f'C{i + 1}',
            'vitesse': rnd.randint(40, 95),
            'endurance': rnd.randint(40, 95),
            'depart': rnd.randint(40, 95),
            'terrain': rnd.choice(TERRAINS),
            'forme': rnd.randint(-3, 3),
        })
    return out


def temps(c, terrain, rnd):
    """Temps d'arrivée d'un cheval (secondes)."""
    v = V_BASE + V_GAIN * c['vitesse'] / 100.0
    v *= 1 + FORME * c['forme'] / 3.0
    if c['terrain'] == terrain:
        v *= 1 + TERRAIN
    elif abs(TERRAINS.index(c['terrain']) - TERRAINS.index(terrain)) == 2:
        v *= 1 - TERRAIN
    t = DEPART_PERTE[0] - DEPART_PERTE[1] * c['depart'] / 100.0
    gene = rnd.randrange(SEG) if rnd.random() < INCIDENT else -1
    rythme = 0.0
    for s in range(SEG):
        rythme = 0.5 * rythme + rnd.gauss(0, BRUIT)       # rythme lissé d'un segment à l'autre
        d0 = s / SEG
        fat = 0.0
        if d0 > FATIGUE_DEBUT:
            fat = FATIGUE_MAX * (1 - c['endurance'] / 100.0) * (d0 - FATIGUE_DEBUT) / (1 - FATIGUE_DEBUT)
        vs = v * (1 + rythme) * (1 - fat) * (0.92 if s == gene else 1.0)
        t += (L / SEG) / vs
    return t


def course(champ, terrain, rnd):
    ts = [(temps(c, terrain, rnd), i) for i, c in enumerate(champ)]
    ts.sort()
    return [i for _, i in ts], ts


def temps_np(champ, terrain, gen, n):
    """n courses d'un coup : tableau (n, 8) des temps."""
    k = len(champ)
    v = np.empty(k)
    t0 = np.empty(k)
    fat = np.zeros((k, SEG))
    for i, c in enumerate(champ):
        vi = V_BASE + V_GAIN * c['vitesse'] / 100.0
        vi *= 1 + FORME * c['forme'] / 3.0
        if c['terrain'] == terrain:
            vi *= 1 + TERRAIN
        elif abs(TERRAINS.index(c['terrain']) - TERRAINS.index(terrain)) == 2:
            vi *= 1 - TERRAIN
        v[i] = vi
        t0[i] = DEPART_PERTE[0] - DEPART_PERTE[1] * c['depart'] / 100.0
        for s in range(SEG):
            d0 = s / SEG
            if d0 > FATIGUE_DEBUT:
                fat[i, s] = FATIGUE_MAX * (1 - c['endurance'] / 100.0) * (d0 - FATIGUE_DEBUT) / (1 - FATIGUE_DEBUT)
    jour = 1 + gen.normal(0, JOUR, (n, k))
    t = np.tile(t0, (n, 1))
    rythme = np.zeros((n, k))
    gene = np.where(gen.random((n, k)) < INCIDENT, gen.integers(0, SEG, (n, k)), -1)
    for s in range(SEG):
        rythme = 0.5 * rythme + gen.normal(0, BRUIT, (n, k))
        vs = v * jour * (1 + rythme) * (1 - fat[:, s]) * np.where(gene == s, 0.92, 1.0)
        t += (L / SEG) / vs
    return t


def estime(champ, terrain, rnd, n):
    gen = np.random.default_rng(rnd.getrandbits(63))
    t = temps_np(champ, terrain, gen, n)
    o = np.argsort(t, axis=1)[:, :3]
    k = len(champ)
    g = np.bincount(o[:, 0], minlength=k) / n
    p = np.bincount(o.ravel(), minlength=k) / n
    a, b = np.minimum(o[:, 0], o[:, 1]), np.maximum(o[:, 0], o[:, 1])
    cpc = np.bincount(a * k + b, minlength=k * k) / n
    tcc = np.bincount((o[:, 0] * k + o[:, 1]) * k + o[:, 2], minlength=k ** 3) / n
    cp = {(i, j): cpc[i * k + j] for i in range(k) for j in range(i + 1, k) if cpc[i * k + j] > 0}
    tc = {}
    for idx in np.nonzero(tcc)[0]:
        tc[(idx // (k * k), (idx // k) % k, idx % k)] = tcc[idx]
    return list(g), list(p), cp, tc


def estime_lent(champ, terrain, rnd, n):
    k = len(champ)
    g = [0] * k
    p = [0] * k
    cp = {}
    tc = {}
    for _ in range(n):
        o, _ = course(champ, terrain, rnd)
        g[o[0]] += 1
        for i in o[:3]:
            p[i] += 1
        key = tuple(sorted(o[:2]))
        cp[key] = cp.get(key, 0) + 1
        tc[tuple(o[:3])] = tc.get(tuple(o[:3]), 0) + 1
    return [x / n for x in g], [x / n for x in p], {a: b / n for a, b in cp.items()}, {a: b / n for a, b in tc.items()}


def harville_tierce(pg, t):
    a, b, c = t
    return pg[a] * pg[b] / (1 - pg[a]) * pg[c] / (1 - pg[a] - pg[b])


def harville_couple(pg, a, b):
    return pg[a] * pg[b] / (1 - pg[a]) + pg[b] * pg[a] / (1 - pg[b])


def prudent(prob, n, k=2):
    """Borne haute de la proba estimée (k écarts types) : une combinaison rare n'est jamais trop payée."""
    return prob + k * math.sqrt(max(prob, 1.0 / n) * (1 - prob) / n)


def cote(prob, kind, n=None):
    if n:
        prob = prudent(prob, n, PRUDENCE[kind])
    if prob <= 0:
        return float(COTE_MAX[kind])
    c = math.floor(RETOUR[kind] / prob * 10) / 10      # arrondi au dixième INFÉRIEUR
    c = math.floor(RETOUR[kind] / prob * 100) / 100 if c < 2 else c
    return max(1.01, min(COTE_MAX[kind], c))


def lisse(p_mc, p_h, n):
    """Combinaisons rares : mélange simulation / Harville (évite les cotes folles sur 3 tirages)."""
    w = min(1.0, p_mc * n / 50.0)
    return w * p_mc + (1 - w) * p_h


def main():
    seed = int(sys.argv[1]) if len(sys.argv) > 1 else 1
    rnd = random.Random(seed)
    ec = ecurie(rnd)
    N_COTES = 200000  # simulations pour les cotes (en jeu, hors fil principal)
    N_VRAI = 1000000    # « vraie » loi (indépendante)
    stats = {k: [0.0, 0.0, 0.0] for k in RETOUR}   # + retour pondéré par la proba (parieur qui suit les favoris)   # [retour moyen si on joue tout au hasard, meilleur pari]
    favoris = []
    courses = 20
    for r in range(courses):
        champ = rnd.sample(ec, 8)
        terrain = rnd.choice(TERRAINS)
        g, p, cp, tc = estime(champ, terrain, rnd, N_COTES)
        vg, vp, vcp, vtc = estime(champ, terrain, rnd, N_VRAI)
        favoris.append(max(vg))
        # gagnant / placé : EV de chaque pari = cote * proba vraie
        ev = [cote(g[i], 'gagnant', N_COTES) * vg[i] for i in range(8)]
        stats['gagnant'][0] += sum(ev) / 8
        stats['gagnant'][1] = max(stats['gagnant'][1], max(ev))
        stats['gagnant'][2] += sum(e * q for e, q in zip(ev, vg)) / sum(vg)
        ev = [cote(p[i], 'place', N_COTES) * vp[i] for i in range(8)]
        stats['place'][0] += sum(ev) / 8
        stats['place'][1] = max(stats['place'][1], max(ev))
        stats['place'][2] += sum(e * q for e, q in zip(ev, vp)) / sum(vp)
        evs = []
        for a in range(8):
            for b in range(a + 1, 8):
                pe = lisse(cp.get((a, b), 0.0), harville_couple(g, a, b), N_COTES)
                evs.append(cote(pe, 'couple', N_COTES) * vcp.get((a, b), 0.0))
        stats['couple'][0] += sum(evs) / len(evs)
        stats['couple'][1] = max(stats['couple'][1], max(evs))
        evs = []
        for a in range(8):
            for b in range(8):
                for c in range(8):
                    if len({a, b, c}) < 3:
                        continue
                    t = (a, b, c)
                    pe = lisse(tc.get(t, 0.0), harville_tierce(g, t), N_COTES)
                    evs.append(cote(pe, 'tierce', N_COTES) * vtc.get(t, 0.0))
        stats['tierce'][0] += sum(evs) / len(evs)
        stats['tierce'][1] = max(stats['tierce'][1], max(evs))
        if r == 0:
            print('Exemple de course, terrain', terrain)
            for i, c in enumerate(champ):
                print(f"  {c['nom']:4} V{c['vitesse']:3} E{c['endurance']:3} D{c['depart']:3} {c['terrain']:6} forme{c['forme']:+d}"
                      f"  gagne {vg[i] * 100:5.1f} %  cote {cote(g[i], 'gagnant', N_COTES):5.1f}   placé {vp[i] * 100:5.1f} %  cote {cote(p[i], 'place', N_COTES):4.1f}")
            o, ts = course(champ, terrain, rnd)
            print('  arrivée :', [champ[i]['nom'] for i in o], 'écart 1er-2e %.2f s' % (ts[1][0] - ts[0][0]),
                  'temps du 1er %.1f s' % ts[0][0])
    print()
    for k, (moy, best, pond) in stats.items():
        print(f'{k:8} retour moyen {moy / courses * 100:5.1f} %   pondéré par les chances {pond / courses * 100:5.1f} %'
              f'   meilleur pari vu {best * 100:5.1f} %')
    favoris.sort()
    print('favori : gagne %.0f %% (médiane), de %.0f à %.0f %%' % (favoris[len(favoris) // 2] * 100, favoris[0] * 100, favoris[-1] * 100))
    # photo-finish : écart < 0,05 s entre le 1er et le 2e
    gen = np.random.default_rng(seed)
    pf = []
    for _ in range(50):
        t = np.sort(temps_np(rnd.sample(ec, 8), rnd.choice(TERRAINS), gen, 2000), axis=1)
        pf.append(np.mean(t[:, 1] - t[:, 0] < 0.05))
    print('photo-finish (écart < 0,05 s) : %.1f %% des courses' % (100 * np.mean(pf)))


if __name__ == '__main__':
    main()
