"""Studio workspaces and Android Topentris/1 interchange."""
import json
import os
import shutil
import sys
import tempfile
from pathlib import Path
from uuid import uuid4, UUID
from zipfile import BadZipFile, ZipFile, ZIP_DEFLATED

import soundfile as sf
from fastapi import APIRouter, HTTPException, Request
from fastapi.responses import FileResponse
from starlette.background import BackgroundTask
from starlette.concurrency import run_in_threadpool

from analyze import analyze, fingerprint, save, ASSETS

ROOT = Path(os.getenv("VOID_PACKS") or Path(os.getenv("LOCALAPPDATA", Path.home()))/"Digital Void Studio"/"Packs")
PROFILES = (Path(__file__).parent if getattr(sys, "frozen", False) else ASSETS)/"audio-profiles.txt"
TOTAL, AUDIO, SCORE = 2 << 30, 512 << 20, 4_000_000
router = APIRouter(prefix="/packs")


def check(ok, message="Неверный формат набора Topentris"):
    if not ok:
        raise ValueError(message)


def read(path):
    return json.loads(path.read_bytes())


def title(value):
    check(isinstance(value, str) and value.strip() and len(value.encode("utf-16-le")) <= 160,
          "Введите название до 80 символов")
    return value.strip()


def song_name(value):
    check(isinstance(value, str) and value and not value.startswith(".") and value.strip() == value
          and len(value.encode("utf-16-le")) <= 240 and len(value.encode()) <= 230
          and not value.lower().endswith(".json") and all(ord(c) >= 32 and c not in "/\\:" for c in value),
          "Проверьте имя трека и его длину")
    return value


def files(folder, item):
    base = folder/item["id"]
    return base.with_suffix(".audio"), base.with_suffix(".json"), base.with_suffix(".auto")


def details(folder, data):
    return {**data, "tracks": [{**item, "ready": files(folder, item)[1].exists()}
                               for item in data["tracks"]]}


def commit(folder, data):
    check(len(data["tracks"]) <= 200, "В наборе может быть до 200 треков")
    check(len({t["name"] for t in data["tracks"]}) == len(data["tracks"]), "Такое имя уже есть")
    check(sum(p.stat().st_size for t in data["tracks"] for p in files(folder,t)[:2] if p.exists())
          <= TOTAL, "Набор превышает 2 ГиБ")
    save(folder/"pack.json", data)
    return details(folder, data)


def new(name, shuffle=True):
    return dict(id=uuid4().hex, title=title(name), shuffle=shuffle, tracks=[])


def add(folder, data, name, source):
    item = dict(id=uuid4().hex, name=song_name(name))
    audio, _, _ = files(folder, item)
    try:
        with audio.open("wb") as dest:
            shutil.copyfileobj(source, dest, 262144)
        check(0 < audio.stat().st_size <= AUDIO, "Трек должен быть не больше 512 МиБ")
        try:
            info = sf.info(audio)
            check(info.frames > 0 and info.format in ("MP3", "MPEG", "OGG", "FLAC", "WAV", "WAVEX", "RF64"))
            item["seconds"] = round(info.duration, 2)
            item["codec"] = {"MP3":"mp3", "MPEG":"mp3", "OGG":"ogg", "FLAC":"flac"}.get(info.format, "wav")
        except sf.LibsndfileError:
            # Preserve Android AAC/MP4 files and their existing scores even without a native PC decoder.
            with audio.open("rb") as f:
                head = f.read(12)
            check(head[4:8] == b"ftyp" or head[:2] in (b"\xff\xf1", b"\xff\xf9"),
                  "Не удалось прочитать аудио «"+name+"»")
            item.update(codec="m4a", seconds=None)
        data["tracks"].append(item)
        return item
    except Exception:
        audio.unlink(missing_ok=True)
        raise


