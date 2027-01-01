#!/usr/bin/env python3
"""Synthesize the New Year greeting sounds of TBox Monitor (stdlib only).

Writes mono 16-bit WAV files to app/src/main/res/raw. The seed is fixed, so a rerun
reproduces the committed files byte for byte.
"""

from __future__ import annotations

import argparse
import math
import random
import struct
import wave
from pathlib import Path

RATE = 32_000
DEFAULT_OUT = Path(__file__).resolve().parents[1] / "app/src/main/res/raw"


def noise(rng: random.Random, count: int) -> list[float]:
    return [rng.uniform(-1.0, 1.0) for _ in range(count)]


def low_pass(samples: list[float], cutoff_at) -> list[float]:
    """One-pole low-pass; ``cutoff_at(seconds)`` returns the cutoff in Hz."""
    out: list[float] = []
    value = 0.0
    for index, sample in enumerate(samples):
        alpha = 1.0 - math.exp(-2.0 * math.pi * cutoff_at(index / RATE) / RATE)
        value += alpha * (sample - value)
        out.append(value)
    return out


def normalize(samples: list[float], peak: float) -> list[float]:
    """Scale to ``peak`` and fade the last 20 ms so the clip does not end with a click."""
    top = max(abs(s) for s in samples)
    fade = int(RATE * 0.02)
    total = len(samples)
    return [s / top * peak * min(1.0, (total - 1 - i) / fade) for i, s in enumerate(samples)]


def launch(rng: random.Random) -> list[float]:
    duration = 0.6
    hiss = low_pass(noise(rng, int(RATE * duration)), lambda t: 900 + 3200 * t / duration)
    out = []
    phase = 0.0
    for index, sample in enumerate(hiss):
        t = index / RATE
        progress = t / duration
        phase += 2 * math.pi * (700 + 1100 * progress) / RATE
        envelope = min(1.0, t / 0.05) * (1.0 - progress) ** 0.7
        out.append(envelope * (sample + 0.16 * math.sin(phase)))
    return normalize(out, 0.7)


def burst(rng: random.Random) -> list[float]:
    duration = 1.5
    count = int(RATE * duration)
    body = low_pass(noise(rng, count), lambda t: 250 + 3500 * math.exp(-t * 9))
    out = []
    phase = 0.0
    for index, sample in enumerate(body):
        t = index / RATE
        phase += 2 * math.pi * (48 + 70 * math.exp(-t * 14)) / RATE
        attack = min(1.0, t / 0.002)
        out.append(attack * (1.6 * sample * math.exp(-t * 4.2) + 0.6 * math.sin(phase) * math.exp(-t * 7)))
    for _ in range(70):
        start = int(RATE * rng.uniform(0.18, 1.25))
        level = 0.16 * rng.uniform(0.4, 1.0) * (1.0 - start / count)
        for offset in range(int(RATE * 0.006)):
            if start + offset < count:
                out[start + offset] += level * rng.uniform(-1, 1) * math.exp(-offset / (RATE * 0.0015))
    return normalize(out, 0.85)


def popper(rng: random.Random) -> list[float]:
    duration = 0.5
    crack = low_pass(noise(rng, int(RATE * duration)), lambda t: 1200 + 9000 * math.exp(-t * 45))
    rustle = noise(rng, len(crack))
    out = []
    for index, sample in enumerate(crack):
        t = index / RATE
        pop = math.sin(2 * math.pi * 210 * t) * math.exp(-t * 60)
        flutter = 0.05 * rustle[index] * math.exp(-t * 9) * (0.5 + 0.5 * math.sin(2 * math.pi * 23 * t))
        out.append(min(1.0, t / 0.001) * (sample * math.exp(-t * 32) + 0.6 * pop) + flutter)
    return normalize(out, 0.8)


SOUNDS = {
    "new_year_launch": (launch, 1),
    "new_year_burst": (burst, 2),
    "new_year_popper": (popper, 3),
}


def write_wav(path: Path, samples: list[float]) -> None:
    frames = b"".join(struct.pack("<h", round(max(-1.0, min(1.0, s)) * 32767)) for s in samples)
    with wave.open(str(path), "wb") as wav:
        wav.setnchannels(1)
        wav.setsampwidth(2)
        wav.setframerate(RATE)
        wav.writeframes(frames)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output-dir", type=Path, default=DEFAULT_OUT)
    args = parser.parse_args()
    args.output_dir.mkdir(parents=True, exist_ok=True)
    for name, (build, seed) in SOUNDS.items():
        path = args.output_dir / f"{name}.wav"
        write_wav(path, build(random.Random(seed)))
        print(f"{path} {path.stat().st_size} bytes")


if __name__ == "__main__":
    main()
