package com.quranku.app.data

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import com.quranku.app.domain.model.PageImage
import com.quranku.app.domain.repository.PageImageRepository
import com.quranku.app.domain.repository.QuranIndexRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

/**
 * Asset-backed implementation of [PageImageRepository].
 *
 * **Source priority for [loadPage]:**
 * 1. Play Asset Delivery pack — used in production when [packPathProvider] returns a path.
 *    Images are stored flat as `{packPath}/images/p001.jpg` … `p604.jpg`.
 * 2. Bundled assets — fallback for development builds without a locally installed PAD pack.
 *    Supports two bundled layouts (detected automatically at runtime):
 *
 *    - **Juz-folder layout** (e.g. `madinah`):
 *        `files/mushaf/{edition}/juz-{NN}/{page}.png`
 *        Pages 1–81 use a 2-digit filename; pages 82–604 use a 3-digit filename.
 *
 *    - **Flat layout** (e.g. `madinah_v2`):
 *        `files/mushaf/{edition}/p{NNN}.jpg`
 *        All 604 pages sit directly in the edition folder, named `p001.jpg`…`p604.jpg`.
 *
 * [availableEditions] discovers bundled layout types by listing `files/mushaf/` and accepting
 * any entry that is either a directory with subdirectories (juz-folder) **or** a directory
 * whose first entry matches the flat `p001.jpg` naming pattern.
 *
 * Requirements: 1.2, 7.1, 7.2, 7.5, 7.6, 9.1
 */
