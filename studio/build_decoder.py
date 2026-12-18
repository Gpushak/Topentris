"""Build the same scalar MP3 and fixed-point Opus decoders for Studio and Android."""
import hashlib
from pathlib import Path
import subprocess
import sys
import tarfile
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT / "build/dv"
OPUS = BUILD / "opus-1.5.2"
TARGETS = {"arm64-v8a": "aarch64-linux-musl", "x86_64": "x86_64-linux-musl",
           "armeabi-v7a": "arm-linux-musleabi", "x86": "x86-linux-musl"}


def fetch(name, url, sha):
    path = BUILD / name
    if not path.exists():
        urllib.request.urlretrieve(url, path)
    if hashlib.sha256(path.read_bytes()).hexdigest() != sha:
        raise RuntimeError("Invalid decoder source " + name)
    return path


def sources():
    BUILD.mkdir(parents=True, exist_ok=True)
    fetch("minimp3.h", "https://raw.githubusercontent.com/lieff/minimp3/1e6bba12c4e0a9dbe6f6df3f2b63948afd408a13/minimp3.h",
          "4cad6217a2aacbe0a0b3daef92832dc8b3c9157fead653b22d8e725708fb49a1")
    archive = fetch("opus.tar.gz", "https://downloads.xiph.org/releases/opus/opus-1.5.2.tar.gz",
                    "65c1d2f78b9f2fb20082c38cbe47c951ad5839345876e46941612ee87f9a7ce1")
    if not OPUS.exists():
        with tarfile.open(archive) as tar:
            tar.extractall(BUILD, filter="data")
    files = []
    for name in ("opus", "silk", "celt"):
        for section in (OPUS / (name+"_sources.mk")).read_text().split("\n\n"):
            if section.split(" =")[0] in ("OPUS_SOURCES", "SILK_SOURCES", "SILK_SOURCES_FIXED", "CELT_SOURCES"):
                files.extend(x for x in section.split() if x.endswith(".c"))
    return files


def build(abi, files):
    output = BUILD / "voidpcm.dll" if abi == "windows" else BUILD / "jni" / abi / "libvoidpcm.so"
    output.parent.mkdir(parents=True, exist_ok=True)
    wrapper = ROOT / "studio/decoder.c"
    if output.exists() and output.stat().st_mtime > max(wrapper.stat().st_mtime, Path(__file__).stat().st_mtime):
        return
    import ziglang
    inc = Path(ziglang.__file__).parent / "lib/libc/include"
    flags = ["-target", "x86_64-windows-gnu"] if abi == "windows" else [
        "-target", TARGETS[abi], "-nostdlib", "-isystem", str(inc/(TARGETS[abi].split("-")[0]+"-linux-musl")), "-isystem", str(inc/"generic-musl"), "-fPIC", "-fno-stack-protector",
        "-Wl,-Bsymbolic", "-ffunction-sections", "-fdata-sections", "-Wl,--gc-sections", "-DOPUS_EXPORT=", "-Wl,--no-undefined", "-Wl,-soname,libvoidpcm.so", "-Wl,-z,max-page-size=16384"]
    subprocess.run([sys.executable, "-m", "ziglang", "cc", *flags, "-O2", "-g0", "-shared",
                    "-ffp-contract=off", "-fvisibility=hidden", "-fwrapv",
                    "-DOPUS_BUILD", "-DFIXED_POINT=1", "-DDISABLE_FLOAT_API", "-DVAR_ARRAYS",
                    "-I..", "-I.", "-Iinclude", "-Isilk", "-Icelt", "-Isilk/fixed",
                    str(wrapper), *files, "-o", str(output)], cwd=OPUS, check=True)


if __name__ == "__main__":
    files = sources()
    for abi in sys.argv[1:] or ["windows"]:
        build(abi, files)
