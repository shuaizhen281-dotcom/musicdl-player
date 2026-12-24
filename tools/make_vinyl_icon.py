"""Generate the vinyl-record app icon (assets/app.ico + preview PNG).

Black LP with fine grooves and an amber label, on a warm ivory tile.
Pure Pillow. Run:  .venv\\Scripts\\python.exe tools\\make_vinyl_icon.py
"""
import math
import os
import shutil

from PIL import Image, ImageChops, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, 'assets')
S = 768
TILE = (34, 34, S - 34, S - 34)
TILE_R = 168


def lerp(a, b, t):
    return a + (b - a) * t


def clamp(v, lo=0.0, hi=1.0):
    return lo if v < lo else hi if v > hi else v


def smooth(a, b, x):
    if a == b:
        return 0.0 if x < a else 1.0
    t = clamp((x - a) / (b - a))
    return t * t * (3 - 2 * t)


def rounded_mask(size, box, radius):
    m = Image.new('L', (size, size), 0)
    ImageDraw.Draw(m).rounded_rectangle(box, radius=radius, fill=255)
    return m


def build_tile():
    """Warm ivory tile: lets the black record read clearly down to 16 px."""
    tile = Image.new('RGB', (S, S))
    px = tile.load()
    for y in range(S):
        t = y / (S - 1)
        r = int(lerp(249, 232, t))
        g = int(lerp(242, 219, t))
        b = int(lerp(232, 203, t))
        for x in range(S):
            # diagonal light falloff, upper-left brighter
            k = 1.0 - 0.05 * (x / (S - 1)) - 0.03 * (y / (S - 1))
            px[x, y] = (int(clamp(r * k, 0, 255)), int(clamp(g * k, 0, 255)), int(clamp(b * k, 0, 255)))

    glow = Image.new('RGB', (S, S), (0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse((-90, -150, 560, 420), fill=(28, 20, 12))
    glow = glow.filter(ImageFilter.GaussianBlur(140))
    base = Image.new('RGB', (S, S))
    bp, gp, tp = base.load(), glow.load(), tile.load()
    for y in range(S):
        for x in range(S):
            gr, gg, gb = gp[x, y]
            tr, tg, tb = tp[x, y]
            bp[x, y] = (max(0, tr - gr), max(0, tg - gg), max(0, tb - gb))

    out = base.convert('RGBA')
    out.putalpha(rounded_mask(S, TILE, TILE_R))
    return out


def build_record():
    cx = cy = S / 2
    R = 300.0
    R_LABEL = 0.345
    R_HOLE = 0.050
    theta0 = -2.35  # light from upper-left
    rec = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    px = rec.load()
    lo, hi = int(cx - R - 2), int(cx + R + 3)
    for y in range(lo, hi):
        dy = y - cy
        for x in range(lo, hi):
            dx = x - cx
            r = math.hypot(dx, dy)
            if r > R + 0.6:
                continue
            rn = r / R
            th = math.atan2(dy, dx)
            alpha = 255 if r <= R - 0.5 else int(255 * clamp(R + 0.5 - r))

            if rn < R_LABEL:
                # ---------------- amber label ----------------
                tt = rn / R_LABEL
                lr = lerp(222, 178, tt ** 0.85)
                lg = lerp(166, 118, tt ** 0.85)
                lb = lerp(92, 56, tt ** 0.85)
                # printed thin rings on the label
                if 0.80 < tt < 0.835 or 0.90 < tt < 0.925:
                    lr, lg, lb = lr * 0.80, lg * 0.80, lb * 0.80
                # paper sheen from the same key light
                sheen = (0.5 + 0.5 * math.cos(th - theta0)) ** 3 * 0.18 * smooth(0.15, 0.9, tt)
                lr, lg, lb = lr + (255 - lr) * sheen, lg + (255 - lg) * sheen, lb + (255 - lb) * sheen
                # darker rim where label meets vinyl
                if tt > 0.965:
                    lr, lg, lb = lr * 0.62, lg * 0.62, lb * 0.62
                # spindle hole (shows the tile through)
                if rn < R_HOLE:
                    alpha = 0
                elif rn < R_HOLE + 0.012:
                    lr, lg, lb = lr * 0.45, lg * 0.45, lb * 0.45
                px[x, y] = (int(clamp(lr, 0, 255)), int(clamp(lg, 0, 255)), int(clamp(lb, 0, 255)), alpha)
                continue

            # ---------------- black vinyl ----------------
            groove_env = smooth(R_LABEL + 0.01, R_LABEL + 0.07, rn) * (1.0 - smooth(0.95, 0.995, rn))
            g1 = 0.020 * math.sin(r * 1.42)
            g2 = 0.013 * math.sin(r * 2.93 + 0.7)
            g3 = 0.009 * math.sin(r * 5.7 + 1.9)
            lum = 0.070 + (g1 + g2 + g3) * groove_env

            # broad sheen + two tight specular lobes, upper-left key light
            lum += 0.055 * (0.5 + 0.5 * math.cos(th - theta0)) * smooth(R_LABEL, 0.55, rn)
            lobe1 = (0.5 + 0.5 * math.cos(2 * (th - theta0 - 0.10))) ** 9 * 0.46
            lobe2 = (0.5 + 0.5 * math.cos(2 * (th - theta0 + 0.88))) ** 12 * 0.24
            env = smooth(R_LABEL + 0.02, R_LABEL + 0.20, rn) * (1.0 - 0.55 * smooth(0.94, 1.0, rn))
            lum += (lobe1 + lobe2) * env
            lum = clamp(lum)

            vr = lerp(15, 236, lum)
            vg = lerp(14, 234, lum)
            vb = lerp(16, 230, lum)
            # warm tint in the highlights
            vr = min(255, vr + 8 * lum)
            vb = max(0, vb - 6 * lum)

            # rim: crisp edge highlight so the silhouette stays clean on ivory
            if rn > 0.992:
                vr, vg, vb = lerp(vr, 250, 0.55), lerp(vg, 246, 0.55), lerp(vb, 238, 0.55)
            elif rn > 0.965:
                vr, vg, vb = vr * 1.35 + 12, vg * 1.35 + 12, vb * 1.35 + 12
            # inner shadow just outside the label
            if rn < R_LABEL + 0.012:
                vr, vg, vb = vr * 0.55, vg * 0.55, vb * 0.55

            px[x, y] = (int(clamp(vr, 0, 255)), int(clamp(vg, 0, 255)), int(clamp(vb, 0, 255)), alpha)

    # soft specular arcs across the vinyl
    hl = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    hd = ImageDraw.Draw(hl)
    bbox = (cx - 0.80 * R, cy - 0.80 * R, cx + 0.80 * R, cy + 0.80 * R)
    hd.arc(bbox, start=198, end=266, fill=(255, 250, 240, 110), width=26)
    hl = hl.filter(ImageFilter.GaussianBlur(14))
    rec = Image.alpha_composite(rec, hl)

    hl2 = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    hd2 = ImageDraw.Draw(hl2)
    bbox2 = (cx - 0.86 * R, cy - 0.86 * R, cx + 0.86 * R, cy + 0.86 * R)
    hd2.arc(bbox2, start=18, end=74, fill=(255, 248, 236, 55), width=16)
    hl2 = hl2.filter(ImageFilter.GaussianBlur(16))
    rec = Image.alpha_composite(rec, hl2)

    clip = Image.new('L', (S, S), 0)
    ImageDraw.Draw(clip).ellipse((cx - R, cy - R, cx + R, cy + R), fill=255)
    rr, gg, bb, aa = rec.split()
    rec = Image.merge('RGBA', (rr, gg, bb, ImageChops.multiply(aa, clip)))
    return rec


def build_icon():
    tile = build_tile()
    sh = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    ImageDraw.Draw(sh).ellipse((S / 2 - 286, S / 2 - 268, S / 2 + 292, S / 2 + 300), fill=(58, 40, 24, 150))
    sh = sh.filter(ImageFilter.GaussianBlur(28))
    icon = Image.alpha_composite(tile, sh)
    icon = Image.alpha_composite(icon, build_record())
    r, g, b, a = icon.split()
    icon = Image.merge('RGBA', (r, g, b, ImageChops.multiply(a, rounded_mask(S, TILE, TILE_R))))
    return icon


def main():
    icon = build_icon()
    master = icon.resize((256, 256), Image.LANCZOS)
    png_path = os.path.join(ASSETS, 'icon-vinyl.png')
    master.save(png_path)

    ico_path = os.path.join(ASSETS, 'app.ico')
    if os.path.exists(ico_path) and not os.path.exists(os.path.join(ASSETS, 'app-old.ico')):
        shutil.copyfile(ico_path, os.path.join(ASSETS, 'app-old.ico'))
    master.save(ico_path, format='ICO', sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])

    # web favicon
    master.save(os.path.join(ROOT, 'static', 'icon-256.png'))

    # preview sheet: 256 on dark & light + 48 / 32 / 24 / 16 actual size
    sheet = Image.new('RGB', (620, 300), (24, 21, 20))
    ImageDraw.Draw(sheet).rectangle((310, 0, 620, 300), fill=(243, 246, 250))
    sheet.paste(master, (20, 22), master)
    sheet.paste(master, (330, 22), master)
    for i, sz in enumerate((48, 32, 24, 16)):
        im = master.resize((sz, sz), Image.LANCZOS)
        sheet.paste(im, (70 + i * 56, 40), im)
        sheet.paste(im, (380 + i * 56, 40), im)
    sheet.save(os.path.join(ASSETS, 'icon-vinyl-preview.png'))
    print('wrote', ico_path, png_path)


if __name__ == '__main__':
    main()
