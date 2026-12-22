#!/usr/bin/env python3
"""
Derive every LeakCode brand asset from the two supplied images.

Put the originals here first:

    branding/source/logo.png     the "L with Santa hat" letter mark
    branding/source/banner.png   the full "LeakCode" wordmark on black

Then run from the repo root:

    python3 branding/make_assets.py

Outputs (relative to repo root):
    app/src/main/res/mipmap-{m,h,xh,xxh,xxxh}dpi/ic_launcher.png
    app/src/main/res/mipmap-{m,h,xh,xxh,xxxh}dpi/ic_launcher_round.png
    app/src/main/res/mipmap-{m,h,xh,xxh,xxxh}dpi/ic_launcher_fg.png   adaptive foreground
    app/src/main/res/drawable-nodpi/splash_logo.png
    branding/out/play_icon_512.png
    branding/out/feature_graphic_1024x500.png
    branding/out/splash_logo.png
    branding/out/notification_icon.png

Requires Pillow. The adaptive-icon XML in res/mipmap-anydpi-v26 points at the
generated foreground (Android 8+ ignores the legacy raster mipmaps), so the
supplied logo is what actually shows on the launcher.
"""

from __future__ import annotations

import sys
from pathlib import Path

try:
    from PIL import Image, ImageDraw
except ImportError:  # pragma: no cover
    sys.exit("Pillow is required:  pip install pillow")

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "branding" / "source"
OUT = ROOT / "branding" / "out"
RES = ROOT / "app" / "src" / "main" / "res"

BRAND_BLACK = (0, 0, 0, 255)
DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
ADAPTIVE_DENSITIES = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}


def load_logo() -> Image.Image:
    path = SRC / "logo.png"
    if not path.exists():
        sys.exit(f"missing {path}\nsee branding/README.md")
    im = Image.open(path).convert("RGBA")

    # If the source is an opaque white field, key the white out.
    alpha = im.getchannel("A")
    if alpha.getextrema()[0] == 255:
        px = im.load()
        w, h = im.size
        for y in range(h):
            for x in range(w):
                r, g, b, _ = px[x, y]
                if r > 244 and g > 244 and b > 244:
                    px[x, y] = (r, g, b, 0)

    # Transparent pixels in the supplied PNG carry grey JPEG-ish RGB. Zero it
    # so downscaling cannot bleed a grey halo around the red L and white hat.
    r, g, b, a = im.split()
    clear = a.point(lambda v: 255 if v == 0 else 0)
    black = Image.new("L", im.size, 0)
    im = Image.merge("RGBA", (
        Image.composite(black, r, clear),
        Image.composite(black, g, clear),
        Image.composite(black, b, clear),
        a,
    ))

    bbox = im.getbbox()
    if bbox is None:
        sys.exit("logo.png is empty after keying the background")
    return im.crop(bbox)


def square(im: Image.Image, size: int, pad_ratio: float = 0.10,
           background: tuple[int, int, int, int] | None = None) -> Image.Image:
    """Fit im inside a size x size canvas, centred, with padding."""
    inner = int(size * (1 - 2 * pad_ratio))
    w, h = im.size
    scale = min(inner / w, inner / h)
    resized = im.resize((max(1, int(w * scale)), max(1, int(h * scale))), Image.LANCZOS)
    canvas = Image.new("RGBA", (size, size), background or (0, 0, 0, 0))
    canvas.alpha_composite(resized, ((size - resized.width) // 2, (size - resized.height) // 2))
    return canvas


def circular(im: Image.Image) -> Image.Image:
    mask = Image.new("L", im.size, 0)
    ImageDraw.Draw(mask).ellipse((0, 0, im.width - 1, im.height - 1), fill=255)
    out = Image.new("RGBA", im.size, (0, 0, 0, 0))
    out.paste(im, (0, 0), mask)
    return out


def make_mipmaps(logo: Image.Image) -> None:
    for density, size in DENSITIES.items():
        folder = RES / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        icon = square(logo, size, pad_ratio=0.12, background=BRAND_BLACK)
        icon.save(folder / "ic_launcher.png")
        circular(icon).save(folder / "ic_launcher_round.png")
        print(f"  {folder.relative_to(ROOT)}/ic_launcher.png  ({size}px)")


def make_adaptive_foreground(logo: Image.Image) -> None:
    # 108dp layer; keep the mark inside the 66dp safe circle used by launchers.
    for density, size in ADAPTIVE_DENSITIES.items():
        folder = RES / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        square(logo, size, pad_ratio=0.19).save(folder / "ic_launcher_fg.png")
        print(f"  {folder.relative_to(ROOT)}/ic_launcher_fg.png  ({size}px)")


def make_play_icon(logo: Image.Image) -> None:
    icon = square(logo, 512, pad_ratio=0.14, background=BRAND_BLACK)
    icon.save(OUT / "play_icon_512.png")
    print("  branding/out/play_icon_512.png  (512px)")


def make_feature_graphic() -> None:
    path = SRC / "banner.png"
    if not path.exists():
        print("  skipping feature graphic: branding/source/banner.png missing")
        return
    im = Image.open(path).convert("RGBA")
    # Cover-crop to 1024x500 around the centre, on a black field.
    target_w, target_h = 1024, 500
    scale = max(target_w / im.width, target_h / im.height)
    resized = im.resize((int(im.width * scale + 0.5), int(im.height * scale + 0.5)), Image.LANCZOS)
    left = (resized.width - target_w) // 2
    top = (resized.height - target_h) // 2
    crop = resized.crop((left, top, left + target_w, top + target_h))
    canvas = Image.new("RGBA", (target_w, target_h), BRAND_BLACK)
    canvas.alpha_composite(crop)
    canvas.convert("RGB").save(OUT / "feature_graphic_1024x500.png")
    print("  branding/out/feature_graphic_1024x500.png")
    folder = RES / "drawable-nodpi"
    folder.mkdir(parents=True, exist_ok=True)
    resized.convert("RGB").save(folder / "banner.png")
    print("  app/src/main/res/drawable-nodpi/banner.png")


def make_splash(logo: Image.Image) -> None:
    splash = square(logo, 512, pad_ratio=0.18)
    splash.save(OUT / "splash_logo.png")
    folder = RES / "drawable-nodpi"
    folder.mkdir(parents=True, exist_ok=True)
    splash.save(folder / "splash_logo.png")
    print("  branding/out/splash_logo.png  (512px, transparent)")
    print("  app/src/main/res/drawable-nodpi/splash_logo.png")


def make_notification(logo: Image.Image) -> None:
    # Flat white silhouette from the alpha channel; the L stays readable at 24dp.
    alpha = logo.getchannel("A")
    white = Image.new("RGBA", logo.size, (255, 255, 255, 0))
    white.putalpha(alpha)
    icon = square(white, 96, pad_ratio=0.08)
    icon.save(OUT / "notification_icon.png")
    print("  branding/out/notification_icon.png  (96px)")
    folder = RES / "drawable-nodpi"
    folder.mkdir(parents=True, exist_ok=True)
    icon.save(folder / "notification_icon.png")
    print("  app/src/main/res/drawable-nodpi/notification_icon.png")


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    logo = load_logo()
    print("logo:", logo.size)
    make_mipmaps(logo)
    make_adaptive_foreground(logo)
    make_play_icon(logo)
    make_splash(logo)
    make_notification(logo)
    make_feature_graphic()
    print("done.")


if __name__ == "__main__":
    main()
