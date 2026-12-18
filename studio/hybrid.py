"""Section-aware direction. Input FFT frames are spaced by about 10 ms."""
import numpy as np


def scale(x):
    lo, hi = np.percentile(x, [5, 95])
    return np.clip((x-lo)/max(hi-lo, 1e-8), 0, 1)


def changes(features, width):
    """Compare adjacent windows. Only evaluate where both windows fit."""
    sums = np.vstack([np.zeros(features.shape[1]), features.cumsum(axis=0, dtype=float)])
    out = np.zeros_like(features)
    if len(out) > 2*width:
        out[width:-width] = (sums[2*width:-1]-2*sums[width:-width-1]+sums[:-2*width-1])/width
    return out


def instrumental_entries(mono, rate, lanes, duration, progress=lambda value: None):
    """Find a sustained pitched entrance over an already loud backing track."""
    size, hop = 8192, round(rate*.05)
    from portable import batches
    freq = np.fft.rfftfreq(size, 1/rate)
    mask = (freq >= 245) & (freq < 1550)
    win = np.hanning(size)
    # The strongest partials follow sustained notes better than overall RMS.
    partials = []
    for i, count, windows in batches(mono, size, hop, 256):
        progress(84+i*11//count)
        band = abs(np.fft.rfft(windows*win))[:, mask]
        partials.append(np.linalg.norm(np.partition(band, -8, axis=1)[:, -8:], axis=1))
    power = np.concatenate(partials)
    if len(power) < 64:
        return []
    sustained = np.percentile(np.lib.stride_tricks.sliding_window_view(power, 32), 30, axis=1)
    rise = (sustained[32:]-sustained[:-32])/max(np.percentile(power, 90), 1e-6)
    floor = np.percentile(power, 45)
    entries = []
    for j in np.argsort(-np.round(rise, 6), kind="stable"):
        if rise[j] < .16:
            continue
        t = int(round((j+32)*hop*1000/rate))
        if t < 8000 or t > duration-5500 or sustained[j+32] < floor:
            continue
        if any(abs(t-other)<11000 for other in entries):
            continue
        if any(abs(t-other)<5300 for other, _, _ in lanes["drop"]):
            continue
        # Bass-driven transitions already have their own detector.
        def mean(k, side):
            return np.mean([v for m,v,_ in lanes[k] if 0 < (m-t)*side <= 1600])
        before, after = mean("energy", -1), mean("energy", 1)
        if min(before, after) < .55 or abs(before-after) > .09:
            continue
        if mean("bass", 1) > mean("bass", -1)+.015:
            continue
        near = [m for m,v,_ in lanes["kick"] if abs(m-t)<=160 and v>=.45]
        entries.append(min(near, key=lambda m: abs(m-t), default=t))
    return sorted(entries)


def arrange(score, e, flux, chroma, level, bass, frame_ms, hybrid):
    lanes = score["lanes"]
    end = score["duration"]
    # Capture timbre independently of loudness. Compare both abrupt edits and
    # longer changes of instrumentation, even if the low end stays constant.
    bands = np.log1p(e.T)
    color = bands-bands.mean(axis=1, keepdims=True)
    color = np.stack([scale(x) for x in color.T], axis=1)
    attacks = [scale(np.log1p(x)) for x in flux]
    transient = np.maximum.reduce([attacks[0], attacks[2], attacks[3]])
    rhythm = np.column_stack([x**3 for x in attacks[:4]])
    features = np.column_stack([level, bass, color, rhythm, chroma])
    def novelty(width):
        diff = abs(changes(features, width))
        return (diff[:, :2].mean(1)*.23 + diff[:, 2:7].mean(1)*.32 +
                diff[:, 7:11].mean(1)*.28 + diff[:, 11:].sum(1)*.17)

    strength = .42*novelty(75)+.58*novelty(300)
    candidates = np.where((strength >= np.roll(strength, 1)) &
                          (strength > np.roll(strength, -1)))[0]
    threshold = float(np.percentile(strength, 91))
    peaks = []
    for i in sorted(candidates, key=strength.__getitem__, reverse=True):
        if strength[i] < max(.055, threshold):
            break
        if i < 240 or i+260 >= len(level):
            continue
        # Align to a local attack, without forcing a quiet transition onto a kick.
        j = i-14+int(np.argmax(transient[i-14:i+15]-.18*abs(np.arange(-14, 15))/14))
        if transient[j] < .6:
            j = i
        ms = int(round(j*frame_ms))
        if all(abs(ms-other) >= 3100 for other, _ in peaks):
            peaks.append((ms, int(i)))

    for t in score.get("instrumental", []):
        lanes["drop"].append([t, 0, "hold"])
    lanes["drop"].sort()
    drops = [t for t, _, _ in lanes["drop"]]
    cuts = [0]+drops
    for ms, _ in peaks:
        if ms >= 5000 and end-ms >= 4000 and all(abs(ms-t)>=5400 for t in cuts):
            cuts.append(ms)
    # Prefer the previous phrase grid in uniform passages, then bound long holds.
    for t, _, _ in lanes["camera"]:
        if end-t >= 6000 and all(abs(t-x)>=8900 for x in cuts):
            cuts.append(t)
    edges = sorted(cuts)+[end]
    for a,b in zip(edges, edges[1:]):
        n = int(np.ceil((b-a)/22000))
        cuts.extend(a+round((b-a)*i/n) for i in range(1,n))
    cuts.sort()
    history = []
    usage = np.zeros(6)
    scenes = []
    suitability = []
    # Normalize against this track so a compressed mix can still have quiet passages.
    activity = scale(rhythm.mean(1))
    harmonic = scale(chroma.max(axis=1))
    segments = []
    for t, stop in zip(cuts, cuts[1:]+[end]):
        sl = slice(round(t/frame_ms), round(stop/frame_ms))
        segments.append([float(np.mean(x[sl])) for x in (bass, level, activity, harmonic, color[:, 3])])
    relative = np.stack([scale(x) for x in np.asarray(segments).T], axis=1)
    for t, stop, values in zip(cuts, cuts[1:]+[end], relative):
        low, loud, busy, tonal, bright = values
        weights = np.array([.7*low+.3*loud, .55*tonal+.45*(1-busy),
                            .55*tonal+.45*bright, .5*loud+.5*(1-low),
                            .6*(1-loud)+.4*(1-bright), .65*busy+.35*bright])
        suitability.append(weights.copy())
        weights -= .65*usage/max(1, t)
        for prev, penalty in zip(reversed(history), [2., .47, .23, .10]):
            weights[prev] -= penalty
        chosen = int(weights.argmax())
        usage[chosen] += stop-t
        history.append(chosen)
        # The renderer blends for 1400 ms. Put the midpoint on the boundary.
        scenes.append([max(0, t-700), chosen, "hold"])
    # Give each missing pattern its best fitting passage, replacing a repeat only.
    if len(scenes) >= 6:
        for missing in sorted(set(range(6))-set(history)):
            eligible = [i for i, mode in enumerate(history) if history.count(mode) > 1]
            best = max(eligible, key=lambda i: suitability[i][missing]-suitability[i][history[i]])
            scenes[best][1] = history[best] = missing
    lanes["scene"] = scenes

    # A short lighting cue can mark a drum fill, riff entry or breakdown
    # without forcing a full drop. Leave existing drop envelopes intact.
    accents = []
    if hybrid:
        for t, i in peaks:
            if any(-4100 <= t-d <= 3000 for d in drops):
                continue
            delta = level[i:i+90].mean()-level[i-90:i].mean()
            sign = -1 if delta < -.08 else 1
            amount = min(1., strength[i]/.22)
            for key, base, span in (("light", .79, .20), ("rim", .84, .16), ("density", .94, .06)):
                lanes[key].extend([[t-190, base, "smooth"],
                                   [t, round(float(base+sign*span*amount), 3), "out"],
                                   [t+760, base, "smooth"]])
            accents.append(t)
        for key in ("light", "rim", "density"):
            lanes[key].sort()
    score.update(analyzer="2.2", accents=sorted(accents))
    return score
