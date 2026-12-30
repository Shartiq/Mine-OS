"""Synthesize the projector sounds (Python 3, numpy, ffmpeg in PATH).
Run from the repository root: python tools/cinema_sounds.py"""
import subprocess
import numpy as np

RATE = 44100
OUT = 'src/main/resources/assets/pixelpc/sounds/'
rng = np.random.default_rng(7)

def band(n, low, high, tilt=0.0):
    """Looping noise: random phases on whole periods of the buffer, so the end meets the start."""
    f = np.fft.rfftfreq(n, 1 / RATE)
    a = np.where((f >= low) & (f <= high), np.maximum(f, 1.0) ** -tilt, 0)
    return norm(np.fft.irfft(a * np.exp(2j * np.pi * rng.random(len(f))), n))
def norm(x): return x / np.max(np.abs(x))
def save(name, x):
    pcm = (np.clip(x, -1, 1) * 32767).astype('<i2').tobytes()
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 's16le', '-ar', str(RATE), '-ac', '1', '-i', '-', '-c:a', 'libvorbis', '-q:a', '3',
                    '-map_metadata', '-1', '-fflags', '+bitexact', '-flags:a', '+bitexact', OUT + name + '.ogg'], input=pcm, check=True)

# Fan: broad soft air, a little motor hum on whole periods, slow breathing.
n = RATE * 4
t = np.arange(n) / RATE
fan = .62 * band(n, 160, 2600, .75) + .2 * band(n, 2600, 7000, .4)
for f, a in ((92, .06), (184, .05), (276, .03), (644, .018)): fan += a * np.sin(2 * np.pi * f * t + a * 40)
save('projector_fan', norm(fan * (1 + .05 * np.sin(2 * np.pi * .5 * t))) * .55)

# On: relay click, rising motor, lamp chime of two soft tones.
n = int(RATE * 1.9)
t = np.arange(n) / RATE
on = np.zeros(n)
click = int(RATE * .03)
on[:click] += band(click * 8, 900, 7000)[:click] * np.exp(-np.arange(click) / (RATE * .004)) * .8
rise = np.cumsum(60 + 190 * (1 - np.exp(-t * 2.2))) / RATE
on += .13 * np.sin(2 * np.pi * rise) * np.minimum(1, t * 3) * np.exp(-np.maximum(0, t - 1.0) * 4)
on += .2 * band(n, 200, 2400, .7) * np.minimum(1, t * 1.1) * np.exp(-np.maximum(0, t - 1.25) * 5)
for start, f in ((.42, 659.25), (.58, 987.77)):
    m = t >= start
    on[m] += .2 * np.sin(2 * np.pi * f * (t[m] - start)) * np.exp(-(t[m] - start) * 5) * np.minimum(1, (t[m] - start) * 120)
save('projector_on', norm(on * np.minimum(1, (t[-1] - t) * 12)) * .7)

# Off: falling chime, the motor runs down.
n = int(RATE * 1.6)
t = np.arange(n) / RATE
fall = np.cumsum(240 * np.exp(-t * 2.0) + 30) / RATE
off = .14 * np.sin(2 * np.pi * fall) * np.exp(-t * 2) + .2 * band(n, 200, 2200, .7) * np.exp(-t * 3)
for start, f in ((.02, 783.99), (.17, 523.25)):
    m = t >= start
    off[m] += .2 * np.sin(2 * np.pi * f * (t[m] - start)) * np.exp(-(t[m] - start) * 6) * np.minimum(1, (t[m] - start) * 120)
save('projector_off', norm(off * np.minimum(1, (t[-1] - t) * 12)) * .7)
print('Projector sounds written')
