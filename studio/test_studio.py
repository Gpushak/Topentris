import json
import unittest
import numpy as np
from hybrid import arrange

from server import TRACKS, SOURCE, WORK, OUT, validate
from analyze import V2, V21, V22, pack, score_id
from compare import match
from direction import direct


class StudioTest(unittest.TestCase):
    def test_pack(self):
        self.assertEqual(len(TRACKS), len(set(map(score_id, TRACKS))))
        for song in TRACKS:
            folders = (OUT, V2, V21, V22)
            if pack(song) == 'techno':
                folders += (SOURCE, WORK)
            for folder in folders:
                with self.subTest(song=song.name, folder=folder):
                    score = json.loads((folder / (score_id(song) + ".json")).read_text(encoding="utf8"))
                    validate(score, song)
                    if folder == V22:
                        scenes = score["lanes"]["scene"]
                        self.assertEqual(scenes[0][0], 0)
                        self.assertEqual(score["analyzer"], "2.2")
                        for a, b in zip(scenes, scenes[1:]):
                            self.assertNotEqual(a[1], b[1])
                            self.assertLessEqual(b[0]-a[0], 22000)
                        for t in score["accents"]:
                            self.assertIn(t, [x[0] for x in score["lanes"]["light"]])
                    if folder in (V2, V21):
                        self.assertEqual(score["analyzer"], 2 if folder == V2 else '2.1')
                        self.assertEqual(score, direct(score))
                        for t, _, _ in score["lanes"]["drop"]:
                            self.assertGreaterEqual(t, 8000)
                            self.assertGreaterEqual(score["duration"] - t, 5500)

    def test_instrumental_entrance_in_the_world_looks_red(self):
        score = json.loads((V22/"ultrakill--the-world-looks-red.mp3.json").read_text())
        hit = next(t for t in score["instrumental"] if 42500 <= t <= 43000)
        self.assertIn([hit, 0, "hold"], score["lanes"]["drop"])
        self.assertIn(hit-700, [t for t, _, _ in score["lanes"]["scene"]])

    def test_instrument_change_without_volume_jump(self):
        n = 2000
        energy = np.ones((5, n))
        energy[1, :1000] = 8
        energy[3, 1000:] = 8
        chroma = np.zeros((n, 12))
        chroma[:1000, 0] = chroma[1000:, 7] = 1
        lanes = {k: [] for k in ("drop", "camera", "light", "rim", "density")}
        score = arrange({"duration": 20000, "lanes": lanes}, energy, np.zeros_like(energy),
                        chroma, np.ones(n)*.6, np.ones(n)*.4, 10, True)
        self.assertTrue(any(abs(t-10000) <= 150 for t in score["accents"]))
        self.assertEqual(lanes["drop"], [])
        self.assertEqual(len(lanes["scene"]), 2)

    def test_long_uniform_passage_uses_every_pattern(self):
        n = 15000
        lanes = {k: [] for k in ("drop", "camera", "light", "rim", "density")}
        bands = np.ones((5, n))
        arrange({"duration": 150000, "lanes": lanes}, bands, bands, np.zeros((n, 12)),
                np.ones(n), np.ones(n), 10, False)
        patterns = [scene for _, scene, _ in lanes["scene"]]
        self.assertEqual(set(patterns), set(range(6)))
        self.assertTrue(all(a != b for a, b in zip(patterns, patterns[1:])))

    def test_match_does_not_reuse_reference(self):
        result = match([900, 1050, 2400], [1000, 2700])
        self.assertEqual(result["hits"], 1)
        self.assertEqual(result["missed"], [2700])
        self.assertEqual(result["extra"], [1050, 2400])

    def test_duplicate_timestamp(self):
        song = TRACKS[0]
        score = json.loads((SOURCE / (song.stem + ".json")).read_text(encoding="utf8"))
        score["lanes"]["kick"] = [[100, 1, "hold"], [100, .5, "hold"]]
        with self.assertRaises(ValueError):
            validate(score, song)


if __name__ == "__main__":
    unittest.main()
