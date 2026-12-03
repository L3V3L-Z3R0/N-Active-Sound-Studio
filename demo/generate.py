#!/usr/bin/env python3
"""Build a small original, synthetic two-channel sound catalog using Python 3."""
import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import struct
import tempfile
import wave
import zipfile
import zlib

RATE = 24000
CAR = "studio-coupe"
CONFIG = CAR + ":studio-original"
FAMILIES = {
    "turbo": "Turbo", "bov": "Blow-off", "backfire": "Backfire",
    "pops": "Overrun", "antilag": "Anti-lag", "shift": "Shift",
    "transmission": "Transmission", "supercharger": "Supercharger",
    "limiter": "Limiter", "ev": "Electric",
}


def encode(value):
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")


def digest(data):
    return hashlib.sha256(data).hexdigest()


def archive(entries):
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w", compression=zipfile.ZIP_STORED) as output:
        for name, data in sorted(entries.items()):
            info = zipfile.ZipInfo(name, (1980, 1, 1, 0, 0, 0))
            info.create_system = 3
            info.external_attr = 0o100644 << 16
            output.writestr(info, data)
    return buffer.getvalue()


def triangle(phase):
    """Bipolar triangle whose sign flips every half cycle."""
    phase %= RATE
    if phase < RATE // 4:
        return 4 * phase
    if phase < 3 * RATE // 4:
        return 2 * RATE - 4 * phase
    return 4 * phase - 4 * RATE


