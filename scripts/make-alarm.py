#!/usr/bin/env python3
"""Makes the "loudly, like an alarm" sound of the Mac app: two-tone beeps for about ten seconds, no samples from anywhere.
Run on macOS (afconvert): python3 scripts/make-alarm.py"""
import math, os, struct, subprocess, tempfile, wave

RATE = 22050
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "apps", "macos", "ZenTask", "Resources", "alarm.caf")


def tone(hz, seconds, level=0.6):
    n = int(RATE * seconds)
    fade = int(RATE * 0.012)
    out = []
    for i in range(n):
        env = min(1.0, i / fade, (n - i) / fade)
        t = i / RATE
        # A little of the octave above keeps it bright on laptop speakers.
        out.append(level * env * (0.8 * math.sin(2 * math.pi * hz * t) + 0.2 * math.sin(4 * math.pi * hz * t)))
    return out


def rest(seconds):
    return [0.0] * int(RATE * seconds)


samples = []
for _ in range(8):
    samples += tone(880, 0.16) + rest(0.05) + tone(1174.66, 0.16) + rest(0.05) + tone(880, 0.16) + rest(0.62)

os.makedirs(os.path.dirname(OUT), exist_ok=True)
with tempfile.TemporaryDirectory() as d:
    path = os.path.join(d, "alarm.wav")
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(b"".join(struct.pack("<h", int(max(-1, min(1, s)) * 32767)) for s in samples))
    subprocess.run(["afconvert", "-f", "caff", "-d", "ima4", path, OUT], check=True)
print(os.path.normpath(OUT), os.path.getsize(OUT), "bytes,", round(len(samples) / RATE, 1), "s")
