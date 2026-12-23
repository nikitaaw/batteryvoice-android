#!/usr/bin/env python3
"""Иконка BatteryVoice: батарея с уровнем и звуковые волны."""
import sys
from PIL import Image, ImageDraw, ImageFilter

S = 432
K = 4
W = S * K


def lerp(a, b, t):
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))


def main(out):
    img = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    top, bottom = (26, 48, 66), (10, 20, 34)
    bg = Image.new("RGB", (W, W))
    bd = ImageDraw.Draw(bg)
    for y in range(W):
        bd.line([(0, y), (W, y)], fill=lerp(top, bottom, y / (W - 1)))
    mask = Image.new("L", (W, W), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, W - 1, W - 1], radius=96 * K, fill=255)
    img.paste(bg, (0, 0), mask)

    # мягкое свечение позади батареи
    glow = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    ImageDraw.Draw(glow).ellipse([54 * K, 104 * K, 378 * K, 356 * K],
                                 fill=(70, 220, 170, 70))
    img.alpha_composite(glow.filter(ImageFilter.GaussianBlur(24 * K)))

    green = (92, 226, 168)
    green_dark = (42, 148, 116)
    pale = (236, 250, 244)

    # корпус батареи
    bx1, by1, bx2, by2 = 96 * K, 140 * K, 292 * K, 304 * K
    d.rounded_rectangle([bx1, by1, bx2, by2], radius=30 * K,
                        outline=pale, width=15 * K)
    # клемма
    d.rounded_rectangle([292 * K, 190 * K, 320 * K, 254 * K], radius=12 * K, fill=pale)

    # заполнение (примерно 70%)
    d.rounded_rectangle([120 * K, 164 * K, 230 * K, 280 * K], radius=14 * K, fill=green_dark)
    d.rounded_rectangle([120 * K, 164 * K, 230 * K, 280 * K], radius=14 * K, fill=green)
    # блик
    d.rounded_rectangle([134 * K, 176 * K, 150 * K, 264 * K], radius=8 * K,
                        fill=(200, 255, 230))

    # звуковые волны справа
    for i, (r, alpha) in enumerate(((44, 220), (74, 170), (104, 120))):
        layer = Image.new("RGBA", (W, W), (0, 0, 0, 0))
        ld = ImageDraw.Draw(layer)
        cx, cy = 200 * K, 222 * K
        bbox = [cx - r * K, cy - r * K, cx + r * K, cy + r * K]
        # правая дуга
        ld.arc(bbox, start=-48, end=48, fill=(150, 245, 205, alpha), width=13 * K)
        img.alpha_composite(layer)

    # маленькая «волна» внутри заполнения (знак голоса)
    d.arc([148 * K, 198 * K, 204 * K, 250 * K], start=-52, end=52,
          fill=(12, 54, 44), width=9 * K)

    img = img.resize((S, S), Image.LANCZOS)
    img.save(out, "PNG", optimize=True)
    print("written", out, img.size)


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "icon.png")
