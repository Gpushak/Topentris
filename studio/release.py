"""Build a self-contained Windows x64 Studio ZIP from the source checkout."""
from importlib import metadata
from pathlib import Path
import shutil
import subprocess
import sys
from zipfile import ZipFile, ZIP_DEFLATED

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
BUILD = ROOT/"build/dv"
ASSETS = ROOT/"app/src/main/assets"
NAME = "Digital Void Studio"
DIST = BUILD/"dist"/NAME


def package():
    subprocess.run([sys.executable, str(HERE/"build_decoder.py")], check=True)
    args = [sys.executable, "-m", "PyInstaller", "--noconfirm", "--onedir", "--console",
            "--name", NAME, "--distpath", str(DIST.parent), "--workpath", str(BUILD/"freeze"),
            "--specpath", str(BUILD), "--collect-all", "_soundfile_data",
            "--hidden-import", "uvicorn.logging", "--hidden-import", "uvicorn.loops.asyncio",
            "--hidden-import", "uvicorn.protocols.http.h11_impl", "--hidden-import", "uvicorn.lifespan.on",
            "--add-binary", str(BUILD/"voidpcm.dll")+";."]
    resources = [HERE/f for f in ("index.html", "style.css", "studio.js", "render.js",
                                    "packs.html", "packs.css", "packs.js")]
    resources.extend([ASSETS/"void/space.vert", ASSETS/"void/space.frag", ASSETS/"audio-profiles.txt"])
    for path in resources:
        args.extend(["--add-data",str(path)+";."])
    subprocess.run([*args, str(HERE/"server.py")], check=True, cwd=ROOT)
    shutil.copy(HERE/"GUIDE.txt", DIST/"README.txt")
    licenses = DIST/"Licenses"
    licenses.mkdir(exist_ok=True)
    shutil.copy(ASSETS/"OPUS-LICENSE.txt", licenses)
    shutil.copy(BUILD/"minimp3.h", licenses)
    shutil.copy(Path(sys.base_prefix)/"LICENSE.txt", licenses/"Python.txt")
    for package in ("numpy", "fastapi", "starlette", "pydantic", "pydantic-core", "uvicorn", "h11",
                    "click", "soundfile", "miniaudio", "cffi", "pycparser", "typing-extensions",
                    "typing-inspection", "anyio", "idna", "annotated-types", "annotated-doc", "colorama",
                    "exceptiongroup"):
        try:
            dist = metadata.distribution(package)
        except metadata.PackageNotFoundError:
            continue
        for f in dist.files or []:
            if f.name.lower().startswith(("license", "copying", "notice")) and f.suffix != ".py":
                shutil.copy(dist.locate_file(f), licenses/(package+"-"+f.name))
    archive = BUILD/"Digital-Void-Studio-Windows-x64.zip"
    with ZipFile(archive,"w",compression=ZIP_DEFLATED) as z:
        for f in DIST.rglob("*"):
            if f.is_file():
                z.write(f, f.relative_to(DIST.parent))
    print(archive)


if __name__ == "__main__":
    package()
