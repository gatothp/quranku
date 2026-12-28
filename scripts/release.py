"""
release.py
Prepares a Quranku release: detects the current version, lets you pick the next
one, helps you write the release notes, applies the version bump, and builds the
release bundle.

This script does NOT touch git (no commit/tag) and does NOT upload to Play —
both are done manually, by design.

Flow:
  1. Reads the current versionCode/versionName straight out of app/build.gradle.kts.
  2. Suggests the next versionName (patch bump) and versionCode (+1); you can type
     a different versionName (e.g. for a minor/major bump).
  3. Shows commits since the last `vX.Y.Z` git tag as raw material (read-only —
     this script never commits or tags anything), then opens your $EDITOR
     (falls back to notepad/nano, then plain console input) once per store locale
     (en-US, id-ID) so you can write the release notes.
  4. On confirmation: updates build.gradle.kts, prepends a CHANGELOG.md entry, and
     writes each locale's notes to release_notes/<locale>.txt for easy copy-paste
     into the Play Console release form.
  5. On confirmation: runs `gradlew :app:bundleRelease` and prints the .aab path.

After that: commit/tag the version bump yourself, and upload the .aab to Play
Console manually (pasting the release_notes/*.txt content per locale).

Usage:
  python scripts/release.py
"""
import datetime as dt
import os
import platform
import re
import subprocess
import sys
import tempfile
from pathlib import Path

SCRIPT_DIR = Path(__file__).resolve().parent
PROJECT_ROOT = SCRIPT_DIR.parent
GRADLE_FILE = PROJECT_ROOT / "app" / "build.gradle.kts"
CHANGELOG_FILE = PROJECT_ROOT / "CHANGELOG.md"
NOTES_DIR = PROJECT_ROOT / "release_notes"
AAB_FILE = PROJECT_ROOT / "app" / "build" / "outputs" / "bundle" / "release" / "app-release.aab"

LOCALES = (("en-US", "English"), ("id-ID", "Indonesian"))
PLAY_NOTE_CHAR_LIMIT = 500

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


def edit_text(initial_text):
    """Opens $EDITOR (or a platform default) pre-filled with initial_text.
    Falls back to plain console input if no editor is available or the file
    came back unchanged/empty."""
    editor = os.environ.get("EDITOR") or ("notepad" if platform.system() == "Windows" else "nano")
    text = None
    try:
        with tempfile.NamedTemporaryFile(mode="w", suffix=".txt", delete=False, encoding="utf-8") as f:
            f.write(initial_text)
            tmp_path = f.name
        subprocess.call([editor, tmp_path])
        with open(tmp_path, "r", encoding="utf-8") as f:
            text = f.read().strip()
        os.unlink(tmp_path)
    except OSError:
        text = None

    if text and text != initial_text.strip():
        return text

    print(f"(Editor '{editor}' unavailable or returned nothing — type the notes directly.)")
    print("One item per line. Finish with a single '.' on its own line.")
    lines = []
    while True:
        try:
            line = input()
        except EOFError:
            break
        if line.strip() == ".":
            break
        lines.append(line)
    return "\n".join(lines).strip()


# ── Git — read-only. This script never commits or tags anything. ──────────

def last_release_tag():
    result = subprocess.run(["git", "describe", "--tags", "--match", "v*", "--abbrev=0"],
                             cwd=PROJECT_ROOT, text=True, capture_output=True)
    return result.stdout.strip() if result.returncode == 0 else None


def commits_since(tag, limit=20):
    args = ["log", "--oneline"]
    args += [f"{tag}..HEAD"] if tag else ["-n", str(limit)]
    result = subprocess.run(["git", *args], cwd=PROJECT_ROOT, text=True, capture_output=True)
    return result.stdout.strip()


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


# ── CHANGELOG.md + per-locale note files ───────────────────────────────────

def update_changelog(version_name, notes_by_locale):
    date_str = dt.date.today().isoformat()
    lines = [f"## {version_name} — {date_str}", ""]
    for locale, text in notes_by_locale.items():
        lines.append(f"**{locale}**")
        lines.extend(f"- {line.strip()}" for line in text.splitlines() if line.strip())
        lines.append("")
    new_section = "\n".join(lines).rstrip("\n") + "\n"

    if CHANGELOG_FILE.exists():
        existing = CHANGELOG_FILE.read_text(encoding="utf-8")
        rest = existing[len("# Changelog"):].lstrip("\n") if existing.startswith("# Changelog") else existing
    else:
        rest = ""

    CHANGELOG_FILE.write_text(f"# Changelog\n\n{new_section}\n{rest}".rstrip() + "\n", encoding="utf-8")


def write_note_files(notes_by_locale):
    """Writes each locale's notes to release_notes/<locale>.txt so they're easy to
    copy-paste into the Play Console release form during the manual upload."""
    NOTES_DIR.mkdir(exist_ok=True)
    paths = []
    for locale, text in notes_by_locale.items():
        path = NOTES_DIR / f"{locale}.txt"
        path.write_text(text + "\n", encoding="utf-8")
        paths.append(path)
    return paths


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

    tag = last_release_tag()
    print("\nCommits since last release:" if tag else "\nRecent commits (no previous release tag found):")
    print(commits_since(tag) or "(none)")

    notes_by_locale = {}
    for locale, label in LOCALES:
        print(f"\n--- Release notes: {label} ({locale}) ---")
        draft = f"<write {label} release notes here — one item per line, max {PLAY_NOTE_CHAR_LIMIT} chars>\n"
        text = edit_text(draft)
        while len(text) > PLAY_NOTE_CHAR_LIMIT:
            print(f"Too long for Play ({len(text)}/{PLAY_NOTE_CHAR_LIMIT} chars) — edit again.")
            text = edit_text(text)
        notes_by_locale[locale] = text

    print("\n=== Summary ===")
    print(f"{version_name} (vc {version_code})  ->  {new_version_name} (vc {new_version_code})")
    for locale, text in notes_by_locale.items():
        print(f"\n[{locale}]\n{text}")

    if not confirm("\nWrite this version bump, CHANGELOG.md entry, and release_notes/*.txt?", default=False):
        print("Aborted — no files changed.")
        return

    write_build_config(new_version_code, new_version_name)
    update_changelog(new_version_name, notes_by_locale)
    note_paths = write_note_files(notes_by_locale)
    print(f"\nUpdated {GRADLE_FILE.relative_to(PROJECT_ROOT)} and {CHANGELOG_FILE.relative_to(PROJECT_ROOT)}.")
    for p in note_paths:
        print(f"Wrote {p.relative_to(PROJECT_ROOT)} (paste into Play Console manually).")
    print(f"\nNothing was committed. When you're happy with it:\n"
          f'  git commit -am "Release v{new_version_name}"\n'
          f"  git tag v{new_version_name}")

    if not confirm("\nBuild the release bundle now (gradlew :app:bundleRelease)?", default=True):
        print("Skipping build. Run `gradlew :app:bundleRelease` yourself when ready.")
        return
    aab_path = build_release_bundle()
    size_mb = aab_path.stat().st_size / 1_000_000
    print(f"\nBundle ready: {aab_path} ({size_mb:.1f} MB)")
    print("Upload it to Play Console manually — use the release_notes/*.txt text for each locale.")


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        print("\nInterrupted — no further steps taken.")
        sys.exit(1)
