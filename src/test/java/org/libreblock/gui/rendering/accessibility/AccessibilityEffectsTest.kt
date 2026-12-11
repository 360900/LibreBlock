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

package org.libreblock.gui.rendering.accessibility

import de.bixilon.kmath.mat.mat4.f.MMat4f
import org.junit.jupiter.api.Test
import org.libreblock.data.entities.entities.player.local.ScreenDistortion
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.camera.fov.FieldOfView
import org.libreblock.gui.rendering.camera.shaking.CameraShaking
import org.libreblock.gui.rendering.chunk.outline.BlockOutlineRenderer
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.light.updater.normal.LightTexture
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Test vectors of ui/social-accessibility 3 against the renderers implementing them. */
class AccessibilityEffectsTest {

    @Test
    fun `quadratic slider`() {
        val stored = listOf(0.0f, 0.5f, 0.8f, 1.0f).map { AccessibilityEffects.quadratic(it) }
        assertEquals(listOf(0.0f, 0.25f, 0.64f, 1.0f), stored.map { Math.round(it * 100.0f) / 100.0f })
        assertEquals(listOf(null, 25, 64, 100), listOf(0.0f, 0.25f, 0.64f, 1.0f).map { AccessibilityEffects.percent(it) })
        assertEquals(0.8f, AccessibilityEffects.quadraticSlider(0.64f), 1.0e-6f)
        assertEquals(0.25f, LightTexture.darknessOption(0.5f))
    }

    @Test
    fun `darkness pulse scales twice`() {
        // tick k at partial tick p reads the pulse at k - p, which the light texture takes as tick count minus one at partial tick 1
        assertEquals(0.0f, LightTexture.brightness(0.5f, 1.0f, 0.5f))
        assertEquals(0.0f, LightTexture.darknessScale(41, 1.0f, 0.5f), 1.0e-4f)
        assertEquals(0.1125f, LightTexture.darknessScale(81, 1.0f, 0.5f), 1.0e-4f)
    }

    @Test
    fun `glint uv`() {
        val offsets = ItemGlint.offsets(10000, 0.5)
        assertEquals(-0.363636f, -offsets.x, 1.0e-6f)
        assertEquals(0.333333f, offsets.y, 1.0e-6f)
        assertEquals(10.0f, Math.toDegrees(ItemGlint.ROTATION.toDouble()).toFloat(), 1.0e-5f)
        assertEquals(listOf(8.0f, 0.5f, 0.16f), listOf(ItemGlint.ITEM_SCALE, ItemGlint.ENTITY_SCALE, ItemGlint.ARMOR_SCALE))
        val matrix = ItemGlint.matrix(10000, 0.5, ItemGlint.ITEM_SCALE)
        assertEquals(-0.363636f, ItemGlint.transform(matrix, 0.0f, 0.0f).x, 1.0e-6f)
        val still = ItemGlint.offsets(10000, 0.0)
        assertEquals(0.0f, still.x)
        assertEquals(0.0f, still.y)
    }

    @Test
    fun `inline glint`() {
        val result = ItemGlint.inline(floatArrayOf(0.0f, 0.0f, 0.0f, 0.2f), floatArrayOf(0.8f, 0.4f, 0.8f), 0.5f)
        assertEquals(0.5f, result[3])
        assertContentEquals(floatArrayOf(0.16f, 0.04f, 0.16f), result.copyOf(3).map { Math.round(it * 100.0f) / 100.0f }.toFloatArray())
    }

    @Test
    fun `damage tilt`() {
        val q = sin(0.0625 * PI)
        assertEquals(0.195090, q, 1.0e-6)
        assertEquals(-1.365632f, HudSpec.damageTiltZ(5, 10, 0.5f), 1.0e-3f)
        assertEquals(0.0f, HudSpec.damageTiltZ(5, 10, 0.0f), 0.0f)
        assertFalse(CameraShaking.damageTilt(MMat4f(), -0.5f, 10, 90.0f, null, 1.0f))
        assertEquals(3.636364f, HudSpec.deathTiltZ(20), 1.0e-5f)
        val dying = MMat4f()
        CameraShaking.damageTilt(dying, -1.0f, 10, 0.0f, 20.0f, 0.0f)
        val reference = MMat4f().apply { rotateZAssign(Math.toRadians(40.0 - 8000.0 / 220.0).toFloat()) }
        assertEquals(reference[0, 1], dying[0, 1], 1.0e-6f)
    }

