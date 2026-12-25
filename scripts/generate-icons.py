#!/usr/bin/env python3
"""Generate every GithubYou icon asset from one deterministic vector-style drawing.

Design: on a midnight-indigo aurora field, two git branches converge on a single
hub marked by an expressive four-point spark — the "you" every branch leads to.

Usage: python3 scripts/generate-icons.py
Requires Pillow + numpy.
"""
from __future__ import annotations

import math
import pathlib

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = pathlib.Path(__file__).resolve().parent.parent

# Supreme sampling factor: shapes are drawn at 4x and downsampled with Lanczos.
SS = 4
MASTER = 1024

# ── palette ────────────────────────────────────────────────────────────────
BG_TOP = (18, 16, 58)
BG_BOTTOM = (43, 20, 102)
GLOW_VIOLET = (124, 77, 255)
GLOW_PINK = (255, 92, 138)
GLOW_CYAN = (34, 211, 238)
GLYPH_WHITE = (248, 250, 255)
SPARK_TOP = (255, 214, 102)
SPARK_MID = (255, 138, 92)
SPARK_BOTTOM = (255, 77, 141)
ADAPTIVE_BG = (20, 17, 60)

# ── glyph geometry on a 1024 grid ──────────────────────────────────────────
HUB = (512.0, 512.0)
ARM_L = (330.0, 300.0)
ARM_R = (694.0, 300.0)
STEM = (512.0, 748.0)
STROKE = 76.0
NODE_R = 58.0
SPARK_R = 152.0


def _bezier(p0, p1, p2, steps=48):
    pts = []
    for i in range(steps + 1):
        t = i / steps
        x = (1 - t) ** 2 * p0[0] + 2 * (1 - t) * t * p1[0] + t ** 2 * p2[0]
        y = (1 - t) ** 2 * p0[1] + 2 * (1 - t) * t * p1[1] + t ** 2 * p2[1]
        pts.append((x, y))
    return pts


def _bezier_arm(start, control, end):
    return _bezier(start, control, end)


def _thick_polyline(draw, pts, width, fill):
    r = width / 2.0
    scaled = [(x * SS, y * SS) for x, y in pts]
    draw.line(scaled, fill=fill, width=int(round(width * SS)), joint="curve")
    for x, y in scaled:
        draw.ellipse([x - r * SS, y - r * SS, x + r * SS, y + r * SS], fill=fill)


def _astroid(cx, cy, radius, steps=240):
    pts = []
    for i in range(steps):
        t = 2 * math.pi * i / steps
        x = cx + radius * (math.cos(t) ** 3)
        y = cy + radius * (math.sin(t) ** 3)
        pts.append((x, y))
    return pts


