#!/usr/bin/env python3
"""Every icon and picture with the Stream Goat logo, from art/source/logo.jpg (white goat, "STREAM" in its body, blue
ear, on near-black). Needs: pip install pillow numpy potracer.

    python3 scripts/logo.py
"""
import os
import numpy as np
from PIL import Image, ImageDraw
import potrace

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
DARK, BLUE = (7, 10, 18), (24, 168, 240)
SS = 4   # drawn this many times larger, then made smaller: smooth edges

src = np.asarray(Image.open(os.path.join(ROOT, "art/source/logo.jpg")).convert("RGB")).astype(float)
lum = src.mean(axis=2)
blue = (src[..., 2] - src[..., 0] > 70) & (src[..., 2] > 130)
blue[:120] = blue[300:] = False; blue[:, :540] = blue[:, 680:] = False   # the ear, not the picture's noise


def trace(mask):
    """A mask's outlines: curves of points, and the same as an SVG path."""
    curves, d = [], ""
    for c in potrace.Bitmap(Image.fromarray(np.where(mask, 0, 255).astype(np.uint8))).trace(turdsize=30, alphamax=1.0, opttolerance=0.25):
        p = c.start_point; pts = [(p.x, p.y)]; d += f"M{p.x:.1f} {p.y:.1f}"
        for s in c.segments:
            e = s.end_point
            if s.is_corner:
                pts += [(s.c.x, s.c.y), (e.x, e.y)]; d += f"L{s.c.x:.1f} {s.c.y:.1f}L{e.x:.1f} {e.y:.1f}"
            else:
                a, b = s.c1, s.c2; p0 = pts[-1]
                for t in np.linspace(0, 1, 17)[1:]:
                    u = 1 - t
                    pts.append(tuple(u**3 * q0 + 3*u*u*t * q1 + 3*u*t*t * q2 + t**3 * q3 for q0, q1, q2, q3 in zip(p0, (a.x, a.y), (b.x, b.y), (e.x, e.y))))
                d += f"C{a.x:.1f} {a.y:.1f} {b.x:.1f} {b.y:.1f} {e.x:.1f} {e.y:.1f}"
        curves.append(pts); d += "Z"
    return curves, d


# The ear's blue half-moon is a hole in the white, filled apart.
goat, goat_d = trace((lum > 128) & ~blue)
ear, ear_d = trace(blue)
xs = [x for c in goat for x, _ in c]; ys = [y for c in goat for _, y in c]
X0, X1, Y0, Y1 = min(xs), max(xs), min(ys), max(ys)


def fill(curves, size, k, ox, oy):
    """The outlines filled even-odd, [k] pixels to one of the source's, at [ox], [oy]."""
    w, h = size[0] * SS, size[1] * SS
    out = np.zeros((h, w), bool)
    for c in curves:
        m = Image.new("1", (w, h)); ImageDraw.Draw(m).polygon([((x * k + ox) * SS, (y * k + oy) * SS) for x, y in c], fill=1)
        out ^= np.asarray(m)
    return Image.fromarray((out * 255).astype(np.uint8)).resize(size, Image.LANCZOS)


