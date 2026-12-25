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

package org.libreblock.client.profile

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.config.options.GameOptions
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.config.profile.profiles.audio.AudioProfile
import org.libreblock.config.profile.profiles.block.BlockProfile
import org.libreblock.config.profile.profiles.controls.ControlsProfile
import org.libreblock.config.profile.profiles.controls.ControlsProfileManager
import org.libreblock.config.profile.profiles.entity.EntityProfile
import org.libreblock.config.profile.profiles.eros.ErosProfile
import org.libreblock.config.profile.profiles.gui.GUIProfile
import org.libreblock.config.profile.profiles.other.OtherProfile
import org.libreblock.config.profile.profiles.particle.ParticleProfile
import org.libreblock.config.profile.profiles.rendering.RenderingProfile
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.config.profile.profiles.session.SessionProfile
import org.libreblock.config.profile.storage.FileStorage
import org.libreblock.config.profile.storage.ProfileIOManager
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.config.profile.ProfileType
import org.libreblock.config.profile.profiles.rendering.RenderingProfileManager
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.json.Jackson
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

/** Selecting a profile while the client runs. */
class ProfileSwitchTest {
    private class Rendering : StorageProfileManager<RenderingProfile>() {
        override val latestVersion get() = RenderingProfileManager.latestVersion
        override val type: ProfileType<RenderingProfile> get() = RenderingProfile
    }

    @TempDir
    lateinit var root: Path
    private val path = ProfileOptions.path
    private val hotReloading = ProfileOptions.hotReloading
    private val home = RunConfiguration.home
    private val enabled = GameOptionsManager.enabled
    private val options = GameOptionsManager.options
    private lateinit var manager: Rendering

    @BeforeEach
    fun setup() {
        ProfileOptions.path = root.resolve("profiles")
        ProfileOptions.hotReloading = false
        RunConfiguration.home = root
        manager = Rendering().apply { load() }
    }

    @AfterEach
    fun teardown() {
        ProfileIOManager.flush()
        GameOptionsManager.enabled = enabled
        ProfileOptions.path = path
        ProfileOptions.hotReloading = hotReloading
        RunConfiguration.home = home
    }

    private fun profiles() = SelectedProfiles(
        eros = ErosProfile(), account = AccountProfile(), particle = ParticleProfile(), audio = AudioProfile(), entity = EntityProfile(), resources = ResourcesProfile(),
        rendering = manager.selected, block = BlockProfile(), session = SessionProfile(), gui = GUIProfile(), controls = ControlsProfile(), other = OtherProfile(),
    )

    private fun saved(name: String) = Jackson.MAPPER.readTree(root.resolve("profiles/libreblock/rendering/$name.json").toFile())

    @Test
    fun `what holds and observes the old profile gets the values of the new one`() {
        val held = manager.selected
        val fov = held.camera
        val seen = mutableListOf<Float>()
        fov::fov.observe(this) { seen += it }
        val second = manager.create("Second")
        second.camera.fov = 90.0f

        ProfileService.select(manager, second)

        assertEquals(90.0f, fov.fov)
        assertEquals(listOf(90.0f), seen)
        assertEquals("Second", manager.selected.storage?.name)
        assertEquals(70.0f, manager["Default"]!!.camera.fov)
    }

    @Test
    fun `each file keeps its values`() {
        val held = manager.selected
        val second = manager.create("Second")
        second.camera.fov = 90.0f
        ProfileService.select(manager, second)
        manager.selected.camera.fov = 100.0f
        ProfileIOManager.flush()
        assertEquals(100.0f, saved("Second")["camera"]["fov"].floatValue())
        assertEquals(70.0f, saved("Default")["camera"]["fov"].floatValue())
        assertEquals("Second", Files.readString(root.resolve("profiles/libreblock/rendering/selected")))

        ProfileService.select(manager, manager["Default"]!!)
        assertEquals(70.0f, held.camera.fov)
        assertEquals("Default", manager.selected.storage?.name)
    }

    @Test
    fun `the options file takes the values of the selected profile`() {
        val next = GameOptions(root.resolve(GameOptionsManager.FILE), locale = Locale.ENGLISH)
        GameOptionsManager.enabled = true
        try {
            GameOptionsManager.attach(profiles(), next)
            val second = manager.create("Second")
            second.camera.fov = 90.0f
            ProfileService.select(manager, second)
            assertEquals(90, next.fov.value)
            val again = GameOptions(root.resolve(GameOptionsManager.FILE), locale = Locale.ENGLISH).apply { load() }
            assertEquals(90, again.fov.value)
        } finally {
            GameOptionsManager.attach(profiles(), options)
        }
    }

    @Test
    fun `a change made before the switch reaches its own file`() {
        manager.selected.camera.fov = 80.0f
        val second = manager.create("Second")
        ProfileService.select(manager, second)
        ProfileIOManager.flush()
        assertEquals(80.0f, saved("Default")["camera"]["fov"].floatValue())
        assertEquals(70.0f, saved("Second")["camera"]["fov"].floatValue())
        assertTrue(manager.profiles.keys.containsAll(listOf("Default", "Second")))
    }

