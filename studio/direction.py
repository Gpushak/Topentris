"""Digital Void Analyzer 2.0. Direct visual lanes from measured audio only."""
from bisect import bisect_left

import numpy as np


def direct(score):
    lanes = score["lanes"]
    end = score["duration"]
    beat = 60000 / score["bpm"]
    times = {k: [x[0] for x in v] for k, v in lanes.items()}

    def mean(key, a, b):
        left, right = (bisect_left(times[key], t) for t in (a, b))
        return sum(v for _, v, _ in lanes[key][left:right]) / max(1, right-left)

    profile = score.get("profile")
    def power(a, b):
        if profile:
            weight = profile["bassWeight"]
            return (1-weight)*mean("energy", a, b)+weight*mean("bass", a, b)
        return .4*mean("energy", a, b) + .6*mean("bass", a, b)

    # A short accent should not initiate a scene unless the new level persists.
    drops = []
    for t, _, _ in lanes["drop"]:
        if t < 8000 or end-t < 5500:
            continue
        before, after = power(t-2500, t), power(t, t+2500)
        contrast = after-before
        sustained = power(t, t+4000) - power(t-4000, t)
        if contrast < .09 or .75*contrast + .25*sustained < .085:
            continue
        if after < .40 or (before > .52 and contrast < .15):
            continue
        intensity = min(1., contrast*2.4)
        mode = 2 if before < .22 else (1 if mean("bass", t, t+2500) > .48 else 0)
        drops.append((t, mode, intensity))

    # Use phrase boundaries, with priority given to drops. Do not cut through a build-up.
    cuts = [0] + [t for t, _, _ in drops]
    for t in range(round(beat*32), end-3000, round(beat*32)):
        i = bisect_left(times["kick"], t-300)
        candidates = times["kick"][i:bisect_left(times["kick"], t+300)]
        cut = min(candidates, key=lambda x: abs(x-t), default=t)
        if all(abs(cut-other) >= 7500 for other in cuts):
            cuts.append(cut)
    if profile:
        # Prefer a real change of texture over an arbitrary 32-beat boundary.
        for j, t in enumerate(cuts):
            if t == 0 or any(t == d[0] for d in drops):
                continue
            def change(ms):
                contrast = sum(abs(mean(k, ms, ms+1800)-mean(k, ms-1800, ms))
                               for k in ("energy", "bass", "melody"))
                return contrast - abs(ms-t)/9000
            nearby = times["kick"][bisect_left(times["kick"], t-1800):bisect_left(times["kick"], t+1800)]
            candidates = [x for x in nearby if all(abs(x-y)>=6000 for y in cuts if y != t)]
            cuts[j] = max([t]+candidates, key=change)
    cuts.sort()
    out = {key: [] for key in "scene drop rotation zoom camera density light rim blocks".split()}

    def put(key, t, value, curve="smooth"):
        out[key].append([int(t), round(float(value), 3), curve])

    previous = None
    for a, b in zip(cuts, cuts[1:] + [end]):
        bass, energy, melody = (mean(k, a, b) for k in ("bass", "energy", "melody"))
        percussion = min(1., (bisect_left(times["hat"], b)-bisect_left(times["hat"], a))*210/(b-a))
        # Tunnel, galaxy, harmonic wave, spiral, nebula, spectrum.
        weights = [bass*1.4, .5*(1-bass)+.35*melody, melody+.22*(1-bass),
                   .55*energy+.46*melody, 1-energy, .55*percussion+.4*energy]
        if profile:
            weights[2] += .18*(1-profile["stability"])*melody
            weights[5] += .11*profile["density"]*percussion
        if previous is not None:
            weights[previous] -= .14
        scene = int(np.argmax(weights))
        if scene != previous:
            put("scene", a, scene, "hold")
            previous = scene
        put("rotation", a, .18+.52*percussion+.22*bass)
        put("zoom", a, .26+.48*bass+.12*energy)
        put("camera", a, .19+.43*energy+.27*melody)

    for t, mode, _ in drops:
        put("drop", t, mode, "hold")
    # Envelope levels from the edited projects. Depth follows the measured contrast.
    for key, base, low, high in [
        ("density", .94, .72, 1), ("light", .79, .52, .98),
        ("rim", .84, .64, 1), ("blocks", .72, .48, .95)
    ]:
        put(key, 0, base)
        for t, _, strength in drops:
            depth = .7+.3*strength
            put(key, t-round(beat*6), base)
            put(key, t-130, base+(low-base)*depth, "in")
            put(key, t, base+(high-base)*depth, "out")
            put(key, t+round(beat*4), base)
    return {**score, "analyzer": "2.1" if profile else 2, "lanes": {**lanes, **out}}
