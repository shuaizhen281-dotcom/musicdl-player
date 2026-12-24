"""Generate the Meizu wabi-sabi (侘寂) vinyl app icon: assets/app.ico + preview PNG.

An off-white handmade-paper / clay tile with debossed ring, a matte charcoal
record with quiet grooves, and a burnt-sienna (赭石/朱砂) paper label.
Pure Pillow. Run:  .venv\\Scripts\\python.exe tools\\make_wabi_icon.py
"""
import math
import os
import random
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
    """Warm greige paper/clay tile: slow mottling, fine grain, fibres, pressed border."""
    rnd = random.Random(11)
    fine = Image.effect_noise((S, S), 24)
    cloud = Image.effect_noise((S, S), 70).filter(ImageFilter.GaussianBlur(46))
    fine_px = fine.tobytes()
    cloud_px = cloud.tobytes()

    tile = Image.new('RGB', (S, S))
    px = tile.load()
    for y in range(S):
        gy = y / (S - 1)
        row = y * S
        for x in range(S):
            gx = x / (S - 1)
            t = clamp(0.55 * gx + 0.45 * gy)
            r = lerp(222, 192, t)
            g = lerp(213, 181, t)
            b = lerp(196, 162, t)
            # soft vignette + quiet top-left light (matte, never glossy)
            v = 1.0 - 0.05 * (((gx - 0.5) ** 2 + (gy - 0.5) ** 2) * 4.0)
            light = 1.0 + 0.03 * (1.0 - (gx + gy) * 0.7)
            mottle = (cloud_px[row + x] - 128) * 0.42
            grain = (fine_px[row + x] - 128) * 0.13
            val = mottle + grain
            px[x, y] = (int(clamp(r * v * light + val, 0, 255)),
                        int(clamp(g * v * light + val * 0.96, 0, 255)),
                        int(clamp(b * v * light + val * 0.90, 0, 255)))

    # paper fibres: short, faint, pale/dark strands
    fib = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    fd = ImageDraw.Draw(fib)
    for _ in range(260):
        x, y = rnd.uniform(30, S - 30), rnd.uniform(30, S - 30)
        ang = rnd.uniform(-0.45, 0.45) + (math.pi / 2 if rnd.random() < 0.18 else 0)
        ln = rnd.uniform(6, 26)
        dx, dy = math.cos(ang) * ln, math.sin(ang) * ln
        bend = rnd.uniform(-3, 3)
        if rnd.random() < 0.55:
            col = (248, 242, 230, rnd.randint(20, 46))
        else:
            col = (108, 94, 76, rnd.randint(12, 30))
        fd.line((x, y, x + dx * 0.55 + bend, y + dy * 0.55 - bend, x + dx, y + dy), fill=col, width=1)
    for _ in range(420):
        x, y = rnd.uniform(34, S - 34), rnd.uniform(34, S - 34)
        rr = rnd.choice((0, 0, 1))
        col = (250, 244, 232, rnd.randint(18, 40)) if rnd.random() < 0.5 else (96, 82, 66, rnd.randint(14, 32))
        fd.ellipse((x - rr, y - rr, x + rr, y + rr), fill=col)
    tile = Image.alpha_composite(tile.convert('RGBA'), fib)

    # pressed (debossed) rounded border just inside the tile edge
    eb = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    ed = ImageDraw.Draw(eb)
    box = (62, 62, S - 62, S - 62)
    ed.rounded_rectangle((box[0] - 1, box[1] - 2, box[2] - 1, box[3] - 2), radius=146, outline=(255, 248, 236, 54), width=3)
    ed.rounded_rectangle((box[0] + 1, box[1] + 2, box[2] + 1, box[3] + 2), radius=146, outline=(92, 78, 60, 46), width=3)
    ed.rounded_rectangle(box, radius=146, outline=(125, 110, 90, 30), width=2)
    eb = eb.filter(ImageFilter.GaussianBlur(0.6))
    tile = Image.alpha_composite(tile, eb)

    tile.putalpha(rounded_mask(S, TILE, TILE_R))
    return tile


