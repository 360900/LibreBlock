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

package org.libreblock.client.resourcepack

import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.minecraft.index.IndexPacks
import org.libreblock.assets.minecraft.index.TestIndexStore
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.pack.TerrainPackError
import org.libreblock.assets.pack.TestPacks
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.assets.util.AssetsOptions
import org.libreblock.config.options.GameOptions
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.config.profile.profiles.audio.AudioProfile
import org.libreblock.config.profile.profiles.block.BlockProfile
import org.libreblock.config.profile.profiles.controls.ControlsProfile
import org.libreblock.config.profile.profiles.entity.EntityProfile
import org.libreblock.config.profile.profiles.eros.ErosProfile
import org.libreblock.config.profile.profiles.gui.GUIProfile
import org.libreblock.config.profile.profiles.other.OtherProfile
import org.libreblock.config.profile.profiles.particle.ParticleProfile
import org.libreblock.config.profile.profiles.rendering.RenderingProfile
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.config.profile.profiles.session.SessionProfile
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.div

class PackServiceTest {
    private lateinit var previousFolder: Path
    private lateinit var folder: Path

    @BeforeEach
    fun setup() {
        previousFolder = PackService.folder
        folder = Files.createTempDirectory("libreblock-packs")
        PackService.folder = folder
    }

    @AfterEach
    fun teardown() {
        PackService.folder = previousFolder
        PackService.refresh()
        folder.toFile().deleteRecursively()
    }

    @Test
    fun `lists folder packs with file ids`() {
        TestPacks.zip(folder / "First.zip", mapOf("pack.mcmeta" to TestPacks.META))
        TestPacks.directory(Files.createDirectories(folder / "Second"), mapOf("pack.mcmeta" to TestPacks.META))
        TestPacks.zip(folder / "Broken.zip", mapOf("x" to ""))
        Files.createDirectories(folder / "not a pack")
        Files.writeString(folder / "notes.txt", "")
        PackService.refresh()

        assertEquals(listOf("file/First.zip", "file/Second", "vanilla"), PackService.repository.available.keys.toList())
        assertEquals("First.zip", PackService.repository["file/First.zip"]!!.title)
        assertEquals(PackSource.FOLDER, PackService.repository["file/Second"]!!.source)
        assertEquals(listOf("vanilla"), PackService.repository.selectedIds)
    }

    @Test
    fun `the vanilla pack metadata falls back to the own root file`() {
        PackService.refresh()
        assertEquals("English", PackService.repository["vanilla"]!!.metadata.languages["en_us"]?.name)
    }

    @Test
    fun `an unreadable asset store pack mcmeta or index gives the built-in metadata`() {
        val storeField = PackService::class.java.getDeclaredField("storeProfile").apply { isAccessible = true }
        val previousStore = storeField.get(PackService)
        val previousRoot = PackService.storeRoot
        val previousPath = AssetsOptions.path
        val assets = Files.createTempDirectory("libreblock-pack-store")
        try {
            AssetsOptions.path = assets
            storeField.set(PackService, TestIndexStore.offline(assets))
            for (property in listOf(TestIndexStore.unreadableRoot(), TestIndexStore.missingIndex())) {
                PackService.storeRoot = { TestIndexStore.latest(property) { IndexPacks.root(it) } }
                PackService.refresh()
                assertEquals(PackSources.VANILLA_METADATA.languages, PackService.repository["vanilla"]!!.metadata.languages)
            }
            PackService.storeRoot = { TestIndexStore.latest(null) { IndexPacks.root(it) } }
            PackService.refresh()
            assertEquals("English", PackService.repository["vanilla"]!!.metadata.languages["en_us"]?.name)
        } finally {
            storeField.set(PackService, previousStore)
            PackService.storeRoot = previousRoot
            AssetsOptions.path = previousPath
            assets.toFile().deleteRecursively()
        }
    }

    private fun profiles() = SelectedProfiles(
        eros = ErosProfile(), account = AccountProfile(), particle = ParticleProfile(), audio = AudioProfile(), entity = EntityProfile(), resources = ResourcesProfile(),
        rendering = RenderingProfile(), block = BlockProfile(), session = SessionProfile(), gui = GUIProfile(), controls = ControlsProfile(), other = OtherProfile(),
    )