    @Test
    fun `distortion and nausea overlay`() {
        val half = max(0.0f, 1.0f) * 0.5f * 0.5f
        assertEquals(0.25f, half)
        assertEquals(0.955808f, CameraShaking.distortionScale(half), 1.0e-6f)
        assertEquals(1.046235f, 1.0f / CameraShaking.distortionScale(half), 1.0e-6f)
        val overlay = AccessibilityEffects.nauseaOverlay(0.0f, 1.0f, 0.5f)
        assertEquals(0.5f, overlay)
        assertEquals(1.5f, HudSpec.nauseaSize(overlay))
        assertEquals(0xFF193319.toInt(), HudSpec.nauseaTint(overlay))

        assertFalse(CameraShaking.distortion(MMat4f(), max(0.0f, 1.0f) * 0.0f, 0.0f))
        assertEquals(1.0f, AccessibilityEffects.nauseaOverlay(0.0f, 1.0f, 0.0f))
        assertEquals(1.0f, HudSpec.nauseaSize(1.0f))

        assertEquals(0.0f, AccessibilityEffects.nauseaOverlay(0.5f, 1.0f, 0.0f))
        assertEquals(0.0f, AccessibilityEffects.nauseaOverlay(0.0f, 1.0f, 1.0f))
        assertEquals(11.333333f, ScreenDistortion.speed(0.5f, 1.0f), 1.0e-5f)
        assertEquals(0.0f, ScreenDistortion.speed(0.0f, 0.0f))
    }

    @Test
    fun `fov effects`() {
        assertEquals(65.0f, FieldOfView.apply(70.0f, 0.5f, null, true), 1.0e-4f)
        assertEquals(0.85714287f, FieldOfView.FLUID)
        assertEquals(0.1f, FieldOfView.playerModifier(false, 0.0f, 0.0f, null, true, 0.0f))
        assertEquals(1.0f, FieldOfView.playerModifier(true, 0.0f, 0.0f, null, false, 0.0f))
        assertEquals(1.05f, FieldOfView.playerModifier(true, 0.0f, 0.0f, null, false, 0.5f), 1.0e-6f)
        assertEquals(70.0f, FieldOfView.apply(70.0f, 0.0f, 20.0f, false))
        assertEquals(70.0f / ((1.0f - 500.0f / 520.0f) * 2.0f + 1.0f), FieldOfView.apply(70.0f, 1.0f, 25.0f, false), 1.0e-4f)
    }

    @Test
    fun `notification time 2`() {
        assertEquals(80, HudSpec.selectedNameTimer(2.0f))
        assertEquals(6000, HudSpec.captionLocationLifetime(2.0f))
        assertEquals(165, HudSpec.captionBrightness(3000, looping = false, notificationTime = 2.0f))
        assertEquals(255, HudSpec.captionBrightness(500, looping = true, notificationTime = 2.0f))
        assertEquals(165, HudSpec.captionBrightness(3000, looping = true, notificationTime = 2.0f))
    }

    @Test
    fun `minecart rotation`() {
        val rotation = AccessibilityEffects.MinecartRotation()
        rotation.mount()
        rotation.tick(0.0f, 30.0f, 0.2)
        assertEquals(30.0f, rotation.cart)
        assertEquals(75.0f, rotation.position(90.0f))
        assertEquals(15.0f, rotation.player)
        rotation.tick(30.0f, 30.0f, 0.0)
        assertEquals(30.0f, rotation.cart)
        assertEquals(67.5f, rotation.position(75.0f))
        assertEquals(22.5f, rotation.player)
    }

    @Test
    fun `minecart wrap`() {
        val rotation = AccessibilityEffects.MinecartRotation(cart = 170.0f, player = 170.0f)
        rotation.tick(170.0f, -170.0f, 1.0)
        assertEquals(-170.0f, rotation.cart)
        assertEquals(80.0f, rotation.position(90.0f))
        assertEquals(180.0f, rotation.player)
        val stopped = AccessibilityEffects.MinecartRotation()
        stopped.tick(0.0f, 30.0f, 0.01)
        assertEquals(0.0f, stopped.cart)
    }

    @Test
    fun `block outline passes`() {
        val standard = BlockOutlineRenderer.passes(false).single()
        assertEquals(RGBAColor(0, 0, 0, 0x66), standard.color)
        assertEquals(2.5f, standard.width)
        val (underlay, overlay) = BlockOutlineRenderer.passes(true)
        assertEquals(RGBAColor(0, 0, 0, 255), underlay.color)
        assertEquals(7.0f, underlay.width)
        assertFalse(underlay.biased)
        assertEquals(RGBAColor(0x57, 0xFF, 0xE1, 0xFF), overlay.color)
        assertEquals(2.5f, overlay.width)
        assertTrue(overlay.biased)
    }
}