def build_record():
    cx = cy = S / 2
    R = 290.0
    R_LABEL = 0.342
    R_HOLE = 0.046
    theta0 = -2.35
    fine = Image.effect_noise((S, S), 26)
    noise_px = fine.tobytes()

    rec = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    px = rec.load()
    lo, hi = int(cx - R - 2), int(cx + R + 3)
    for y in range(lo, hi):
        dy = y - cy
        row = y * S
        for x in range(lo, hi):
            dx = x - cx
            r = math.hypot(dx, dy)
            if r > R + 0.6:
                continue
            rn = r / R
            th = math.atan2(dy, dx)
            alpha = 255 if r <= R - 0.5 else int(255 * clamp(R + 0.5 - r))
            grain = (noise_px[row + x] - 128) * 0.00042

            if rn < R_LABEL:
                # ---------- burnt-sienna handmade paper label ----------
                tt = rn / R_LABEL
                lr = lerp(180, 126, tt ** 0.9)
                lg = lerp(92, 55, tt ** 0.9)
                lb = lerp(68, 43, tt ** 0.9)
                # paper tooth
                lr += grain * 900
                lg += grain * 740
                lb += grain * 600
                # matte light from upper-left
                lit = (0.5 + 0.5 * math.cos(th - theta0)) ** 2 * 0.085 * smooth(0.1, 0.95, tt)
                lr += (240 - lr) * lit
                lg += (222 - lg) * lit
                lb += (198 - lb) * lit
                # printed cream hairlines
                if 0.705 <= tt < 0.730 or 0.905 <= tt < 0.920:
                    lr, lg, lb = lerp(lr, 230, 0.50), lerp(lg, 216, 0.50), lerp(lb, 194, 0.50)
                # crisp seam against the vinyl
                if tt > 0.972:
                    lr, lg, lb = lr * 0.66, lg * 0.66, lb * 0.66
                elif tt > 0.948:
                    lr, lg, lb = lr * 1.08, lg * 1.08, lb * 1.08
                # spindle hole shows the tile through; little pressed rim around it
                if rn < R_HOLE:
                    alpha = 0
                elif rn < R_HOLE + 0.016:
                    k = 0.48 if rn < R_HOLE + 0.009 else 0.78
                    lr, lg, lb = lr * k, lg * k, lb * k
                px[x, y] = (int(clamp(lr, 0, 255)), int(clamp(lg, 0, 255)), int(clamp(lb, 0, 255)), alpha)
                continue

            # ---------- matte charcoal vinyl ----------
            env = smooth(R_LABEL + 0.012, R_LABEL + 0.075, rn)
            # soft directional falloff, quiet sheen in two opposite lobes
            shade = 0.5 + 0.5 * math.cos(th - theta0)
            lum = 0.084 + 0.017 * shade * smooth(R_LABEL, 0.55, rn)
            lum += 0.050 * (shade ** 3.2) * env * (1.0 - 0.45 * smooth(0.93, 1.0, rn))
            lumen = (0.5 + 0.5 * math.cos(2 * (th - theta0 + 0.10))) ** 10
            lum += 0.036 * lumen * env * (1.0 - 0.5 * smooth(0.90, 1.0, rn))

            # grooves: fine concentric rings, a few quiet track gaps
            grooves = (0.020 * math.sin(r * 1.52)
                       + 0.013 * math.sin(r * 2.77 + 0.6)
                       + 0.007 * math.sin(r * 5.30 + 2.1)) * env
            grooves += 0.011 * math.sin(r * 0.56 + 0.4) * env
            lum += grooves
            for gap in (0.575, 0.728, 0.862):
                if abs(rn - gap) < 0.0065:
                    lum *= 0.66
            lum += 0.011 * smooth(0.36, 0.46, rn) - 0.022 * smooth(0.70, 1.0, rn)
            lum += grain
            lum = clamp(lum, 0.035, 0.40)

            g = lum / 0.084
            vr = 36.0 * g
            vg = 33.0 * g
            vb = 30.0 * g
            # highlight leans slightly warm, like rag paper reflection
            glow = max(0.0, g - 1.0)
            vr += 5.0 * glow
            vg += 4.0 * glow
            vb += 2.0 * glow

            # worn outer edge: one soft lighter lip on the lit side, darker on the shade side
            if rn > 0.991:
                lip = 0.5 + 0.5 * math.cos(th - theta0)
                vr, vg, vb = vr + 26 * lip, vg + 24 * lip, vb + 20 * lip
            elif rn > 0.975:
                vr, vg, vb = vr * 1.16, vg * 1.16, vb * 1.16
            # shadow hugging the label
            if rn < R_LABEL + 0.020:
                k = lerp(0.42, 1.0, smooth(R_LABEL, R_LABEL + 0.020, rn))
                vr, vg, vb = vr * k, vg * k, vb * k
            px[x, y] = (int(clamp(vr, 0, 255)), int(clamp(vg, 0, 255)), int(clamp(vb, 0, 255)), alpha)

    clip = Image.new('L', (S, S), 0)
    ImageDraw.Draw(clip).ellipse((cx - R, cy - R, cx + R, cy + R), fill=255)
    rr, gg, bb, aa = rec.split()
    return Image.merge('RGBA', (rr, gg, bb, ImageChops.multiply(aa, clip)))


