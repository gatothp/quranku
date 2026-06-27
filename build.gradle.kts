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
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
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

            // ── "Quran Pages" sheet ──────────────────────────────────────────
            val quranSheet   = getSheet("Quran Pages")
            val quranStart   = if (isHeaderRow(quranSheet)) 1 else 0
            val quranLastRow = lastRowNum(quranSheet)

            for (rowIdx in quranStart..quranLastRow) {
                val row = getRow(quranSheet, rowIdx) ?: continue

                val suratNameCell = getCell(row, 0) ?: continue
                if (getCellType(suratNameCell) != stringCellType) continue
                val suratName = getStringValue(suratNameCell).trim()
                if (suratName.isEmpty()) continue

                val startAyat = cellToInt(getCell(row, 1)) ?: continue
                val endAyat   = cellToInt(getCell(row, 2)) ?: continue
                val page      = cellToInt(getCell(row, 3)) ?: continue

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
    description = "Parses files/quran.xlsx and emits app/src/main/assets/quran_index.json"

    xlsxInput  = layout.projectDirectory.file("files/quran.xlsx")
    jsonOutput = layout.projectDirectory.file("app/src/main/assets/quran_index.json")
}

// Wire it so the asset is generated before every Android preBuild
subprojects {
    afterEvaluate {
        tasks.findByName("preBuild")?.dependsOn(generateQuranIndex)
    }
}