class PageImageRepositoryImpl(
    private val context: Context,
    private val indexRepository: QuranIndexRepository,
    private val packPathProvider: () -> String? = { null },
) : PageImageRepository {

    // Cache layout detection per edition to avoid repeated assets.list() calls
    private enum class EditionLayout { IMAGES_DIR, FLAT, JUZ_FOLDER }
    private val layoutCache = mutableMapOf<String, EditionLayout>()

    private fun detectLayout(edition: String): EditionLayout =
        layoutCache.getOrPut(edition) { detectLayoutUncached(edition) }

    private fun detectLayoutUncached(edition: String): EditionLayout {
        val entries = try {
            context.assets.list("files/mushaf/$edition") ?: emptyArray()
        } catch (_: Exception) {
            emptyArray()
        }
        return when {
            // New canonical layout: images/ subdirectory alongside bbox.json + quran_index.json
            entries.contains("images")                              -> EditionLayout.IMAGES_DIR
            // Legacy flat layout: p001.jpg … p604.jpg directly in the edition folder
            entries.any { it.startsWith("p") && it.endsWith(".jpg") } -> EditionLayout.FLAT
            // Original juz-folder layout: juz-01/, juz-02/, …
            else                                                    -> EditionLayout.JUZ_FOLDER
        }
    }

    // ── Path resolution (pure) ────────────────────────────────────────────────

    override fun resolvePath(edition: String, page: Int): Result<String> =
        resolvePathWithContext(edition, page)

    companion object {

        /**
         * Detects whether [edition] uses the flat layout (`p001.jpg` files directly in
         * the edition folder) by checking for the presence of `p001.jpg`.
         *
         * This is a **pure heuristic** based on filename convention; it requires no I/O
         * beyond a single asset open attempt.
         */
        fun isFlatLayout(edition: String, context: Context): Boolean {
            return try {
                val entries = context.assets.list("files/mushaf/$edition") ?: return false
                entries.any { it.startsWith("p") && it.endsWith(".jpg") }
            } catch (_: Exception) {
                false
            }
        }

        /**
         * Builds the asset path for [page] in [edition].
         *
         * - Flat editions  → `files/mushaf/{edition}/p{NNN}.jpg`
         * - Juz editions   → `files/mushaf/{edition}/juz-{NN}/{page}.png`
         *
         * The layout is detected via [isFlatLayout] when a [context] is supplied; when
         * [context] is null (JVM unit tests for the juz path) the juz layout is assumed.
         *
         * Returns [Result.failure] when [page] is outside 1..604 or the juz folder cannot
         * be resolved (juz layout only).
         */
        fun buildPath(
            edition: String,
            page: Int,
            indexRepository: QuranIndexRepository,
            context: Context? = null
        ): Result<String> {
            if (page < 1 || page > 604) {
                return Result.failure(
                    IllegalArgumentException("Page $page is out of range 1..604")
                )
            }

            // Detect flat layout when a context is available
            if (context != null && isFlatLayout(edition, context)) {
                val paddedPage = page.toString().padStart(3, '0')
                return Result.success("files/mushaf/$edition/p$paddedPage.jpg")
            }

            // Juz-folder layout (original behaviour)
            val juzFolder = indexRepository.juzFolderForPage(page)
                .getOrElse { cause ->
                    return Result.failure(
                        IllegalStateException("Cannot resolve juz folder for page $page", cause)
                    )
                }
            val paddedJuz = juzFolder.toString().padStart(2, '0')
            // Pages 1–81: 2-digit filename; pages 82–604: 3-digit filename
            val paddedPage = when {
                page <= 81 -> page.toString().padStart(2, '0')
                else -> page.toString().padStart(3, '0')
            }
            return Result.success("files/mushaf/$edition/juz-$paddedJuz/$paddedPage.png")
        }
    }

    // ── Path resolution (instance) ────────────────────────────────────────────

    // Uses cached layout detection — safe to call from any thread after first access
    private fun resolvePathWithContext(edition: String, page: Int): Result<String> {
        if (page < 1 || page > 604) {
            return Result.failure(IllegalArgumentException("Page $page is out of range 1..604"))
        }
        return when (detectLayout(edition)) {
            EditionLayout.IMAGES_DIR -> {
                // Canonical layout: files/mushaf/{edition}/images/p{NNN}.jpg
                val paddedPage = page.toString().padStart(3, '0')
                Result.success("files/mushaf/$edition/images/p$paddedPage.jpg")
            }
            EditionLayout.FLAT -> {
                // Legacy flat layout: files/mushaf/{edition}/p{NNN}.jpg
                val paddedPage = page.toString().padStart(3, '0')
                Result.success("files/mushaf/$edition/p$paddedPage.jpg")
            }
            EditionLayout.JUZ_FOLDER -> buildPath(edition, page, indexRepository)
        }
    }

    // ── Page loading (I/O) ────────────────────────────────────────────────────

    override suspend fun loadPage(edition: String, page: Int): Result<PageImage> =
        withContext(Dispatchers.IO) {
            if (page < 1 || page > 604) {
                return@withContext Result.failure(
                    IllegalArgumentException("Page $page is out of range 1..604")
                )
            }

            val packPath = packPathProvider()
            if (packPath != null) {
                return@withContext loadFromPack(packPath, page)
            }

            // ── Bundled assets fallback (development) ─────────────────────────
            val path = resolvePathWithContext(edition, page)
                .getOrElse { cause -> return@withContext Result.failure(cause) }

            val bitmap = try {
                context.assets.open(path).use { stream ->
                    BitmapFactory.decodeStream(stream)
                        ?: return@withContext Result.failure(
                            IllegalStateException(
                                "BitmapFactory returned null for page $page " +
                                    "(edition=$edition, path=$path)"
                            )
                        )
                }
            } catch (e: FileNotFoundException) {
                return@withContext Result.failure(
                    FileNotFoundException(
                        "Page image not found: page=$page, edition=$edition, path=$path"
                    ).also { it.initCause(e) }
                )
            } catch (e: Exception) {
                return@withContext Result.failure(
                    IllegalStateException(
                        "Failed to load page image: page=$page, edition=$edition, path=$path",
                        e
                    )
                )
            }

            Result.success(PageImage(page = page, bitmap = bitmap.asImageBitmap()))
        }

    /**
     * Loads a page image from an installed PAD pack.
     *
     * Images are stored flat at `{packPath}/images/p{NNN}.jpg` per the canonical
     * pack layout defined in [AssetPackRepositoryImpl.Companion].
     */
    private fun loadFromPack(packPath: String, page: Int): Result<PageImage> {
        val relativePath = AssetPackRepositoryImpl.packImagePath(page)
        val file = java.io.File("$packPath/$relativePath")
        return try {
            val bitmap = BitmapFactory.decodeFile(file.absolutePath)
                ?: return Result.failure(
                    IllegalStateException(
                        "BitmapFactory returned null for page $page (pack path: $file)"
                    )
                )
            Result.success(PageImage(page = page, bitmap = bitmap.asImageBitmap()))
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("Failed to load page $page from pack: $file", e)
            )
        }
    }

    // ── Edition discovery (I/O) ───────────────────────────────────────────────

    /**
     * Returns all Mushaf edition identifiers under `files/mushaf/` that have a loadable
     * structure — either juz-folder layout (subdirectories present) or flat layout
     * (`p001.jpg` present directly in the edition folder).
     *
     * Result is sorted alphabetically for a stable display order.
     *
     * Requirement: 9.1
     */
    override suspend fun availableEditions(): List<String> =
        withContext(Dispatchers.IO) {
            val entries = try {
                context.assets.list("files/mushaf") ?: emptyArray()
            } catch (_: Exception) {
                emptyArray<String>()
            }
            entries
                .filter { entry ->
                    try {
                        val children = context.assets.list("files/mushaf/$entry")
                            ?: return@filter false
                        val hasImages = children.contains("images")
                        val hasJuz    = children.any { it.startsWith("juz-") }
                        val hasFlat   = children.any { it.startsWith("p") && it.endsWith(".jpg") }
                        // Warm the layout cache while we already have the listing
                        if (hasImages || hasJuz || hasFlat) {
                            layoutCache[entry] = when {
                                hasImages -> EditionLayout.IMAGES_DIR
                                hasFlat   -> EditionLayout.FLAT
                                else      -> EditionLayout.JUZ_FOLDER
                            }
                        }
                        hasImages || hasJuz || hasFlat
                    } catch (_: Exception) {
                        false
                    }
                }
                .sorted()
        }
}
