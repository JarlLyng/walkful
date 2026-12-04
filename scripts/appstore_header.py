#!/usr/bin/env python3
"""App Store product page header for Walkful (#228), 3840 x 1646.

One idea for someone who has never seen the app: a walked path. A single
magenta line winds up a lit hill and goes over the top beside two trees, with
quieter hills behind it in warm sand. It is the visual language of the site,
paths and trees, where the walked path is the one magenta line, and the app's
icon is the same magenta.

Drawn rather than screenshotted, so it stays sharp at full size, and free of
text, so one image serves both store languages.

Safe area from Apple's creative assets specifications: 1646 x 661 at x 1097,
y 493. The path, from where it enters the safe area to where it goes over the
hill, and the two trees at the top sit inside it, and the render stops if a
change pushes one of them out. The hills, the far trees and the near end of the
path run to the edges and may be cropped away.

    /usr/bin/python3 scripts/appstore_header.py            # appstore/header/header.png
    /usr/bin/python3 scripts/appstore_header.py --guides   # draws the safe area, for review

Needs Pillow, the same as appstore/social/make_card.py. The colours are read
from the design system's identity sheet that the site already serves, so the
header follows iamjarl-design without a second copy of the values. No fonts and
no text, so the render is the same on any machine with Pillow.
"""
from __future__ import annotations

import argparse
import glob
import math
import os
import re

from PIL import Image, ImageDraw

W, H = 3840, 1646
SAFE = (1097, 493, 2743, 1154)  # x0, y0, x1, y1
SS = 2  # supersampling: drawn at twice the size, then scaled down once

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def identity() -> dict:
    """Walkful's colours from the newest copy of the design system under
    website/assets: dist/identity/walkful.css, its first :root block."""
    sheets = sorted(glob.glob(os.path.join(
        ROOT, "website", "assets", "iamjarl-design@*", "dist", "identity", "walkful.css")))
    if not sheets:
        raise SystemExit("no website/assets/iamjarl-design@*/dist/identity/walkful.css")
    css = open(sheets[-1], encoding="utf-8").read()
    root = re.search(r":root\s*\{(.*?)\}", css, re.S).group(1)
    names = {
        "sand": "--ij-color-bg-app",
        "card": "--ij-color-bg-card",
        "charcoal": "--ij-color-text-primary",
        "magenta": "--ij-color-accent",
    }
    out = {}
    for key, var in names.items():
        m = re.search(re.escape(var) + r":\s*#([0-9A-Fa-f]{6})\s*;", root)
        if not m:
            raise SystemExit(f"{var} is missing from {sheets[-1]}")
        h = m.group(1)
        out[key] = tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))
    out["sheet"] = os.path.relpath(sheets[-1], ROOT)
    return out


def mix(a, b, t):
    return tuple(round(x + (y - x) * t) for x, y in zip(a, b))


# --- the path -----------------------------------------------------------------
# Drawn through points on the picture, near to far: wide bends close by, each
# one smaller as the path goes up the hill, the way a path looks from where you
# stand. The width narrows with height too, toward where the ground would meet
# the sky.
PATH = [
    (1660, 1720),  # below the bottom edge
    (1570, 1400),
    (1480, 1170),
    (1490, 1050),  # the near bend, inside the safe area
    (1640, 955),
    (1835, 862),
    (1905, 782),
    (1952, 712),   # the far bend, smaller
    (2010, 668),   # over the hill
]
HORIZON = 560     # where the ground would meet the sky, never reached
NEAR_W = 40       # stroke width at the bottom edge
FAR_POWER = 0.75  # how fast it narrows with height


