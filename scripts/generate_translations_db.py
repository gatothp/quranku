"""
Generates translations.db from quran.xlsx (sheet 'Ayah') and translation text files.

Output: app/src/main/assets/translations.db

Sources:
  - files/quran.xlsx sheet 'Ayah': Indonesian surah names
  - files/terjemahan/kemenag/: Indonesian (Kemenag) per-ayat translations
  - files/terjemahan/EN_yusuf_ali/: English (Abdullah Yusuf Ali) per-surah translations

Schema:
  surah_names(surat INTEGER, language TEXT, name TEXT, PRIMARY KEY(surat, language))
  translations(surat INTEGER, ayat INTEGER, language TEXT, text TEXT, PRIMARY KEY(surat, ayat, language))
"""

import os
import re
import sqlite3
import openpyxl

# Paths
SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
PROJECT_ROOT = os.path.dirname(SCRIPT_DIR)
XLSX_PATH = os.path.join(PROJECT_ROOT, "files", "quran.xlsx")
TERJEMAHAN_DIR = os.path.join(PROJECT_ROOT, "files", "terjemahan", "kemenag")
EN_YUSUF_ALI_DIR = os.path.join(PROJECT_ROOT, "files", "terjemahan", "EN_yusuf_ali")
DB_OUTPUT = os.path.join(PROJECT_ROOT, "app", "src", "main", "assets", "translations.db")


def parse_en_yusuf_ali(filepath):
    """
    Parses an English translation file where each line is:
      {ayat_number}. {translation text}
    
    Returns a list of (ayat, text) tuples.
    """
    entries = []
    with open(filepath, "r", encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line:
                continue
            # Match pattern: number followed by dot and space, then text
            match = re.match(r"^(\d+)\.\s*(.+)$", line)
            if match:
                ayat = int(match.group(1))
                text = match.group(2).strip()
                if text:
                    entries.append((ayat, text))
    return entries


def main():
    # Ensure output directory exists
    os.makedirs(os.path.dirname(DB_OUTPUT), exist_ok=True)

    # Remove existing DB
    if os.path.exists(DB_OUTPUT):
        os.remove(DB_OUTPUT)

    # ── Read Indonesian surah names from quran.xlsx "Ayah" sheet ────────────
    surah_names = {}
    print(f"Reading {XLSX_PATH} ...")
    wb = openpyxl.load_workbook(XLSX_PATH, read_only=True, data_only=True)

    if "Ayah" in wb.sheetnames:
        ws = wb["Ayah"]
        rows = list(ws.iter_rows(min_row=2, values_only=True))  # skip header
        for row in rows:
            if len(row) < 2:
                continue
            surat = row[0]
            name = row[1]
            if surat is None or name is None:
                continue
            surat = int(surat)
            name = str(name).strip()
            if 1 <= surat <= 114 and name:
                surah_names[surat] = name
        print(f"  Read {len(surah_names)} surah names from 'Ayah' sheet")
    else:
        print("  WARNING: 'Ayah' sheet not found, falling back to name.txt files")

    wb.close()

    # Fallback: fill missing names from name.txt files
    for surat in range(1, 115):
        if surat not in surah_names:
            name_file = os.path.join(TERJEMAHAN_DIR, str(surat), "name.txt")
            if os.path.exists(name_file):
                with open(name_file, "r", encoding="utf-8") as f:
                    surah_names[surat] = f.read().strip()

    # ── Create SQLite database ─────────────────────────────────────────────
    print(f"Creating {DB_OUTPUT} ...")
    conn = sqlite3.connect(DB_OUTPUT)
    cur = conn.cursor()

    # Create tables
    cur.execute("""
        CREATE TABLE surah_names (
            surat INTEGER NOT NULL,
            language TEXT NOT NULL,
            name TEXT NOT NULL,
            PRIMARY KEY (surat, language)
        )
    """)

    cur.execute("""
        CREATE TABLE translations (
            surat INTEGER NOT NULL,
            ayat INTEGER NOT NULL,
            language TEXT NOT NULL,
            text TEXT NOT NULL,
            PRIMARY KEY (surat, ayat, language)
        )
    """)

    cur.execute("CREATE INDEX idx_translations_surat_ayat ON translations(surat, ayat)")
    cur.execute("CREATE INDEX idx_translations_language ON translations(language)")

    # ── Insert surah_names (Indonesian) ────────────────────────────────────
    for surat in sorted(surah_names.keys()):
        cur.execute(
            "INSERT INTO surah_names (surat, language, name) VALUES (?, ?, ?)",
            (surat, "id", surah_names[surat])
        )
    print(f"  Inserted {len(surah_names)} Indonesian surah names")

    # ── Insert Indonesian translations from text files ─────────────────────
    id_count = 0
    for surat in range(1, 115):
        surat_dir = os.path.join(TERJEMAHAN_DIR, str(surat))
        if not os.path.isdir(surat_dir):
            continue

        for filename in os.listdir(surat_dir):
            if not filename.endswith(".txt") or filename == "name.txt":
                continue
            ayat_str = filename[:-4]  # remove .txt
            try:
                ayat = int(ayat_str)
            except ValueError:
                continue

            filepath = os.path.join(surat_dir, filename)
            with open(filepath, "r", encoding="utf-8") as f:
                text = f.read().strip()

            if not text:
                continue

            cur.execute(
                "INSERT INTO translations (surat, ayat, language, text) VALUES (?, ?, ?, ?)",
                (surat, ayat, "id", text)
            )
            id_count += 1

    print(f"  Inserted {id_count} Indonesian (Kemenag) translation entries")

    # ── Insert English (Yusuf Ali) translations ────────────────────────────
    en_count = 0
    if os.path.isdir(EN_YUSUF_ALI_DIR):
        for surat in range(1, 115):
            filepath = os.path.join(EN_YUSUF_ALI_DIR, f"{surat}.txt")
            if not os.path.exists(filepath):
                continue

            entries = parse_en_yusuf_ali(filepath)
            for ayat, text in entries:
                cur.execute(
                    "INSERT OR IGNORE INTO translations (surat, ayat, language, text) VALUES (?, ?, ?, ?)",
                    (surat, ayat, "en", text)
                )
                en_count += 1
        print(f"  Inserted {en_count} English (Yusuf Ali) translation entries")
    else:
        print(f"  WARNING: EN_yusuf_ali directory not found at {EN_YUSUF_ALI_DIR}")

    conn.commit()

    # Verify
    cur.execute("SELECT language, COUNT(*) FROM translations GROUP BY language")
    for lang, count in cur.fetchall():
        print(f"  [{lang}] {count} translations")

    cur.execute("SELECT COUNT(*) FROM surah_names")
    name_count = cur.fetchone()[0]
    print(f"  {name_count} surah names total")

    db_size = os.path.getsize(DB_OUTPUT)
    print(f"  Database size: {db_size // 1024} KB")

    conn.close()
    print("Done!")


if __name__ == "__main__":
    main()
