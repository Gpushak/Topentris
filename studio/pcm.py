"""Decode in short batches. Both hosts use the same scalar decoders."""
import ctypes as c
import os
import sys
from pathlib import Path

import numpy as np


def library():
    dll = Path(__file__).parent/"voidpcm.dll" if getattr(sys, "frozen", False) else Path(__file__).resolve().parents[1]/"build/dv/voidpcm.dll"
    lib = c.CDLL(str(dll)
                 if os.name == "nt" else "libvoidpcm.so")
    lib.read_mp3.argtypes = [c.c_void_p, c.c_void_p, c.c_int, c.c_void_p, c.c_void_p]
    lib.read_opus.argtypes = [c.c_void_p, c.c_void_p, c.c_int, c.c_void_p]
    lib.start_opus.argtypes = [c.c_void_p, c.c_int, c.c_int]
    return lib


def packets(src):
    packet = bytearray()
    serial = None
    while header := src.read(27):
        if len(header) != 27 or header[:5] != b"OggS\0":
            raise ValueError("Invalid Ogg page")
        if serial is None:
            serial = header[14:18]
        if serial != header[14:18]:
            raise ValueError("Multiple Opus streams")
        pos = int.from_bytes(header[6:14], "little", signed=True)
        for n in src.read(header[26]):
            packet.extend(src.read(n))
            if len(packet) > 4194304:
                raise ValueError("Oversized Ogg packet")
            if n < 255:
                yield bytes(packet), pos
                packet.clear()


def decode(path, output, progress, opus):
    lib = library()
    frames = 0
    pcm = np.empty(5760*2, dtype="<i2")
    size = path.stat().st_size
    last = -1

    def append(n):
        nonlocal frames, last
        if n <= 0 or n > 5760 or channels not in (1, 2) or not 8000 <= rate <= 48000:
            raise ValueError("Unsupported audio frame")
        samples = pcm[:n*channels].reshape(n, channels).sum(axis=1, dtype=np.float32)
        output.write((samples/np.float32(32768*channels)).tobytes())
        frames += n
        if frames > rate*3601:
            raise ValueError("Track exceeds one hour")
        tick = src.tell()*22//size
        if tick != last:
            progress(tick)
            last = tick

    with path.open("rb") as src:
        if opus:
            stream = packets(src)
            head, _ = next(stream)
            if len(head) < 19 or head[:8] != b"OpusHead" or head[9] not in (1, 2) or head[18]:
                raise ValueError("Unsupported Opus stream")
            rate, channels = 48000, head[9]
            lead = int.from_bytes(head[10:12], "little")
            gain = int.from_bytes(head[16:18], "little", signed=True)
            state = c.create_string_buffer(lib.state_size(channels))
            if lib.start_opus(state, channels, gain) or not next(stream)[0].startswith(b"OpusTags"):
                raise ValueError("Invalid Opus stream")
            end = 0
            for packet, end in stream:
                if not packet:
                    raise ValueError("Empty Opus packet")
                append(lib.read_opus(state, packet, len(packet), pcm.ctypes.data))
            if not lead < end <= frames:
                raise ValueError("Invalid Opus duration")
            return rate, lead, frames-end

        from portable import mp3_trim
        state = c.create_string_buffer(lib.state_size(0))
        info = (c.c_int*3)()
        rate = 0
        block = b""
        header = src.read(10)
        if header.startswith(b"ID3"):
            skip = 0
            for b in header[6:]:
                skip = 128*skip + (b & 127)
            src.seek(skip+10)
        else:
            src.seek(0)
        while True:
            if len(block) < 32768:
                block += src.read(65536)
            if not block:
                break
            n = lib.read_mp3(state, block, len(block), pcm.ctypes.data, info)
            used, hz, channels = info
            if not 0 < used <= len(block):
                break
            block = block[used:]
            if n:
                if rate and rate != hz:
                    raise ValueError("MP3 sample rate changed")
                rate = hz
                append(n)
        if not frames:
            raise ValueError("Empty MP3 stream")
        return rate, *mp3_trim(path)
