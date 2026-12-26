/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.client

import org.junit.jupiter.api.Test
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.resource.DownloadedAssetsManager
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
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.config.profile.profiles.session.SessionProfile
import org.libreblock.gui.rendering.textures.atlas.EarlyAtlases
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.protocol.network.session.play.SessionPreload
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.VersionTypes
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class JoinPreloadTest {
    private val version = Version("26.4", 778, 778, VersionTypes.RELEASE, lazy { error("unused") })
    private val profiles = profiles()
    private val created = ArrayList<SessionPreload>()

    private fun profiles() = SelectedProfiles(
        eros = ErosProfile(), account = AccountProfile(), particle = ParticleProfile(), audio = AudioProfile(), entity = EntityProfile(), resources = ResourcesProfile(), rendering = RenderingProfile(),
        block = BlockProfile(), session = SessionProfile(), gui = GUIProfile(), controls = ControlsProfile(), other = OtherProfile(),
    )

    private var packs: Any = "packs"

    /** The default pack could not be downloaded */
    private var offline = false

    private fun assets() = SessionAssetsManager(AssetsManagerProperties(PackProperties(1))).apply {
        if (!offline) return@apply
        downloads = listOf(DownloadedAssetsManager { null }).onEach { this += it }
    }

    private fun checked(atlases: () -> EarlyAtlases) = JoinPreload({ packs }) { profiles, version ->
        SessionPreload(profiles, version, { error("unused") }, { assets() }, { atlases() }).start { it() }.also { created += it }
    }

    @Test
    fun `packs that are fine are checked once and kept for the join`() {
        val preload = checked { EarlyAtlases(EarlyAtlases.Settings(4, TextureFiltering.NONE, 1, 1024), Any(), TextureAtlasRegistry(emptyMap())) }
        assertNull(preload.check(profiles, version))
        preload.prepare(profiles, version)
        assertSame(created.single(), preload.take(profiles, version))
        assertNotNull(created.single().takeAtlases())
    }

    @Test
    fun `packs that can not be used are not kept`() {
        val error = IllegalStateException("broken atlas")
        val preload = checked { throw error }
        assertSame(error, preload.check(profiles, version))
        assertNull(created.single().assets())
    }

    private fun preload() = JoinPreload({ packs }) { profiles, version ->
        SessionPreload(profiles, version, { error("unused") }, { assets() }).start { it() }.also { created += it }
    }

    @Test
    fun `a join takes what was loaded in the menu`() {
        val preload = preload()
        preload.prepare(profiles, version)
        preload.prepare(profiles, version)
        assertEquals(1, created.size)
        assertSame(created[0], preload.take(profiles, version))
        assertNotNull(created[0].assets())
    }

    @Test
    fun `memory given back at once includes what is being built`() {
        val building = CountDownLatch(1)
        val ended = AtomicBoolean()
        val preload = JoinPreload({ packs }) { profiles, version ->
            SessionPreload(profiles, version, { error("unused") }, { assets() }, loadAtlases = {
                building.countDown()
                while (!unwanted) Thread.sleep(1)
                Thread.sleep(50)
                ended.set(true)
                error("given up")
            }, loadLanguage = { _, _ -> error("unused") }).start().also { created += it }
        }
        preload.release() // nothing is loaded yet
        preload.prepare(profiles, version)
        assertTrue(building.await(10, TimeUnit.SECONDS))
        preload.release()
        assertTrue(ended.get())
        assertNull(created.single().takeAtlases())
        assertNotSame(created.single(), preload.take(profiles, version))
    }

    @Test
    fun `every join gets its own`() {
        val preload = preload()
        preload.prepare(profiles, version)
        assertNotSame(preload.take(profiles, version), preload.take(profiles, version))
    }

    @Test
    fun `a changed setting loads again and frees the old one`() {
        val preload = preload()
        preload.prepare(profiles, version)
        profiles.resources.assets.defaultSounds = !profiles.resources.assets.defaultSounds
        assertSame(preload.take(profiles, version), created[1])
        assertNull(created[0].assets())
    }

    @Test
    fun `another resources profile loads again`() {
        val preload = preload()
        preload.prepare(profiles, version)
        assertSame(preload.take(profiles(), version), created[1])
        assertNull(created[0].assets())
    }

    @Test
    fun `packs that are the same again keep it, others load again`() {
        val preload = preload()
        packs = listOf("vanilla")
        preload.prepare(profiles, version)
        packs = listOf("vanilla")
        preload.prepare(profiles, version)
        assertEquals(1, created.size)

        packs = listOf("vanilla", "file/a.zip")
        preload.prepare(profiles, version)
        assertEquals(2, created.size)
        assertNull(created[0].assets())
        assertSame(created[1], preload.take(profiles, version))
    }

    @Test
    fun `packs changed after it was loaded are not used`() {
        val preload = preload()
        preload.prepare(profiles, version)
        packs = "others"
        assertSame(preload.take(profiles, version), created[1])
        assertNull(created[0].assets())
    }

    @Test
    fun `memory given back is loaded again for the next menu`() {
        val preload = preload()
        preload.prepare(profiles, version)
        preload.clear()
        assertNull(created[0].assets())
        preload.prepare(profiles, version)
        assertSame(created[1], preload.take(profiles, version))
        assertNotNull(created[1].assets())
    }

    /** Every join tries a failed download again, and that is what the new preload just did */
    @Test
    fun `without the default pack a join loads once more, not twice`() {
        offline = true
        val preload = preload()
        preload.prepare(profiles, version)
        assertTrue(created[0].incomplete)
        val taken = preload.take(profiles, version)
        assertSame(created[1], taken)
        assertNull(created[0].assets())
        assertTrue(taken.incomplete)
        assertNotNull(taken.assets(), "the session would load all of it again")
        assertEquals(2, created.size)
    }

    @Test
    fun `without the default pack the first join uses what it loads`() {
        offline = true
        assertNotNull(preload().take(profiles, version).assets())
        assertEquals(1, created.size)
    }

    @Test
    fun `a session that can not be made frees its preload`() {
        val failure = IllegalStateException("no session")
        val error = assertFailsWith<IllegalStateException> { JoinPreload.join(preload(), profiles, version) { assertSame(created.single(), it); throw failure } }
        assertSame(failure, error)
        assertNull(created.single().assets())
    }

    @Test
    fun `quitting frees it and nothing loads after`() {
        val preload = preload()
        preload.prepare(profiles, version)
        preload.stop()
        assertNull(created[0].assets())
        preload.prepare(profiles, version)
        assertEquals(1, created.size)
    }
}
