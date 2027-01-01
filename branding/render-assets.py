#!/usr/bin/env python3
"""Renders Lumiere TV brand assets matching KC900/vesper-home's CoreGraphics design at 4x supersampling."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[1]
FONT_PATH = ROOT / "launcher/assets/manrope.ttf"
ICON_OUT = ROOT / "launcher/res/drawable-xxhdpi/icon.png"
BANNER_OUT = ROOT / "launcher/res/drawable-xxhdpi/banner.png"
SOCIAL_OUT = ROOT / "branding/social-preview.png"

MIDNIGHT_TOP = (0x1B, 0x24, 0x45)
MIDNIGHT_BOT = (0x08, 0x0B, 0x16)
BANNER_TOP = (0x16, 0x1F, 0x3D)
BANNER_BOT = (0x07, 0x0A, 0x14)
WARM_WHITE = (0xF8, 0xED, 0xDC)
AMBER = (0xE8, 0xB4, 0x7B)
GLOW_ICON = (0xC9, 0x7E, 0x42)
GLOW_BANNER = (0xC9, 0x7E, 0x42)
HORIZON_LINE = (0xD5, 0xAB, 0x77)


def lerp_color(c1, c2, t):
    return tuple(int(c1[i] + (c2[i] - c1[i]) * t) for i in range(3)) + (255,)


def make_bg(w, h, top_col, bot_col, end_x_frac, glow_col, glow_alpha, glow_cy_frac, glow_r_frac):
    img = Image.new("RGBA", (w, h))
    px = img.load()
    gx, gy = w * 0.5, h * glow_cy_frac
    gr = h * glow_r_frac
    denom = max(1.0, h * h + (w * end_x_frac) ** 2)
    for y in range(h):
        for x in range(w):
            # Linear gradient from top-left (0, 0) to (w*end_x_frac, h)
            t = max(0.0, min(1.0, (x * (w * end_x_frac) + y * h) / denom))
            r, g, b, _ = lerp_color(top_col, bot_col, t)
            d = ((x - gx) ** 2 + (y - gy) ** 2) ** 0.5 / gr
            if d < 1.0:
                a = ((1.0 - d) ** 1.8) * glow_alpha
                r = int(r * (1 - a) + glow_col[0] * a)
                g = int(g * (1 - a) + glow_col[1] * a)
                b = int(b * (1 - a) + glow_col[2] * a)
            px[x, y] = (min(255, r), min(255, g), min(255, b), 255)
    return img


def star_points(cx, cy, r, steps=40):
    w = r * 0.76
    k = r * 0.14
    corners = [
        ((0, -r), (k, -k), (w, 0)),
        ((w, 0), (k, k), (0, r)),
        ((0, r), (-k, k), (-w, 0)),
        ((-w, 0), (-k, -k), (0, -r)),
    ]
    pts = []
    for p0, p1, p2 in corners:
        for i in range(steps):
            t = i / steps
            mt = 1 - t
            x = mt * mt * p0[0] + 2 * mt * t * p1[0] + t * t * p2[0]
            y = mt * mt * p0[1] + 2 * mt * t * p1[1] + t * t * p2[1]
            pts.append((cx + x, cy + y))
    return pts


def draw_star(img, cx, cy, r, star_col, blur_px):
    pts = star_points(cx, cy, r)
    halo = Image.new("RGBA", img.size, (0, 0, 0, 0))
    hd = ImageDraw.Draw(halo)
    hd.polygon(pts, fill=AMBER + (120,))
    halo = halo.filter(ImageFilter.GaussianBlur(radius=blur_px))
    img.alpha_composite(halo)

    fg = Image.new("RGBA", img.size, (0, 0, 0, 0))
    fd = ImageDraw.Draw(fg)
    fd.polygon(pts, fill=star_col + (255,))
    img.alpha_composite(fg)


def add_starfield(img, count, seed, ss):
    import random
    rng = random.Random(seed)
    w, h = img.size
    layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    hues = [(248, 237, 220), (111, 195, 255), (232, 180, 123), (199, 166, 255)]
    for _ in range(count):
        x = rng.uniform(0.06, 0.94) * w
        y = rng.uniform(0.06, 0.84) * h
        r = rng.uniform(0.8, 1.8) * ss
        col = rng.choice(hues)
        a = rng.randint(55, 160)
        d.ellipse([x - r, y - r, x + r, y + r], fill=col + (a,))
    img.alpha_composite(layer)


def render_icon():
    ss = 4
    s = 144 * ss
    img = make_bg(s, s, MIDNIGHT_TOP, MIDNIGHT_BOT, 0.72, GLOW_ICON, 0.56, 1.12, 0.74)
    add_starfield(img, 18, 42, ss)
    draw_star(img, s / 2, s * 0.485, s * 0.30, WARM_WHITE, 9 * ss)
    img.resize((144, 144), Image.Resampling.LANCZOS).convert("RGB").save(ICON_OUT)
    print(f"Wrote {ICON_OUT}")


def render_scene(w_out, h_out, word_pt, mid_yk, out_path, tagline=None):
    ss = 4 if w_out <= 640 else 2
    w, h = w_out * ss, h_out * ss
    k = word_pt / 80.0
    img = make_bg(w, h, BANNER_TOP, BANNER_BOT, 1.0, GLOW_BANNER, 0.52, 1.28, 0.95)
    add_starfield(img, 36, 99, ss)

    # Horizon arc at bottom (matching render-assets.swift)
    hbox = [-w * 0.25, h * 0.88, w * 1.25, h * 1.62]
    h_glow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    hgd = ImageDraw.Draw(h_glow)
    hgd.ellipse(hbox, fill=(0x0B, 0x0B, 0x10, 140), outline=HORIZON_LINE + (90,), width=max(2, int(round(3 * k * ss))))
    h_glow = h_glow.filter(ImageFilter.GaussianBlur(radius=max(2, 10 * k * ss)))
    img.alpha_composite(h_glow)

    h_line = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    hld = ImageDraw.Draw(h_line)
    hld.ellipse(hbox, fill=(0x0B, 0x0B, 0x10, 140))
    hld.ellipse(hbox, outline=HORIZON_LINE + (108,), width=max(2, int(round(1.4 * k * ss))))
    img.alpha_composite(h_line)

    # Wordmark + amber star centered horizontally (matching vesper-home)
    font = ImageFont.truetype(str(FONT_PATH), int(round(word_pt * ss)))
    try:
        font.set_variation_by_axes([500])
    except Exception:
        pass

    tmp = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    td = ImageDraw.Draw(tmp)
    word = "lumiere"
    bbox = td.textbbox((0, 0), word, font=font)
    text_w = bbox[2] - bbox[0]
    star_r = 31 * k * ss
    gap = 28 * k * ss
    total_w = star_r * 2 * 0.76 + gap + text_w
    left_x = (w - total_w) / 2.0
    mid_y = h * mid_yk
    star_cx = left_x + star_r * 0.76
    text_x = left_x + star_r * 2 * 0.76 + gap - bbox[0]

    draw_star(img, star_cx, mid_y + 2 * k * ss, star_r, AMBER, max(2, 10 * k * ss))

    txt_layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(txt_layer)
    d.text((text_x, mid_y), word, font=font, fill=WARM_WHITE + (255,), anchor="lm")

    if tagline:
        sub_font = ImageFont.truetype(str(FONT_PATH), int(round(28 * ss)))
        d.text((w / 2, mid_y + 92 * ss), tagline, font=sub_font, fill=WARM_WHITE + (185,), anchor="mm")

    img.alpha_composite(txt_layer)
    img.resize((w_out, h_out), Image.Resampling.LANCZOS).convert("RGB").save(out_path)
    print(f"Wrote {out_path}")


if __name__ == "__main__":
    render_icon()
    render_scene(480, 270, 62, 0.455, BANNER_OUT)
    render_scene(1280, 640, 128, 0.42, SOCIAL_OUT, "An Android TV home screen you might leave on just for the pictures.")
