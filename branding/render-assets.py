#!/usr/bin/env python3
"""Renders Lumiere TV brand assets (icon.png, banner.png, social-preview.png) cross-platform using Pillow."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
FONT_PATH = ROOT / "launcher/assets/manrope.ttf"
ICON_OUT = ROOT / "launcher/res/drawable-xxhdpi/icon.png"
BANNER_OUT = ROOT / "launcher/res/drawable-xxhdpi/banner.png"
SOCIAL_OUT = ROOT / "branding/social-preview.png"


def lerp_color(c1, c2, t):
    return tuple(int(c1[i] + (c2[i] - c1[i]) * t) for i in range(3)) + (255,)


def radial_bg(w, h, top_col, bot_col, glow_col=None, glow_center=(0.5, 0.72), glow_radius=0.65):
    img = Image.new("RGBA", (w, h))
    px = img.load()
    gx, gy = w * glow_center[0], h * glow_center[1]
    gr = max(w, h) * glow_radius
    for y in range(h):
        base = lerp_color(top_col, bot_col, y / max(1, h - 1))
        for x in range(w):
            if glow_col is None:
                px[x, y] = base
            else:
                d = ((x - gx) ** 2 + (y - gy) ** 2) ** 0.5 / gr
                if d < 1.0:
                    a = (1.0 - d) ** 2 * 0.42
                    px[x, y] = tuple(int(base[i] * (1 - a) + glow_col[i] * a) for i in range(3)) + (255,)
                else:
                    px[x, y] = base
    return img


def star_points(cx, cy, rx, ry, steps=24):
    # Quadratic Bezier 4-point star matching branding/lumiere-mark.svg
    # Control point at 14% of radius
    ctrl_x, ctrl_y = rx * 0.14 / 0.76, ry * 0.14
    corners = [
        ((0, -ry), (ctrl_x, -ctrl_y), (rx, 0)),
        ((rx, 0), (ctrl_x, ctrl_y), (0, ry)),
        ((0, ry), (-ctrl_x, ctrl_y), (-rx, 0)),
        ((-rx, 0), (-ctrl_x, -ctrl_y), (0, -ry)),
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


def draw_star_with_halo(img, cx, cy, rx, ry, star_col, halo_col):
    overlay = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(overlay)
    for r_scale, alpha in [(2.2, 18), (1.6, 28), (1.2, 42)]:
        d.ellipse(
            [cx - ry * r_scale, cy - ry * r_scale, cx + ry * r_scale, cy + ry * r_scale],
            fill=halo_col + (alpha,),
        )
    img.alpha_composite(overlay)
    d2 = ImageDraw.Draw(img)
    d2.polygon(star_points(cx, cy, rx, ry), fill=star_col + (255,))


def render_icon():
    w, h = 144, 144
    img = radial_bg(w, h, (0x17, 0x1D, 0x33), (0x0C, 0x10, 0x20), (0xA5, 0x6B, 0x3C), (0.5, 0.85), 0.75)
    draw_star_with_halo(img, w / 2, h / 2, 34, 45, (0xF8, 0xED, 0xDC), (0xE8, 0xB4, 0x7B))
    img.save(ICON_OUT)
    print(f"Wrote {ICON_OUT}")


def render_banner():
    w, h = 480, 270
    img = radial_bg(w, h, (0x11, 0x17, 0x2A), (0x0A, 0x0F, 0x1D), (0xB7, 0x7A, 0x42), (0.5, 0.92), 0.7)
    draw_star_with_halo(img, 128, h / 2, 26, 35, (0xE8, 0xB4, 0x7B), (0xE8, 0xB4, 0x7B))
    d = ImageDraw.Draw(img)
    font = ImageFont.truetype(str(FONT_PATH), 46)
    d.text((186, h / 2), "Lumiere TV", font=font, fill=(0xF8, 0xED, 0xDC, 255), anchor="lm")
    # Thin horizon arc along bottom
    d.arc([-w * 0.25, h - 22, w * 1.25, h + 180], start=195, end=345, fill=(0xD5, 0xAB, 0x77, 140), width=2)
    img.save(BANNER_OUT)
    print(f"Wrote {BANNER_OUT}")


def render_social():
    w, h = 1280, 640
    img = radial_bg(w, h, (0x11, 0x17, 0x2A), (0x0A, 0x0F, 0x1D), (0xB7, 0x7A, 0x42), (0.5, 0.92), 0.68)
    draw_star_with_halo(img, w / 2, 225, 52, 70, (0xE8, 0xB4, 0x7B), (0xE8, 0xB4, 0x7B))
    d = ImageDraw.Draw(img)
    title_font = ImageFont.truetype(str(FONT_PATH), 88)
    sub_font = ImageFont.truetype(str(FONT_PATH), 30)
    d.text((w / 2, 365), "Lumiere TV", font=title_font, fill=(0xF8, 0xED, 0xDC, 255), anchor="mm")
    d.text(
        (w / 2, 438),
        "An Android TV home screen you might leave on just for the pictures.",
        font=sub_font,
        fill=(0xD5, 0xAB, 0x77, 230),
        anchor="mm",
    )
    d.arc([-w * 0.2, h - 42, w * 1.2, h + 320], start=195, end=345, fill=(0xD5, 0xAB, 0x77, 140), width=3)
    img.save(SOCIAL_OUT)
    print(f"Wrote {SOCIAL_OUT}")


if __name__ == "__main__":
    render_icon()
    render_banner()
    render_social()
