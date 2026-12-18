"""Regenerate V2, leave original analyses, exports and edits untouched."""
import json
from pathlib import Path
from analyze import TRACKS, SOURCE, V2, DIRECTION, analyze, save
from server import WORK, validate

CHECK = {"Nani", "Tutti", "Ultimate Overload"}
REPORT = Path(__file__).parent / "comparison.json"


def match(found, reference, tolerance=250):
    remaining = list(reference)
    pairs = []
    for t in found:
        nearest = min(remaining, key=lambda x: abs(x-t), default=None)
        if nearest is not None and abs(nearest-t) <= tolerance:
            pairs.append((t, nearest))
            remaining.remove(nearest)
    return dict(hits=len(pairs), extra=sorted(set(found)-{t for t, _ in pairs}),
                missed=remaining, offsets=[a-b for a, b in pairs])


def drops(score):
    return [x[0] for x in score["lanes"]["drop"]]


def run():
    rows = []
    for song in TRACKS:
        file = song.stem+".json"
        new = analyze(song)
        validate(new, song)
        save(V2/file, new)
        if song.stem not in DIRECTION:
            continue
        archive, edited = [json.loads((folder/file).read_text(encoding="utf8")) for folder in (SOURCE, WORK)]
        current = analyze(song, legacy=True)
        for score in (archive, edited, current):
            validate(score, song)
        versions = dict(archive=archive, legacy=current, edited=edited, v2=new)
        row = dict(song=song.stem, group="check" if song.stem in CHECK else "development",
                   times={k:drops(v) for k,v in versions.items()},
                   metrics={k:match(drops(v), drops(edited)) for k,v in versions.items()})
        rows.append(row)
        print(song.stem, [len(v) for v in row["times"].values()], row["metrics"]["v2"], flush=True)
    save(REPORT, rows)


if __name__ == "__main__":
    run()
