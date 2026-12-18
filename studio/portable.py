"""Portable PCM input and Android entry point for the Studio analyzer."""
import os
import json
import tempfile
from pathlib import Path

os.environ["OPENBLAS_NUM_THREADS"] = "1"
import numpy as np


def mp3_trim(path):
    # minimp3 includes the Xing frame and encoder delay. Respect gapless tags.
    with path.open("rb") as f:
        header = f.read(10)
        if header.startswith(b"ID3"):
            size = 0
            for b in header[6:10]:
                size = size * 128 + (b & 127)
            f.seek(10 + size)
        else:
            f.seek(0)
        frame = f.read(512)
    for pos in (36, 21, 13):
        if frame[pos:pos+4] not in (b"Info", b"Xing"):
            continue
        flags = int.from_bytes(frame[pos+4:pos+8], "big")
        offset = pos + 8 + sum(n for bit, n in enumerate([4, 4, 100, 4]) if flags & (1 << bit))
        frame_size = 1152 if frame[1] & 24 == 24 else 576
        if frame[offset:offset+4] in (b"LAME", b"Lavc", b"Lavf"):
            pad = int.from_bytes(frame[offset+21:offset+24], "big")
            if pad:
                return frame_size + (pad >> 12) + 529, max(0, (pad & 4095) - 529)
        return frame_size, 0
    return 0, 0


def decode(path, output, progress):
    import miniaudio as ma
    info = ma.get_file_info(str(path))
    rate, channels = info.sample_rate, info.nchannels
    if not 8000 <= rate <= 192000 or not 1 <= channels <= 32:
        raise ValueError("Unsupported sampling format")
    frames = 0
    for block in ma.stream_file(str(path), output_format=ma.SampleFormat.SIGNED16,
                                nchannels=channels, sample_rate=rate, frames_to_read=32768):
        pcm = np.frombuffer(block, dtype="<i2").reshape(-1, channels)
        mono = pcm.mean(axis=1, dtype=np.float32) / 32768
        output.write(mono.tobytes())
        frames += len(mono)
        if frames > rate*3601:
            raise ValueError("Track exceeds one hour")
        progress(min(22, frames*22//max(1,info.num_frames)))
    output.flush()
    return rate, 0, 0


def run(filename, profile, callback, raw=None, rate=0):
    from analyze import analyze
    path = Path(filename)
    def tick(value):
        if not callback.update(int(value)):
            raise InterruptedError("Analysis cancelled")
    data = analyze(path, universal=True, profile_name=profile, progress=tick,
                   raw=raw, raw_rate=rate)
    return json.dumps(data, separators=(",", ":"), allow_nan=False)


def input_pcm(path, progress, raw, rate):
    if raw:
        return np.memmap(raw, mode="r", dtype="<f4"), rate
    with path.open("rb") as audio:
        opus = audio.read(36)[28:] == b"OpusHead"
    if opus or path.suffix.lower() in (".mp3", ".wav", ".flac"):
        with tempfile.TemporaryFile() as tmp:
            # TemporaryFile is already anonymous on Android.
            if opus or path.suffix.lower() == ".mp3":
                from pcm import decode as decode_compressed
                rate, lead, tail = decode_compressed(path, tmp, progress, opus)
            else:
                rate, lead, tail = decode(path, tmp, progress)
            tmp.flush()
            samples = np.memmap(tmp, mode="r", dtype="<f4")
            return samples[lead:len(samples)-tail], rate
    import soundfile as sf
    pcm, rate = sf.read(path, dtype="float32", always_2d=True)
    return pcm.mean(axis=1), rate


def batches(mono, size, hop, batch):
    """Center windows at each hop, padding only at the two edges."""
    count = len(mono)//hop + 1
    for start in range(0, count, batch):
        first = start*hop - size//2
        stop = (min(start+batch, count)-1)*hop + size//2
        part = mono[max(0, first):min(len(mono), stop)]
        if first < 0 or stop > len(mono):
            part = np.pad(part, (max(0, -first), max(0, stop-len(mono))))
        yield start, count, np.lib.stride_tricks.sliding_window_view(part, size)[::hop]
