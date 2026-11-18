#!/usr/bin/env python3
"""Generate the Voyage page's security paper.

A passport data page is printed on substrate that resists copying: guilloche rosettes (interfering
families of curves), a fine wave band, and short fibres pressed into the pulp. This draws those from
mathematics instead of borrowing anybody's artwork — the shape language is not owned, the ink is.

Output: app/src/main/assets/passport_security.jpg. Blue only, low contrast, so 11 sp labels stay
legible on top of it.
"""
import math
import os
import random
import struct
import subprocess
import sys
import zlib

W, H = 1440, 1080

BASE_TOP = (14, 23, 41)       # #0E1729
BASE_BOTTOM = (10, 17, 30)    # #0A111E
SHEEN = (26, 44, 78)          # corner light
ROSETTE = (30, 52, 92)        # #1E345C curve ink
WAVE = (22, 38, 68)
FIBRE = (46, 74, 124)


def canvas():
    px = bytearray(W * H * 3)
    for y in range(H):
        t = y / (H - 1)
        r = BASE_TOP[0] + (BASE_BOTTOM[0] - BASE_TOP[0]) * t
        g = BASE_TOP[1] + (BASE_BOTTOM[1] - BASE_TOP[1]) * t
        b = BASE_TOP[2] + (BASE_BOTTOM[2] - BASE_TOP[2]) * t
        row = bytes((int(r), int(g), int(b))) * W
        px[y * W * 3:(y + 1) * W * 3] = row
    # A soft sheen from the top-left, the way light sits on a pressed sheet.
    cx, cy, rad = W * 0.28, H * 0.12, max(W, H) * 0.95
    for y in range(0, H, 2):
        for x in range(0, W, 2):
            d = math.hypot(x - cx, y - cy) / rad
            if d >= 1.0:
                continue
            a = (1.0 - d) ** 2 * 0.55
            o = (y * W + x) * 3
            for c in range(3):
                px[o + c] = min(255, int(px[o + c] + (SHEEN[c] - px[o + c]) * a))
    return px


def plot(px, x, y, colour, alpha):
    if x < 0 or y < 0 or x >= W or y >= H:
        return
    o = (y * W + x) * 3
    for c in range(3):
        px[o + c] = int(px[o + c] + (colour[c] - px[o + c]) * alpha)


def stroke(px, pts, colour, alpha):
    """Draw a sampled polyline with a 1 px pen."""
    for i in range(1, len(pts)):
        x0, y0 = pts[i - 1]
        x1, y1 = pts[i]
        steps = max(1, int(max(abs(x1 - x0), abs(y1 - y0))))
        for s in range(steps + 1):
            t = s / steps
            plot(px, int(round(x0 + (x1 - x0) * t)), int(round(y0 + (y1 - y0) * t)), colour, alpha)


def rosette(px, cx, cy, r0, k, amp, freq, phase, colour, alpha, turns=3):
    """A guilloche rosette: a rose curve whose radius also breathes, which is what makes it moire."""
    pts = []
    n = 2600
    total = turns * 2 * math.pi
    for i in range(n + 1):
        t = total * i / n
        r = r0 + amp * math.sin(freq * t + phase)
        pts.append((cx + r * math.cos(k * t), cy + r * math.sin(k * t)))
    stroke(px, pts, colour, alpha)


def wave_band(px, y0, y1, pitch, amp, colour, alpha):
    for j, base in enumerate(range(y0, y1, pitch)):
        pts = []
        for x in range(0, W + 1, 3):
            y = base + amp * math.sin(x * 0.045 + j * 0.7) + amp * 0.4 * math.sin(x * 0.13 + j)
            pts.append((x, y))
        stroke(px, pts, colour, alpha)


def main():
    px = canvas()
    random.seed(20261112)

    # Three rosettes laid out like the printing on a real data page: one large behind the fields,
    # two smaller ones where the page has room.
    rosette(px, W * 0.30, H * 0.42, 210, 7, 34, 11, 0.0, ROSETTE, 0.30)
    rosette(px, W * 0.30, H * 0.42, 210, 7, 34, 11, math.pi / 3, ROSETTE, 0.22, turns=2)
    rosette(px, W * 0.30, H * 0.42, 150, 5, 22, 13, 1.1, ROSETTE, 0.18, turns=2)
    rosette(px, W * 0.80, H * 0.24, 120, 9, 18, 15, 0.4, ROSETTE, 0.20)
    rosette(px, W * 0.86, H * 0.78, 96, 6, 16, 9, 2.0, ROSETTE, 0.16)

    # The wave band a passport prints along one edge.
    wave_band(px, int(H * 0.90), int(H * 0.98), 5, 3.2, WAVE, 0.34)

    # Fibres: short straight hairs pressed at random angles, as in security pulp.
    for _ in range(5200):
        x = random.random() * W
        y = random.random() * H
        ang = random.random() * math.pi
        ln = 3 + random.random() * 9
        stroke(
            px,
            [(x, y), (x + ln * math.cos(ang), y + ln * math.sin(ang))],
            FIBRE,
            0.10 + random.random() * 0.16,
        )

    # Vignette so the page edge darkens into the sheet instead of ending as a hard cut.
    for y in range(0, H, 2):
        for x in range(0, W, 2):
            dx = (x - W / 2) / (W / 2)
            dy = (y - H / 2) / (H / 2)
            d = math.sqrt(dx * dx + dy * dy)
            if d <= 0.72:
                continue
            a = min(0.55, (d - 0.72) * 0.9)
            o = (y * W + x) * 3
            for c in range(3):
                px[o + c] = int(px[o + c] * (1 - a))

    raw = bytearray()
    for y in range(H):
        raw.append(0)
        raw += px[y * W * 3:(y + 1) * W * 3]

    def chunk(tag, data):
        return (
            struct.pack(">I", len(data))
            + tag
            + data
            + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)
        )

    png = (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", struct.pack(">IIBBBBB", W, H, 8, 2, 0, 0, 0))
        + chunk(b"IDAT", zlib.compress(bytes(raw), 9))
        + chunk(b"IEND", b"")
    )
    tmp = "/tmp/passport_security.png"
    with open(tmp, "wb") as f:
        f.write(png)

    out = sys.argv[1] if len(sys.argv) > 1 else "app/src/main/assets/passport_security.jpg"
    os.makedirs(os.path.dirname(out), exist_ok=True)
    subprocess.run(
        ["ffmpeg", "-v", "error", "-y", "-i", tmp, "-q:v", "4", out],
        check=True,
    )
    print(f"{out}: {os.path.getsize(out) / 1024:.0f} KB  {W}x{H}")


if __name__ == "__main__":
    main()