def unpack(src, validate):
    with ZipFile(src) as z:
        check(2 <= len(z.infolist()) <= 401)
        entries = iter(z.infolist())
        left = TOTAL

        def entry(name, limit):
            nonlocal left
            info = next(entries, None)
            check(info and info.filename == name and info.file_size <= min(limit, left)
                  and info.compress_type in (0, ZIP_DEFLATED) and not info.flag_bits & 1,
                  "Проверьте содержимое и размер ZIP. Ожидался "+name)
            if name != "pack.json":
                left -= info.file_size
            return z.open(info)

        with entry("pack.json", 131072) as f:
            m = json.load(f)
        check(m["format"] == "Topentris/1" and type(m["shuffle"]) is bool)
        names, scores = m["songs"], m["scores"]
        check(isinstance(names, list) and isinstance(scores, list) and
              1 <= len(names) == len(scores) <= 200 and all(type(b) is bool for b in scores))
        data = new(m["title"], m["shuffle"])
        with tempfile.TemporaryDirectory(dir=ROOT) as tmp:
            folder = Path(tmp)
            for i, name in enumerate(names):
                with entry(f"tracks/{i}", AUDIO) as f:
                    item = add(folder, data, name, f)
                if scores[i]:
                    with entry(f"tracks/{i}.json", SCORE) as f:
                        score = json.load(f)
                    audio, path, _ = files(folder, item)
                    validate(score, audio, name)
                    save(path, score)
            check(next(entries, None) is None, "В ZIP есть лишние файлы")
            result = commit(folder, data)
            folder.rename(ROOT/data["id"])
            return result


def export(folder, data, dest, validate):
    tracks = data["tracks"]
    check(tracks, "Добавьте хотя бы один трек")
    manifest = dict(format="Topentris/1", title=data["title"], shuffle=data["shuffle"],
                    version=str(uuid4()), songs=[t["name"] for t in tracks],
                    scores=[files(folder,t)[1].exists() for t in tracks])
    with ZipFile(dest, "w", compression=ZIP_DEFLATED, compresslevel=1) as z:
        z.writestr("pack.json", json.dumps(manifest, ensure_ascii=False).encode())
        for i, item in enumerate(tracks):
            audio, score, _ = files(folder, item)
            z.write(audio, f"tracks/{i}", compresslevel=0)
            if score.exists():
                validate(read(score), audio, item["name"])
                z.write(score, f"tracks/{i}.json")


def workspace(pid):
    folder = ROOT/pid.hex
    if not (folder/"pack.json").is_file():
        raise HTTPException(404, "Набор не найден")
    return folder, read(folder/"pack.json")


def find(data, key):
    for item in data["tracks"]:
        if item["id"] == key:
            return item
    raise HTTPException(404, "Трек удалён. Откройте набор заново.")


