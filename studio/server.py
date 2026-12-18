"""Digital Void Studio. All project paths are resolved from the packaged tracks."""
import json
import sys
import packs
import os
import shlex
import shutil
import subprocess
import threading
import webbrowser
from pathlib import Path

import uvicorn
from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import FileResponse, PlainTextResponse
from starlette.middleware.trustedhost import TrustedHostMiddleware

from analyze import LIBRARY as TRACKS, score_id, pack, OUT, SOURCE, V2, V21, V22, LANES, CURVES, analyze, fingerprint, save

HERE = Path(__file__).resolve().parent
WORK = HERE / "projects"
ADB = shutil.which("adb") or str(Path(os.getenv("ANDROID_HOME", Path(os.getenv("LOCALAPPDATA", ""))/"Android/Sdk"))/"platform-tools/adb.exe")
APP = "com.topentris"
PORT = 8734
app = FastAPI(docs_url=None, redoc_url=None)
app.add_middleware(TrustedHostMiddleware, allowed_hosts=["127.0.0.1", "localhost"])
lock = threading.Lock()


@app.middleware("http")
async def local_only(request: Request, call_next):
    if request.method == "POST" and (request.headers.get("origin") != f"http://{request.headers.get('host')}"
                                     or request.headers.get("x-void") != "studio"):
        return PlainTextResponse("Local Studio only", status_code=403)
    if getattr(sys, "frozen", False) and request.url.path.startswith(("/devices", "/action/", "/tracks", "/score/", "/audio/")):
        return PlainTextResponse("Unavailable", status_code=404)
    result = await call_next(request)
    result.headers["Cache-Control"] = "no-store"
    result.headers["X-Frame-Options"] = "DENY"
    return result


def track(index):
    if not 0 <= index < len(TRACKS):
        raise HTTPException(404, "Трек отсутствует")
    return TRACKS[index]


def validate(data, song, name=None):
    if data.get("version") != 1 or data.get("track") != (name or song.name) or data.get("sha256") != fingerprint(song):
        raise HTTPException(409, "Запись или формат изменились. Сохраните копию и повторите анализ.")
    duration = data["duration"]
    if not isinstance(duration, int) or not 0 < duration <= 3600000 or not isinstance(data["seed"], int):
        raise ValueError("Недопустимые параметры")
    if len(json.dumps(data, separators=(",", ":"), allow_nan=False).encode()) > 3900000:
        raise ValueError("Слишком большой сценарий")
    for key in LANES:
        prev = -1
        for t, v, curve in data["lanes"][key]:
            limit = {"scene":5, "drop":2}.get(key, 1)
            if not (type(t) is int and prev < t <= duration and 0 <= v <= limit and
                    (limit == 1 or int(v) == v) and curve in CURVES):
                raise ValueError(f"Некорректный ключ {key} на {t} мс")
            prev = t


def adb(*args, payload=None):
    proc = subprocess.run([ADB, *args], input=payload, capture_output=True, timeout=12,
                          creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
    if proc.returncode:
        raise RuntimeError((proc.stderr or proc.stdout).decode(errors="replace")[:300])
    return proc.stdout.decode(errors="replace").strip()


def devices():
    return [line.split()[0] for line in adb("devices").splitlines()[1:] if line.endswith("\tdevice")]


def transfer(serial, package, name, data):
    if serial not in devices() or package not in (APP, APP+".preview"):
        raise ValueError("Выберите подключённое устройство и отладочную сборку")
    dest = shlex.quote("files/void/"+name+".json")
    target = ["-s", serial, "shell", "-T"]
    cmd = "rm -f "+dest if data is None else (
        "mkdir -p files/void && cat > files/void/upload.tmp && mv files/void/upload.tmp "+dest)
    adb(*target, "run-as "+package+" sh -c "+shlex.quote(cmd),
        payload=b"" if data is None else json.dumps(data, separators=(",",":")).encode())
    if data is not None:
        check = adb(*target, "run-as "+package+" cat "+dest)
        if json.loads(check) != data:
            raise RuntimeError("Не удалось подтвердить содержимое файла")


@app.get("/")
def home():
    return FileResponse(HERE/("packs.html" if getattr(sys, "frozen", False) or not TRACKS else "index.html"))


@app.get("/capabilities")
def capabilities():
    return {"project": bool(TRACKS) and not getattr(sys, "frozen", False)}


@app.get("/library")
def library():
    return FileResponse(HERE/"packs.html")


@app.get("/editor")
def editor():
    return FileResponse(HERE/"index.html")


packs.register(app, lock, validate)


@app.get("/files/{name}")
def resource(name: str):
    if getattr(sys,"frozen",False) and name in ("compare.html", "compare.js", "comparison.json"):
        raise HTTPException(404)
    if name in ("packs.js", "packs.css", "studio.js", "render.js", "style.css", "compare.html", "compare.js", "comparison.json"):
        return FileResponse(HERE/name)
    if name in ("space.vert", "space.frag"):
        return FileResponse((HERE if getattr(sys,"frozen",False) else OUT)/name, media_type="text/plain")
    raise HTTPException(404)


@app.get("/tracks")
def tracks():
    return [s.stem if pack(s) == "techno" else f"[{pack(s)}] {s.stem}" for s in TRACKS]


@app.get("/devices")
def attached():
    try:
        return devices()
    except (RuntimeError, OSError, subprocess.TimeoutExpired) as e:
        raise HTTPException(503, str(e))


@app.get("/audio/{index}")
def audio(index: int):
    song = track(index)
    mime = {".ogg": "audio/ogg", ".flac": "audio/flac", ".mp3": "audio/mpeg"}
    return FileResponse(song, media_type=mime[song.suffix.lower()])


@app.get("/score/{index}")
def score(index: int, source: bool = False, archive: bool = False, v2: bool = False, v21: bool = False):
    song = track(index)
    name = score_id(song)+".json"
    folders = [SOURCE] if archive else [V2] if v2 else [V21] if v21 else [V22] if source else [WORK, OUT, V22, V21, V2, SOURCE]
    file = next((p/name for p in folders if (p/name).exists()), None)
    if not file:
        raise HTTPException(404, "Запустите анализ")
    return FileResponse(file)


@app.post("/action/{index}/{action}")
def change(index: int, action: str, body: dict):
    song = track(index)
    name = score_id(song)+".json"
    try:
        with lock:
            if action == "analyze":
                data = analyze(song, universal=True)
                validate(data, song)
                save(V22/name, data)
                return data
            if action != "reset":
                data = body["score"]
                validate(data, song)
            if action in ("save", "export"):
                save(WORK/name, data)
                if action == "export":
                    save(OUT/name, data)
            elif action in ("usb", "reset"):
                transfer(body["serial"], body["package"], score_id(song), None if action == "reset" else data)
            else:
                raise HTTPException(404)
    except (OSError, RuntimeError, ValueError, KeyError, TypeError, subprocess.TimeoutExpired) as e:
        raise HTTPException(400, str(e))
    return {"ok":True}


if __name__ == "__main__":
    if getattr(sys, "frozen", False):
        print(f"Digital Void Studio  |  http://127.0.0.1:{PORT}/library")
        print("Keep this window open while using Studio. Press Ctrl+C to exit.")
    if not os.getenv("VOID_HEADLESS"):
        threading.Timer(1, lambda: webbrowser.open(f"http://127.0.0.1:{PORT}")).start()
    uvicorn.run(app, host="127.0.0.1", port=PORT, loop="asyncio", http="h11", ws="none")