def path_points(step: float = 1.5) -> list[tuple[float, float, float]]:
    """(x, y, width) along a Catmull-Rom curve through PATH, about `step` pixels apart."""
    pts = [PATH[0]] + PATH + [PATH[-1]]
    dense = []
    for i in range(1, len(pts) - 2):
        p0, p1, p2, p3 = pts[i - 1], pts[i], pts[i + 1], pts[i + 2]
        for k in range(200):
            t = k / 200
            t2, t3 = t * t, t * t * t
            dense.append(tuple(
                0.5 * (2 * p1[j] + (-p0[j] + p2[j]) * t + (2 * p0[j] - 5 * p1[j] + 4 * p2[j] - p3[j]) * t2
                       + (-p0[j] + 3 * p1[j] - 3 * p2[j] + p3[j]) * t3)
                for j in (0, 1)))
    dense.append(PATH[-1])
    out = [dense[0]]
    for x, y in dense[1:]:
        if math.hypot(x - out[-1][0], y - out[-1][1]) >= step:
            out.append((x, y))
    if out[-1] != dense[-1]:
        out.append(dense[-1])
    return [(x, y, NEAR_W * ((y - HORIZON) / (H - HORIZON)) ** FAR_POWER) for x, y in out]


def loose(pts, seed: int = 7, amount: float = 5.0):
    """A pen's slow drift across the line, as kit/loose.js gives the site's
    lines: two low waves of fixed phase, scaled with the width so the far end
    wanders less. Deterministic, so the render is the same every time."""
    out = []
    n = len(pts)
    for i, (x, y, w) in enumerate(pts):
        t = i / (n - 1)
        drift = amount * (0.7 * math.sin(2.1 * math.pi * t + seed) + 0.3 * math.sin(5.3 * math.pi * t + seed * 1.7))
        out.append((x + drift * w / NEAR_W, y, w))
    return out


# --- the hills ----------------------------------------------------------------
def ridge(base: float, waves) -> list[tuple[float, float]]:
    pts = []
    for x in range(-40, W + 41, 8):
        y = base + sum(a * math.sin(f * x / W * 2 * math.pi + p) for a, f, p in waves)
        pts.append((x, y))
    return pts


def fill_below(d: ImageDraw.ImageDraw, line, colour) -> None:
    poly = [(x * SS, y * SS) for x, y in line] + [((W + 40) * SS, (H + 40) * SS), (-40 * SS, (H + 40) * SS)]
    d.polygon(poly, fill=colour)


def trees(d: ImageDraw.ImageDraw, line, colour, spots) -> list[tuple[float, float, float, float]]:
    """Plain rounded trees standing on a ridge: (x, height) each. A short trunk
    and a crown of three overlapping rounds, no detail, so they read as trees
    at any size without turning into an illustration. Returns each tree's box."""
    def disc(cx, cy, r):
        d.ellipse([(cx - r) * SS, (cy - r) * SS, (cx + r) * SS, (cy + r) * SS], fill=colour)

    boxes = []
    for x, h in spots:
        base = crest_at(line, x) + h * 0.08  # planted a little into the slope
        trunk = max(6, h * 0.085)
        d.rectangle([(x - trunk / 2) * SS, (base - h * 0.4) * SS, (x + trunk / 2) * SS, (base - h * 0.08) * SS], fill=colour)
        r = h * 0.3
        disc(x, base - h + r, r)
        disc(x - r * 0.62, base - h * 0.5, r * 0.78)
        disc(x + r * 0.62, base - h * 0.46, r * 0.74)
        boxes.append((x - r * 1.4, base - h, x + r * 1.4, base))
    return boxes


def crest_at(line, x: float) -> float:
    for (x0, y0), (x1, y1) in zip(line, line[1:]):
        if x0 <= x <= x1:
            return y0 + (y1 - y0) * (x - x0) / (x1 - x0)
    raise ValueError(x)


