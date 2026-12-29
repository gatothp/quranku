// Top-level build file. Configuration for all sub-projects/modules.
buildscript {
    repositories {
        mavenCentral()
    }
    dependencies {
        // Apache POI for reading quran.xlsx at build time (JVM only, not bundled into the APK)
        classpath("org.apache.poi:poi-ooxml:5.3.0")
        // SLF4J simple backend to silence POI's logging noise during the build
        classpath("org.slf4j:slf4j-simple:2.0.13")
        // SQLite JDBC for generating the translations database at build time
        classpath("org.xerial:sqlite-jdbc:3.46.0.0")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.google.services) apply false
}

// ─────────────────────────────────────────────────────────────────────────────
// Build-time task: quran.xlsx → quran_index.json
//
// Reads:
//   files/quran.xlsx  (repo root)
//     Sheet "Quran Pages": columns [surat name | start ayat | end ayat | page]
//     Sheet "Juz Pages":   columns [juz number | first page]
//
// Writes:
//   app/src/main/assets/quran_index.json
//
// JSON format understood by QuranIndexRepository:
//   {
//     "suratRows": [ { "suratName": "...", "startAyat": n, "endAyat": n, "page": n }, … ],
//     "juzPages":  [ { "juzNumber": n, "firstPage": n }, … ]
//   }
//
// The task is incremental: it is skipped when the xlsx input has not changed
// since the json output was last written.
// ─────────────────────────────────────────────────────────────────────────────
abstract class GenerateQuranIndexTask : DefaultTask() {

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val xlsxInput: RegularFileProperty

    @get:OutputFile
    abstract val jsonOutput: RegularFileProperty