    @Test
    fun `high contrast toggle saves options immediately`() {
        val root = Files.createTempDirectory("libreblock-high-contrast")
        val profileField = PackService::class.java.getDeclaredField("profile").apply { isAccessible = true }
        val storeField = PackService::class.java.getDeclaredField("storeProfile").apply { isAccessible = true }
        val previousProfile = profileField.get(PackService)
        val previousStore = storeField.get(PackService)
        val previousRoots = PackService.builtInRoots
        val previousAvailable = PackService.repository.available
        val previousSelected = PackService.repository.selected
        val previousOptions = GameOptionsManager.options
        val previousEnabled = GameOptionsManager.enabled
        try {
            val profiles = profiles()
            val file = root.resolve("options.txt")
            val options = GameOptions(file)
            GameOptionsManager.enabled = true
            GameOptionsManager.attach(profiles, options)
            profileField.set(PackService, profiles.resources)
            storeField.set(PackService, profiles.resources)
            PackService.builtInRoots = listOfNotNull(PackSources.ownRoot())
            PackService.refresh()
            profiles.resources.assets.selectedPacks.clear()
            profiles.resources.assets.selectedPacks += "vanilla"
            PackService.repository.select(listOf("vanilla"))
            PackService.highContrast = true
            assertTrue("high_contrast" in Files.readAllLines(file).single { it.startsWith("resourcePacks:") })
            PackService.highContrast = false
            assertFalse("high_contrast" in Files.readAllLines(file).single { it.startsWith("resourcePacks:") })
        } finally {
            GameOptionsManager.enabled = previousEnabled
            GameOptionsManager.attach(profiles(), previousOptions)
            profileField.set(PackService, previousProfile)
            storeField.set(PackService, previousStore)
            PackService.builtInRoots = previousRoots
            PackService.repository::available.forceSet(previousAvailable)
            PackService.repository::selected.forceSet(previousSelected)
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `reload requests made before the queued reload starts join it`() {
        val reloads = AtomicInteger()
        val listener = { reloads.incrementAndGet(); Unit }
        PackService.reloadListeners += listener
        try {
            val gate = CountDownLatch(1)
            PackService.run { gate.await() }
            repeat(3) { PackService.reload() }
            gate.countDown()
            val done = CountDownLatch(1)
            PackService.run { done.countDown() }
            done.await(10, TimeUnit.SECONDS)
            assertEquals(1, reloads.get())

            PackService.reload()
            val again = CountDownLatch(1)
            PackService.run { again.countDown() }
            again.await(10, TimeUnit.SECONDS)
            assertEquals(2, reloads.get())
        } finally {
            PackService.reloadListeners -= listener
        }
    }

    /** Waits for what is queued on the pack thread. */
    private fun settle() {
        val done = CountDownLatch(1)
        PackService.run { done.countDown() }
        assertTrue(done.await(10, TimeUnit.SECONDS))
    }

    /** Loads the packs [select] names one after the other and gives [test] what the assets of a client hold. */
    private fun loaded(vararg select: List<String>, test: (PackStackAssetsManager) -> Unit) {
        for (name in listOf("a", "b")) TestPacks.zip(folder / "$name.zip", mapOf("pack.mcmeta" to TestPacks.META))
        PackService.refresh()
        val base = object : AssetsManager {
            override val loaded get() = true
            override fun load(latch: AbstractLatch?) = Unit
            override fun unload() = Unit
            override fun get(path: ResourceLocation): InputStream = throw FileNotFoundException("$path")
            override fun getOrNull(path: ResourceLocation): InputStream? = null
            override fun getAssetsManager(path: ResourceLocation): AssetsManager? = null
        }
        val manager = PackStackAssetsManager(base, emptyList()).apply { load() }
        PackService.managers += manager
        try {
            for (packs in select) {
                PackService.repository.select(packs)
                PackService.reload()
                settle()
            }
            test(manager)
        } finally {
            PackService.managers -= manager
            manager.unload()
            PackService.repository.select(emptyList())
            PackService.reload()
            settle()
        }
    }

    private val PackStackAssetsManager.ids get() = packs.map { it.id }

    @Test
    fun `terrain that does not fit brings back the packs before, also while the selection is edited`() = loaded(listOf("vanilla", "file/a.zip"), listOf("vanilla", "file/a.zip", "file/b.zip")) { manager ->
        assertEquals(listOf("vanilla", "file/a.zip", "file/b.zip"), manager.ids)
        val failure = TerrainPackError(manager, manager.revision)
        PackService.repository.select(listOf("vanilla", "file/b.zip")) // the open pack screen
        PackService.terrainFailed(failure)
        settle()
        assertEquals(listOf("vanilla", "file/a.zip"), manager.ids)
        assertEquals(manager.ids, PackService.repository.selectedIds)

        val revision = manager.revision
        PackService.terrainFailed(failure) // of the packs that are gone
        settle()
        assertSame(revision, manager.revision)
    }

    @Test
    fun `packs that are deselected before their terrain fails stay that way`() = loaded(listOf("vanilla", "file/a.zip"), listOf("vanilla", "file/b.zip")) { manager ->
        val gate = CountDownLatch(1)
        PackService.run { gate.await() }
        PackService.terrainFailed(TerrainPackError(manager, manager.revision))
        PackService.repository.select(listOf("vanilla"))
        PackService.reload()
        gate.countDown()
        settle()
        assertEquals(listOf("vanilla"), manager.ids)
        assertEquals(listOf("vanilla"), PackService.repository.selectedIds)
    }
}
