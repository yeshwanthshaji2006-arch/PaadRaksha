"""Read-only sampling of one ADB target. No screenshots, identifiers or patient data."""
import argparse, hashlib, json, re, shutil, subprocess, time, os
from pathlib import Path

def main():
    p = argparse.ArgumentParser()
    p.add_argument("serial", help="Select a test handset from adb devices")
    p.add_argument("output", type=Path, help="New JSON file outside the repository")
    p.add_argument("--apk", type=Path, help="Optional local candidate for hash comparison")
    args = p.parse_args()
    if args.output.exists() or Path(__file__).resolve().parents[2] in args.output.resolve().parents:
        p.error("Choose a new file outside the repository")
    adb = shutil.which("adb") or str(Path(os.environ.get("LOCALAPPDATA",""))/"Android/Sdk/platform-tools/adb.exe")
    def shell(*cmd):
        return subprocess.check_output([adb,"-s",args.serial,"shell",*cmd],text=True,timeout=25).strip()
    pkg = "in.paadraksha.app"
    path = next(x[8:] for x in shell("pm","path",pkg).splitlines() if x.endswith("/base.apk"))
    actual = shell("sha256sum",path).split()[0].upper()
    expected = hashlib.sha256(args.apk.read_bytes()).hexdigest().upper() if args.apk else json.loads(
        (Path(__file__).parent/"round2/safety-release.json").read_text())["sha256"]
    if expected != actual:
        p.error("Installed package and requested build differ")
    def number(s, pattern):
        match = re.search(pattern,s)
        return int(match[1]) if match else None
    def sample():
        s = shell("dumpsys","battery")
        temp = number(s,r"temperature:\s*(-?\d+)")
        return dict(battery_percent=number(s,r"level:\s*(\d+)"),
                    battery_c=None if temp is None else temp/10,
                    powered=bool(re.search(r"powered: true",s)),
                    pss_kib=number(shell("dumpsys","meminfo",pkg),r"TOTAL PSS:\s*(\d+)"))
    out = dict(model=shell("getprop","ro.product.model"),api=shell("getprop","ro.build.version.sdk"),sha256=actual)
    input("Open Home and press Enter just before starting the visit. ")
    out["before"] = sample()
    print("Start now.")
    start = time.monotonic()
    input("Press Enter immediately after Save and finish returns home. ")
    out["seconds"] = round(time.monotonic()-start,2)
    out["after"] = sample()
    with args.output.open("x",encoding="utf8") as f:
        json.dump(out,f,indent=2)

if __name__ == "__main__":
    main()
