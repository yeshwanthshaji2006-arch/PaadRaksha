"""Local-only test controls. Never train on or count these as clinical examples."""
from pathlib import Path
from PIL import Image, ImageOps, ImageDraw

root = Path("test_photos")
for group in ("healthy", "marked", "synthetic"):
    (root / group).mkdir(parents=True, exist_ok=True)
sources = sorted(p for p in (root / "healthy").iterdir()
                 if p.suffix.lower() in (".png", ".jpg", ".jpeg"))
public = ["Barefeet_Soles.jpg", "Human_foot_sole.jpg", "Left_Sole_of_a_Male_Foot.jpg"]
for i in range(10):
    j = i % 3
    path = sources[i % len(sources)] if sources else root / "web" / public[j]
    with Image.open(path) as src:
        im = ImageOps.exif_transpose(src).convert("RGB")
    x, y = (0.5, 0.5) if sources else [(0.34, 0.42), (0.48, 0.44), (0.42, 0.5)][j]
    x = int((x + (i // 3 - 1) * .024) * im.width)
    y = int((y + (i // 3 - 1) * .045) * im.height)
    r = int(min(im.size) * (.041 + .006 * (i % 4)))
    ImageDraw.Draw(im).ellipse((x-r, y-r, x+r, y+r), fill=(120, 22, 30) if i%2 else (45, 26, 35))
    im.save(root / "synthetic" / f"synthetic-{i:02}.png")
print("10 synthetic overlays on", "personal" if sources else "unlabelled public", "images")

# Fixed development-set pairs selected for sole visibility before scoring.
dev = Path("ml/data/extracted/Nomal")
if dev.exists():
    import shutil
    for group in ("development", "synthetic_dev"):
        (root / group).mkdir(exist_ok=True)
    for k, num in enumerate((33,38,41,43,44,45,47,48,49,51)):
        src = dev / f"Female_normal-{num:03}.jpg"
        shutil.copyfile(src, root / "development" / src.name)
        with Image.open(src) as f:
            im = ImageOps.exif_transpose(f).convert("RGB")
        x, y = int(im.width * .47), int(im.height * .50)
        r = int(min(im.size)*.046)
        ImageDraw.Draw(im).ellipse((x-r,y-r,x+r,y+r),fill=(120,22,30) if k%2 else (45,26,35))
        im.save(root / "synthetic_dev" / f"synthetic-{num:03}.png")

    wounds = Path("ml/data/extracted/wound_main")
    (root / "wound_dev").mkdir(exist_ok=True)
    for src in sorted(wounds.glob("*.jpg"))[:10]:
        shutil.copyfile(src, root / "wound_dev" / src.name)
