"""Offline, deterministic audio processing. Times in milliseconds, FFT hop 10 ms."""
import hashlib
import json
from pathlib import Path

import numpy as np


ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
SONGS = ASSETS / "techno"
OUT = ASSETS / "void"
SOURCE = ROOT / "studio/analysis"
V2 = ROOT / "studio/analysis-v2"

# Scene families: tunnel, galaxy, harmonic ribbon, spiral, nebula, spectrum.
DIRECTION = {
    "Cosmic Colors": ([1, 4, 0, 3, 5, 2], [2, 1, 0]),
    "Glass Forest": ([4, 2, 3, 1, 0, 5], [0, 2, 1]),
    "Nani": ([2, 0, 5, 1, 3, 4], [1, 0, 2]),
    "Rave Sting": ([5, 3, 0, 2, 4, 1], [1, 2, 0]),
    "Tutti": ([3, 1, 2, 5, 0, 4], [0, 1, 2]),
    "Ultimate Overload": ([0, 5, 4, 3, 1, 2], [2, 0, 1]),
}
TRACKS = sorted(SONGS.glob("*.mp3"), key=lambda p: (p.stem not in DIRECTION, p.stem))
V22 = ROOT / "studio/analysis-v22"
V21 = ROOT / "studio/analysis-v21"
CLASSIC = ROOT / "app/build/generated/assets/stageSoundtrack/music"
METAL = ROOT / "PrikolFiles/MetalOst"
PACKS = {"techno": SONGS, "ultrakill": ASSETS/"ultrakill", "music": CLASSIC, "metal": METAL}
LIBRARY = TRACKS + [song for key, folder in PACKS.items() if key != "techno"
                    for song in sorted(folder.glob("*")) if song.suffix.lower() in
                    ((".ogg", ".flac") if key == "music" else (".mp3",))]


def pack(song):
    return next(key for key, folder in PACKS.items() if song.parent == folder)


def score_id(song):
    key = pack(song)
    return song.stem if key == "techno" else key+"--"+song.name


LANES = "kick snare hat bass melody energy scene drop camera rotation zoom density light rim blocks".split()
CURVES = ["linear", "smooth", "hold", "in", "out"]


def fingerprint(path):
    digest = hashlib.sha256()
    with path.open("rb") as audio:
        for block in iter(lambda: audio.read(262144), b""):
            digest.update(block)
    return digest.hexdigest()


def normalized(x):
    low, high = np.percentile(x, [5, 97])
    return np.clip((x-low) / max(high-low, 1e-7), 0, 1)


def peaks(values, gap):
    # Adaptive threshold over 410 ms, then local nonmaximum suppression.
    avg = np.convolve(values, np.ones(41)/41, "same")
    indices = np.where((values > avg*1.52) & (values > np.percentile(values, 78)) &
                       (values >= np.roll(values, 1)) & (values > np.roll(values, -1)))[0]
    selected = []
    for i in indices:
        if not selected or i-selected[-1] >= gap:
            selected.append(i)
        elif values[i] > values[selected[-1]]:
            selected[-1] = i
    return selected