def build_icon():
    tile = build_tile()
    cx = cy = S / 2
    R = 290.0

    # pressed ring in the paper, like a shallow dish the record rests in
    ring = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    rd = ImageDraw.Draw(ring)
    rr = R + 22
    rd.ellipse((cx - rr + 1, cy - rr + 2, cx + rr + 1, cy + rr + 2), outline=(255, 248, 236, 62), width=3)
    rd.ellipse((cx - rr - 1, cy - rr - 2, cx + rr - 1, cy + rr - 2), outline=(88, 74, 56, 52), width=3)
    ring = ring.filter(ImageFilter.GaussianBlur(0.8))
    icon = Image.alpha_composite(tile, ring)

    # soft matte contact shadow under the record
    sh = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    ImageDraw.Draw(sh).ellipse((cx - R - 6, cy - R + 8, cx + R + 8, cy + R + 22), fill=(52, 38, 26, 130))
    sh = sh.filter(ImageFilter.GaussianBlur(20))
    icon = Image.alpha_composite(icon, sh)
    sh2 = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    ImageDraw.Draw(sh2).ellipse((cx - R - 2, cy - R + 2, cx + R + 4, cy + R + 10), fill=(40, 28, 20, 90))
    sh2 = sh2.filter(ImageFilter.GaussianBlur(7))
    icon = Image.alpha_composite(icon, sh2)

    icon = Image.alpha_composite(icon, build_record())
    r, g, b, a = icon.split()
    icon = Image.merge('RGBA', (r, g, b, ImageChops.multiply(a, rounded_mask(S, TILE, TILE_R))))
    return icon


def main():
    icon = build_icon()
    master = icon.resize((256, 256), Image.LANCZOS)
    png_path = os.path.join(ASSETS, 'icon-wabi.png')
    master.save(png_path)

    ico_path = os.path.join(ASSETS, 'app.ico')
    if os.path.exists(ico_path) and not os.path.exists(os.path.join(ASSETS, 'app-vinyl.ico')):
        shutil.copyfile(ico_path, os.path.join(ASSETS, 'app-vinyl.ico'))
    master.save(ico_path, format='ICO', sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])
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
    sheet.save(os.path.join(ASSETS, 'icon-wabi-preview.png'))
    print('wrote', ico_path, png_path)


if __name__ == '__main__':
    main()