def register(app, lock, validate):
    def guarded(fn, *args):
        try:
            with lock:
                return fn(*args)
        except (ValueError, TypeError, KeyError, IndexError, AttributeError, BadZipFile,
                OSError, RuntimeError, OverflowError, EOFError, RecursionError) as e:
            raise HTTPException(400, str(e) if isinstance(e, ValueError) else
                                "Не удалось обработать файл. Проверьте формат и свободное место.") from e

    @router.get("")
    def listing():
        return [read(p) for p in ROOT.glob("?"*32+"/pack.json") if len(p.parent.name)==32]

    @router.get("/{pid}")
    def get(pid: UUID):
        return guarded(lambda: details(*workspace(pid)))

    @router.post("/new")
    def create(body: dict):
        def make():
            data = new(body["title"])
            return commit(ROOT/data["id"], data)
        return guarded(make)

    @router.post("/upload")
    async def upload(request: Request, pid: UUID = None, name: str = ""):
        ROOT.mkdir(exist_ok=True, parents=True)
        limit = AUDIO if pid else TOTAL + (8 << 20)
        with tempfile.TemporaryFile(dir=ROOT) as src:
            async for chunk in request.stream():
                limit -= len(chunk)
                if limit < 0:
                    raise HTTPException(413, "Файл слишком большой")
                src.write(chunk)
            src.seek(0)
            def process():
                if not pid:
                    return unpack(src, validate)
                folder, data = workspace(pid)
                item = add(folder, data, name, src)
                try:
                    return commit(folder, data)
                except Exception:
                    files(folder, item)[0].unlink(missing_ok=True)
                    raise
            return await run_in_threadpool(guarded, process)

    @router.post("/{pid}/edit")
    def edit(pid: UUID, body: dict):
        def update():
            folder, data = workspace(pid)
            action = body["action"]
            if action == "delete":
                shutil.rmtree(folder)
                return {}
            if action == "settings":
                check(type(body["shuffle"]) is bool)
                data.update(title=title(body["title"]), shuffle=body["shuffle"])
            else:
                item = find(data, body["id"])
                tracks = data["tracks"]
                pos = tracks.index(item)
                tracks.remove(item)
                if action != "remove":
                    check(action in ("up","down"))
                    tracks.insert(max(0, pos + (1 if action == "down" else -1)), item)
            result = commit(folder, data)
            if action == "remove":
                for path in files(folder, item):
                    path.unlink(missing_ok=True)
            return result
        return guarded(update)

    @router.get("/{pid}/zip")
    def download(pid: UUID):
        def write():
            folder, data = workspace(pid)
            with tempfile.NamedTemporaryFile(delete=False, suffix=".zip") as f:
                path = Path(f.name)
            try:
                export(folder, data, path, validate)
                name = "".join(c for c in data["title"] if c.isprintable() and c not in '<>:"/\\|?*')
                return FileResponse(path, filename=(name or "Topentris")+".zip",
                                    background=BackgroundTask(path.unlink))
            except Exception:
                path.unlink(missing_ok=True)
                raise
        return guarded(write)

    @router.get("/{pid}/{tid}/audio")
    def audio(pid: UUID, tid: UUID):
        folder, data = workspace(pid)
        item = find(data, tid.hex)
        mime = {"mp3":"mpeg","m4a":"mp4"}.get(item["codec"], item["codec"])
        return FileResponse(files(folder,item)[0], media_type="audio/"+mime)

    @router.get("/{pid}/{tid}/score")
    def score(pid: UUID, tid: UUID, source: bool = False):
        folder, data = workspace(pid)
        _, current, auto = files(folder, find(data, tid.hex))
        path = auto if source else current
        if not path.exists():
            raise HTTPException(404, "Сначала выполните анализ 2.2")
        return FileResponse(path, media_type="application/json")

    @router.post("/{pid}/{tid}/{action}")
    def change(pid: UUID, tid: UUID, action: str, body: dict):
        def apply():
            folder, data = workspace(pid)
            item = find(data, tid.hex)
            audio, current, auto = files(folder, item)
            if action == "analyze":
                check(item["codec"] != "m4a", "Для анализа добавьте MP3, WAV, FLAC или Ogg")
                profiles = dict(line.split() for line in PROFILES.read_text().splitlines())
                with tempfile.TemporaryDirectory(dir=folder) as tmp:
                    song = Path(tmp)/("track."+item["codec"])
                    try:
                        os.link(audio, song)
                    except OSError:
                        shutil.copyfile(audio, song)
                    result = analyze(song, universal=True, profile_name=profiles.get(fingerprint(audio),"mixed"),
                                     track_name=item["name"])
            else:
                check(action == "save")
                result = body["score"]
            validate(result, audio, item["name"])
            if action == "analyze":
                save(auto, result)
                if current.exists():
                    return result
            size = sum(p.stat().st_size for t in data["tracks"] for p in files(folder,t)[:2]
                       if p != current and p.is_file())
            check(size+len(json.dumps(result,separators=(",",":")).encode()) <= TOTAL, "Набор превышает 2 ГиБ")
            save(current, result)
            return result
        return guarded(apply)

    app.include_router(router)
