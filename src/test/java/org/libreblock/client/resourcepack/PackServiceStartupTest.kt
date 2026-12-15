/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package org.libreblock.client.resourcepack

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.pack.TestPacks
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.terminal.RunConfiguration
import java.nio.file.Files
import java.nio.file.Path
import java.util.Collections
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit
import kotlin.io.path.div

class PackServiceStartupTest {
    private val profileField = PackService::class.java.getDeclaredField("profile").apply { isAccessible = true }

    private inner class Restore(private val root: Path) {
        val profile = profileField.get(PackService)
        val folder = PackService.folder
        val available = PackService.repository.available
        val selected = PackService.repository.selected
        val server = PackService.server.packs
        val home = RunConfiguration.home

        fun restore() {
            profileField.set(PackService, profile)
            PackService.folder = folder
            PackService.server.packs = server
            PackService.repository::available.forceSet(available)
            PackService.repository::selected.forceSet(selected)
            RunConfiguration.home = home
            root.toFile().deleteRecursively()
        }
    }

    private fun setup(root: Path): ResourcesProfile {
        RunConfiguration.home = root / "home"
        PackService.folder = Files.createDirectories(root / "packs")
        TestPacks.zip(PackService.folder / "a.zip", mapOf("pack.mcmeta" to TestPacks.META))
        profileField.set(PackService, null)
        PackService.server.packs = emptyList()
        PackService.refresh()
        PackService.repository.select(emptyList())
        return ResourcesProfile().apply {
            assets.selectedPacks += "file/a.zip"
            assets.selectedPacks += "file/missing.zip"
            assets.incompatiblePacks += "file/missing.zip"
        }
    }

    @Test
    fun `owner flip between prepare checks leaves profile repository and options untouched`() {
        val root = Files.createTempDirectory("libreblock-startup-owner")
        val restore = Restore(root)
        try {
            val resources = setup(root)
            val available = PackService.repository.available
            val selected = PackService.repository.selected
            val ids = resources.assets.selectedPacks.toList()
            val incompatible = resources.assets.incompatiblePacks.toList()
            var checks = 0
            val startup = PackService.Startup(resources) { checks++ == 0 }
            assertNull(startup.prepare())
            assertEquals(2, checks)
            assertNull(profileField.get(PackService))
            assertSame(available, PackService.repository.available)
            assertSame(selected, PackService.repository.selected)
            assertEquals(ids, resources.assets.selectedPacks.toList())
            assertEquals(incompatible, resources.assets.incompatiblePacks.toList())
        } finally {
            restore.restore()
        }
    }

    @Test
    fun `owner flip after publishing rolls profile repository and options back`() {
        val root = Files.createTempDirectory("libreblock-startup-rollback")
        val restore = Restore(root)
        try {
            val resources = setup(root)
            val available = PackService.repository.available
            val selected = PackService.repository.selected
            val ids = resources.assets.selectedPacks.toList()
            val incompatible = resources.assets.incompatiblePacks.toList()
            var checks = 0
            val startup = PackService.Startup(resources) { checks++ < 2 }
            assertNull(startup.prepare())
            assertEquals(3, checks)
            assertNull(profileField.get(PackService))
            assertSame(available, PackService.repository.available)
            assertSame(selected, PackService.repository.selected)
            assertEquals(ids, resources.assets.selectedPacks.toList())
            assertEquals(incompatible, resources.assets.incompatiblePacks.toList())
        } finally {
            restore.restore()
        }
    }

    @Test
    fun `concurrent options mutation and clear does not race ownership checks`() {
        val root = Files.createTempDirectory("libreblock-startup-race")
        val restore = Restore(root)
        try {
            val resources = setup(root)
            val startup = PackService.Startup(resources)
            val packs = startup.prepare()!!
            assertTrue(packs.any { it.id == "file/a.zip" })
            assertSame(resources, profileField.get(PackService))
            val selected = PackService.repository.selected
            val ids = resources.assets.selectedPacks.toList()
            val incompatible = resources.assets.incompatiblePacks.toList()
            val barrier = CyclicBarrier(2)
            val errors = Collections.synchronizedList(mutableListOf<Throwable>())
            val mutator = Thread {
                try {
                    barrier.await(30, TimeUnit.SECONDS)
                    repeat(2000) {
                        resources.assets.selectedPacks.clear()
                        resources.assets.incompatiblePacks.clear()
                        resources.assets.selectedPacks.addAll(ids)
                        resources.assets.incompatiblePacks.addAll(incompatible)
                        resources.assets.selectedPacks.clear()
                        resources.assets.incompatiblePacks.clear()
                    }
                } catch (error: Throwable) {
                    errors += error
                }
            }
            mutator.start()
            barrier.await(30, TimeUnit.SECONDS)
            val current = PackService.Startup::class.java.getDeclaredMethod("current").apply { isAccessible = true }
            try {
                repeat(2000) { current.invoke(startup) }
            } catch (error: Throwable) {
                errors += error
            }
            mutator.join(30_000)
            assertFalse(mutator.isAlive)
            assertTrue(errors.isEmpty(), errors.joinToString { it.stackTraceToString() })
            assertFalse(startup.commit())
            assertSame(resources, profileField.get(PackService))
            assertSame(selected, PackService.repository.selected)
            assertTrue(resources.assets.selectedPacks.isEmpty())
            assertTrue(resources.assets.incompatiblePacks.isEmpty())
        } finally {
            restore.restore()
        }
    }
}
