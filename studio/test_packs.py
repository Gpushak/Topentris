import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import wave
from zipfile import ZipFile

from fastapi import HTTPException
import packs
from analyze import fingerprint, LANES, save
from server import validate


class PackTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        override = patch.object(packs, "ROOT", self.root)
        override.start()
        self.addCleanup(override.stop)
        self.data = packs.new("Проверка", False)
        self.folder = self.root/self.data["id"]
        self.folder.mkdir()
        audio = io.BytesIO()
        with wave.open(audio, "wb") as w:
            w.setparams((1, 2, 16000, 0, "NONE", ""))
            w.writeframes(bytes(32000))
        self.audio = audio.getvalue()
        t = packs.add(self.folder, self.data, "Тема.wav", io.BytesIO(self.audio))
        packs.add(self.folder, self.data, "Бонус.wav", io.BytesIO(self.audio))
        src, path, _ = packs.files(self.folder, t)
        self.score = dict(version=1, track=t["name"], sha256=fingerprint(src), seed=1,
                          duration=1000, lanes={k:[] for k in LANES})
        self.score["lanes"]["scene"] = [[0, 2, "hold"]]
        save(path, self.score)
        packs.commit(self.folder, self.data)
        self.zip = io.BytesIO()
        packs.export(self.folder, self.data, self.zip, validate)

    def test_roundtrip(self):
        imported = packs.unpack(self.zip, validate)
        self.assertNotEqual(imported["id"], self.data["id"])
        self.assertEqual([t["ready"] for t in imported["tracks"]], [True, False])
        imported["tracks"].reverse()
        out = io.BytesIO()
        packs.export(self.root/imported["id"], imported, out, validate)
        with ZipFile(out) as z:
            self.assertEqual(z.namelist(), ["pack.json", "tracks/0", "tracks/1", "tracks/1.json"])
            self.assertEqual(json.loads(z.read("tracks/1.json")), self.score)
            self.assertEqual(z.read("tracks/1"), self.audio)
            self.assertFalse(json.loads(z.read("pack.json"))["shuffle"])

    def test_invalid_imports_leave_no_projects(self):
        with ZipFile(self.zip) as z:
            entries = {n:z.read(n) for n in z.namelist()}
        for change in [{"tracks/0.json":json.dumps(dict(self.score, sha256="wrong"))},
                       {"tracks/1": b"broken audio"}, {"../outside":b"bad"},
                       {"pack.json":entries["pack.json"].replace(b"Topentris/1", b"Other")}]:
            buf = io.BytesIO()
            with ZipFile(buf,"w") as z:
                for name, value in {**entries, **change}.items():
                    z.writestr(name, value)
            with self.assertRaises((ValueError, HTTPException)):
                packs.unpack(buf, validate)
            self.assertEqual(list(self.root.iterdir()), [self.folder])

    def test_unsafe_names(self):
        for name in ["../outside", "C:track", ".draft", "song.json", "x"*121, ""]:
            with self.assertRaises(ValueError):
                packs.song_name(name)
