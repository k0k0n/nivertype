#!/usr/bin/env python3
"""Zapisuje nauczony model (tools/model_ucz.py) do app/src/main/assets/model.bin.

Użycie: model_zapis.py KATALOG_DANYCH model.pt model.bin
Układ (little endian): 'NVM1', wierszy, wymiar, h1, h2 (int32); skróty słów (int32); wykładniki skali i przesunięcia
(po bajcie na wiersz, z zakresem jako float32); wektory int8; warstwy sieci int16, każda ze skalą float32.
Wiersz 0: brak słowa, 1: nieznane, dalej słowa od najczęstszego.
"""
import struct, sys
import numpy as np, torch

kat, pt, out = sys.argv[1:4]
sys.argv = ['x', kat]
from model_ucz import M, W, N  # noqa: E402

def skrot(w):
    h = 0xcbf29ce484222325
    for b in w.encode():
        h = ((h ^ b) * 0x100000001B3) & 0xFFFFFFFFFFFFFFFF
    return h & 0xFFFFFFFF

sd = torch.load(pt)
d = sd['w.weight'].shape[1]
m = M(d); m.load_state_dict(sd); m.eval()
with torch.no_grad():
    e = m.e(torch.arange(N)).numpy(); b = m.b.weight.squeeze(-1).numpy().copy()
b[:2] = 0
def bajty(x):
    lo, hi = float(x.min()), float(x.max())
    return struct.pack('<ff', lo, (hi - lo) / 255) + np.round((x - lo) / (hi - lo) * 255).astype(np.uint8).tobytes()
sk = np.maximum(np.abs(e).max(1), 1e-4); lsk = np.log(sk)
lo, hi = float(lsk.min()), float(lsk.max()); sk = np.exp(lo + np.round((lsk - lo) / (hi - lo) * 255) * (hi - lo) / 255)
q = np.clip(np.round(e / sk[:, None] * 127), -127, 127).astype(np.int8)
with open(out, 'wb') as f:
    h1, h2 = m.net[0].out_features, m.net[2].out_features
    f.write(b'NVM1' + struct.pack('<4i', N, d, h1, h2))
    f.write(np.array([0, 0] + [skrot(w) for w in W], dtype=np.uint32).tobytes())
    f.write(bajty(lsk)); f.write(bajty(b)); f.write(q.tobytes())
    for i in (0, 2, 4):
        for p in (m.net[i].weight, m.net[i].bias):
            x = p.detach().numpy(); s = float(np.abs(x).max()) / 32767
            f.write(struct.pack('<f', s) + np.round(x / s).astype('<i2').tobytes())
