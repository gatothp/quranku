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
 * Path resolution is **pure**: [resolvePath] delegates juz-folder lookup to the cached
 * [QuranIndexRepository] (which must already be loaded) and formats the path string
 * without any I/O.
 *
 * Image loading is handled by [loadPage] which opens the resolved asset path via Android's
 * [android.content.res.AssetManager] and decodes the PNG with [BitmapFactory]. The
 * resulting [android.graphics.Bitmap] is wrapped in a Compose [androidx.compose.ui.graphics.ImageBitmap]
 * for rendering.
 *
 * Edition discovery is handled by [availableEditions] which lists the immediate subdirectory
 * names under `files/mushaf/` in the bundled assets.
 *
 * Requirements: 1.2, 7.1, 7.2, 7.5, 7.6, 9.1
 *
 * @param context        Android application context for asset access.
 * @param indexRepository Already-loaded [QuranIndexRepository] for [juzFolderForPage] lookups.
 */
class PageImageRepositoryImpl(
    private val context: Context,
    private val indexRepository: QuranIndexRepository
) : PageImageRepository {

    // ── Path resolution (pure) ────────────────────────────────────────────────

    /**
     * Produces `files/mushaf/{edition}/juz-{NN}/{page}.png` where `NN` is the zero-padded
     * juz folder number (01..30) for [page], as returned by [QuranIndexRepository.juzFolderForPage].
     *
     * Returns [Result.failure] when [page] is outside 1..604 or the juz folder cannot be resolved.
     *
     * Requirements: 1.2, 7.1, 7.2, 7.5
     */
    override fun resolvePath(edition: String, page: Int): Result<String> =
        buildPath(edition, page, indexRepository)

    companion object {

        /**
         * Pure path-building function exposed as a companion so it can be tested on the JVM
         * without an Android [android.content.Context].
         *
         * Produces `files/mushaf/{edition}/juz-{NN}/{page}.png` where `NN` is the zero-padded
         * juz folder number (01..30) returned by [indexRepository.juzFolderForPage].
         *
         * Returns [Result.failure] when [page] is outside 1..604 or the juz folder cannot be
         * resolved.
         *
         * Requirements: 1.2, 7.1, 7.2, 7.5
         */
        fun buildPath(
            edition: String,
            page: Int,
            indexRepository: QuranIndexRepository
        ): Result<String> {
            if (page < 1 || page > 604) {
                return Result.failure(
                    IllegalArgumentException("Page $page is out of range 1..604")
                )
            }
            val juzFolder = indexRepository.juzFolderForPage(page)
                .getOrElse { cause ->
                    return Result.failure(
                        IllegalStateException("Cannot resolve juz folder for page $page", cause)
                    )
                }
            val paddedJuz = juzFolder.toString().padStart(2, '0')
            // Page filenames follow a pattern:
            // - Pages 1-81 (Juz' 1-4): formatted as 2-digit (01, 02, ..., 81)
            // - Pages 82-604 (Juz' 5-30): formatted as 3-digit (082, 083, ..., 604)
            val paddedPage = when {
                page <= 81 -> page.toString().padStart(2, '0')
                else -> page.toString().padStart(3, '0')
            }
            return Result.success("files/mushaf/$edition/juz-$paddedJuz/$paddedPage.png")
        }
    }

    // ── Page loading (I/O) ────────────────────────────────────────────────────

    /**
     * Loads the PNG asset at the path resolved by [resolvePath] and returns a [PageImage]
     * containing the decoded [androidx.compose.ui.graphics.ImageBitmap].
     *
     * Failures:
     * - [page] out of 1..604 → [Result.failure] with [IllegalArgumentException]
     * - Asset file not found → [Result.failure] with [FileNotFoundException]
     * - PNG cannot be decoded → [Result.failure] with [IllegalStateException]
     *
     * Requirements: 1.2, 7.2, 7.6
     */
    override suspend fun loadPage(edition: String, page: Int): Result<PageImage> =
        withContext(Dispatchers.IO) {
            // 1. Resolve the asset path (pure, validates range)
            val path = resolvePath(edition, page)
                .getOrElse { cause -> return@withContext Result.failure(cause) }

            // 2. Open the asset and decode the bitmap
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

    // ── Edition discovery (I/O) ───────────────────────────────────────────────

    /**
     * Returns the names of the immediate subdirectories under `files/mushaf/` in the bundled
     * assets, representing the installed Mushaf editions (Requirement 9.1).
     *
     * The result is sorted alphabetically for a stable display order. An empty list is returned
     * when the directory does not exist or contains no subdirectories.
     */
    override suspend fun availableEditions(): List<String> =
        withContext(Dispatchers.IO) {
            val entries = try {
                context.assets.list("files/mushaf") ?: emptyArray()
            } catch (_: Exception) {
                emptyArray()
            }
            // Keep only directories (editions are subdirectories, not files).
            // AssetManager.list() returns both files and directories; we filter out entries
            // that have children (i.e. subdirectories) by attempting a recursive list on each.
            entries
                .filter { entry ->
                    try {
                        // If listing this entry succeeds (non-null, possibly empty), it's a directory
                        context.assets.list("files/mushaf/$entry") != null
                    } catch (_: Exception) {
                        false
                    }
                }
                .sorted()
        }
}