    @TaskAction
    fun generate() {
        // Imports inside the action body so the configuration cache doesn't try to
        // serialise POI types during the configuration phase.
        val xlsxWorkbookClass  = Class.forName("org.apache.poi.xssf.usermodel.XSSFWorkbook")
        val cellTypeClass      = Class.forName("org.apache.poi.ss.usermodel.CellType")
        val numericCellType    = cellTypeClass.getField("NUMERIC").get(null)
        val stringCellType     = cellTypeClass.getField("STRING").get(null)
        val formulaCellType    = cellTypeClass.getField("FORMULA").get(null)

        val xlsx = xlsxInput.get().asFile
        val json = jsonOutput.get().asFile

        logger.lifecycle("Generating ${json.name} from ${xlsx.name} …")

        data class SuratRow(val suratName: String, val startAyat: Int, val endAyat: Int, val page: Int)
        data class JuzEntry(val juzNumber: Int, val firstPage: Int)

        val suratRows  = mutableListOf<SuratRow>()
        val juzEntries = mutableListOf<JuzEntry>()
        val suratOrder = linkedSetOf<String>() // canonical appearance order

        xlsx.inputStream().use { stream ->
            val workbook = xlsxWorkbookClass.getConstructor(java.io.InputStream::class.java)
                .newInstance(stream)

            fun getSheet(name: String): Any {
                val sheet = workbook.javaClass.getMethod("getSheet", String::class.java)
                    .invoke(workbook, name)
                    ?: error("Sheet '$name' not found in ${xlsx.name}")
                return sheet
            }

            fun getRow(sheet: Any, rowIdx: Int): Any? =
                sheet.javaClass.getMethod("getRow", Int::class.java).invoke(sheet, rowIdx)

            fun lastRowNum(sheet: Any): Int =
                sheet.javaClass.getMethod("getLastRowNum").invoke(sheet) as Int

            fun getCell(row: Any, colIdx: Int): Any? =
                row.javaClass.getMethod("getCell", Int::class.java).invoke(row, colIdx)

            fun getCellType(cell: Any): Any =
                cell.javaClass.getMethod("getCellType").invoke(cell)

            fun getStringValue(cell: Any): String =
                cell.javaClass.getMethod("getStringCellValue").invoke(cell) as String

            fun getNumericValue(cell: Any): Double =
                cell.javaClass.getMethod("getNumericCellValue").invoke(cell) as Double

            fun cellToInt(cell: Any?): Int? {
                if (cell == null) return null
                return when (getCellType(cell)) {
                    numericCellType -> getNumericValue(cell).toInt()
                    stringCellType  -> {
                        val s = getStringValue(cell).trim()
                        s.toIntOrNull() ?: s.toDoubleOrNull()?.toInt()
                    }
                    formulaCellType -> {
                        try { getNumericValue(cell).toInt() } catch (_: Exception) { null }
                    }
                    else -> null
                }
            }

            // Detect whether row 0 is a header by checking if the first cell is non-numeric text
            fun isHeaderRow(sheet: Any): Boolean {
                val row = getRow(sheet, 0) ?: return false
                val cell = getCell(row, 0) ?: return false
                val cellType = getCellType(cell)
                if (cellType == stringCellType) {
                    val text = getStringValue(cell).trim()
                    // A header row will have text that can't be parsed as a number
                    return text.toDoubleOrNull() == null
                }
                return false
            }

            // ── "surat-ayat" sheet — canonical surat names ───────────────────
            // Column layout: A=Surah Number, B=Name Surah, C=Number of Ayat.
            // This is the single source of truth for the surat name shown to users
            // (Go-to, reader top bar, Juz/Surat browser). The "Quran Pages" sheet below
            // uses a different transliteration spelling for the same surats (e.g.
            // "Al-Faatiha" vs "Al Fatihah" here) — its own name column is only used to
            // detect ayat-range/page boundaries, never for display.
            val suratAyatSheet   = getSheet("surat-ayat")
            val suratAyatStart   = if (isHeaderRow(suratAyatSheet)) 1 else 0
            val suratAyatLastRow = lastRowNum(suratAyatSheet)
            val canonicalNameByNumber = mutableMapOf<Int, String>()

            for (rowIdx in suratAyatStart..suratAyatLastRow) {
                val row = getRow(suratAyatSheet, rowIdx) ?: continue
                val number = cellToInt(getCell(row, 0)) ?: continue       // col A = Surah Number
                val nameCell = getCell(row, 1) ?: continue                // col B = Name Surah
                if (getCellType(nameCell) != stringCellType) continue
                val name = getStringValue(nameCell).trim()
                if (name.isNotEmpty()) canonicalNameByNumber[number] = name
            }
            require(canonicalNameByNumber.size == 114) {
                "Expected 114 surat names in 'surat-ayat' sheet, got ${canonicalNameByNumber.size}"
            }

            // ── "Quran Pages" sheet ──────────────────────────────────────────
            // Column layout: A=No Surat, B=Nama Surat, C=Ayat Mulai, D=Ayat Akhir, E=Halaman
            val quranSheet   = getSheet("Quran Pages")
            val quranStart   = if (isHeaderRow(quranSheet)) 1 else 0
            val quranLastRow = lastRowNum(quranSheet)
            val internalNameToNumber = linkedMapOf<String, Int>() // first-appearance order

            for (rowIdx in quranStart..quranLastRow) {
                val row = getRow(quranSheet, rowIdx) ?: continue

                val suratNameCell = getCell(row, 1) ?: continue  // col B = Nama Surat
                if (getCellType(suratNameCell) != stringCellType) continue
                val internalName = getStringValue(suratNameCell).trim()
                if (internalName.isEmpty()) continue

                val startAyat = cellToInt(getCell(row, 2)) ?: continue  // col C = Ayat Mulai
                val endAyat   = cellToInt(getCell(row, 3)) ?: continue  // col D = Ayat Akhir
                val page      = cellToInt(getCell(row, 4)) ?: continue  // col E = Halaman

                val suratNumber = internalNameToNumber.getOrPut(internalName) { internalNameToNumber.size + 1 }
                val suratName = canonicalNameByNumber[suratNumber]
                    ?: error("No canonical name in 'surat-ayat' sheet for surat #$suratNumber " +
                        "(Quran Pages sheet calls it '$internalName')")

                suratOrder.add(suratName)
                suratRows.add(SuratRow(suratName, startAyat, endAyat, page))
            }

            // ── "Juz Pages" sheet ────────────────────────────────────────────
            val juzSheet    = getSheet("Juz Pages")
            val juzStart    = if (isHeaderRow(juzSheet)) 1 else 0
            val juzLastRow  = lastRowNum(juzSheet)

            for (rowIdx in juzStart..juzLastRow) {
                val row = getRow(juzSheet, rowIdx) ?: continue

                val juzNumber = cellToInt(getCell(row, 0)) ?: continue
                val firstPage = cellToInt(getCell(row, 1)) ?: continue

                juzEntries.add(JuzEntry(juzNumber, firstPage))
            }

            // Close workbook
            workbook.javaClass.getMethod("close").invoke(workbook)
        }

        // Validate expectations
        require(suratRows.isNotEmpty()) { "No surat rows found in 'Quran Pages' sheet" }
        require(juzEntries.size == 30) {
            "Expected 30 juz entries, got ${juzEntries.size}"
        }
        require(suratOrder.size == 114) {
            "Expected 114 distinct surat names, got ${suratOrder.size}"
        }

        // Sort juz entries by juz number, just in case the sheet isn't in order
        val sortedJuz = juzEntries.sortedBy { it.juzNumber }

        logger.lifecycle(
            "  Parsed ${suratRows.size} surat rows, ${suratOrder.size} distinct surat, ${juzEntries.size} juz entries"
        )

        // ── Emit JSON ────────────────────────────────────────────────────────
        json.parentFile.mkdirs()

        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"suratRows\": [\n")
        suratRows.forEachIndexed { i, row ->
            val escaped = row.suratName
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
            sb.append("    {\"suratName\": \"$escaped\", \"startAyat\": ${row.startAyat}, \"endAyat\": ${row.endAyat}, \"page\": ${row.page}}")
            if (i < suratRows.size - 1) sb.append(",")
            sb.append("\n")
        }
        sb.append("  ],\n")
        sb.append("  \"juzPages\": [\n")
        sortedJuz.forEachIndexed { i, entry ->
            sb.append("    {\"juzNumber\": ${entry.juzNumber}, \"firstPage\": ${entry.firstPage}}")
            if (i < sortedJuz.size - 1) sb.append(",")
            sb.append("\n")
        }
        sb.append("  ]\n")
        sb.append("}\n")