def loop(frequency, harmonics):
    # Whole cycles in one second guarantee continuous loop boundaries.
    pcm = bytearray(2 * RATE)
    for frame in range(RATE):
        phase = frame * frequency
        value = sum(triangle(phase * harmonic) * gain for harmonic, gain in harmonics)
        struct.pack_into("<h", pcm, 2 * frame, value // RATE)
    output = io.BytesIO()
    with wave.open(output, "wb") as writer:
        writer.setparams((1, 2, RATE, RATE, "NONE", "not compressed"))
        writer.writeframes(pcm)
    return output.getvalue()


def illustration(kind, width, height):
    """Draw the studio signal mark or a fictional coupe on a dark field."""
    def pixel(x, y):
        nx, ny = x / width, y / height
        if kind == "mark":
            # Four asymmetric bars suggest an audio level display.
            for pos, top in ((0.18, .48), (.36, .25), (.54, .36), (.72, .13)):
                if pos <= nx <= pos + .09 and top <= ny <= .83:
                    return (138, 207, 245)
        else:
            if any(((nx-cx)*width)**2 + ((ny-.68)*height)**2 < (height*.108)**2
                   for cx in (.27, .74)):
                return (116, 142, 158)
            if .13 <= nx <= .88 and .51 <= ny <= .65:
                return (138, 207, 245)
            roof = .36 + 1.25 * max(.42-nx, nx-.59, 0)
            if .29 <= nx <= .72 and roof <= ny < .51:
                return (84, 148, 188)
        return (16, 22, 29)

    def chunk(name, payload):
        crc = zlib.crc32(name + payload) & 0xffffffff
        return struct.pack(">I", len(payload)) + name + payload + struct.pack(">I", crc)

    raw = bytearray()
    for y in range(height):
        raw.append(0)
        for x in range(width):
            raw.extend(pixel(x, y))
    header = struct.pack(">2I5B", width, height, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b"")


def profile(channel, harmonics, frequency_scale, audio):
    pid = "studio-coupe-" + channel.lower()
    layers = []
    for role, rpm, frequency in (("idle", 720, 24), ("acc", 2400, 80), ("dec", 1800, 60)):
        raw = loop(frequency * frequency_scale, harmonics)
        sha = digest(raw)
        path = "audio/" + sha + ".wav"
        audio[path] = raw
        layers.append({"id": pid + "-" + role, "role": role, "referenceRpm": rpm,
                       "url": "/" + path, "sha256": sha, "frames": RATE,
                       "sampleRate": RATE, "channels": 1, "gain": 1,
                       "loopStartFrame": 0, "loopEndFrameExclusive": RATE})
    identity = {"id": pid, "sampleId": pid, "channel": channel, "electric": False}
    detail = {**identity, "label": channel, "hasIdle": True, "idleRpm": 720,
              "redline": 6600, "layers": layers}
    payload = encode(detail)
    path = "library/profile-details/" + digest(pid.encode()) + ".json"
    return {**identity, "detailAsset": path, "detailSha256": digest(payload)}, payload, layers


def vehicle_metadata(vehicle, stems):
    # The example has only the two authored stems. Expose the normal option
    # controls, with their availability accurately represented in the catalog.
    effects = {key: {"enabled": False, "volume": .25, "intensity": .5,
                     "frequency": 2, "length": .25} for key in FAMILIES}
    resolved = {key: {"supported": False, "assetIds": [], "profileIds": [],
                      "reason": "No sample in this catalog"} for key in FAMILIES}
    factory = {"soundView": "interior", "renderMode": "granular", "effects": effects, "numbers": {}}
    config = {"id": CONFIG, "label": "Stock", "sourcePackId": "studio-original",
              "electric": False, "effects": resolved, "resolvedEffects": resolved}
    for name, stem in zip(("engine", "exhaust"), stems):
        options = [{"profileId": stem["id"], "sampleId": stem["sampleId"], "levels": ["Stock"]}]
        config[name+"Options"] = options
        config["authored"+name.title()+"Options"] = options
        factory[name+"ProfileId"] = stem["id"]
        factory[name+"Volume"] = 1
        factory[name+"Enabled"] = True
        factory["numbers"][name] = {stem["id"]: 1}
    return {"carId": vehicle["carId"], "configurations": [config],
            "factories": {CONFIG: factory}, "runtimeEffects": {CONFIG: effects}}


def write_file(path, raw):
    path.parent.mkdir(parents=True, exist_ok=True)
    if path.exists() and path.read_bytes() == raw:
        return
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as temp:
        temp_name = temp.name
        try:
            temp.write(raw)
        except BaseException:
            os.unlink(temp_name)
            raise
    try:
        os.replace(temp_name, path)
    finally:
        if os.path.exists(temp_name):
            os.unlink(temp_name)


def generate(output):
    assets, packs = output/"assets", output/"packs"
    audio, headers, refs, embedded = {}, [], [], {}
    for spec in (("Engine", ((1, 5200), (2, 1800), (3, 900)), 2),
                 ("Exhaust", ((1, 6400), (3, 900), (5, 300)), 1)):
        header, data, layers = profile(*spec, audio)
        headers.append(header)
        embedded[header["detailAsset"]] = data
        refs.extend(l["sha256"] for l in layers)

    brand = {"id": "Studio", "name": "Studio", "logo": "images/brands/studio.png",
             "vehicleCount": 1, "imageAvailable": True}
    car = {"id": CAR, "carId": CAR, "brandId": "Studio", "manufacturer": "Studio",
           "name": "Coupe 01", "displayName": "Studio Coupe 01", "label": "Studio Coupe 01",
           "electric": False, "engineSpec": "Synthetic", "vehicleSpec": "Synthetic sound demo",
           "configurationsFile": "library/vehicles/"+CAR+".json", "defaultConfigurationId": CONFIG,
           "photo": "images/cars/"+CAR+".png", "imageAvailable": True}

    ui = {"brands": [brand], "vehicles": [car]}
    index = {**ui, "schemaVersion": 1, "profiles": headers, "files": [],
             "profileSlots": [{"id": "default", "name": "Stock"}],
             "families": [{"id": k, "label": v} for k, v in FAMILIES.items()],
             "effectNumbers": {}, "soundViews": {}, "catalogReferenceCount": len(refs)}
    embedded["library/runtime-index.json"] = encode(index)
    embedded["library/runtime-ui.json"] = encode(ui)
    embedded["library/catalog-refs.txt"] = ("\n".join(refs)+"\n").encode()
    embedded["library/stock-equipment-overrides.json"] = encode({
        "schemaVersion": 1, "policyId": "reviewed-stock-equipment-role-v1", "configurations": {}})
    mark = illustration("mark", 80, 80)
    embedded["images/branding/studio.png"] = mark
    scenes = {car["configurationsFile"]: encode(vehicle_metadata(car, headers)),
              car["photo"]: illustration("coupe", 288, 144), brand["logo"]: mark}
    screen = archive(scenes)
    screen_sha = digest(screen)
    screen_name = "studio-assets-"+screen_sha[:16]+".zip"
    embedded["library/studio-assets.json"] = encode({"schemaVersion": 1, "fileName": screen_name,
        "sha256": screen_sha, "bytes": len(screen), "entryCount": len(scenes)})

    entries = [{"name": name, "sha256": digest(raw), "bytes": len(raw)}
               for name, raw in sorted(audio.items())]
    total = sum(e["bytes"] for e in entries)
    index_data = encode({"schemaVersion": 1, "entries": entries, "entryCount": len(entries),
                         "totalBytes": total})
    index_sha = digest(index_data)
    pack_id = "studio-demo-"+index_sha[:16]
    pack_meta = {"schemaVersion": 1, "packId": pack_id, "entryCount": len(entries),
                 "totalEntryCount": len(entries)+2, "indexSha256": index_sha, "audioBytes": total}
    sound = archive({**audio, "entries.json": index_data, "pack.json": encode(pack_meta)})
    sound_name = pack_id+".aspack"
    embedded["library/sound-pack.json"] = encode({**pack_meta, "fileName": sound_name,
                                                "sha256": digest(sound), "bytes": len(sound)})
    write_file(packs/sound_name, sound)
    write_file(packs/screen_name, screen)
    for path, data in embedded.items():
        write_file(assets/path, data)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    generate(parser.parse_args().output)
