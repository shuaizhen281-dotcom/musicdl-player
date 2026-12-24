"""Generate the CD-style app icon (assets/app.ico + preview PNG).

Pure Pillow, no extra deps. Run:  .venv\\Scripts\\python.exe tools\\make_cd_icon.py
"""
import math
import os
import sys

from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, 'assets')
S = 768  # supersampled canvas


def lerp(a, b, t):
    return a + (b - a) * t


def clamp(v, lo=0.0, hi=1.0):
    return lo if v < lo else hi if v > hi else v


def smooth(a, b, x):
    if a == b:
        return 0.0 if x < a else 1.0
    t = clamp((x - a) / (b - a))
    return t * t * (3 - 2 * t)


def hsl(h, s, l):
    h = (h % 1.0) * 6.0
    c = (1 - abs(2 * l - 1)) * s
    x = c * (1 - abs(h % 2 - 1))
    m = l - c / 2
    if h < 1:
        r, g, b = c, x, 0
    elif h < 2:
        r, g, b = x, c, 0
    elif h < 3:
        r, g, b = 0, c, x
    elif h < 4:
        r, g, b = 0, x, c
    elif h < 5:
        r, g, b = x, 0, c
    else:
        r, g, b = c, 0, x
    return ((r + m) * 255.0, (g + m) * 255.0, (b + m) * 255.0)


def rounded_mask(size, box, radius):
    m = Image.new('L', (size, size), 0)
    d = ImageDraw.Draw(m)
    d.rounded_rectangle(box, radius=radius, fill=255)
    return m