        json.writeText(sb.toString())
        logger.lifecycle("  Written: ${json.absolutePath}")
    }
}

// Register the task
val generateQuranIndex by tasks.registering(GenerateQuranIndexTask::class) {
    group       = "build"
    description = "Parses files/quran.xlsx and emits app/src/debug/assets/files/mushaf/madinah_v2/quran_index.json"

    xlsxInput  = layout.projectDirectory.file("files/quran.xlsx")
    jsonOutput = layout.projectDirectory.file("app/src/debug/assets/files/mushaf/madinah_v2/quran_index.json")
}

// Wire it so the asset is generated before every Android preBuild
subprojects {
    afterEvaluate {
        tasks.findByName("preBuild")?.dependsOn(generateQuranIndex)
        // Note: translations.db is generated manually via scripts/generate_translations_db.py
        // Do NOT auto-run generateTranslationDb here — it doesn't include all languages.
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Build-time task: files/terjemahan + quran.xlsx → translations.db
//
// Reads:
//   files/quran.xlsx          Sheet "ayah": columns [surat number | Indonesian name | ...]
//   files/terjemahan/kemenag/ Per-ayat .txt files and name.txt
//
// Writes:
//   app/src/main/assets/translations.db
//
// Schema:
//   translations(surat INTEGER, ayat INTEGER, language TEXT, text TEXT, PRIMARY KEY(surat, ayat, language))
//   surah_names(surat INTEGER, language TEXT, name TEXT, PRIMARY KEY(surat, language))
// ─────────────────────────────────────────────────────────────────────────────
abstract class GenerateTranslationDbTask : DefaultTask() {

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val xlsxInput: RegularFileProperty

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val terjemahanDir: DirectoryProperty

    @get:OutputFile
    abstract val dbOutput: RegularFileProperty

    @TaskAction
    fun generate() {
        val xlsxWorkbookClass = Class.forName("org.apache.poi.xssf.usermodel.XSSFWorkbook")
        val cellTypeClass     = Class.forName("org.apache.poi.ss.usermodel.CellType")
        val numericCellType   = cellTypeClass.getField("NUMERIC").get(null)
        val stringCellType    = cellTypeClass.getField("STRING").get(null)

        val xlsx = xlsxInput.get().asFile
        val terjemahan = terjemahanDir.get().asFile
        val dbFile = dbOutput.get().asFile

        logger.lifecycle("Generating ${dbFile.name} …")

        // Delete existing DB to start fresh
        if (dbFile.exists()) dbFile.delete()
        dbFile.parentFile.mkdirs()

        // ── Read Indonesian surah names from quran.xlsx "ayah" sheet ──────────
        // Expected columns: col 0 = surat number, col 1 = Indonesian surah name
        val surahNames = mutableMapOf<Int, String>() // surat number → Indonesian name

        xlsx.inputStream().use { stream ->
            val workbook = xlsxWorkbookClass.getConstructor(java.io.InputStream::class.java)
                .newInstance(stream)

            fun getSheet(name: String): Any? =
                workbook.javaClass.getMethod("getSheet", String::class.java).invoke(workbook, name)

            fun getRow(sheet: Any, rowIdx: Int): Any? =
                sheet.javaClass.getMethod("getRow", Int::class.java).invoke(sheet, rowIdx)

            fun lastRowNum(sheet: Any): Int =
                sheet.javaClass.getMethod("getLastRowNum").invoke(sheet) as Int

            fun getCell(row: Any, colIdx: Int): Any? =
                row.javaClass.getMethod("getCell", Int::class.java).invoke(row, colIdx)

            fun getCellType(cell: Any): Any =
                cell.javaClass.getMethod("getCellType").invoke(cell)

            fun getStringValue(cell: Any): String =
                cell.javaClass.getMethod("getStringCellValue").invoke(cell) as String

            fun getNumericValue(cell: Any): Double =
                cell.javaClass.getMethod("getNumericCellValue").invoke(cell) as Double

            val ayahSheet = getSheet("Ayah")
            if (ayahSheet != null) {
                val lastRow = lastRowNum(ayahSheet)
                // Skip header row (row 0)
                for (rowIdx in 1..lastRow) {
                    val row = getRow(ayahSheet, rowIdx) ?: continue
                    val suratCell = getCell(row, 0) ?: continue
                    val nameCell = getCell(row, 1) ?: continue

                    val surat = when (getCellType(suratCell)) {
                        numericCellType -> getNumericValue(suratCell).toInt()
                        stringCellType -> getStringValue(suratCell).trim().toIntOrNull()
                        else -> null
                    } ?: continue

                    val name = when (getCellType(nameCell)) {
                        stringCellType -> getStringValue(nameCell).trim()
                        else -> null
                    } ?: continue

                    if (name.isNotEmpty() && surat in 1..114) {
                        surahNames[surat] = name
                    }
                }
                logger.lifecycle("  Read ${surahNames.size} surah names from 'ayah' sheet")
            } else {
                logger.warn("  WARNING: 'Ayah' sheet not found in quran.xlsx, falling back to name.txt files")
            }

            workbook.javaClass.getMethod("close").invoke(workbook)
        }

        // Fallback: fill missing names from name.txt files
        for (surat in 1..114) {
            if (!surahNames.containsKey(surat)) {
                val nameFile = File(terjemahan, "kemenag/$surat/name.txt")
                if (nameFile.exists()) {
                    surahNames[surat] = nameFile.readText().trim()
                }
            }
        }

        // ── Create SQLite database ───────────────────────────────────────────
        val connClass = Class.forName("org.sqlite.JDBC")
        val url = "jdbc:sqlite:${dbFile.absolutePath}"
        java.sql.DriverManager.getConnection(url).use { conn ->
            conn.autoCommit = false

            // Create tables
            conn.createStatement().use { stmt ->
                stmt.executeUpdate("""
                    CREATE TABLE surah_names (
                        surat INTEGER NOT NULL,
                        language TEXT NOT NULL,
                        name TEXT NOT NULL,
                        PRIMARY KEY (surat, language)
                    )
                """.trimIndent())

                stmt.executeUpdate("""
                    CREATE TABLE translations (
                        surat INTEGER NOT NULL,
                        ayat INTEGER NOT NULL,
                        language TEXT NOT NULL,
                        text TEXT NOT NULL,
                        PRIMARY KEY (surat, ayat, language)
                    )
                """.trimIndent())

                // Index for fast page-level queries
                stmt.executeUpdate("""
                    CREATE INDEX idx_translations_surat_ayat ON translations(surat, ayat)
                """.trimIndent())
            }

            // ── Insert surah_names ───────────────────────────────────────────
            conn.prepareStatement("INSERT INTO surah_names (surat, language, name) VALUES (?, ?, ?)").use { ps ->
                for ((surat, name) in surahNames.toSortedMap()) {
                    ps.setInt(1, surat)
                    ps.setString(2, "id")
                    ps.setString(3, name)
                    ps.addBatch()
                }
                ps.executeBatch()
            }
            logger.lifecycle("  Inserted ${surahNames.size} surah names")

            // ── Insert translations from text files ──────────────────────────
            var translationCount = 0
            conn.prepareStatement("INSERT INTO translations (surat, ayat, language, text) VALUES (?, ?, ?, ?)").use { ps ->
                for (surat in 1..114) {
                    val suratDir = File(terjemahan, "kemenag/$surat")
                    if (!suratDir.isDirectory) continue

                    val txtFiles = suratDir.listFiles { f -> f.extension == "txt" && f.name != "name.txt" } ?: continue
                    for (txtFile in txtFiles) {
                        val ayat = txtFile.nameWithoutExtension.toIntOrNull() ?: continue
                        val text = txtFile.readText().trim()
                        if (text.isEmpty()) continue

                        ps.setInt(1, surat)
                        ps.setInt(2, ayat)
                        ps.setString(3, "id")
                        ps.setString(4, text)
                        ps.addBatch()
                        translationCount++

                        // Batch execute every 500 rows for performance
                        if (translationCount % 500 == 0) {
                            ps.executeBatch()
                        }
                    }
                }
                ps.executeBatch()
            }

            conn.commit()
            logger.lifecycle("  Inserted $translationCount translation entries")
            logger.lifecycle("  Written: ${dbFile.absolutePath} (${dbFile.length() / 1024} KB)")
        }
    }
}

// Register the translation DB task
val generateTranslationDb by tasks.registering(GenerateTranslationDbTask::class) {
    group       = "build"
    description = "Generates translations.db from quran.xlsx and terjemahan text files"

    xlsxInput     = layout.projectDirectory.file("files/quran.xlsx")
    terjemahanDir = layout.projectDirectory.dir("files/terjemahan")
    dbOutput      = layout.projectDirectory.file("app/src/main/assets/translations.db")
}
