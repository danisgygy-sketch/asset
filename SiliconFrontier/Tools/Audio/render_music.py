"""Offline soundtrack renderer: six full-length tracks (one per company stage plus a night piece) and three ambience loops.
Pure numpy synthesis (no samples, no licences). Output: 44.1 kHz stereo WAV, converted to Ogg Vorbis with ffmpeg into
Assets/Resources/Audio. Usage: python3 render_music.py [outdir]  (about 2-4 minutes)."""
import sys, os, subprocess, numpy as np

SR = 44100
OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "Assets", "Resources", "Audio"))
TMP = "/tmp/sf_audio_render"; os.makedirs(TMP, exist_ok=True); os.makedirs(OUT, exist_ok=True)
def hz(m): return 440.0 * 2 ** ((m - 69) / 12.0)

def env(n, a, r, dec=0.0):
    t = np.arange(n) / SR; e = np.minimum(1, t / max(a, 1e-4)) * np.minimum(1, np.maximum(0, (n / SR - t)) / max(r, 1e-4))
    return e * np.exp(-dec * t) if dec else e

def tone(f, dur, kind="pad", rng=None):
    n = int(dur * SR); t = np.arange(n) / SR
    if kind == "pad":      # detuned soft saw stack, rolled off
        y = sum(np.sin(2 * np.pi * f * k * t * d + p) / k ** 1.6 for k in range(1, 7) for d, p in ((1.0, 0), (1.004, 1.1), (.996, 2.3))) / 3
        return y * env(n, .9, 1.2)
    if kind == "bell":     # decaying inharmonic partials
        y = sum(np.sin(2 * np.pi * f * r * t) * a * np.exp(-d * t) for r, a, d in ((1, 1, 2.2), (2.01, .5, 3.0), (3.99, .25, 4.5), (5.4, .12, 6.0))); return y * env(n, .004, .05)
    if kind == "pluck":
        y = sum(np.sin(2 * np.pi * f * k * t) / k ** 1.2 * np.exp(-(1.8 + k * 1.6) * t) for k in range(1, 6)); return y * env(n, .003, .04)
    if kind == "bass":
        y = np.sin(2 * np.pi * f * t) + .45 * np.sin(2 * np.pi * 2 * f * t) * np.exp(-3 * t) + .15 * np.sin(2 * np.pi * 3 * f * t); return y * env(n, .01, .12, 1.2)
    if kind == "lead":     # soft triangle-ish with vibrato
        vib = 1 + .004 * np.sin(2 * np.pi * 5.3 * t) * np.minimum(1, t / .3); y = sum(np.sin(2 * np.pi * f * k * vib * t) / k ** 2 for k in (1, 3, 5, 2)); return y * env(n, .03, .25, .8)
    raise ValueError(kind)

def noise(n, rng): return rng.standard_normal(n)
def hp(x, a=.95):          # one-pole high-pass
    y = np.empty_like(x); prev_x = prev_y = 0.0
    # vectorised via cumulative approach is awkward; short hits only, so a loop over a few thousand samples is fine
    for i in range(len(x)): prev_y = a * (prev_y + x[i] - prev_x); prev_x = x[i]; y[i] = prev_y
    return y
def kick(): n = int(.35 * SR); t = np.arange(n) / SR; f = 50 + 110 * np.exp(-t * 28); return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t * 9)
def snare(rng): n = int(.25 * SR); t = np.arange(n) / SR; return (hp(noise(n, rng) * .5, .9) * np.exp(-t * 22) + np.sin(2 * np.pi * 190 * t) * np.exp(-t * 30) * .5)
def hat(rng): n = int(.06 * SR); t = np.arange(n) / SR; return hp(noise(n, rng), .97) * np.exp(-t * 60) * .35