def _draw_glyph(monochrome: bool) -> Image.Image:
    """Glyph layer (transparent background) at MASTER*SS resolution."""
    size = MASTER * SS
    layer = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(layer)

    white = (*GLYPH_WHITE, 255)
    arm_l = _bezier_arm(ARM_L, (382.0, 470.0), HUB)
    arm_r = _bezier_arm(ARM_R, (642.0, 470.0), HUB)
    stem = [HUB, STEM]

    _thick_polyline(draw, arm_l, STROKE, white)
    _thick_polyline(draw, arm_r, STROKE, white)
    _thick_polyline(draw, stem, STROKE, white)

    for cx, cy in (ARM_L, ARM_R, STEM):
        draw.ellipse(
            [(cx - NODE_R) * SS, (cy - NODE_R) * SS, (cx + NODE_R) * SS, (cy + NODE_R) * SS],
            fill=white,
        )

    spark = _astroid(HUB[0], HUB[1], SPARK_R)
    scaled_spark = [(x * SS, y * SS) for x, y in spark]

    if monochrome:
        draw.polygon(scaled_spark, fill=(255, 255, 255, 255))
        return layer

    # Warm glow under the spark so it reads as the focal point.
    glow = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    ImageDraw.Draw(glow).polygon(scaled_spark, fill=(*SPARK_MID, 170))
    glow = glow.filter(ImageFilter.GaussianBlur(radius=28 * SS))
    layer = Image.alpha_composite(layer, glow)

    # Vertical gradient inside the spark.
    spark_mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(spark_mask).polygon(scaled_spark, fill=255)
    top = HUB[1] - SPARK_R
    bottom = HUB[1] + SPARK_R
    ys = np.arange(size, dtype=np.float32)[:, None]
    t = np.clip((ys / SS - top) / max(1.0, bottom - top), 0.0, 1.0)
    t = t ** 0.9
    mid_t = 0.55
    top_c = np.array(SPARK_TOP, dtype=np.float32)
    mid_c = np.array(SPARK_MID, dtype=np.float32)
    bot_c = np.array(SPARK_BOTTOM, dtype=np.float32)
    lower = np.clip(t / mid_t, 0.0, 1.0)
    upper = np.clip((t - mid_t) / (1.0 - mid_t), 0.0, 1.0)
    rgb = np.where(
        (t <= mid_t)[..., None],
        top_c + (mid_c - top_c) * lower[..., None],
        mid_c + (bot_c - mid_c) * upper[..., None],
    )
    rgb = np.broadcast_to(rgb, (size, size, 3)).astype(np.uint8)
    alpha = np.array(spark_mask, dtype=np.uint8)
    spark_rgba = np.dstack([rgb, alpha])
    layer = Image.alpha_composite(layer, Image.fromarray(spark_rgba, "RGBA"))
    return layer


def _background(master: int = MASTER) -> Image.Image:
    size = master * SS
    y, x = np.mgrid[0:size, 0:size].astype(np.float32)
    u = x / (size - 1)
    v = y / (size - 1)

    t = np.clip(u * 0.42 + v * 0.58, 0.0, 1.0)
    top = np.array(BG_TOP, dtype=np.float32)
    bottom = np.array(BG_BOTTOM, dtype=np.float32)
    img = top[None, None, :] + (bottom - top)[None, None, :] * t[..., None]

    def add_glow(cx, cy, radius, color, strength):
        nonlocal img
        d = np.sqrt((u - cx) ** 2 + (v - cy) ** 2) / radius
        a = np.clip(1.0 - d, 0.0, 1.0) ** 2 * strength
        c = np.array(color, dtype=np.float32)
        img = img * (1.0 - a[..., None]) + c[None, None, :] * a[..., None]

    add_glow(0.16, 0.12, 0.88, GLOW_VIOLET, 0.72)
    add_glow(0.88, 0.20, 0.58, GLOW_PINK, 0.34)
    add_glow(0.84, 0.94, 0.80, GLOW_CYAN, 0.42)
    add_glow(0.10, 0.95, 0.55, (56, 32, 140), 0.55)

    img = np.clip(img, 0, 255).astype(np.uint8)
    return Image.fromarray(img, "RGB").convert("RGBA")


def _squircle_mask(size: int, power: float = 4.6) -> Image.Image:
    y, x = np.mgrid[0:size, 0:size].astype(np.float32)
    nx = (x + 0.5) / size * 2.0 - 1.0
    ny = (y + 0.5) / size * 2.0 - 1.0
    d = np.abs(nx) ** power + np.abs(ny) ** power
    alpha = np.clip((1.0 - d) * (size / 2.0) * 0.9, 0.0, 1.0)
    return Image.fromarray((alpha * 255).astype(np.uint8), "L")


def _circle_mask(size: int) -> Image.Image:
    y, x = np.mgrid[0:size, 0:size].astype(np.float32)
    nx = (x + 0.5) / size * 2.0 - 1.0
    ny = (y + 0.5) / size * 2.0 - 1.0
    d = np.sqrt(nx * nx + ny * ny)
    alpha = np.clip((1.0 - d) * (size / 2.0), 0.0, 1.0)
    return Image.fromarray((alpha * 255).astype(np.uint8), "L")


