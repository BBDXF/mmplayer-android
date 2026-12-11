#!/usr/bin/env python3
"""Generate every mmplayer-android icon asset from the desktop master icon.

Master source: the mmplayer repo's assets/icon.svg (256x256: rounded rect
x=8 y=8 240x240 rx=56, vertical gradient #2B88D8 -> #0F6CBD, white
eighth-note group), copied byte-identically to assets/icons/icon.svg.

Regenerate everything with:  python3 tools/make_android_icons.py

Outputs (all under app/src/main/res/):
  mipmap-anydpi-v26/ic_launcher.xml        adaptive launcher (API 26+)
  mipmap-anydpi-v26/ic_launcher_round.xml  adaptive round launcher
  drawable/ic_launcher_background.xml      gradient background (angle 270 = top->bottom)
  drawable-nodpi/ic_launcher_foreground.png  432x432 white note, alpha-bbox height 264 (safe zone)
  mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png        48/72/96/144/192 full art
  mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher_round.png  circle variant
  drawable-nodpi/banner.png                640x360 TV banner (gradient + note + "mmplayer")

Only external dependency: rsvg-convert (SVG -> PNG). PNG decode/encode is pure
python (cribbed from mmplayer/tools/make_icons.py)."""
import os, re, shutil, struct, subprocess, sys, tempfile, zlib

R = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
MASTER = os.path.join(R, "assets", "icons", "icon.svg")
RES = os.path.join(R, "app", "src", "main", "res")
RSVG = "/usr/sbin/rsvg-convert" if os.path.exists("/usr/sbin/rsvg-convert") else "rsvg-convert"
BUCKETS = [(48, "mdpi"), (72, "hdpi"), (96, "xhdpi"), (144, "xxhdpi"), (192, "xxxhdpi")]
FG_CANVAS = 432          # adaptive foreground canvas (108dp)
FG_BBOX_TARGET = 264     # note alpha-bbox height target (66/108 safe zone)
BANNER_W, BANNER_H = 640, 360
BANNER_NOTE_H = 200      # note height on the banner
BANNER_FONT = 88         # "mmplayer" font size (shrinks if it would clip)
FONT = "sans-serif"      # resolves via fontconfig to the system bold sans


# ---------- PNG decode/encode (pure python) ----------

def png_to_rgba(data):
    """Decode an 8-bit PNG (ct 2 or 6) to (w, h, RGBA bytes). Cribbed from
    mmplayer/tools/make_icons.py, extended for RGB input."""
    assert data[:8] == b"\x89PNG\r\n\x1a\n"
    pos, idat, w, h, ct = 8, b"", 0, 0, 6
    while pos < len(data):
        n, t = struct.unpack(">I4s", data[pos:pos + 8]); body = data[pos + 8:pos + 8 + n]; pos += 12 + n
        if t == b"IHDR":
            w, h, bd, ct = struct.unpack(">IIBB", body[:10]); assert bd == 8 and ct in (2, 6)
        elif t == b"IDAT":
            idat += body
    raw = zlib.decompress(idat); ch = 4 if ct == 6 else 3
    st = w * ch; out = bytearray(); prev = bytearray(st); p = 0
    for _ in range(h):
        f = raw[p]; line = bytearray(raw[p + 1:p + 1 + st]); p += 1 + st
        for i in range(st):
            a = line[i - ch] if i >= ch else 0; b = prev[i]; c = prev[i - ch] if i >= ch else 0
            if f == 1: line[i] = (line[i] + a) & 255
            elif f == 2: line[i] = (line[i] + b) & 255
            elif f == 3: line[i] = (line[i] + ((a + b) >> 1)) & 255
            elif f == 4:
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                line[i] = (line[i] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        out += line; prev = line
    if ch == 4:
        return w, h, bytes(out)
    rgba = bytearray()
    for i in range(0, len(out), 3):
        rgba += out[i:i + 3] + b"\xff"
    return w, h, bytes(rgba)


def png_write(w, h, rgba):
    """Encode RGBA bytes as an 8-bit non-interlaced PNG."""
    def chunk(t, b):
        return struct.pack(">I", len(b)) + t + b + struct.pack(">I", zlib.crc32(t + b) & 0xFFFFFFFF)
    raw = b"".join(b"\x00" + rgba[y * w * 4:(y + 1) * w * 4] for y in range(h))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def alpha_bbox(w, h, px):
    """Tight (x0, y0, x1, y1) inclusive bbox of pixels with alpha > 0."""
    x0, y0, x1, y1 = w, h, -1, -1
    for y in range(h):
        row = px[y * w * 4 + 3:(y + 1) * w * 4:4]
        idx = [i for i, a in enumerate(row) if a]
        if not idx:
            continue
        lo, hi = idx[0], idx[-1]
        x0, y0 = min(x0, lo), min(y0, y)
        x1, y1 = max(x1, hi), max(y1, y)
    return x0, y0, x1, y1


# ---------- rsvg ----------

def rsvg_bytes(svg_text, w, h, tmpdir):
    """Render SVG text at w x h px, return the PNG bytes."""
    sp = os.path.join(tmpdir, "tmp.svg")
    with open(sp, "w") as f:
        f.write(svg_text)
    out = sp + ".png"
    subprocess.check_call([RSVG, "-w", str(w), "-h", str(h), "-o", out, sp])
    return open(out, "rb").read()


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(data)
    print(f"  wrote {os.path.relpath(path, R)}")


def svg_header(w, h, vb=None):
    vb = vb or f"0 0 {w} {h}"
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" '
            f'viewBox="{vb}">')


