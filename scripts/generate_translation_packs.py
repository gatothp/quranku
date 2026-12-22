"""
generate_translation_packs.py

Generates a separate SQLite database for each translation language and places it
in the corresponding Play Asset Delivery pack module.

Outputs:
  translation_id/src/main/assets/translations.db  — Indonesian (Kemenag)
  translation_en/src/main/assets/translations.db  — English (Yusuf Ali)

Schema (same as the main translations.db so TranslationRepositoryImpl works unchanged):
  translations(surat, ayat, language, text)
  surah_names(surat, language, name)

Run with:  python scripts/generate_translation_packs.py
Requires:  pip install openpyxl
"""

import os
import re
import sqlite3
import openpyxl

SCRIPT_DIR   = os.path.dirname(os.path.abspath(__file__))
PROJECT_ROOT = os.path.dirname(SCRIPT_DIR)

XLSX_PATH        = os.path.join(PROJECT_ROOT, "files", "quran.xlsx")
KEMENAG_DIR      = os.path.join(PROJECT_ROOT, "files", "terjemahan", "kemenag")
YUSUF_ALI_DIR    = os.path.join(PROJECT_ROOT, "files", "terjemahan", "EN_yusuf_ali")

OUT_ID = os.path.join(PROJECT_ROOT, "translation_id", "src", "main", "assets", "translation_id.db")
OUT_EN = os.path.join(PROJECT_ROOT, "translation_en", "src", "main", "assets", "translation_en.db")


# ── Helpers ────────────────────────────────────────────────────────────────────

def create_db(path: str) -> sqlite3.Connection:
    os.makedirs(os.path.dirname(path), exist_ok=True)
    if os.path.exists(path):
        os.remove(path)
    conn = sqlite3.connect(path)
    cur = conn.cursor()
    cur.execute("""
        CREATE TABLE surah_names (
            surat    INTEGER NOT NULL,
            language TEXT    NOT NULL,
            name     TEXT    NOT NULL,
            PRIMARY KEY (surat, language)
        )
    """)
    cur.execute("""
        CREATE TABLE translations (
            surat    INTEGER NOT NULL,
            ayat     INTEGER NOT NULL,
            language TEXT    NOT NULL,
            text     TEXT    NOT NULL,
            PRIMARY KEY (surat, ayat, language)
        )
    """)
    cur.execute("CREATE INDEX idx_tl ON translations(language)")
    return conn


def parse_yusuf_ali(filepath: str):
    """Parses '{ayat}. {text}' lines. Returns list of (ayat, text)."""
    entries = []
    with open(filepath, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            m = re.match(r"^(\d+)\.\s*(.+)$", line)
            if m:
                entries.append((int(m.group(1)), m.group(2).strip()))
    return entries


def load_surah_names_id() -> dict:
    """Reads Indonesian surah names from quran.xlsx 'Ayah' sheet."""
    names = {}
    wb = openpyxl.load_workbook(XLSX_PATH, read_only=True, data_only=True)
    if "Ayah" in wb.sheetnames:
        for row in wb["Ayah"].iter_rows(min_row=2, values_only=True):
            if len(row) < 2 or row[0] is None or row[1] is None:
                continue
            surat = int(row[0])
            if 1 <= surat <= 114:
                names[surat] = str(row[1]).strip()
    wb.close()
    # Fallback: name.txt files
    for surat in range(1, 115):
        if surat not in names:
            p = os.path.join(KEMENAG_DIR, str(surat), "name.txt")
            if os.path.exists(p):
                names[surat] = open(p, encoding="utf-8").read().strip()
    return names


# ── Indonesian pack ────────────────────────────────────────────────────────────

def build_id():
    print("Building Indonesian pack → translation_id/src/main/assets/translations.db")
    conn = create_db(OUT_ID)
    cur  = conn.cursor()

    names = load_surah_names_id()
    for surat, name in sorted(names.items()):
        cur.execute(
            "INSERT INTO surah_names VALUES (?, ?, ?)",
            (surat, "id", name)
        )
    print(f"  surah_names: {len(names)} rows")

    count = 0
    for surat in range(1, 115):
        surat_dir = os.path.join(KEMENAG_DIR, str(surat))
        if not os.path.isdir(surat_dir):
            continue
        for fname in os.listdir(surat_dir):
            if not fname.endswith(".txt") or fname == "name.txt":
                continue
            try:
                ayat = int(fname[:-4])
            except ValueError:
                continue
            text = open(os.path.join(surat_dir, fname), encoding="utf-8").read().strip()
            if text:
                cur.execute(
                    "INSERT INTO translations VALUES (?, ?, ?, ?)",
                    (surat, ayat, "id", text)
                )
                count += 1

    conn.commit()
    conn.close()
    size_kb = os.path.getsize(OUT_ID) // 1024
    print(f"  translations: {count} rows | {size_kb} KB")


# ── English pack ───────────────────────────────────────────────────────────────

def build_en():
    print("Building English pack → translation_en/src/main/assets/translations.db")
    if not os.path.isdir(YUSUF_ALI_DIR):
        print(f"  ERROR: source directory not found: {YUSUF_ALI_DIR}")
        return

    conn = create_db(OUT_EN)
    cur  = conn.cursor()

    # surah_names: include transliterated names for consistency
    # (uses same names as the index; no English names file available, so we insert empty)
    # The app only reads surah_names with language='id', so this table can be empty here.

    count = 0
    for surat in range(1, 115):
        fpath = os.path.join(YUSUF_ALI_DIR, f"{surat}.txt")
        if not os.path.exists(fpath):
            continue
        for ayat, text in parse_yusuf_ali(fpath):
            cur.execute(
                "INSERT OR IGNORE INTO translations VALUES (?, ?, ?, ?)",
                (surat, ayat, "en", text)
            )
            count += 1

    conn.commit()
    conn.close()
    size_kb = os.path.getsize(OUT_EN) // 1024
    print(f"  translations: {count} rows | {size_kb} KB")


# ── Main ───────────────────────────────────────────────────────────────────────

if __name__ == "__main__":
    build_id()
    build_en()
    print("Done.")