def build_tile():
    """Deep espresso tile with a soft warm glow (keeps the 声轨 identity behind the disc)."""
    tile = Image.new('RGB', (S, S), (17, 12, 9))
    px = tile.load()
    for y in range(S):
        t = y / (S - 1)
        r = int(lerp(44, 17, t))
        g = int(lerp(33, 12, t))
        b = int(lerp(26, 9, t))
        for x in range(S):
            px[x, y] = (r, g, b)
    glow = Image.new('RGB', (S, S), (0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse((40, -120, 620, 460), fill=(92, 66, 40))
    glow = glow.filter(ImageFilter.GaussianBlur(150))
    tile = Image.blend(tile, Image.new('RGB', (S, S), (0, 0, 0)), 0.0)
    base = Image.new('RGB', (S, S))
    bp, gp, tp = base.load(), glow.load(), tile.load()
    for y in range(S):
        for x in range(S):
            gr, gg, gb = gp[x, y]
            tr, tg, tb = tp[x, y]
            bp[x, y] = (min(255, tr + gr), min(255, tg + gg), min(255, tb + gb))
    out = base.convert('RGBA')
    out.putalpha(rounded_mask(S, (34, 34, S - 34, S - 34), 168))
    return out


def build_disc():
    cx = cy = S / 2
    R = 306.0
    disc = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    px = disc.load()
    theta0 = -2.45  # light coming from upper-left
    x0, x1 = int(cx - R - 2), int(cx + R + 3)
    for y in range(x0, x1):
        dy = y - cy
        for x in range(x0, x1):
            dx = x - cx
            r = math.hypot(dx, dy)
            if r > R + 0.5:
                continue
            rn = r / R
            th = math.atan2(dy, dx)
            # --- silver base with directional light
            light = 0.5 + 0.5 * math.cos(th - theta0)
            rays = 0.030 * math.cos(2 * (th - theta0) + 0.4) * smooth(0.38, 0.6, rn)
            lum = 0.70 + 0.22 * light - 0.16 * smooth(0.55, 1.0, rn) + 0.05 * smooth(0.36, 0.42, rn)
            # radial "brushed" rings
            lum += 0.018 * math.sin(r * 0.34) + 0.010 * math.sin(r * 0.83 + 1.3)
            lum = clamp(lum)
            # silver -> cool steel tint
            sr = lerp(150, 246, lum)
            sg = lerp(158, 248, lum)
            sb = lerp(176, 252, lum)

            # --- iridescent diffraction: two opposite pairs of cones, hue sweeping with radius
            lobe = (0.5 + 0.5 * math.cos(2 * (th - theta0 + 0.10))) ** 3
            lobe2 = (0.5 + 0.5 * math.cos(2 * (th - theta0 + 0.95))) ** 6 * 0.60
            env = smooth(0.30, 0.50, rn) * (1.0 - 0.28 * smooth(0.92, 1.0, rn))
            hue = (rn * 1.45 + 0.55 + th * 0.10) % 1.0
            ir, ig, ib = hsl(hue, 0.72, 0.82)
            a_sheen = clamp((lobe + lobe2) * env) * 0.72
            sr = lerp(sr, ir, a_sheen)
            sg = lerp(sg, ig, a_sheen)
            sb = lerp(sb, ib, a_sheen)

            # add a touch of rays
            if rays:
                sr = clamp(sr + rays * 255, 0, 255)
                sg = clamp(sg + rays * 255, 0, 255)
                sb = clamp(sb + rays * 255, 0, 255)

            alpha = 255

            # --- hub (clear polycarbonate ring)
            if rn < 0.145:
                alpha = 0  # hole: shows the tile behind
            elif rn < 0.385:
                # clear plastic: pale glassy gradient, slightly darker near the hole
                tt = smooth(0.145, 0.36, rn)
                hr = lerp(196, 238, tt)
                hg = lerp(202, 241, tt)
                hb = lerp(214, 247, tt)
                glass = 0.55 + 0.45 * tt
                hr2, hg2, hb2 = lerp(sr, hr, glass), lerp(sg, hg, glass), lerp(sb, hb, glass)
                # thin embossed rings
                if rn < 0.165:
                    hr2, hg2, hb2 = hr2 * 0.80, hg2 * 0.80, hb2 * 0.84
                elif rn < 0.182:
                    hr2, hg2, hb2 = min(255, hr2 * 1.06), min(255, hg2 * 1.06), min(255, hb2 * 1.06)
                sr, sg, sb = hr2, hg2, hb2
                # crisp boundary where the clear ring meets the silver data area
                if 0.372 <= rn < 0.385:
                    sr, sg, sb = sr * 0.80, sg * 0.82, sb * 0.86
            # --- outer rim bevel
            if rn > 0.982:
                sr, sg, sb = sr * 0.72, sg * 0.72, sb * 0.74
            elif 0.955 < rn <= 0.982:
                sr, sg, sb = min(255, sr * 1.08 + 10), min(255, sg * 1.08 + 10), min(255, sb * 1.08 + 12)

            px[x, y] = (int(clamp(sr, 0, 255)), int(clamp(sg, 0, 255)), int(clamp(sb, 0, 255)), alpha)

    # --- specular arcs (soft, blurred)
    hl = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    hd = ImageDraw.Draw(hl)
    bbox = (cx - 0.86 * R, cy - 0.86 * R, cx + 0.86 * R, cy + 0.86 * R)
    hd.arc(bbox, start=196, end=268, fill=(255, 255, 255, 150), width=34)
    hl = hl.filter(ImageFilter.GaussianBlur(16))
    disc = Image.alpha_composite(disc, hl)

    hl2 = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    hd2 = ImageDraw.Draw(hl2)
    bbox2 = (cx - 0.80 * R, cy - 0.80 * R, cx + 0.80 * R, cy + 0.80 * R)
    hd2.arc(bbox2, start=20, end=88, fill=(255, 255, 255, 70), width=22)
    hl2 = hl2.filter(ImageFilter.GaussianBlur(18))
    disc = Image.alpha_composite(disc, hl2)

    # clip everything to the disc circle (blur may spill slightly)
    clip = Image.new('L', (S, S), 0)
    ImageDraw.Draw(clip).ellipse((cx - R, cy - R, cx + R, cy + R), fill=255)
    r, g, b, a = disc.split()
    from PIL import ImageChops
    disc = Image.merge('RGBA', (r, g, b, ImageChops.multiply(a, clip)))
    return disc


def build_icon():
    tile = build_tile()
    # soft shadow under the disc
    sh = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    ImageDraw.Draw(sh).ellipse((S / 2 - 278, S / 2 - 268, S / 2 + 282, S / 2 + 292), fill=(0, 0, 0, 170))
    sh = sh.filter(ImageFilter.GaussianBlur(30))
    base = Image.alpha_composite(tile, sh)
    disc = build_disc()
    icon = Image.alpha_composite(base, disc)
    # clip to tile mask
    mask = rounded_mask(S, (34, 34, S - 34, S - 34), 168)
    r, g, b, a = icon.split()
    from PIL import ImageChops
    icon = Image.merge('RGBA', (r, g, b, ImageChops.multiply(a, mask)))
    return icon


def main():
    icon = build_icon()
    master = icon.resize((256, 256), Image.LANCZOS)
    png_path = os.path.join(ASSETS, 'icon-cd.png')
    master.save(png_path)

    ico_path = os.path.join(ASSETS, 'app.ico')
    if os.path.exists(ico_path) and not os.path.exists(os.path.join(ASSETS, 'app-old.ico')):
        import shutil
        shutil.copyfile(ico_path, os.path.join(ASSETS, 'app-old.ico'))
    master.save(ico_path, format='ICO', sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])

    # preview sheet: 256 on dark & light + 48 / 32 / 16 actual size
    sheet = Image.new('RGB', (620, 300), (24, 21, 20))
    ImageDraw.Draw(sheet).rectangle((310, 0, 620, 300), fill=(243, 246, 250))
    sheet.paste(master, (20, 22), master)
    small = master.resize((48, 48), Image.LANCZOS)
    sheet.paste(small, (20, 20), small)
    sheet.paste(master, (330, 22), master)
    for i, sz in enumerate((48, 32, 24, 16)):
        im = master.resize((sz, sz), Image.LANCZOS)
        sheet.paste(im, (70 + i * 56, 40), im)
        sheet.paste(im, (380 + i * 56, 40), im)
    sheet.save(os.path.join(ASSETS, 'icon-cd-preview.png'))
    print('wrote', ico_path, png_path)


if __name__ == '__main__':
    main()
