package com.ophoto.data.importer

import com.ophoto.BuildConfig
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FilterImporterVersionTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `default compatibility version follows generated BuildConfig`() = runTest {
        val importer = FilterImporterImpl(storageRoot = tempFolder.newFolder("default-version"))

        assertEquals(
            ValidationResult.Valid,
            importer.validate(manifest(minAppVersion = BuildConfig.VERSION_NAME)),
        )
        val incompatible = importer.validate(manifest(minAppVersion = "${BuildConfig.VERSION_NAME}.1"))
        assertTrue(incompatible is ValidationResult.Invalid)
        assertEquals(ImportErrorCode.VERSION_NOT_COMPATIBLE, (incompatible as ValidationResult.Invalid).code)
        assertTrue(incompatible.reason.contains(BuildConfig.VERSION_NAME))
    }

    @Test
    fun `constructor version injection overrides BuildConfig for tests`() = runTest {
        val importer = FilterImporterImpl(
            storageRoot = tempFolder.newFolder("injected-version"),
            currentAppVersion = "9.8.7",
        )

        assertEquals(ValidationResult.Valid, importer.validate(manifest(minAppVersion = "9.8.7")))
        val incompatible = importer.validate(manifest(minAppVersion = "9.8.8"))
        assertTrue(incompatible is ValidationResult.Invalid)
        assertTrue((incompatible as ValidationResult.Invalid).reason.contains("9.8.7"))
    }

    private fun manifest(minAppVersion: String) = FilterPackManifest(
        id = "version-test",
        name = "Version test",
        version = "1.0.0",
        author = "Ophoto",
        description = "",
        minAppVersion = minAppVersion,
        lutFileName = null,
        previewFileName = null,
    )
}