def analyze(path, *, legacy=False, universal=False, scene_base=None, profile_name=None,
            progress=lambda value: None, raw=None, raw_rate=0, original=False, track_name=None):
    if original or not universal:
        import soundfile as sf
        samples, rate = sf.read(path, dtype="float32", always_2d=True)
        mono = samples.mean(axis=1)
    else:
        from portable import input_pcm
        mono, rate = input_pcm(path, progress, raw, raw_rate)
    profile_name = profile_name or next((key for key, folder in PACKS.items()
                                         if path.parent == folder), "mixed")
    if not rate <= len(mono) <= rate*3600:
        raise ValueError("Track must be between one second and one hour")
    duration = round(len(mono)*1000/rate)
    hop = round(rate*.01)
    size = 2048
    from portable import batches
    freq = np.fft.rfftfreq(size, 1/rate)
    bands = [(32, 148), (155, 360), (1500, 4200), (6200, 15000), (240, 1450)]
    masks = [(freq >= a) & (freq < b) for a, b in bands]
    pitch = np.round(12*np.log2(freq[masks[-1]]/440)).astype(int) % 12
    energy, flux, harmony = [], [], []
    win = np.hanning(size).astype("float32")
    last = np.zeros(size//2+1)
    for start, count, windows in batches(mono, size, hop, 512):
        progress(23+start*47//count)
        spectrum = np.abs(np.fft.rfft(windows*win))
        change = np.maximum(0, np.diff(spectrum, axis=0, prepend=last[None]))
        last = spectrum[-1]
        energy.append([np.linalg.norm(spectrum[:, mask], axis=1) for mask in masks])
        flux.append([np.linalg.norm(change[:, mask], axis=1) for mask in masks])
        chroma = spectrum[:, masks[-1]] @ np.eye(12)[pitch]
        harmony.append(chroma / (chroma.sum(axis=1, keepdims=True)+1e-6))
    e = np.concatenate(energy, axis=1)
    f = np.concatenate(flux, axis=1)
    chroma = np.vstack(harmony)
    tone = np.linalg.norm(chroma-np.roll(chroma, 20, axis=0), axis=1)
    bass = normalized(e[0])
    level = normalized(np.log1p(np.linalg.norm(e, axis=0)))
    lanes = {name: [] for name in LANES}
    def put(name, ms, value, curve="smooth"):
        lanes[name].append([int(ms), round(float(value), 3), curve])
    attacks = [f[0]*(.25+bass), np.sqrt(f[1]*f[2])/(1+bass), f[3]]
    # Estimate pulse stability from low-frequency attacks. On less periodic material,
    # include broadband transients and sustained harmonic changes in the direction.
    profile = {}
    gaps = [24, 16, 7]
    if universal:
        low = attacks[0]
        centered = low-low.mean()
        ac = np.fft.irfft(abs(np.fft.rfft(centered, n=2*len(low)))**2)
        stability = float(np.clip(max(ac[30:81])/max(ac[0], 1e-9)*2, 0, 1))
        dense = float(np.clip((len(peaks(low, 11))*1000/duration-2)/2, 0, 1))
        blend = .36*(1-stability)
        attacks[0] = low/max(np.percentile(low, 99), 1e-6)*(1-blend)+blend*normalized(f[1]+f[2])
        gaps[0] = round(23-10*dense)
        # Keep the calibrated electronic pulse detector on the original pack.
        techno = profile_name == "techno"
        if techno:
            attacks[0] = low
            gaps[0] = 24
        profile = dict(stability=round(stability, 3), density=round(dense, 3),
                       bassWeight=.6 if techno else round(.28+.32*stability, 3))
    for name, onset, gap in zip(LANES, attacks, gaps):
        gain = max(np.percentile(onset, 99), .0001)
        for i in peaks(onset, gap):
            if onset[i] > gain*.12:
                put(name, max(0, round(i*hop*1000/rate)-10), min(1, onset[i]/gain), "hold")
    progress(74)
    # Beat period is metadata. Playback uses the actual onset timestamps.
    beat = attacks[0]
    corr = np.fft.irfft(abs(np.fft.rfft(beat, n=2*len(beat)))**2)
    period = 32+np.argmax(corr[32:66])
    bpm = round(60*rate/(hop*period), 2)
    for name, signal, step in [("bass", bass, 8), ("energy", level, 16),
                               ("melody", normalized(tone+normalized(e[-1])*.24), 24)]:
        for i in range(0, len(signal), step):
            put(name, round(i*hop*1000/rate), signal[i:i+step].mean())
    # Adding a song must not change previously directed tracks.
    stem = Path(track_name or path.name).stem
    if stem in DIRECTION:
        seed = list(DIRECTION).index(stem) + 1
        scenes, types = DIRECTION[stem]
    else:
        seed = int(fingerprint(path)[:6], 16) % 997 + 7
        rng = np.random.default_rng(seed)
        scenes = rng.permutation(6).tolist()
        types = rng.permutation(3).tolist()
    # Rank sustained changes after quiet sections, snap to a nearby kick.
    sections = []
    bass_weight = profile.get("bassWeight", .6)
    strength = level*.4+bass*.6 if not universal else level*(1-bass_weight)+bass*bass_weight
    for i in range(400, len(level)-250, 20):
        delta = strength[i:i+195].mean()-strength[i-280:i].mean()
        sections.append((delta, i))
    drops = []
    for delta, i in sorted(sections, reverse=True):
        ms = round(i*hop*1000/rate)
        if legacy and (ms < 8000 or duration-ms < 5500 or delta < .125):
            continue
        # Apply spacing before snapping: neighboring attacks can shift by up to 450 ms.
        if delta < .095 or any(abs(ms-x)<14000 for x in drops):
            continue
        close = [v[0] for v in lanes["kick"] if abs(v[0]-ms)<450 and v[1]>.42]
        snapped = min(close, key=lambda x: abs(x-ms)) if close else ms
        drops.append(snapped)
    drops.sort()
    for j, ms in enumerate(drops):
        put("drop", ms, types[j%3], "hold")
    result = dict(version=1, track=track_name or path.name, sha256=fingerprint(path), duration=duration,
                  seed=seed, bpm=bpm, lanes=lanes)
    if not legacy:
        from direction import direct
        if universal:
            result["profile"] = profile
        score = direct(result)
        if universal:
            from hybrid import arrange, instrumental_entries
            mixed = profile_name in ("ultrakill", "metal", "mixed")
            progress(83)
            if scene_base is not None:
                if score["sha256"] != scene_base["sha256"] or scene_base["track"] != path.name:
                    raise ValueError("Audio differs from the existing score")
                # Use the existing drop timings and camera grid, including manual edits.
                updated = {**scene_base, "lanes": dict(scene_base["lanes"]), "instrumental": []}
                arrange(updated, e, f, chroma, level, bass, 1000*hop/rate, False)
                return {**scene_base, "lanes": updated["lanes"]}
            if mixed:
                score["instrumental"] = instrumental_entries(mono, rate, score["lanes"], duration, progress)
            return arrange(score, e, f, chroma, level, bass, 1000*hop/rate, mixed)
        return score
    cuts = [0]+drops
    for ms in range(int(period*320), duration-3000, int(period*320)):
        if min(abs(ms-cut) for cut in cuts)>7500:
            cuts.append(ms)
    for j, ms in enumerate(sorted(cuts)):
        put("scene", ms, scenes[j%6], "hold")
        put("rotation", ms, .5+.4*np.sin(j+seed))
        put("zoom", ms, .44+.2*np.cos(j*1.7+seed))
        put("camera", ms, .5+.32*np.sin(j*2+seed))
    for name, base, low, high in [
        ("density", .94, .72, 1), ("light", .79, .52, .98),
        ("rim", .84, .64, 1), ("blocks", .72, .48, .95)
    ]:
        put(name, 0, base)
        for ms in drops:
            put(name, ms-2400, base)
            put(name, ms-130, low, "in")
            put(name, ms, high, "out")
            put(name, ms+1750, base)
    return result


def save(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(".tmp")
    tmp.write_text(json.dumps(data, separators=(",", ":"), allow_nan=False), encoding="utf8")
    tmp.replace(path)


if __name__ == "__main__":
    import argparse
    from server import validate
    parser = argparse.ArgumentParser()
    parser.add_argument("--refresh-scenes", action="store_true",
                        help="Update only scene lanes in existing game exports")
    args = parser.parse_args()
    for song in LIBRARY:
        file = score_id(song)+".json"
        if args.refresh_scenes:
            original = json.loads((OUT/file).read_text(encoding="utf8"))
            data = analyze(song, universal=True, scene_base=original)
            validate(data, song)
            save(OUT/file, data)
            print(file, len(data["lanes"]["scene"]), flush=True)
            continue
        data = analyze(song, universal=True)
        validate(data, song)
        save(V22/file, data)
        if not (V2/file).exists():
            old = analyze(song)
            validate(old, song)
            save(V2/file, old)
        if not (OUT/file).exists():
            save(OUT/file, data)
        print(song.stem, data["duration"], data["bpm"], {k:len(v) for k,v in data["lanes"].items()}, flush=True)
