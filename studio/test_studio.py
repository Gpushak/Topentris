import json
import unittest

from server import TRACKS, SOURCE, WORK, OUT, validate


class StudioTest(unittest.TestCase):
    def test_pack(self):
        self.assertEqual(len(TRACKS), 19)
        for song in TRACKS:
            for folder in (SOURCE, WORK, OUT):
                with self.subTest(song=song.name, folder=folder):
                    score = json.loads((folder / (song.stem + ".json")).read_text(encoding="utf8"))
                    validate(score, song)

    def test_duplicate_timestamp(self):
        song = TRACKS[0]
        score = json.loads((SOURCE / (song.stem + ".json")).read_text(encoding="utf8"))
        score["lanes"]["kick"] = [[100, 1, "hold"], [100, .5, "hold"]]
        with self.assertRaises(ValueError):
            validate(score, song)


if __name__ == "__main__":
    unittest.main()
