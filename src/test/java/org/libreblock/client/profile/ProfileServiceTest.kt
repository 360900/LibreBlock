/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.client.profile

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.libreblock.config.profile.ProfileLock
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.ProfileType
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.storage.ProfileStorage
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.data.registries.identified.Namespaces.libreblock
import java.nio.file.Files
import java.nio.file.Path

class ProfileServiceTest {
    private lateinit var previousPath: Path
    private var previousHotReloading = false
    private var previousSaving = false
    private lateinit var root: Path
    private lateinit var manager: TestProfileManager

    @BeforeEach
    fun setup() {
        previousPath = ProfileOptions.path
        previousHotReloading = ProfileOptions.hotReloading
        previousSaving = ProfileOptions.saving
        root = Files.createTempDirectory("libreblock-profiles")
        ProfileOptions.path = root
        ProfileOptions.hotReloading = false
        ProfileOptions.saving = false
        manager = TestProfileManager()
        manager.load()
    }

    @AfterEach
    fun teardown() {
        ProfileOptions.path = previousPath
        ProfileOptions.hotReloading = previousHotReloading
        ProfileOptions.saving = previousSaving
        root.toFile().deleteRecursively()
    }

    @Test
    fun `create a profile`() {
        val profile = ProfileService.create(manager, "Second")

        assertNotNull(profile)
        assertEquals(listOf("Default", "Second"), ProfileService.profiles(manager).map { it.storage?.name })
    }

    @Test
    fun `reject invalid and duplicate names`() {
        ProfileService.create(manager, "Second")

        assertFalse(ProfileService.canCreate(manager, "Second"))
        assertNull(ProfileService.create(manager, "Second"))
        assertFalse(ProfileService.canCreate(manager, "bad/name"))
        assertNull(ProfileService.create(manager, "bad/name"))
    }

    @Test
    fun `select a profile`() {
        val profile = ProfileService.create(manager, "Second")!!

        ProfileService.select(manager, profile)

        assertEquals("Second", manager.selected.storage?.name)
        assertSame(manager["Second"], manager.selected)
    }

    @Test
    fun `delete profiles but not the selected one`() {
        val default = manager.selected
        val second = ProfileService.create(manager, "Second")!!

        assertFalse(ProfileService.delete(manager, default))
        assertTrue(ProfileService.delete(manager, second))
        assertNull(manager["Second"])
        assertEquals(listOf(default), ProfileService.profiles(manager))
    }

    private class TestProfile(override var storage: ProfileStorage? = null) : Profile {
        override val lock = ProfileLock()

        companion object : ProfileType<TestProfile> {
            override val identifier = libreblock("profile_service_test")
            override val clazz = TestProfile::class.java

            override fun create(storage: ProfileStorage?) = TestProfile(storage)
        }
    }

    private class TestProfileManager : StorageProfileManager<TestProfile>() {
        override val type get() = TestProfile
        override val latestVersion get() = 1
    }
}
