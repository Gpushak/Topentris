"""Offline, deterministic audio processing. Times in milliseconds, FFT hop 10 ms."""
import hashlib
import json
from pathlib import Path

import numpy as np
import soundfile as sf

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
SONGS = ASSETS / "techno"
OUT = ASSETS / "void"
SOURCE = ROOT / "studio/analysis"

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
LANES = "kick snare hat bass melody energy scene drop camera rotation zoom density light rim blocks".split()
CURVES = ["linear", "smooth", "hold", "in", "out"]


def fingerprint(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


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


def analyze(path):
    samples, rate = sf.read(path, dtype="float32", always_2d=True)
    mono = samples.mean(axis=1)
    duration = round(len(mono)*1000/rate)
    hop = round(rate*.01)
    size = 2048
    windows = np.lib.stride_tricks.sliding_window_view(np.pad(mono, size//2), size)[::hop]
    freq = np.fft.rfftfreq(size, 1/rate)
    bands = [(32, 148), (155, 360), (1500, 4200), (6200, 15000), (240, 1450)]
    masks = [(freq >= a) & (freq < b) for a, b in bands]
    pitch = np.round(12*np.log2(freq[masks[-1]]/440)).astype(int) % 12
    energy, flux, harmony = [], [], []
    win = np.hanning(size).astype("float32")
    last = np.zeros(size//2+1)
    for start in range(0, len(windows), 512):
        spectrum = np.abs(np.fft.rfft(windows[start:start+512]*win))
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
    for name, onset, gap in zip(LANES, attacks, [24, 16, 7]):
        gain = max(np.percentile(onset, 99), .0001)
        for i in peaks(onset, gap):
            if onset[i] > gain*.12:
                put(name, max(0, round(i*hop*1000/rate)-10), min(1, onset[i]/gain), "hold")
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
    if path.stem in DIRECTION:
        seed = list(DIRECTION).index(path.stem) + 1
        scenes, types = DIRECTION[path.stem]
    else:
        seed = int(fingerprint(path)[:6], 16) % 997 + 7
        rng = np.random.default_rng(seed)
        scenes = rng.permutation(6).tolist()
        types = rng.permutation(3).tolist()
    # Rank sustained changes after quiet sections, snap to a nearby kick.
    sections = []
    strength = level*.4+bass*.6
    for i in range(400, len(level)-250, 20):
        delta = strength[i:i+195].mean()-strength[i-280:i].mean()
        sections.append((delta, i))
    drops = []
    for delta, i in sorted(sections, reverse=True):
        ms = round(i*hop*1000/rate)
        if ms < 8000 or duration-ms < 5500 or delta < .125 or any(abs(ms-x)<14000 for x in drops):
            continue
        close = [v[0] for v in lanes["kick"] if abs(v[0]-ms)<450 and v[1]>.42]
        drops.append(min(close, key=lambda x: abs(x-ms)) if close else ms)
    drops.sort()
    for j, ms in enumerate(drops):
        put("drop", ms, types[j%3], "hold")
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
    return dict(version=1, track=path.name, sha256=fingerprint(path), duration=duration,
                seed=seed, bpm=bpm, lanes=lanes)


def save(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(".tmp")
    tmp.write_text(json.dumps(data, separators=(",", ":"), allow_nan=False), encoding="utf8")
    tmp.replace(path)


if __name__ == "__main__":
    for song in TRACKS:
        data = analyze(song)
        file = song.stem+".json"
        save(SOURCE/file, data)
        if not (OUT/file).exists():
            save(OUT/file, data)
        print(song.stem, data["duration"], data["bpm"], {k:len(v) for k,v in data["lanes"].items()}, flush=True)
