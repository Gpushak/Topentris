"""Compare full Studio and Android scenarios for identical packaged files."""
import argparse
import json
import os
import shlex
import subprocess

os.environ["OPENBLAS_NUM_THREADS"] = "1"
from analyze import LIBRARY, LANES, ROOT, V22, analyze, save, score_id
from server import ADB, validate

OUT = ROOT / "build/dv"


def changes(a, b):
    # Compare by timestamp so an extra key cannot shift all following keys.
    def keys(score):
        return {(lane, t): (v, curve) for lane, seq in score["lanes"].items()
                for t, v, curve in seq}
    x, y = keys(a), keys(b)
    return len(x), len(x.keys() ^ y.keys()), sum(x[k] != y[k] for k in x.keys() & y.keys())


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("device")
    parser.add_argument("--package", default="com.topentris.preview")
    parser.add_argument("--reuse", action="store_true", help="Compare results from completed runs")
    args = parser.parse_args()
    adb = [ADB, "-s", args.device]
    if not args.reuse:
        proc = subprocess.Popen(adb + ["shell", "am", "instrument", "-w",
                                       args.package+"/com.topentris.audio.AnalyzerCheck"],
                                stdout=subprocess.PIPE)
        for song in LIBRARY:
            save(OUT/"pc"/(song.name+".json"), analyze(song, universal=True))
        result = proc.communicate()[0]
        if proc.returncode or b"INSTRUMENTATION_CODE: -1" not in result:
            raise RuntimeError(result.decode(errors="replace"))
    rows = []
    for song in LIBRARY:
        name = song.name+".json"
        pc = json.loads((OUT/"pc"/name).read_bytes())
        data = subprocess.check_output(adb + ["exec-out", "run-as "+shlex.quote(args.package)+
                                       " cat "+shlex.quote("files/parity/"+name)])
        mobile = json.loads(data)
        for score in (mobile, pc):
            validate(score, song)
            if set(score["lanes"]) != set(LANES) or score["analyzer"] != "2.2":
                raise ValueError(song.name)
        save(OUT/("android-"+args.device.replace(":", "_"))/name, mobile)
        original = json.loads((V22/(score_id(song)+".json")).read_bytes())
        validate(original, song)
        n, timing, values = changes(pc, mobile)
        _, old_timing, old_values = changes(original, mobile)
        row = dict(track=song.name, sha256=pc["sha256"], equal=pc == mobile,
                   keys=n, timing=timing, values=values,
                   lanes=[k for k in LANES if pc["lanes"][k] != mobile["lanes"][k]],
                   metadata=[k for k in (pc.keys() | mobile.keys()) - {"lanes"}
                             if pc.get(k) != mobile.get(k)],
                   archiveTiming=old_timing, archiveValues=old_values,
                   archiveEqual=original == mobile)
        if song.stem == "the-world-looks-red":
            for score in (original, pc, mobile):
                if 42660 not in score["instrumental"] or [42660, 0, "hold"] not in score["lanes"]["drop"]:
                    raise ValueError("Missing 42.66 s cue")
        rows.append(row)
        if not row["equal"]:
            print(row)
    if not rows:
        raise ValueError("No tracks")
    save(OUT/("parity-"+args.device.replace(":", "_")+".json"), rows)
    print(len(rows), "tracks,", sum(r["keys"] for r in rows), "keys,",
          sum(r["equal"] for r in rows), "identical")
    if not all(r["equal"] for r in rows):
        raise SystemExit(1)


if __name__ == "__main__":
    main()
