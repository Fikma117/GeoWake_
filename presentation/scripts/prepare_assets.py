from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
SHOTS = ROOT / "shots"
ASSETS = ROOT / "assets"
ASSETS.mkdir(exist_ok=True)

ACCENT = (180, 245, 49)


def round_screenshot(src: Path, dst: Path, radius: int = 54) -> None:
    im = Image.open(src).convert("RGBA")
    w, h = im.size
    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, w - 1, h - 1), radius=radius, fill=255)
    im.putalpha(mask)
    draw = ImageDraw.Draw(im)
    draw.rounded_rectangle(
        (1, 1, w - 2, h - 2), radius=radius, outline=(42, 47, 54, 255), width=3
    )
    im.save(dst)


def extract_icon() -> None:
    im = Image.open(SHOTS / "splash.png").convert("RGB")
    px = im.load()
    w, h = im.size
    xs, ys = [], []
    for y in range(h):
        for x in range(w):
            r, g, b = px[x, y]
            if g > 190 and r > 120 and b < 120:
                xs.append(x)
                ys.append(y)
    if not xs:
        raise SystemExit("no lime pixels in splash")
    x1, x2 = min(xs), max(xs)
    y1, y2 = min(ys), max(ys)
    cx, cy = (x1 + x2) // 2, (y1 + y2) // 2
    side = int(max(x2 - x1, y2 - y1) * 1.9)
    box = (cx - side // 2, cy - side // 2, cx + side // 2, cy + side // 2)
    icon = im.crop(box).resize((900, 900), Image.LANCZOS)
    icon.save(ASSETS / "icon.png")
    print("icon bbox", (x1, y1, x2, y2), "crop", box)


for name in (
    "list",
    "editor_uni_top",
    "editor_uni_mid",
    "editor_uni_bottom",
    "templates",
    "ringing",
    "map_picker",
):
    round_screenshot(SHOTS / f"{name}.png", ASSETS / f"{name}.png")

extract_icon()
print("assets ready:", sorted(p.name for p in ASSETS.iterdir()))