def main():
    tmpdir = tempfile.mkdtemp(prefix="mmicons-")
    try:
        master = open(MASTER).read()
        note_inner = re.search(r'<g fill="#FFFFFF">(.*?)</g>', master, re.S).group(1)
        round_svg = re.sub(r'<rect\b[^>]*/>', '<circle cx="128" cy="128" r="120" fill="url(#bg)"/>', master)
        assert round_svg != master, "rect replacement failed"

        def note_svg(vb, size=256):
            return svg_header(size, size, vb) + f'<g fill="#FFFFFF">{note_inner}</g></svg>'

        # --- 1. adaptive foreground: note-only, tight viewBox, 432 canvas ---
        # pass 1: render note at 256 to measure its bbox in SVG units (1:1)
        w256, h256, px256 = png_to_rgba(rsvg_bytes(note_svg("0 0 256 256"), 256, 256, tmpdir))
        x0, y0, x1, y1 = alpha_bbox(w256, h256, px256)
        bw, bh = x1 - x0 + 1, y1 - y0 + 1
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
        # pass 2: square viewBox so the note renders exactly FG_BBOX_TARGET tall
        side = bh * FG_CANVAS / FG_BBOX_TARGET
        vb = f"{cx - side / 2:.4f} {cy - side / 2:.4f} {side:.4f} {side:.4f}"
        fg_png = rsvg_bytes(note_svg(vb, FG_CANVAS), FG_CANVAS, FG_CANVAS, tmpdir)
        fw, fh, fpx = png_to_rgba(fg_png)
        fx0, fy0, fx1, fy1 = alpha_bbox(fw, fh, fpx)
        fbh = fy1 - fy0 + 1
        assert 256 <= fbh <= 280, f"foreground bbox height {fbh} outside 256..280"
        print(f"foreground alpha bbox: {fx0},{fy0}..{fx1},{fy1} -> {fx1-fx0+1}x{fbh} "
              f"(target {FG_BBOX_TARGET}, canvas {fw}x{fh}, center {((fx0+fx1)/2, (fy0+fy1)/2)})")
        write(os.path.join(RES, "drawable-nodpi", "ic_launcher_foreground.png"), png_write(fw, fh, fpx))

        # --- 2. adaptive XMLs + background drawable ---
        adaptive = ('<?xml version="1.0" encoding="utf-8"?>\n'
                    '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
                    '    <background android:drawable="@drawable/ic_launcher_background"/>\n'
                    '    <foreground android:drawable="@drawable/ic_launcher_foreground"/>\n'
                    '</adaptive-icon>\n')
        write(os.path.join(RES, "mipmap-anydpi-v26", "ic_launcher.xml"), adaptive.encode())
        write(os.path.join(RES, "mipmap-anydpi-v26", "ic_launcher_round.xml"), adaptive.encode())
        background = ('<?xml version="1.0" encoding="utf-8"?>\n'
                      '<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">\n'
                      '    <gradient android:startColor="#2B88D8" android:endColor="#0F6CBD" android:angle="270"/>\n'
                      '</shape>\n')
        write(os.path.join(RES, "drawable", "ic_launcher_background.xml"), background.encode())

        # --- 3. legacy buckets: full art + circle variant ---
        for size, bucket in BUCKETS:
            write(os.path.join(RES, f"mipmap-{bucket}", "ic_launcher.png"), rsvg_bytes(master, size, size, tmpdir))
            write(os.path.join(RES, f"mipmap-{bucket}", "ic_launcher_round.png"), rsvg_bytes(round_svg, size, size, tmpdir))

        # --- 4. TV banner 640x360: full-bleed gradient + note left + "mmplayer" ---
        s = BANNER_NOTE_H / bh                      # note scale
        text_x = 70 + s * bw + 36                   # note left at x=70, 36px gap to text
        avail = BANNER_W - 28 - text_x              # right margin 28px

        def text_svg(fs, y, x=10):
            return (svg_header(BANNER_W, BANNER_H) +
                    f'<text x="{x}" y="{y}" font-family="{FONT}" font-weight="bold" '
                    f'font-size="{fs:.2f}" fill="#FFFFFF">mmplayer</text></svg>')

        # measure glyph extent at the base font size (transparent bg -> alpha bbox)
        tw, th, tpx = png_to_rgba(rsvg_bytes(text_svg(BANNER_FONT, 200), BANNER_W, BANNER_H, tmpdir))
        tx0, ty0, tx1, ty1 = alpha_bbox(tw, th, tpx)
        text_w, center_off = tx1 - tx0 + 1, (ty0 + ty1) / 2 - 200   # off = center - baseline
        fs = BANNER_FONT if text_w <= avail else BANNER_FONT * avail / text_w
        if fs != BANNER_FONT:
            tw, th, tpx = png_to_rgba(rsvg_bytes(text_svg(fs, 200), BANNER_W, BANNER_H, tmpdir))
            tx0, ty0, tx1, ty1 = alpha_bbox(tw, th, tpx)
            center_off = (ty0 + ty1) / 2 - 200
        baseline = BANNER_H / 2 - center_off * (fs / BANNER_FONT)
        print(f"banner font: {FONT} bold, size {fs:.1f}, text width {tx1-tx0+1}, x={text_x:.1f}, baseline={baseline:.1f}")
        banner = (svg_header(BANNER_W, BANNER_H) +
                  '<defs><linearGradient id="bg" x1="0" y1="0" x2="0" y2="1">'
                  '<stop offset="0" stop-color="#2B88D8"/><stop offset="1" stop-color="#0F6CBD"/>'
                  '</linearGradient></defs>'
                  f'<rect width="{BANNER_W}" height="{BANNER_H}" fill="url(#bg)"/>'
                  f'<g fill="#FFFFFF" transform="translate({70 - s * x0:.3f} {BANNER_H / 2 - s * cy:.3f}) '
                  f'scale({s:.6f})">{note_inner}</g>'
                  f'<text x="{text_x:.1f}" y="{baseline:.1f}" font-family="{FONT}" font-weight="bold" '
                  f'font-size="{fs:.2f}" fill="#FFFFFF">mmplayer</text></svg>')
        write(os.path.join(RES, "drawable-nodpi", "banner.png"), rsvg_bytes(banner, BANNER_W, BANNER_H, tmpdir))
    finally:
        shutil.rmtree(tmpdir, ignore_errors=True)
    print("done")


if __name__ == "__main__":
    main()