"""Synthesizes Treat Town's original SFX and music loop as 16-bit mono WAV files."""
import math, random, struct, sys, wave
from pathlib import Path

SR = 22050
root = Path(sys.argv[1])
sfx_dir = root / "feature/game/src/main/res/raw"
music_dir = root / "app/src/main/res/raw"
sfx_dir.mkdir(parents=True, exist_ok=True)
music_dir.mkdir(parents=True, exist_ok=True)
rnd = random.Random(7)


def write(path, samples, rate=SR):
    peak = max(1e-6, max(abs(s) for s in samples))
    gain = 0.85 / peak if peak > 0.85 else 1.0
    with wave.open(str(path), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(rate)
        w.writeframes(b"".join(struct.pack("<h", int(max(-1, min(1, s * gain)) * 32767)) for s in samples))


def env(i, n, attack=0.005, release=None):
    t = i / SR
    a = min(1.0, t / attack) if attack > 0 else 1.0
    r = 1.0 - i / n
    return a * (r ** (release or 2.0))


def tone(freq, dur, wave_fn="sine", vol=1.0, glide=0.0, release=2.0, attack=0.004):
    n = int(SR * dur)
    out, phase = [], 0.0
    for i in range(n):
        f = freq * (1 + glide * i / n)
        phase += 2 * math.pi * f / SR
        if wave_fn == "sine":
            s = math.sin(phase)
        elif wave_fn == "tri":
            s = 2 / math.pi * math.asin(math.sin(phase))
        elif wave_fn == "square":
            s = 0.6 if math.sin(phase) >= 0 else -0.6
        else:
            s = rnd.uniform(-1, 1)
        out.append(s * vol * env(i, n, attack, release))
    return out


def mix(*tracks, offsets=None):
    offsets = offsets or [0] * len(tracks)
    n = max(int(o * SR) + len(t) for t, o in zip(tracks, offsets))
    out = [0.0] * n
    for t, o in zip(tracks, offsets):
        start = int(o * SR)
        for i, s in enumerate(t):
            out[start + i] += s
    return out


def lowpass(samples, k=0.25):
    out, y = [], 0.0
    for s in samples:
        y += k * (s - y)
        out.append(y)
    return out


sfx = {
    # Soft whoosh for a swap.
    "sfx_swap": lowpass(tone(0, 0.12, "noise", 0.5, release=1.5), 0.12),
    # Two quick notes down: "nope".
    "sfx_bounce": mix(tone(392, 0.08, "tri", 0.6), tone(311, 0.12, "tri", 0.6), offsets=[0, 0.07]),
    # Bright pluck (played faster for deeper cascades).
    "sfx_match": mix(tone(784, 0.18, "sine", 0.7, release=3), tone(1568, 0.12, "sine", 0.25, release=4)),
    # Rising sparkle when a special appears.
    "sfx_special": mix(*[tone(f, 0.12, "tri", 0.5, release=2.5) for f in (659, 784, 988, 1319)], offsets=[0, 0.05, 0.1, 0.15]),
    # Zip across the board.
    "sfx_rocket": mix(lowpass(tone(0, 0.3, "noise", 0.5, release=1.2), 0.3), tone(500, 0.3, "sine", 0.4, glide=2.0, release=1.5)),
    # Soft boom.
    "sfx_bomb": mix(tone(110, 0.45, "sine", 1.0, glide=-0.5, release=2.0), lowpass(tone(0, 0.35, "noise", 0.8, release=2.5), 0.08)),
    # Shimmering chord.
    "sfx_rainbow": mix(*[tone(f, 0.6, "sine", 0.35, release=1.8) for f in (523, 659, 784, 1047, 1319)], offsets=[0, 0.04, 0.08, 0.12, 0.16]),
    # Wooden knock for an obstacle hit.
    "sfx_obstacle": mix(tone(220, 0.09, "tri", 0.8, glide=-0.3, release=4), lowpass(tone(0, 0.05, "noise", 0.4, release=3), 0.4)),
    # Little fanfare.
    "sfx_win": mix(*[tone(f, d, "tri", 0.55, release=1.6) for f, d in ((523, 0.16), (659, 0.16), (784, 0.16), (1047, 0.5))], offsets=[0, 0.14, 0.28, 0.42]),
    # Gentle sad slide.
    "sfx_fail": mix(tone(392, 0.25, "tri", 0.5), tone(349, 0.25, "tri", 0.5), tone(294, 0.5, "tri", 0.5, glide=-0.05), offsets=[0, 0.22, 0.44]),
    # Ding for each star.
    "sfx_star": mix(tone(1319, 0.35, "sine", 0.6, release=2.5), tone(2637, 0.2, "sine", 0.2, release=3)),
    # Button tap.
    "sfx_tap": tone(880, 0.05, "sine", 0.5, release=3),
}
for name, samples in sfx.items():
    write(sfx_dir / f"{name}.wav", samples)

# --- Music: a calm 16-bar loop (original), 96 bpm, triangle lead + soft bass + pad.
MR = 16000
bpm = 96
beat = 60 / bpm
bar = beat * 4
bars = 16
n_total = int(MR * bar * bars)
music = [0.0] * n_total


def add_note(freq, start, dur, vol, kind):
    s0 = int(start * MR)
    n = int(dur * MR)
    phase = 0.0
    for i in range(n):
        if s0 + i >= n_total:
            break
        phase += 2 * math.pi * freq / MR
        if kind == "tri":
            v = 2 / math.pi * math.asin(math.sin(phase))
        else:
            v = math.sin(phase)
        a = min(1.0, i / (0.01 * MR))
        r = (1 - i / n) ** 1.5
        music[s0 + i] += v * vol * a * r


def midi(m):
    return 440 * 2 ** ((m - 69) / 12)


# I - vi - IV - V in C major, two passes with a different melody on the second.
chords = [(60, 64, 67), (57, 60, 64), (53, 57, 60), (55, 59, 62)] * 4
melody_a = [72, 74, 76, 79, 76, 74, 72, 69, 69, 72, 74, 72, 71, 72, 74, 71]
melody_b = [76, 77, 79, 84, 81, 79, 77, 76, 74, 76, 77, 76, 74, 72, 71, 72]
for b, ch in enumerate(chords):
    t0 = b * bar
    # Pad: soft sine chord across the bar.
    for m in ch:
        add_note(midi(m), t0, bar, 0.05, "sine")
    # Bass on beats 1 and 3.
    add_note(midi(ch[0] - 12), t0, beat * 1.8, 0.22, "sine")
    add_note(midi(ch[0] - 12), t0 + 2 * beat, beat * 1.8, 0.18, "sine")
    # Arpeggio eighths.
    for k in range(8):
        add_note(midi(ch[k % 3] + 12), t0 + k * beat / 2, beat * 0.45, 0.05, "tri")
    # Lead: two notes per bar.
    mel = melody_a if b < 8 else melody_b
    i = (b % 8) * 2
    add_note(midi(mel[i]), t0, beat * 1.9, 0.14, "tri")
    add_note(midi(mel[i + 1]), t0 + 2 * beat, beat * 1.9, 0.14, "tri")

write(music_dir / "music_town.wav", music, MR)
print("ok", len(sfx), "sfx +", round(n_total / MR, 1), "s music")
