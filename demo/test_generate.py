from pathlib import Path
import hashlib
import io
import json
import struct
import tempfile
import unittest
import wave
import zipfile

from generate import generate


class ExampleCatalogTest(unittest.TestCase):
    def test_catalog_audio_graph_and_reproducibility(self):
        with tempfile.TemporaryDirectory() as folder:
            first, second = (Path(folder)/name for name in ("first", "second"))
            generate(first)
            generate(second)
            files = sorted(p.relative_to(first) for p in first.rglob("*") if p.is_file())
            self.assertEqual(files, sorted(p.relative_to(second) for p in second.rglob("*") if p.is_file()))
            for name in files:
                self.assertEqual((first/name).read_bytes(), (second/name).read_bytes(), str(name))

            assets = first/"assets"
            library = assets/"library"
            index = json.loads((library/"runtime-index.json").read_bytes())
            self.assertEqual(len(index["vehicles"]), 1)
            audio_spec = json.loads((library/"sound-pack.json").read_bytes())
            screen_spec = json.loads((library/"studio-assets.json").read_bytes())
            for spec in (audio_spec, screen_spec):
                pack_file = first/"packs"/spec["fileName"]
                self.assertEqual(spec["bytes"], pack_file.stat().st_size)
                self.assertEqual(spec["sha256"], hashlib.sha256(pack_file.read_bytes()).hexdigest())

            with zipfile.ZipFile(first/"packs"/screen_spec["fileName"]) as screen:
                car = index["vehicles"][0]
                self.assertEqual(screen_spec["entryCount"], len(screen.namelist()))
                detail = json.loads(screen.read(car["configurationsFile"]))
                factory = detail["factories"][car["defaultConfigurationId"]]
                self.assertTrue(screen.read(car["photo"]).startswith(b"\x89PNG"))
                self.assertTrue(screen.read(index["brands"][0]["logo"]).startswith(b"\x89PNG"))
                self.assertEqual(len(factory["effects"]), 10)
                self.assertTrue(all(not effect["enabled"] for effect in factory["effects"].values()))

            with zipfile.ZipFile(first/"packs"/audio_spec["fileName"]) as pack:
                entries_raw = pack.read("entries.json")
                self.assertEqual(audio_spec["indexSha256"], hashlib.sha256(entries_raw).hexdigest())
                entries = json.loads(entries_raw)
                self.assertEqual(entries["totalBytes"], sum(e["bytes"] for e in entries["entries"]))
                self.assertEqual(entries["entryCount"], 6)
                refs = []
                for row in index["profiles"]:
                    self.assertEqual(factory[row["channel"].lower()+"ProfileId"], row["id"])
                    raw = (assets/row["detailAsset"]).read_bytes()
                    self.assertEqual(row["detailSha256"], hashlib.sha256(raw).hexdigest())
                    detail = json.loads(raw)
                    self.assertEqual({l["role"] for l in detail["layers"]}, {"idle", "acc", "dec"})
                    for layer in detail["layers"]:
                        refs.append(layer["sha256"])
                        wav_path = layer["url"].lstrip("/")
                        self.assertEqual(wav_path, "audio/"+refs[-1]+".wav")
                        self.assertEqual(pack.getinfo(wav_path).compress_type, zipfile.ZIP_STORED)
                        wav_bytes = pack.read(wav_path)
                        self.assertEqual(hashlib.sha256(wav_bytes).hexdigest(), refs[-1])
                        with wave.open(io.BytesIO(wav_bytes)) as wav:
                            frames = wav.getnframes()
                            self.assertEqual((wav.getsampwidth(), wav.getnchannels()), (2, 1))
                            self.assertEqual(layer["loopEndFrameExclusive"], frames)
                            pcm = struct.unpack("<%dh" % frames, wav.readframes(frames))
                            self.assertGreater(max(pcm), 3000)
                            self.assertLess(min(pcm), -3000)
                            self.assertLess(abs(pcm[0] - pcm[-1]), 700)
                self.assertEqual(index["catalogReferenceCount"], len(refs))
                self.assertEqual(refs, (library/"catalog-refs.txt").read_text().splitlines())
                self.assertEqual(sorted(refs), sorted(e["sha256"] for e in entries["entries"]))


if __name__ == "__main__":
    unittest.main()