def put_goat(im, height, cx=None, cy=None, white=(255, 255, 255), eye=BLUE):
    """Draws the goat on [im], [height] pixels high, centred (or at [cx], [cy])."""
    k = height / (Y1 - Y0)
    cx = im.width / 2 if cx is None else cx; cy = im.height / 2 if cy is None else cy
    ox = cx - (X0 + X1) / 2 * k; oy = cy - (Y0 + Y1) / 2 * k
    for curves, colour in ((goat, white), (ear, eye)):
        layer = Image.new("RGBA", im.size, tuple(colour[:3]) + (0,))
        a = fill(curves, im.size, k, ox, oy)
        layer.putalpha(a if len(colour) == 3 else a.point(lambda v: v * colour[3] // 255))
        im.alpha_composite(layer)
    return im


def tile(size, rounded=True, height=0.8):
    im = Image.new("RGBA", (size, size), DARK + (0,))
    m = Image.new("L", (size * SS, size * SS), 0 if rounded else 255)
    if rounded: ImageDraw.Draw(m).rounded_rectangle([0, 0, size * SS - 1, size * SS - 1], radius=size * SS * 0.22, fill=255)
    im.putalpha(m.resize((size, size), Image.LANCZOS))
    return put_goat(im, size * height)


def put(rel, im, **kw):
    path = os.path.join(ROOT, rel); os.makedirs(os.path.dirname(path), exist_ok=True)
    im.save(path, **kw); print(rel, im.size)


if __name__ == "__main__":
    # The apps' cut-out: white, painted there in the theme's colour. The ear is lighter, so it shows as a second tone.
    for d in ("app/src/main/resources/ui/brand", "android/app/src/main/assets/brand"):
        put(f"{d}/goat-mark.png", put_goat(Image.new("RGBA", (1024, 1024), (255, 255, 255, 0)), 1020, eye=(255, 255, 255, 110)), optimize=True)
    put("app/src/main/resources/ui/icon.png", tile(256), optimize=True)
    put("packaging/linux/cloudstream-linux.png", tile(512), optimize=True)
    k = 512 * 0.8 / (Y1 - Y0); t = f"translate({256 - (X0 + X1) / 2 * k:.2f} {256 - (Y0 + Y1) / 2 * k:.2f}) scale({k:.4f})"
    svg = (f'<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512" viewBox="0 0 512 512"><title>Stream Goat</title>'
           f'<rect width="512" height="512" rx="113" fill="#{"%02x%02x%02x" % DARK}"/><g transform="{t}">'
           f'<path fill="#fff" fill-rule="evenodd" d="{goat_d}"/><path fill="#{"%02x%02x%02x" % BLUE}" d="{ear_d}"/></g></svg>\n')
    open(os.path.join(ROOT, "packaging/linux/cloudstream-linux.svg"), "w").write(svg); print("svg", len(svg))
    put("packaging/windows/cloudstream.ico", tile(256), sizes=[(s, s) for s in (16, 24, 32, 48, 64, 128, 256)])
    # Mac icons have a margin around the tile.
    mac = Image.new("RGBA", (1024, 1024), (0, 0, 0, 0)); t824 = tile(824); mac.alpha_composite(t824, (100, 100))
    put("packaging/macos/StreamGoat.icns", mac)
    put("webapp/icon-192.png", tile(192), optimize=True); put("webapp/icon-512.png", tile(512), optimize=True)
    put("webapp/apple-touch-icon.png", tile(180, rounded=False).convert("RGB"), optimize=True)
    for d, n in {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}.items():
        put(f"android/app/src/main/res/mipmap-{d}/ic_launcher.png", tile(round(48 * n)), optimize=True)
        # Adaptive: 108 dp, of which a launcher's circle shows 72; the rock's corners stay inside it.
        s = round(108 * n)
        put(f"android/app/src/main/res/mipmap-{d}/ic_launcher_foreground.png", put_goat(Image.new("RGBA", (s, s), (255, 255, 255, 0)), s * 50 / 108, cy=s * 0.492), optimize=True)
    word = Image.open(os.path.join(ROOT, "app/src/main/resources/ui/brand/goat-word.png")).convert("RGBA")
    def scaled(w): return word.resize((w, round(word.height * w / word.width)), Image.LANCZOS)
    def wide(w, h, goat_h, word_w, beside):
        im = Image.new("RGBA", (w, h), DARK + (255,)); wd = scaled(word_w)
        if beside:
            gw = goat_h * (X1 - X0) / (Y1 - Y0); gap = w * 0.05; x = (w - gw - gap - word_w) / 2
            put_goat(im, goat_h, cx=x + gw / 2); im.alpha_composite(wd, (round(x + gw + gap), (h - wd.height) // 2))
        else:
            gap = h * 0.06; y = (h - goat_h - gap - wd.height) / 2
            put_goat(im, goat_h, cy=y + goat_h / 2); im.alpha_composite(wd, ((w - word_w) // 2, round(y + goat_h + gap)))
        return im.convert("RGB")
    put("android/app/src/main/res/drawable-xhdpi/tv_banner.png", wide(640, 360, 270, 300, True), optimize=True)
    put("docs/branding/stream-goat-cover-2400x600.png", wide(2400, 600, 400, 620, False), optimize=True)
    put("docs/branding/stream-goat-cover-1500x500.png", wide(1500, 500, 330, 480, False), optimize=True)
    put("docs/branding/github-social-preview.png", wide(1280, 640, 470, 560, True), optimize=True)