    private fun pinned(name: String) = SelectedProfiles(
        overrides = mapOf(RenderingProfile to name), rendering = manager[name]!!,
        eros = ErosProfile(), account = AccountProfile(), particle = ParticleProfile(), audio = AudioProfile(), entity = EntityProfile(), resources = ResourcesProfile(),
        block = BlockProfile(), session = SessionProfile(), gui = GUIProfile(), controls = ControlsProfile(), other = OtherProfile(),
    )

    @Test
    fun `a pinned profile keeps its values and its file`() {
        val second = manager.create("Second")
        second.camera.fov = 90.0f
        val session = pinned("Second")
        val other = pinned("Default")

        ProfileService.select(manager, second)
        assertEquals(90.0f, session.rendering.camera.fov)
        assertEquals(70.0f, other.rendering.camera.fov)
        session.rendering.camera.fov = 95.0f
        other.rendering.camera.fov = 60.0f
        assertEquals(95.0f, manager.selected.camera.fov)
        ProfileIOManager.flush()
        assertEquals(95.0f, saved("Second")["camera"]["fov"].floatValue())
        assertEquals(60.0f, saved("Default")["camera"]["fov"].floatValue())

        ProfileService.select(manager, manager["Default"]!!)
        assertEquals(95.0f, session.rendering.camera.fov)
        assertEquals(60.0f, other.rendering.camera.fov)
    }

    @Test
    fun `what observes a pinned profile sees one change, with its values`() {
        val default = manager.selected
        val second = manager.create("Second")
        second.camera.fov = 90.0f
        val session = pinned("Second")
        val events = mutableListOf<Pair<String?, Float>>()
        val wrong = mutableListOf<Float>()
        for (profile in listOf(default, second)) profile.camera::fov.observe(this) { if (session.rendering === profile && it != 90.0f) wrong += it }
        session::rendering.observe(this) { events += it.storage?.name to it.camera.fov }
        var current = session.rendering

        for (name in listOf("Second", "Default")) {
            ProfileService.select(manager, manager[name]!!)
            assertEquals(listOf<Pair<String?, Float>>("Second" to 90.0f), events)
            assertFalse(current === session.rendering)
            current = session.rendering
            events.clear()
        }
        ProfileService.select(manager, manager.create("Third"))
        assertEquals(emptyList<Pair<String?, Float>>(), events)
        assertEquals(emptyList<Float>(), wrong)
    }

    private val work = ProfileIOManager::class.java.getDeclaredMethod("work").apply { isAccessible = true }

    @Test
    fun `a file changed during a switch stays with its profile`() {
        val second = manager.create("Second")
        second.camera.fov = 90.0f
        ProfileIOManager.flush()
        val storage = manager.selected.storage as FileStorage
        val file = root.resolve("profiles/libreblock/rendering/Default.json")
        Files.writeString(file, Files.readString(file).replace(Regex("\"fov\" *: *[0-9.]+"), "\"fov\" : 100.0"))
        var reload: Thread? = null
        manager.selected.camera::fov.observe(this) {
            if (reload != null) return@observe
            ProfileIOManager.reload(storage)
            reload = Thread { work.invoke(ProfileIOManager) }.apply { start(); join(200) }
        }

        ProfileService.select(manager, second)
        reload!!.join(10_000)
        assertFalse(reload!!.isAlive)
        assertEquals(90.0f, manager.selected.camera.fov)
        assertEquals(100.0f, manager["Default"]!!.camera.fov)
        for (profile in manager) profile.storage!!.invalidate()
        ProfileIOManager.flush()
        assertEquals(90.0f, saved("Second")["camera"]["fov"].floatValue())
        assertEquals(100.0f, saved("Default")["camera"]["fov"].floatValue())
    }

    @Test
    fun `an observer may save from another thread while profiles are switched`() {
        val second = manager.create("Second")
        second.camera.fov = 90.0f
        val third = manager.create("Third")
        var blocked = true
        manager.selected.camera::fov.observe(this) {
            val thread = Thread { third.camera.fov = 80.0f }.apply { isDaemon = true; start(); join(10_000) }
            blocked = thread.isAlive
        }
        ProfileService.select(manager, second)
        assertFalse(blocked)
        ProfileIOManager.flush()
        assertEquals(80.0f, saved("Third")["camera"]["fov"].floatValue())
    }

    @Test
    fun `an observer that fails does not stop a switch halfway`() {
        val current = manager.selected
        val second = manager.create("Second")
        second.camera.fov = 90.0f
        second.light.gamma = 1.0f
        val gamma = current.light.gamma
        current.camera::fov.observe(this) { throw IllegalStateException("test") }
        current.light::gamma.observe(this) { throw NoClassDefFoundError("test") }

        ProfileService.select(manager, second)
        assertEquals(listOf(90.0f, 1.0f), listOf(manager.selected.camera.fov, manager.selected.light.gamma))
        assertEquals(listOf(70.0f, gamma), manager["Default"]!!.let { listOf(it.camera.fov, it.light.gamma) })
        assertEquals("Second", manager.selected.storage?.name)
        assertEquals("Default", manager["Default"]!!.storage?.name)
        assertFalse((manager.selected.storage as FileStorage).updating)
    }
}
