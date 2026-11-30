package com.ophoto.data.repository

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.ophoto.data.importer.FilterImporterImpl
import com.ophoto.data.local.OphotoDatabase
import com.ophoto.data.local.entity.FilterEntity
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class FilterRepositoryTest {
    private lateinit var database: OphotoDatabase
    private lateinit var repository: FilterRepository
    private val databaseExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()

    @Before
    fun setUp() {
        androidx.arch.core.executor.ArchTaskExecutor.getInstance().setDelegate(object : androidx.arch.core.executor.TaskExecutor() {
            override fun executeOnDiskIO(runnable: Runnable) = databaseExecutor.execute(runnable)
            override fun postToMainThread(runnable: Runnable) = runnable.run()
            override fun isMainThread(): Boolean = true
        })
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, OphotoDatabase::class.java)
            .allowMainThreadQueries()
            .setTransactionExecutor(databaseExecutor)
            .setQueryExecutor(databaseExecutor)
            .build()
        repository = FilterRepository(
            database.filterDao(),
            FilterImporterImpl(File(context.filesDir, "filters")),
        )
    }

    @After
    fun tearDown() {
        database.close()
        androidx.arch.core.executor.ArchTaskExecutor.getInstance().setDelegate(null)
        databaseExecutor.shutdown()
    }

    @Test
    fun `empty table exposes built-ins but hidden persisted built-in never returns`() = runTest {
        assertEquals(BuiltInPresets.ALL.map { it.id }, presetsOnDatabaseThread { repository.allPresetsFlow.first() }.map { it.id })

        repository.ensureBuiltInsSeeded()
        val hidden = BuiltInPresets.ALL.first()
        repository.deletePreset(hidden)
        repository.ensureBuiltInsSeeded()

        val presets = presetsOnDatabaseThread { repository.allPresetsFlow.first() }
        assertFalse(presets.any { it.id == hidden.id })
        assertEquals(BuiltInPresets.ALL.size - 1, presets.size)
        assertEquals(BuiltInPresets.ALL.size, presetsOnDatabaseThread { database.filterDao().getAllOnce() }.size)
    }

    @Test
    fun `unpersisted built-ins are added without replacing visible user data`() = runTest {
        val userFilter = BuiltInPresets.ALL.first().copy(
            id = "custom_visible",
            name = "Visible user filter",
            isBuiltIn = false,
            isFavorite = false,
        )
        repository.savePreset(userFilter)
        repository.deletePreset(BuiltInPresets.ALL.first().copy(isHidden = true))

        val presets = presetsOnDatabaseThread { repository.allPresetsFlow.first() }
        val custom = presets.single { it.id == userFilter.id }
        assertEquals(userFilter.name, custom.name)
        assertEquals(BuiltInPresets.ALL.size, presets.size)
        assertTrue(presets.none { it.id == BuiltInPresets.ALL.first().id })
    }

    @Test
    fun `invalid user config remains visible with persisted recovery metadata`() = runTest {
        database.filterDao().upsert(
            FilterEntity(
                id = "custom_damaged",
                name = "Recoverable filter",
                type = "BASIC_PARAMS",
                author = "User",
                createdAt = 123L,
                updatedAt = 456L,
                source = "custom",
                version = "2.3.4",
                previewPath = "preview.jpg",
                lutPath = "filters/lut_recoverable/lut.cube",
                configJson = "not-json",
                isFavorite = true,
                isHidden = false,
                sortOrder = 7,
                checksum = "checksum",
            ),
        )

        val restored = presetsOnDatabaseThread { repository.allPresetsFlow.first() }.single { it.id == "custom_damaged" }
        assertEquals("Recoverable filter", restored.name)
        assertEquals("User", restored.author)
        assertEquals("2.3.4", restored.version)
        assertEquals("filters/lut_recoverable/lut.cube", restored.lutPath)
        assertEquals("preview.jpg", restored.previewPath)
        assertTrue(restored.isFavorite)
        assertEquals(7, restored.sortOrder)
        assertEquals(123L, restored.createdAt)
    }

    private suspend fun <T> presetsOnDatabaseThread(block: suspend () -> T): T = withContext(
        databaseExecutor.asCoroutineDispatcher(),
    ) {
        database.withTransaction { block() }
    }
}