def reverb(x, secs, mix, rng):
    n = int(secs * SR); ir = rng.standard_normal(n) * np.exp(-np.arange(n) / SR * (6.9 / secs)); ir[:int(.012 * SR)] *= np.linspace(0, 1, int(.012 * SR))
    N = 1 << int(np.ceil(np.log2(len(x) + n))); y = np.fft.irfft(np.fft.rfft(x, N) * np.fft.rfft(ir, N), N)[:len(x)]; y *= np.abs(x).max() / (np.abs(y).max() + 1e-9)
    y[:n // 2] += 0; return (1 - mix) * x + mix * y

def place(buf, y, t0, pan=0.0, gain=1.0):
    i = int(t0 * SR); n = min(len(y), buf.shape[1] - i)
    if n <= 0: return
    l, r = np.cos((pan + 1) * np.pi / 4), np.sin((pan + 1) * np.pi / 4); buf[0, i:i + n] += y[:n] * gain * l; buf[1, i:i + n] += y[:n] * gain * r

SCALES = {"minor": [0, 2, 3, 5, 7, 8, 10], "major": [0, 2, 4, 5, 7, 9, 11], "dorian": [0, 2, 3, 5, 7, 9, 10], "lydian": [0, 2, 4, 6, 7, 9, 11]}

def track(name, bpm, root, scale, prog, bars, seed, drums, arp, lead, swing=0.0, density=.5, rev=2.2):
    rng = np.random.default_rng(seed); beat = 60.0 / bpm; bar = beat * 4; total = bars * bar + 4.0
    buf = np.zeros((2, int(total * SR)), dtype=np.float64); sc = SCALES[scale]
    def deg(d, octv=0): return root + sc[d % 7] + 12 * (d // 7 + octv)
    motif = [int(x) for x in rng.integers(0, 7, 4)]
    for b in range(bars):
        t0 = b * bar; sect = (b // 8) % 4; ch = prog[b % len(prog)]; tri = [deg(ch), deg(ch + 2), deg(ch + 4), deg(ch + 6)]
        intro = b < 4
        for k, m in enumerate(tri):                                   # pad (all sections)
            place(buf, tone(hz(m), bar + 1.5, "pad"), t0, pan=-.6 + .4 * k, gain=.05 if not intro else .06)
        place(buf, tone(hz(deg(ch, -2)), beat * 1.9, "bass"), t0, 0, .30)
        if sect != 0 or b >= 4: place(buf, tone(hz(deg(ch, -2)), beat * 1.9, "bass"), t0 + 2 * beat, 0, .24)
        if drums and sect >= 1:
            for q in range(4):
                if q in (0, 2) or (sect == 3 and q == 3 and b % 2): place(buf, kick(), t0 + q * beat, 0, .55)
                if q in (1, 3): place(buf, snare(rng), t0 + q * beat, .1, .22 if drums > 1 else .12)
            for h in range(8): place(buf, hat(rng), t0 + h * beat / 2 + (swing * beat / 2 if h % 2 else 0), .4 if h % 2 else -.4, .2)
        if arp and sect >= 1:
            for h in range(8): place(buf, tone(hz(tri[h % 4] + 12 * (h // 4 + 1)), beat * 1.2, "pluck"), t0 + h * beat / 2, -.3 if h % 2 else .3, .07)
        if lead and sect in (2, 3):
            for q in range(4):
                if rng.random() < density + (.2 if q == 0 else 0): d = ch + motif[(q + b) % 4] + (2 if sect == 3 else 0); place(buf, tone(hz(deg(d, 1)), beat * (1.6 if q % 2 == 0 else .9), "lead" if lead == 1 else "bell"), t0 + q * beat, .15, .16)
        if sect == 1 and b % 2 == 0:                                  # little bell colour
            place(buf, tone(hz(deg(ch + 4, 2)), 1.6, "bell"), t0 + beat * 3.5, .5, .09)
    buf = np.stack([reverb(buf[0], rev, .32, rng), reverb(buf[1], rev, .32, rng)])
    fade = int(SR * 2.5); buf[:, :fade] *= np.linspace(0, 1, fade); buf[:, -fade:] *= np.linspace(1, 0, fade)
    buf = np.tanh(buf * 1.15); buf *= .92 / np.abs(buf).max(); return buf

def ambience(kind, secs, seed):
    rng = np.random.default_rng(seed); n = int(secs * SR); t = np.arange(n) / SR; buf = np.zeros((2, n))
    def lp(x, k): return np.convolve(x, np.ones(k) / k, mode="same")
    if kind == "city":
        base = lp(noise(n, rng), 200) * 14 * (.6 + .4 * np.sin(2 * np.pi * t / 17)) ; buf += base * .5
        for _ in range(int(secs / 3)):                               # birds: short FM chirps
            f0 = rng.uniform(2200, 4200); d = rng.uniform(.08, .2); tt = np.arange(int(d * SR)) / SR; chirp = np.sin(2 * np.pi * (f0 * tt + 400 * np.sin(2 * np.pi * 24 * tt))) * np.exp(-tt * 14) * .08; place(buf, chirp, rng.uniform(0, secs - .3), rng.uniform(-1, 1), 1)
        for _ in range(int(secs / 9)):                               # distant car pass
            d = 4.0; tt = np.arange(int(d * SR)) / SR; car = lp(noise(len(tt), rng), 60) * 9 * np.sin(np.pi * tt / d) ** 2 * .35; place(buf, car, rng.uniform(0, secs - d), np.sin(rng.uniform(0, 6)), 1)
    elif kind == "night":
        base = lp(noise(n, rng), 400) * 10 * .35; buf += base
        for _ in range(int(secs * 5)):                                # crickets: bursts of a 4.6 kHz tone
            tt = np.arange(int(.045 * SR)) / SR; cr = np.sin(2 * np.pi * 4600 * tt) * np.sin(np.pi * tt / .045) * .03; place(buf, cr, rng.uniform(0, secs - .1), rng.uniform(-1, 1), 1)
    elif kind == "rain":
        x = noise(n, rng); buf += np.stack([hp(lp(x, 3)[:n], .985), hp(lp(noise(n, rng), 3), .985)]) * .12 if False else np.stack([lp(x, 4) - lp(x, 40), lp(noise(n, rng), 4) - lp(noise(n, rng), 40)]) * .55
    fade = int(SR * 3.0); loop = buf.copy(); loop[:, :fade] = buf[:, :fade] * np.linspace(0, 1, fade) + buf[:, -fade:] * np.linspace(1, 0, fade); loop = loop[:, :-fade]   # seamless loop
    loop *= .8 / np.abs(loop).max(); return loop

def save(name, buf, q="5"):
    wav = os.path.join(TMP, name + ".wav"); pcm = (np.clip(buf.T, -1, 1) * 32767).astype("<i2"); import wave
    with wave.open(wav, "wb") as w: w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR); w.writeframes(pcm.tobytes())
    ogg = os.path.join(OUT, name + ".ogg"); subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-c:a", "libvorbis", "-q:a", q, ogg], check=True); os.remove(wav)
    print("%-14s %5.1f s  %5.1f MB" % (name, buf.shape[1] / SR, os.path.getsize(ogg) / 1e6))

if __name__ == "__main__":
    # name, bpm, root MIDI, scale, chord roots (scale degrees), bars, seed, drums, arp, lead, swing, density
    if os.environ.get("SF_BASE", "1") == "1":
      save("music_0", track("garage", 78, 57, "dorian", [0, 5, 3, 4], 72, 11, 1, False, 2, .18, .45, 2.4))      # garage lo-fi
      save("music_1", track("startup", 104, 60, "major", [0, 4, 5, 3], 96, 22, 2, True, 1, 0, .5, 1.8))          # bright startup
      save("music_2", track("rising", 112, 62, "lydian", [0, 3, 4, 1], 104, 33, 2, True, 1, 0, .55, 2.0))       # driving growth
      save("music_3", track("corporate", 92, 55, "minor", [0, 5, 2, 6], 80, 44, 1, True, 2, .1, .4, 3.0))       # cinematic corporation
      save("music_4", track("ai", 86, 58, "dorian", [0, 2, 5, 4], 84, 55, 1, True, 2, 0, .35, 3.4))              # ethereal AI era
      save("music_5", track("night", 68, 52, "minor", [0, 3, 5, 4], 56, 66, 0, False, 2, 0, .3, 4.0))             # night ambience
    if os.environ.get("SF_VARIANTS", "1") == "1":   # second piece per stage: other key, tempo, progression and seed, so the playlist alternates
        save("music_0b", track("garage2", 84, 55, "minor", [0, 2, 5, 3], 72, 101, 1, False, 2, .22, .5, 2.6))
        save("music_1b", track("startup2", 110, 62, "lydian", [0, 5, 3, 4], 96, 202, 2, True, 1, 0, .55, 1.9))
        save("music_2b", track("rising2", 118, 57, "major", [0, 4, 1, 5], 104, 303, 2, True, 1, 0, .6, 2.1))
        save("music_3b", track("corporate2", 98, 60, "dorian", [0, 3, 6, 4], 80, 404, 1, True, 2, .1, .45, 3.1))
        save("music_4b", track("ai2", 90, 53, "lydian", [0, 4, 2, 5], 84, 505, 1, True, 2, 0, .4, 3.5))
        save("music_5b", track("night2", 64, 50, "dorian", [0, 5, 3, 6], 64, 606, 0, False, 2, 0, .35, 4.2))
    if os.environ.get("SF_EVENTS", "1") == "1":     # state music: title screen, victory, game over, crisis (low cash, boycott), AI revolution
        save("music_title", track("title", 96, 57, "lydian", [0, 4, 3, 5], 80, 707, 1, True, 1, 0, .5, 2.6))
        save("music_victory", track("victory", 108, 60, "major", [0, 3, 4, 0], 64, 808, 2, True, 2, 0, .6, 2.0))
        save("music_over", track("over", 58, 52, "minor", [0, 5, 3, 4], 40, 909, 0, False, 2, 0, .3, 4.2))
        save("music_crisis", track("crisis", 124, 55, "minor", [0, 6, 5, 4], 88, 1010, 2, True, 1, 0, .5, 1.6))
        save("music_ai", track("airevolution", 100, 59, "lydian", [0, 2, 4, 1], 96, 1111, 2, True, 2, 0, .45, 3.0))
    save("amb_city", ambience("city", 80, 7), "4"); save("amb_night", ambience("night", 80, 8), "4"); save("amb_rain", ambience("rain", 60, 9), "4")
