"""Draws the approved logo (docs/mockups/03-key-pill-logo-a11y.png) as the .exe's icon and the package's images.

Only needed if the logo changes: python packaging/make-icons.py (needs Pillow).
"""
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).parent
ASSETS = ROOT / "Assets"
INK = "#23282d"
GRID = 336  # the logo's own units
SCALE = 4


def draw(size, dark=False):
    big = Image.new("RGBA", (GRID * SCALE, GRID * SCALE))
    pen = ImageDraw.Draw(big)

    def box(x0, y0, x1, y1, radius, fill):
        pen.rounded_rectangle([x0 * SCALE, y0 * SCALE, x1 * SCALE - 1, y1 * SCALE - 1], radius * SCALE, fill)

    if size <= 20:  # tray: a dark outline and bigger marks, readable on a light or dark taskbar
        box(0, 0, 336, 336, 76, "#111416" if dark else INK)
        if not dark:
            box(21, 21, 315, 315, 58, "#6b7480")
        box(42, 34, 294, 258, 46, "#f6f7f8")
        box(202, 61, 270, 129, 34, INK)
        box(76, 188, 180, 226, 19, INK)
    else:
        edge, base, top = ("#000000", "#111416", "#f0f2f3") if dark else ("#b3bac1", "#cdd2d7", "#f6f7f8")
        box(0, 18, 336, 336, 76, edge)
        box(0, 0, 336, 318, 76, base)
        box(30, 24, 306, 270, 56, top)
        box(222, 60, 270, 108, 24, INK)
        box(66, 192, 174, 225, 16, INK)
    return big.resize((size, size), Image.LANCZOS)


def centred(canvas, logo):
    image = Image.new("RGBA", (canvas, canvas))
    image.paste(draw(logo), ((canvas - logo) // 2,) * 2)
    return image


def main():
    ASSETS.mkdir(exist_ok=True)
    sizes = [16, 20, 24, 32, 40, 48, 64, 256]
    icons = [draw(s) for s in sizes]
    icons[-1].save(ROOT.parent / "AFKeyboard/AFKeyboard.ico", sizes=[(s, s) for s in sizes], append_images=icons[:-1])

    for scale in (100, 200):
        for name, canvas, logo in (("Square44x44Logo", 44, 40), ("Square150x150Logo", 150, 72), ("StoreLogo", 50, 46)):
            centred(canvas * scale // 100, logo * scale // 100).save(ASSETS / f"{name}.scale-{scale}.png")
    for s in (16, 24, 32, 48, 256):
        # Windows picks "unplated" on dark surfaces and "lightunplated" on light ones.
        draw(s).save(ASSETS / f"Square44x44Logo.targetsize-{s}.png")
        draw(s, dark=True).save(ASSETS / f"Square44x44Logo.targetsize-{s}_altform-unplated.png")
        draw(s).save(ASSETS / f"Square44x44Logo.targetsize-{s}_altform-lightunplated.png")


main()
