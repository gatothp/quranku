"""
release.py
Prepares a Quranku release: detects the current version, lets you pick the next
one, applies the version bump, and builds the release bundle.

This script does NOT touch git (no commit/tag), does NOT write release notes,
and does NOT upload to Play — all of that is done manually, by design.

Flow:
  1. Reads the current versionCode/versionName straight out of app/build.gradle.kts.
  2. Suggests the next versionName (patch bump) and versionCode (+1); you can type
     a different versionName (e.g. for a minor/major bump).
  3. On confirmation: updates build.gradle.kts.
  4. On confirmation: runs `gradlew :app:bundleRelease` and prints the .aab path.

After that: commit/tag the version bump yourself, write the release notes
yourself, and upload the .aab to Play Console manually.

Usage:
  python scripts/release.py
"""
import platform
import re
import subprocess
import sys
from pathlib import Path

SCRIPT_DIR = Path(__file__).resolve().parent
PROJECT_ROOT = SCRIPT_DIR.parent
GRADLE_FILE = PROJECT_ROOT / "app" / "build.gradle.kts"
AAB_FILE = PROJECT_ROOT / "app" / "build" / "outputs" / "bundle" / "release" / "app-release.aab"

VERSION_CODE_RE = re.compile(r"versionCode\s*=\s*(\d+)")
VERSION_NAME_RE = re.compile(r'versionName\s*=\s*"([^"]+)"')
APPLICATION_ID_RE = re.compile(r'applicationId\s*=\s*"([^"]+)"')


# ── Small helpers ──────────────────────────────────────────────────────────

def confirm(prompt, default=False):
    suffix = " [Y/n]: " if default else " [y/N]: "
    ans = input(prompt + suffix).strip().lower()
    if not ans:
        return default
    return ans in ("y", "yes")


# ── build.gradle.kts ─────────────────────────────────────────────────────

def read_build_config():
    text = GRADLE_FILE.read_text(encoding="utf-8")
    vc = VERSION_CODE_RE.search(text)
    vn = VERSION_NAME_RE.search(text)
    aid = APPLICATION_ID_RE.search(text)
    if not (vc and vn and aid):
        raise SystemExit(f"Could not find versionCode/versionName/applicationId in {GRADLE_FILE}")
    return int(vc.group(1)), vn.group(1), aid.group(1)


def write_build_config(version_code, version_name):
    text = GRADLE_FILE.read_text(encoding="utf-8")
    text, n1 = VERSION_CODE_RE.subn(f"versionCode = {version_code}", text, count=1)
    text, n2 = VERSION_NAME_RE.subn(f'versionName = "{version_name}"', text, count=1)
    if n1 != 1 or n2 != 1:
        raise SystemExit("Failed to update versionCode/versionName — unexpected build.gradle.kts format.")
    GRADLE_FILE.write_text(text, encoding="utf-8")


def suggest_next_version_name(current):
    parts = current.split(".")
    if len(parts) == 3 and all(p.isdigit() for p in parts):
        major, minor, patch = parts
        return f"{major}.{minor}.{int(patch) + 1}"
    return current  # unrecognized format — let the user type the next one


# ── Build ────────────────────────────────────────────────────────────────

def build_release_bundle():
    print("\nBuilding release bundle (gradlew :app:bundleRelease)...")
    if platform.system() == "Windows":
        cmd = [str(PROJECT_ROOT / "gradlew.bat"), ":app:bundleRelease"]
        shell = True
    else:
        cmd = [str(PROJECT_ROOT / "gradlew"), ":app:bundleRelease"]
        shell = False
    result = subprocess.run(cmd, cwd=PROJECT_ROOT, shell=shell)
    if result.returncode != 0:
        raise SystemExit("Gradle build failed.")
    if not AAB_FILE.exists():
        raise SystemExit(f"Expected bundle not found at {AAB_FILE}")
    return AAB_FILE


# ── Main flow ────────────────────────────────────────────────────────────

def main():
    version_code, version_name, package_name = read_build_config()
    print(f"Current version: {version_name} (versionCode {version_code})")
    print(f"Package: {package_name}")

    suggested_name = suggest_next_version_name(version_name)
    new_version_name = input(f"Next versionName [{suggested_name}]: ").strip() or suggested_name
    new_version_code = version_code + 1
    print(f"New versionCode: {new_version_code} (always +1 — required by Play)")

    print(f"\n{version_name} (vc {version_code})  ->  {new_version_name} (vc {new_version_code})")

    if not confirm("\nWrite this version bump to build.gradle.kts?", default=False):
        print("Aborted — no files changed.")
        return

    write_build_config(new_version_code, new_version_name)
    print(f"\nUpdated {GRADLE_FILE.relative_to(PROJECT_ROOT)}.")
    print(f"\nNothing was committed. When you're happy with it:\n"
          f'  git commit -am "Release v{new_version_name}"\n'
          f"  git tag v{new_version_name}")

    if not confirm("\nBuild the release bundle now (gradlew :app:bundleRelease)?", default=True):
        print("Skipping build. Run `gradlew :app:bundleRelease` yourself when ready.")
        return
    aab_path = build_release_bundle()
    size_mb = aab_path.stat().st_size / 1_000_000
    print(f"\nBundle ready: {aab_path} ({size_mb:.1f} MB)")
    print("Write your release notes and upload the bundle to Play Console manually.")


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        print("\nInterrupted — no further steps taken.")
        sys.exit(1)
