/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.options

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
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
import java.util.*

/** The video options of ui/options-video drive the profile values the renderer reads. */
class GameOptionsManagerTest {
    private val previous = GameOptionsManager.options
    private val profiles = SelectedProfiles(
        eros = ErosProfile(), account = AccountProfile(), particle = ParticleProfile(), audio = AudioProfile(), entity = EntityProfile(), resources = ResourcesProfile(),
        rendering = RenderingProfile(), block = BlockProfile(), session = SessionProfile(), gui = GUIProfile(), controls = ControlsProfile(), other = OtherProfile(),
    )

    private fun attach(vararg lines: String) = GameOptions(maxHeap = 2_000_000_000L, locale = Locale.ENGLISH, windows = false).also {
        it.load(listOf("version:5136", *lines))
        GameOptionsManager.attach(profiles, it)
    }

    @AfterEach
    fun restore() = GameOptionsManager.attach(SelectedProfiles(
        eros = ErosProfile(), account = AccountProfile(), particle = ParticleProfile(), audio = AudioProfile(), entity = EntityProfile(), resources = ResourcesProfile(),
        rendering = RenderingProfile(), block = BlockProfile(), session = SessionProfile(), gui = GUIProfile(), controls = ControlsProfile(), other = OtherProfile(),
    ), previous)

    @Test
    fun `chunk builder and menu blur reach the renderer`() {
        val options = attach("prioritizeChunkUpdates:2", "menuBackgroundBlurriness:7")
        assertEquals(2, profiles.rendering.performance.chunkUpdatePriority)
        assertEquals(7, profiles.gui.menuBackgroundBlur)
        options.prioritizeChunkUpdates.set(1)
        options.menuBackgroundBlurriness.set(0)
        assertEquals(1, profiles.rendering.performance.chunkUpdatePriority)
        assertEquals(0, profiles.gui.menuBackgroundBlur)
        assertEquals(GameOptions.CUSTOM, options.graphicsPreset.value)
    }

    @Test
    fun `profile changes write back to the options`() {
        val options = attach()
        profiles.gui.menuBackgroundBlur = 3
        profiles.rendering.performance.chunkUpdatePriority = 2
        assertEquals(3, options.menuBackgroundBlurriness.value)
        assertEquals(2, options.prioritizeChunkUpdates.value)
    }

    @Test
    fun `fov effect scale reaches the camera as a scale`() {
        val options = attach("fovEffectScale:0.25")
        assertEquals(0.25f, profiles.rendering.camera.fovEffects)
        profiles.rendering.camera.fovEffects = 0.5f
        assertEquals(0.5, options.fovEffectScale.value)
    }

    @Test
    fun `darkness effect scale reaches the renderer as the stored square`() {
        val options = attach("darknessEffectScale:0.5")
        assertEquals(0.25f, profiles.rendering.light.darknessScale)
        profiles.rendering.light.darknessScale = 0.64f
        assertEquals(0.64, options.darknessEffectScale.value, 1e-6)
        assertEquals(0.8, saved(options), 1e-6)
    }

    @Test
    fun `chat link options reach the chat and dialog link handling`() {
        val options = attach("chatLinks:false", "chatLinksPrompt:false")
        assertFalse(profiles.gui.chat.webLinks)
        assertFalse(profiles.gui.chat.promptLinks)
        profiles.gui.chat.webLinks = true
        assertEquals(true, options.chatLinks.value)
    }

    private fun saved(options: GameOptions) = options.lines().first { it.startsWith("darknessEffectScale:") }.substringAfter(':').toDouble()

    @Test
    fun `fast preset overwrites the quality options the renderer reads`() {
        val options = attach("graphicsPreset:\"fast\"", "renderDistance:4", "menuBackgroundBlurriness:9")
        options.applyPreset()
        assertEquals(8, profiles.block.viewDistance)
        assertEquals(2, profiles.gui.menuBackgroundBlur)
        assertEquals(0, profiles.rendering.performance.chunkUpdatePriority)
        assertEquals(2, profiles.rendering.textures.mipmaps)
        assertEquals(TextureFiltering.NONE, profiles.rendering.textures.filtering)
        assertFalse(profiles.block.rendering.cutoutLeaves)
        assertFalse(profiles.rendering.light.ambientOcclusion)
        assertFalse(options.entityShadows.value)
        assertEquals(GameOptions.FAST, options.graphicsPreset.value)
    }

    @Test
    fun `auto jump and sprint window lines reach the controls`() {
        val options = attach("autoJump:true", "sprintWindow:3")
        assertEquals(true, profiles.controls.autoJump)
        assertEquals(3, profiles.controls.sprintWindow)
        profiles.controls.sprintWindow = 0
        profiles.controls.autoJump = false
        assertEquals(0, options.sprintWindow.value)
        assertFalse(options.autoJump.value)
        assertEquals(listOf("autoJump:false", "sprintWindow:0"), options.lines().filter { it.startsWith("autoJump:") || it.startsWith("sprintWindow:") })
    }

    @Test
    fun `fabulous preset selects anisotropic filtering at 4x`() {
        attach("graphicsPreset:\"fabulous\"").applyPreset()
        assertEquals(1, profiles.rendering.performance.chunkUpdatePriority)
        assertEquals(5, profiles.gui.menuBackgroundBlur)
        assertEquals(TextureFiltering.ANISOTROPIC, profiles.rendering.textures.filtering)
        assertEquals(2, profiles.rendering.textures.anisotropy)
    }
}
