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

package org.libreblock.protocol.network.session.play

import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.pack.PackMemoryError
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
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
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.config.profile.profiles.session.SessionProfile
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.textures.atlas.EarlyAtlases
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.VersionTypes
import java.io.InputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class SessionPreloadTest {
    private val profiles = UnsafeUtil.UNSAFE.allocateInstance(SelectedProfiles::class.java) as SelectedProfiles
    private val version = Version("26.4", 778, 778, VersionTypes.RELEASE, lazy { error("unused") })
    private val registries = UnsafeUtil.UNSAFE.allocateInstance(Registries::class.java) as Registries

    private class Tracked(private val failLoad: Boolean = false) : AssetsManager {
        var loads = 0
        var unloads = 0
        override val loaded get() = loads > 0 && unloads == 0
        override fun get(path: ResourceLocation): InputStream = throw UnsupportedOperationException()
        override fun getOrNull(path: ResourceLocation): InputStream? = null
        override fun load(latch: AbstractLatch?) {
            loads++
            if (failLoad) throw IllegalStateException("broken pack")
        }

        override fun unload() {
            unloads++
        }

        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = null
    }

    private fun assets(tracked: Tracked) = SessionAssetsManager(AssetsManagerProperties(PackProperties(1))).apply { this += tracked }

    @Test
    fun `hands the loaded registries and assets to the session`() {
        val tracked = Tracked()
        val assets = assets(tracked)
        val preload = SessionPreload(profiles, version, { registries }, { assets }).start { it() }
        assertSame(registries, preload.registries())
        assertSame(assets, preload.assets())
        assertEquals(1, tracked.loads)
        preload.close()
        assertEquals(0, tracked.unloads)
    }

    @Test
    fun `unloads the assets no session took`() {
        val tracked = Tracked()
        val preload = SessionPreload(profiles, version, { registries }, { assets(tracked) }).start { it() }
        preload.close()
        preload.close()
        assertEquals(1, tracked.unloads)
        assertNull(preload.assets())
        assertNull(preload.registries())
    }

    @Test
    fun `closing while loading unloads once loaded`() {
        val tasks = mutableListOf<() -> Unit>()
        val tracked = Tracked()
        val preload = SessionPreload(profiles, version, { registries }, { assets(tracked) }).start { tasks += it }
        preload.close()
        assertEquals(0, tracked.unloads)
        assertNull(preload.assets())
        assertNull(preload.registries())
        tasks.forEach { it() }
        assertEquals(1, tracked.unloads)
    }

    @Test
    fun `assets that are out of date are unloaded, not used`() {
        val tracked = Tracked()
        val preload = SessionPreload(profiles, version, { registries }, { assets(tracked) }, usable = { false }).start { it() }
        assertNull(preload.assets())
        assertEquals(1, tracked.unloads)
        assertSame(registries, preload.registries())
    }

    @Test
    fun `atlases taken while the assets still load arrive once they are built, and only once`() {
        val tasks = mutableListOf<() -> Unit>()
        val atlases = EarlyAtlases(EarlyAtlases.Settings(4, TextureFiltering.NONE, 1, 1024), Any(), TextureAtlasRegistry(emptyMap()))
        val preload = SessionPreload(profiles, version, { registries }, { assets(Tracked()) }, loadAtlases = { atlases }).start { tasks += it }
        val taken = CompletableFuture.supplyAsync { preload.takeAtlases() }
        while (preload.hasAtlases) Thread.onSpinWait()
        tasks.forEach { it() }
        assertSame(atlases, taken.get(5, TimeUnit.SECONDS))
        assertNull(preload.takeAtlases())
    }

    @Test
    fun `atlases can be looked at until they are taken or out of date`() {
        val tasks = mutableListOf<() -> Unit>()
        val assets = assets(Tracked())
        fun atlases(revision: Any) = EarlyAtlases(EarlyAtlases.Settings(4, TextureFiltering.NONE, 1, 1024), revision, TextureAtlasRegistry(emptyMap()))
        fun preload(revision: Any) = SessionPreload(profiles, version, { registries }, { assets }, loadAtlases = { atlases(revision) })
        val preload = preload(assets).start { tasks += it }
        assertEquals(false, preload.earlyAtlases()?.isDone)
        tasks.forEach { it() }
        val early = preload.earlyAtlases()?.get()
        assertSame(early, preload.takeAtlases())
        assertNull(preload.earlyAtlases())

        assertNull(preload(Any()).start { it() }.earlyAtlases()) // the packs were reloaded since
        assertNull(preload(assets).start { it() }.also { it.close() }.earlyAtlases())
    }

    @Test
    fun `atlases that can not be built leave the assets usable`() {
        val preload = SessionPreload(profiles, version, { registries }, { assets(Tracked()) }, loadAtlases = { throw IllegalStateException("broken texture") }).start { it() }
        assertNull(preload.takeAtlases())
        assertNotNull(preload.assets())
    }

    @Test
    fun `only what the packs break is their failure`() {
        fun failure(error: Throwable) = SessionPreload(profiles, version, { registries }, { assets(Tracked()) }, loadAtlases = { throw error }).start { it() }.packFailure()
        val broken = IllegalStateException("broken texture")
        val large = PackMemoryError("textures")
        assertSame(broken, failure(broken))
        assertSame(large, failure(large))
        assertNull(failure(OutOfMemoryError()))
        assertNull(SessionPreload(profiles, version, { registries }, { assets(Tracked()) }, loadAtlases = { atlases() }).start { it() }.packFailure())
        assertNull(SessionPreload(profiles, version, { registries }, { assets(Tracked(failLoad = true)) }, loadAtlases = { atlases() }).start { it() }.packFailure())
        assertNull(SessionPreload(profiles, version, { registries }, { assets(Tracked()) }, loadAtlases = { close(); throw broken }).start { it() }.packFailure())
    }

    @Test
    fun `closed before it loaded, nothing is loaded, built or translated any more`() {
        val tasks = mutableListOf<() -> Unit>()
        val steps = ArrayList<String>()
        val tracked = Tracked()
        val preload = SessionPreload(profiles, version, { steps += "registries"; registries }, { assets(tracked) }, loadAtlases = { steps += "atlases"; atlases() }, loadLanguage = { _, _ -> steps += "language"; throw IllegalStateException() }).start { tasks += it }
        preload.close()
        tasks.forEach { it() }
        assertEquals(emptyList(), steps)
        assertEquals(0, tracked.loads)
        assertEquals(1, tracked.unloads)
        assertNull(preload.takeAtlases())
    }

    @Test
    fun `closed while the assets load, neither atlases nor language follow`() {
        val steps = ArrayList<String>()
        lateinit var preload: SessionPreload
        val tracked = Tracked()
        preload = SessionPreload(profiles(), version, { registries }, { assets(tracked).also { preload.close() } }, loadAtlases = { steps += "atlases"; atlases() }, loadLanguage = { _, _ -> steps += "language"; throw IllegalStateException() })
        preload.start { it() }
        assertEquals(emptyList(), steps)
        assertEquals(1, tracked.unloads)
    }

    @Test
    fun `rejected assets get neither atlases nor language, and nobody waits for them`() {
        val tasks = mutableListOf<() -> Unit>()
        val steps = ArrayList<String>()
        lateinit var preload: SessionPreload
        preload = SessionPreload(profiles(), version, { registries }, { assets(Tracked()) }, loadAtlases = { steps += "atlases"; preload.assets(); atlases() }, loadLanguage = { _, _ -> steps += "language"; throw IllegalStateException() }, usable = { false }).start { tasks += it }
        val (_, load, language) = tasks
        load() // rejected while the atlases are built
        language()
        assertEquals(listOf("atlases"), steps)
        assertNull(preload.takeAtlases())
        assertNull(preload.takeLanguage("en_us", assets(Tracked())))
    }

    private fun atlases() = EarlyAtlases(EarlyAtlases.Settings(4, TextureFiltering.NONE, 1, 1024), Any(), TextureAtlasRegistry(emptyMap()))

    @Test
    fun `leaves what failed to the session`() {
        val tracked = Tracked(failLoad = true)
        val preload = SessionPreload(profiles, version, { throw IllegalStateException("no registries") }, { assets(tracked) }).start { it() }
        assertNull(preload.registries())
        assertNull(preload.assets())
        assertEquals(1, tracked.unloads)
    }

    @Test
    fun `the language is loaded once, for the code and the packs it was loaded with`() {
        val profiles = profiles().apply { session.language = "de_de" }
        val translator = object : Translator {
            override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? = null
        }
        val codes = ArrayList<String>()
        fun preload() = SessionPreload(profiles, version, { registries }, { assets(Tracked()) }, loadLanguage = { code, _ -> codes += code; translator }).start { it() }
        val preload = preload()
        val assets = assertNotNull(preload.assets())
        assertSame(translator, preload.takeLanguage("de_de", assets))
        assertEquals(listOf("de_de"), codes)
        assertNull(preload.takeLanguage("de_de", assets), "kept for the whole session")

        preload().let { assertNull(it.takeLanguage("en_us", assertNotNull(it.assets()))) }
        preload().let { assertNull(it.takeLanguage("de_de", assets(Tracked()))) }
        preload().let { assertNull(it.takeLanguage("de_de", assertNotNull(it.assets()).apply { preReload = true })) }
    }

    @Test
    fun `a language that can not be loaded is left to the session`() {
        val preload = SessionPreload(profiles(), version, { registries }, { assets(Tracked()) }, loadLanguage = { _, _ -> throw IllegalStateException("broken language") }).start { it() }
        assertNull(preload.takeLanguage("en_us", assertNotNull(preload.assets())))
    }

    private fun profiles() = SelectedProfiles(
        eros = ErosProfile(), account = AccountProfile(), particle = ParticleProfile(), audio = AudioProfile(), entity = EntityProfile(), resources = ResourcesProfile(), rendering = RenderingProfile(),
        block = BlockProfile(), session = SessionProfile(), gui = GUIProfile(), controls = ControlsProfile(), other = OtherProfile(),
    )
}