def render_full(size: int, mask: str | None) -> Image.Image:
    """Background + colored glyph, optionally masked to a squircle/circle, downsampled to size."""
    big = size * SS
    bg = _background().resize((big, big), Image.LANCZOS)
    glyph = _draw_glyph(monochrome=False).resize((big, big), Image.LANCZOS)
    img = Image.alpha_composite(bg, glyph)
    if mask == "squircle":
        img.putalpha(_squircle_mask(big))
    elif mask == "circle":
        img.putalpha(_circle_mask(big))
    elif mask is None:
        img = img.convert("RGB")
    return img.resize((size, size), Image.LANCZOS)


def render_adaptive_foreground(size: int, monochrome: bool) -> Image.Image:
    glyph = _draw_glyph(monochrome=monochrome).resize((size * SS, size * SS), Image.LANCZOS)
    return glyph.resize((size, size), Image.LANCZOS)


def render_notification(size: int) -> Image.Image:
    """White silhouette on a 24dp canvas for Android's status-bar icon (tinted by the system).

    The adaptive-foreground glyph sits inside a generous safe zone, which reads too small at
    24dp, so crop to the glyph's ink box and fit it into ~86% of the canvas instead.
    """
    silhouette = _draw_glyph(monochrome=True)
    glyph = silhouette.crop(silhouette.getbbox())
    content = max(1, round(size * 0.86))
    scale = min(content / glyph.width, content / glyph.height)
    w, h = max(1, round(glyph.width * scale)), max(1, round(glyph.height * scale))
    out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    out.alpha_composite(glyph.resize((w, h), Image.LANCZOS), ((size - w) // 2, (size - h) // 2))
    return out


def save(img: Image.Image, rel: str) -> None:
    path = ROOT / rel
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path)
    print(f"wrote {rel} {img.size}")


def main() -> None:
    densities = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0, "xxhdpi": 3.0, "xxxhdpi": 4.0}

    # Android legacy launcher icons.
    for name, factor in densities.items():
        px = int(48 * factor)
        save(render_full(px, "squircle"), f"androidApp/src/main/res/mipmap-{name}/ic_launcher.png")
        save(render_full(px, "circle"), f"androidApp/src/main/res/mipmap-{name}/ic_launcher_round.png")

    # Android adaptive icon foreground + monochrome (108dp).
    for name, factor in densities.items():
        px = int(108 * factor)
        save(
            render_adaptive_foreground(px, monochrome=False),
            f"androidApp/src/main/res/drawable-{name}/ic_launcher_foreground.png",
        )
        save(
            render_adaptive_foreground(px, monochrome=True),
            f"androidApp/src/main/res/drawable-{name}/ic_launcher_monochrome.png",
        )

    # Android notification small icon (24dp, white silhouette on transparent).
    for name, factor in densities.items():
        save(
            render_notification(int(24 * factor)),
            f"composeApp/src/androidMain/res/drawable-{name}/ic_stat_githubyou.png",
        )

    # iOS: full-bleed square, no alpha, no rounded corners (iOS applies its own mask).
    ios = render_full(1024, None)
    save(ios, "iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/AppIcon-1024.png")

    # In-app + Linux desktop icon.
    save(render_full(512, "squircle"), "composeApp/src/commonMain/composeResources/drawable/app_icon.png")
    save(render_full(512, "squircle"), "composeApp/src/desktopMain/resources/app-icon.png")

    # README / docs assets.
    save(render_full(512, "squircle"), "docs/icon.png")
    # Contact sheet for design review: squircle, circle, and iOS square on neutral dark.
    sheet = Image.new("RGB", (1536, 512), (11, 11, 26))
    sheet.paste(render_full(512, "squircle"), (0, 0), render_full(512, "squircle"))
    sheet.paste(render_full(512, "circle"), (512, 0), render_full(512, "circle"))
    sheet.paste(render_full(512, None), (1024, 0))
    save(sheet, "docs/icon-variants.png")


if __name__ == "__main__":
    main()
