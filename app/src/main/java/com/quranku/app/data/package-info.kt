/**
 * Data layer — repository implementations and data sources.
 *
 * Implements the domain repository interfaces backed by concrete data sources:
 *
 * - Asset readers — JSON index, PNG page images, TXT translation files
 * - Room database — bookmarks (Static/Dynamic/Tilawah) and reading events
 * - DataStore (Preferences) — scalar reader settings (last page, dark mode, edition)
 *
 * Sub-packages will be added as tasks are implemented:
 * - `room/`      — Room entities, DAOs, and database class
 * - `datastore/` — DataStore keys and [SettingsRepositoryImpl]
 * - `asset/`     — asset-backed repository implementations
 */
package com.quranku.app.data