def render(guides: bool) -> tuple[Image.Image, str]:
    c = identity()
    sand, card, charcoal, magenta = c["sand"], c["card"], c["charcoal"], c["magenta"]

    img = Image.new("RGB", (W * SS, H * SS), sand)
    d = ImageDraw.Draw(img)

    # Sky: the sand, lifting toward the cards' warm white just above the hills.
    for y in range(0, 760 * SS):
        t = max(0.0, (y / SS - 260) / 500)
        d.line([(0, y), (W * SS, y)], fill=mix(sand, card, 0.75 * t ** 1.5))

    path = loose(path_points())
    end_x, end_y, _ = path[-1]

    # The far hills sit in shade, a step toward charcoal. The near hill is lit,
    # the cards' warm white, and tops out exactly where the path ends, so the
    # path goes over it rather than stopping in the open.
    farthest = ridge(575, [(36, 1.1, 0.3), (16, 2.7, 2.2), (6, 6.1, 0.8)])
    fill_below(d, farthest, mix(sand, charcoal, 0.05))

    far = ridge(625, [(44, 0.8, 2.6), (20, 2.1, 0.4), (8, 5.3, 1.9)])
    fill_below(d, far, mix(sand, charcoal, 0.10))
    trees(d, far, mix(sand, charcoal, 0.15), [
        (520, 80), (590, 105), (2600, 90), (2665, 70), (3320, 85),
    ])

    hill = [(x, end_y + 330 * ((x - end_x) / 2100) ** 2
             + 14 * math.sin(3.1 * x / W * 2 * math.pi + 0.7) - 14 * math.sin(3.1 * end_x / W * 2 * math.pi + 0.7))
            for x in range(-40, W + 41, 8)]
    fill_below(d, hill, mix(card, sand, 0.3))
    crest_trees = trees(d, hill, mix(sand, charcoal, 0.24), [(2150, 165), (2240, 125)])

    # A near rise at each side, off the path, for depth. Outside the safe area.
    for cx, w, top in ((-300, 1600, 1250), (W + 300, 1750, 1290)):
        bump = [(x, top + 420 * ((x - cx) / w) ** 2) for x in range(-40, W + 41, 8)]
        fill_below(d, bump, sand)

    # The path: round dots close together, so the width can taper smoothly.
    for x, y, w in path:
        r = w / 2 * SS
        d.ellipse([x * SS - r, y * SS - r, x * SS + r, y * SS + r], fill=magenta)

    # The path from where it enters the safe area to where it goes over the
    # hill, and the trees at the top, are the subject. Checked rather than
    # eyeballed, so a later change to the numbers above cannot push one of them
    # out without saying so.
    for box in crest_trees:
        if not (SAFE[0] <= box[0] and box[2] <= SAFE[2] and SAFE[1] <= box[1] and box[3] <= SAFE[3]):
            raise SystemExit(f"a tree {tuple(round(v) for v in box)} runs outside the safe area {SAFE}")
    inside = [(x, y, w) for x, y, w in path if y <= SAFE[3]]
    for x, y, w in inside:
        if not (SAFE[0] <= x - w / 2 and x + w / 2 <= SAFE[2] and SAFE[1] <= y - w / 2):
            raise SystemExit(f"the path at ({x:.0f}, {y:.0f}) runs outside the safe area {SAFE}")
    if not inside or SAFE[3] - min(y for _, y, _ in inside) < 250:
        raise SystemExit("too little of the path is inside the safe area to read as one")

    img = img.resize((W, H), Image.LANCZOS)
    if guides:
        ImageDraw.Draw(img).rectangle(SAFE, outline=(0, 200, 0), width=5)
    return img, c["sheet"]


def main() -> None:
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    p.add_argument("--guides", action="store_true", help="draw the safe area, for review only")
    p.add_argument("--out", help="output path (default appstore/header/header[-guides].png)")
    a = p.parse_args()
    out = a.out or os.path.join(ROOT, "appstore", "header", f"header{'-guides' if a.guides else ''}.png")
    os.makedirs(os.path.dirname(out), exist_ok=True)
    img, sheet = render(a.guides)
    # No alpha channel: App Store Connect rejects a header that has one.
    img.convert("RGB").save(out, optimize=True)
    print(f"{os.path.relpath(out, ROOT)} (colours from {sheet})")


if __name__ == "__main__":
    main()
