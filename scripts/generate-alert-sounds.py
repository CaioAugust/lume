"""Fetch the pinned AOSP sounds and render Lume's fade presets with FFmpeg."""
from array import array
from concurrent.futures import ThreadPoolExecutor
from hashlib import sha256
from itertools import product
from os import environ
from pathlib import Path
from urllib.request import urlopen
import base64
import subprocess

ROOT = Path(__file__).resolve().parents[1]
REVISION = "ed0b94d6896e77b87b65d0c4365386b45e40343f"
SOURCE = f"https://android.googlesource.com/platform/frameworks/base/+/{REVISION}/data/sounds"
CACHE = ROOT / ".music-build/aosp-alert-audio"
OUTPUT = ROOT / "app/src/main/res/raw"
FFMPEG = environ.get("FFMPEG", "ffmpeg")
RATE = 48_000

# slug, AOSP path, SHA-256, repetitions
CATALOG = [
    ("alarm", (0, 500, 1000, 2000), .68, [
        ("classic", "Alarm_Classic.ogg", "b68968d3da303ca26111dfa2334008bf1258629eb5f75cc7c6f25525d5b71b29", 6),
        ("argon", "alarms/ogg/Argon.ogg", "f6dd1ec9d59eee40dcff19f3f941d8cbd97a509ae88773234527ab314827c52c", 1),
        ("helium", "alarms/ogg/Helium.ogg", "8c18bb9ef385829e087e28555cf818818bb3428c53a2819f0fe74df6c32550f1", 1),
        ("neon", "alarms/ogg/Neon.ogg", "16782819b8a9898fabc88060d2884928a31aef071417f1c4478772b800e84846", 1),
    ]),
    ("reminder", (0, 100, 250, 500), .52, [
        ("capella", "notifications/ogg/Capella.ogg", "cf23a4477c741dcea8aa893139c6aaa889a9c565bcb73bb584f1e0a3adc78b43", 1),
        ("polaris", "notifications/ogg/Polaris.ogg", "71f480cb5bba71e2759141742a7cecdd520daa3193b4002620b23b742c3c3996", 1),
        ("pizzicato", "notifications/pizzicato.ogg", "e690c4f349245b6d259a72aaf12bda88a22d15fde3eda7136658269ccb64f1b8", 1),
        ("procyon", "notifications/ogg/Procyon.ogg", "175158547964b18c737051c367fe4f73479d8c10c787aedd349af87dd3324e61", 1),
    ]),
    ("notification", (0, 40, 80, 150), .44, [
        ("doink", "notifications/Doink.ogg", "4e83fe49713fed86abd2d101ddca7d75a903d06a9a1b56dc7d183110ab0596c0", 1),
        ("adara", "notifications/ogg/Adara.ogg", "30737121caac6b270d4171b07e3b3e67de069110b709a45257eaacc044711a67", 1),
        ("alya", "notifications/ogg/Alya.ogg", "dd52bb01f43cdbc234c999566b273109e3d71c76cd1611ccc4c500c853223730", 1),
        ("selenium", "notifications/ogg/Selenium.ogg", "c21b3a9c7880c9bb939b3fc680fc4e5aa0ee08457f4b09e99416c126963ba6f0", 1),
    ]),
]


def fetch(relative_path, digest):
    path = CACHE / relative_path
    if path.is_file() and sha256(path.read_bytes()).hexdigest() == digest:
        return path
    with urlopen(f"{SOURCE}/{relative_path}?format=TEXT", timeout=20) as response:
        data = base64.b64decode(response.read())
    if sha256(data).hexdigest() != digest:
        raise ValueError(f"Checksum mismatch: {relative_path}")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)
    return path


def smooth(value):
    value = min(1, max(0, value))
    return value * value * (3 - 2 * value)


def render(group, fades, target_peak, entry):
    slug, relative_path, digest, repeats = entry
    path = fetch(relative_path, digest)
    raw = subprocess.check_output([
        FFMPEG, "-hide_banner", "-loglevel", "error", "-i", str(path),
        "-ac", "1", "-ar", str(RATE), "-f", "f32le", "pipe:1",
    ])
    samples = array("f")
    samples.frombytes(raw)
    gain = min(2.0, target_peak / max(max(abs(sample) for sample in samples), .001))
    samples = array("f", (sample * gain for sample in samples)) * repeats
    for fade_in, fade_out in product(fades, repeat=2):
        first_frames = RATE * fade_in // 1000
        last_frames = RATE * fade_out // 1000
        frames = array("f", samples)
        for index in range(first_frames):
            frames[index] *= smooth(index / first_frames)
        for index in range(last_frames):
            frames[-1 - index] *= smooth(index / last_frames)
        target = OUTPUT / f"lume_alert_{group}_{slug}_{fade_in}_{fade_out}.ogg"
        subprocess.run([
            FFMPEG, "-hide_banner", "-loglevel", "error", "-y", "-f", "f32le",
            "-ar", str(RATE), "-ac", "1", "-i", "pipe:0", "-i", str(path),
            "-map", "0:a:0", "-map_metadata", "1:s:a:0",
            "-metadata", "comment=Adaptado do Android Open Source Project para o Lume",
            "-c:a", "libvorbis", "-q:a", "4", str(target),
        ], input=frames.tobytes(), check=True)
    print(f"{group}/{slug}: {len(samples) / RATE:.2f} s", flush=True)


def main():
    OUTPUT.mkdir(parents=True, exist_ok=True)
    with ThreadPoolExecutor(max_workers=4) as pool:
        results = [
            pool.submit(render, group, fades, peak, entry)
            for group, fades, peak, entries in CATALOG
            for entry in entries
        ]
        for result in results:
            result.result()


if __name__ == "__main__":
    main()
