"""Draws the Play Store icon (512x512) and feature graphic (1024x500).

Run from the project folder (needs Pillow and the DejaVu fonts):
    docker run --rm -v "$PWD":/w -w /w ghcr.io/astral-sh/uv:python3.12-bookworm \
      sh -c 'apt-get -qq update && apt-get -qq install -y fonts-dejavu-core >/dev/null && uv run --with pillow store/graphics.py'
"""

from PIL import Image, ImageDraw, ImageFont

BACKGROUND = "#15181B"
ACCENT = "#F2C14E"
TEXT = "#F1F2F3"
MUTED = "#A9AFB6"
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans"

# The launcher icon's marks, in its 108-unit grid: three finder squares
# (outer ring, inner dot) and four modules.
FINDERS = [(33, 33), (60, 33), (33, 60)]
MODULES = [(60, 60), (69, 60), (60, 69), (69, 69)]


def draw_marks(draw: ImageDraw.ImageDraw, x0: float, y0: float, unit: float, background: str) -> None:
    def box(x, y, size, fill):
        draw.rectangle([x0 + x * unit, y0 + y * unit, x0 + (x + size) * unit - 1, y0 + (y + size) * unit - 1], fill=fill)

    for x, y in FINDERS:
        box(x, y, 15, ACCENT)
        box(x + 2.5, y + 2.5, 10, background)
        box(x + 5, y + 5, 5, ACCENT)
    for x, y in MODULES:
        box(x, y, 6, ACCENT)


def icon() -> None:
    size = 512
    img = Image.new("RGB", (size, size), BACKGROUND)
    # Play rounds the corners itself; the marks fill the same share as on the phone.
    draw_marks(ImageDraw.Draw(img), 0, 0, size / 108, BACKGROUND)
    img.save("store/icon-512.png")


def feature_graphic() -> None:
    img = Image.new("RGB", (1024, 500), BACKGROUND)
    draw = ImageDraw.Draw(img)
    unit = 5.2  # marks span 42 units: about 218 px
    draw_marks(draw, 110 - 33 * unit, 250 - 54 * unit, unit, BACKGROUND)
    draw.text((420, 170), "PlainScan", font=ImageFont.truetype(FONT + "-Bold.ttf", 88), fill=TEXT)
    small = ImageFont.truetype(FONT + ".ttf", 34)
    draw.text((424, 290), "QR and barcode scanner", font=small, fill=TEXT)
    draw.text((424, 340), "No internet. No ads. No tracking.", font=small, fill=MUTED)
    img.save("store/feature-graphic.png")


if __name__ == "__main__":
    icon()
    feature_graphic()
