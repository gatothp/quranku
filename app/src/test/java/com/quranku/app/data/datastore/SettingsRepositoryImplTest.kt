package com.quranku.app.data.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

/**
 * Unit tests for [SettingsRepositoryImpl].
 *
 * Uses an in-process [PreferenceDataStoreFactory] backed by a temporary file so tests
 * run on the JVM without any Android emulator. Each test gets a fresh DataStore instance
 * (and a fresh [TestScope]) to avoid state bleeding between cases.
 *
 * Note: We use [StandardTestDispatcher] (not Unconfined) so that DataStore's internal
 * coroutines are scheduled through the test dispatcher and don't leak beyond the test
 * boundary, which would cause [kotlinx.coroutines.test.UncompletedCoroutinesError].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsRepositoryImplTest {

    private lateinit var tmpDir: File
    private lateinit var testScope: TestScope
    private lateinit var repository: SettingsRepositoryImpl

    @BeforeEach
    fun setUp() {
        tmpDir = Files.createTempDirectory("datastore_test").toFile()
        // A fresh scope per test so DataStore coroutines don't outlive the test.
        testScope = TestScope(StandardTestDispatcher())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope.backgroundScope,
            produceFile = { File(tmpDir, "settings.preferences_pb") }
        )
        repository = SettingsRepositoryImpl(dataStore)
    }

    @AfterEach
    fun tearDown() {
        tmpDir.deleteRecursively()
    }

    // ── Default value tests ───────────────────────────────────────────────────

    @Test
    fun `lastPage defaults to 1 on first launch`() = testScope.runTest {
        assertEquals(1, repository.lastPage.first())
    }

    @Test
    fun `darkMode defaults to false on first launch`() = testScope.runTest {
        assertFalse(repository.darkMode.first())
    }

    @Test
    fun `activeEdition defaults to madinah on first launch`() = testScope.runTest {
        assertEquals("madinah", repository.activeEdition.first())
    }

    // ── setLastPage round-trip ────────────────────────────────────────────────

    @Test
    fun `setLastPage persists the given page number`() = testScope.runTest {
        repository.setLastPage(42)
        assertEquals(42, repository.lastPage.first())
    }

    @Test
    fun `setLastPage overwrites a previously stored page`() = testScope.runTest {
        repository.setLastPage(100)
        repository.setLastPage(200)
        assertEquals(200, repository.lastPage.first())
    }

    @Test
    fun `setLastPage persists page 1 (boundary)`() = testScope.runTest {
        repository.setLastPage(42)  // write non-default first
        repository.setLastPage(1)
        assertEquals(1, repository.lastPage.first())
    }

    @Test
    fun `setLastPage persists page 604 (boundary)`() = testScope.runTest {
        repository.setLastPage(604)
        assertEquals(604, repository.lastPage.first())
    }

    // ── setDarkMode round-trip ────────────────────────────────────────────────

    @Test
    fun `setDarkMode true persists enabled state`() = testScope.runTest {
        repository.setDarkMode(true)
        assertEquals(true, repository.darkMode.first())
    }

    @Test
    fun `setDarkMode false persists disabled state`() = testScope.runTest {
        repository.setDarkMode(true)
        repository.setDarkMode(false)
        assertEquals(false, repository.darkMode.first())
    }

    // ── setActiveEdition round-trip ───────────────────────────────────────────

    @Test
    fun `setActiveEdition persists the given edition identifier`() = testScope.runTest {
        repository.setActiveEdition("warsh")
        assertEquals("warsh", repository.activeEdition.first())
    }

    @Test
    fun `setActiveEdition overwrites a previously stored edition`() = testScope.runTest {
        repository.setActiveEdition("warsh")
        repository.setActiveEdition("hafs")
        assertEquals("hafs", repository.activeEdition.first())
    }

    @Test
    fun `setActiveEdition can store back to madinah`() = testScope.runTest {
        repository.setActiveEdition("warsh")
        repository.setActiveEdition("madinah")
        assertEquals("madinah", repository.activeEdition.first())
    }

    // ── Independence of settings ──────────────────────────────────────────────

    @Test
    fun `updating lastPage does not affect darkMode or activeEdition`() = testScope.runTest {
        repository.setDarkMode(true)
        repository.setActiveEdition("warsh")
        repository.setLastPage(300)

        assertEquals(true, repository.darkMode.first())
        assertEquals("warsh", repository.activeEdition.first())
        assertEquals(300, repository.lastPage.first())
    }

    @Test
    fun `updating darkMode does not affect lastPage or activeEdition`() = testScope.runTest {
        repository.setLastPage(55)
        repository.setActiveEdition("hafs")
        repository.setDarkMode(true)

        assertEquals(55, repository.lastPage.first())
        assertEquals("hafs", repository.activeEdition.first())
        assertEquals(true, repository.darkMode.first())
    }
}
