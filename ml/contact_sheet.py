"""Writes screenshots/README.md: a contact sheet of the Roborazzi screenshots (screen × language × font scale)."""
import pathlib, collections
d = pathlib.Path(__file__).resolve().parent.parent / "screenshots"
shots = collections.OrderedDict()
for p in sorted(d.glob("*.png")):
    screen, lang, scale = p.stem.rsplit("_", 2)
    shots.setdefault(screen, {})[(lang, scale)] = p.name
cols = [(l, s) for l in ("en", "ta", "hi") for s in ("1.0", "1.3")]
names = {"en": "English", "ta": "Tamil", "hi": "Hindi"}
out = ["# Screenshots", "",
       "Rendered on the JVM with Robolectric native graphics and Roborazzi (`ScreenshotTest`), 393×851 dp "
       "(result screens 393×1500 dp), at font scale 1.0 and 1.3. Regenerate with `./gradlew testDebugUnitTest "
       "--tests '*ScreenshotTest*'` then `.venv/Scripts/python -I ml/contact_sheet.py`.",
       "These are not phone screenshots. On a test machine the phone is not calibrated, so Start screening is greyed out.", "",
       "| Screen | " + " | ".join(f"{names[l]} {s}" for l, s in cols) + " |",
       "|---|" + "---|" * len(cols)]
for screen, m in shots.items():
    cells = [f'<img src="{m[c]}" width="110">' if c in m else "" for c in cols]
    out.append(f"| {screen} | " + " | ".join(cells) + " |")
(d / "README.md").write_text("\n".join(out) + "\n", encoding="utf-8")
print(len(shots), "screens")
