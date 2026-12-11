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


package org.libreblock.gui.rendering.entities.renderer.display

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.data.entities.entities.display.DisplayInterpolation
import org.libreblock.data.entities.entities.display.DisplayState
import org.libreblock.data.entities.entities.display.DisplayTransformation
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.renderer.display.DisplayRenderLogic.Billboard
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Display entities of rendering/entity-models behaviors 86 to 89 and the display interpolation of protocol/entity-metadata. */
class DisplayTest {
    private val delta = 1e-5f

    private fun assertVec(expected: Vec3f, actual: Vec3f, delta: Float = this.delta) {
        assertEquals(expected.x, actual.x, delta, "x of $actual")
        assertEquals(expected.y, actual.y, delta, "y of $actual")
        assertEquals(expected.z, actual.z, delta, "z of $actual")
    }

    private fun billboard(billboard: Billboard, entityYaw: Float, entityPitch: Float, cameraYaw: Float, cameraPitch: Float) =
        DisplayRenderLogic.billboard(billboard, entityYaw, entityPitch, cameraYaw, cameraPitch)

    private fun assertBillboard(yaw: Float, pitch: Float, billboard: Billboard, entityYaw: Float, entityPitch: Float, cameraYaw: Float, cameraPitch: Float) {
        val angles = billboard(billboard, entityYaw, entityPitch, cameraYaw, cameraPitch)
        assertEquals(yaw, angles.x, delta)
        assertEquals(pitch, angles.y, delta)
        // Y first, then X
        val matrix = MMat4f().apply { DisplayRenderLogic.billboard(this, angles) }.unsafe
        val expected = MMat4f().apply { rotateYAssign(rad(yaw)); rotateXAssign(rad(pitch)) }.unsafe
        for (point in listOf(Vec3f(1.0f, 0.0f, 0.0f), Vec3f(0.0f, 1.0f, 0.0f), Vec3f(0.0f, 0.0f, 1.0f))) assertVec(expected * point, matrix * point)
    }

    @Test
    fun fixedBillboard() = assertBillboard(-30.0f, 10.0f, Billboard.FIXED, 30.0f, 10.0f, 77.0f, 55.0f)

    @Test
    fun verticalBillboard() = assertBillboard(140.0f, 10.0f, Billboard.VERTICAL, 12.0f, 10.0f, 40.0f, 55.0f)

    @Test
    fun centerBillboard() = assertBillboard(140.0f, -10.0f, Billboard.CENTER, 12.0f, 33.0f, 40.0f, 10.0f)

    @Test
    fun horizontalBillboard() = assertBillboard(-30.0f, -10.0f, Billboard.HORIZONTAL, 30.0f, 33.0f, 40.0f, 10.0f)

    @Test
    fun billboardIds() {
        assertEquals(listOf(Billboard.FIXED, Billboard.VERTICAL, Billboard.HORIZONTAL, Billboard.CENTER, Billboard.FIXED), listOf(0, 1, 2, 3, 7).map { Billboard.of(it) })
    }

    @Test
    fun zeroDurationJumps() {
        assertEquals(1.0f, DisplayInterpolation.progress(5, 5, 0, 0.0f))
        val interpolation = DisplayInterpolation()
        interpolation.tick(1, 0, 0) { DisplayState(DisplayTransformation(Vec3f(1.0f, 0.0f, 0.0f))) }
        interpolation.durationChanged = true
        interpolation.startChanged = true
        interpolation.stateChanged = true
        interpolation.tick(2, 0, 0) { DisplayState(DisplayTransformation(Vec3f(5.0f, 0.0f, 0.0f))) }
        val progress = interpolation.progress(2, 0.0f)
        assertEquals(1.0f, progress)
        assertVec(Vec3f(5.0f, 0.0f, 0.0f), interpolation.shown(progress)!!.transformation.translation)
        assertVec(Vec3f(5.0f, 0.0f, 0.0f), interpolation.shown(0.0f)!!.transformation.translation)
    }

    @Test
    fun interpolationProgress() {
        // protocol/entity-metadata: index 8 = 5 applied at tick 42 gives start 47
        val interpolation = DisplayInterpolation()
        interpolation.startChanged = true
        interpolation.durationChanged = true
        interpolation.tick(42, 5, 10) { DisplayState() }
        assertEquals(47, interpolation.start)
        assertEquals(0.0f, interpolation.progress(47, 0.0f))
        assertEquals(0.55f, DisplayInterpolation.progress(105, 100, 10, 0.5f), delta)
        // without index 8 the start is the minimum, so progress is 1
        assertEquals(1.0f, DisplayInterpolation.progress(3, Int.MIN_VALUE, 10, 0.0f))
    }

    @Test
    fun withoutStateNothingIsShown() {
        val interpolation = DisplayInterpolation()
        assertNull(interpolation.shown(1.0f))
        assertEquals(0.0f, EntityRenderLogic.displayShadow(1.0f, 3.0f, 0.25f, hasState = false))
    }

    @Test
    fun interpolatedTransformation() {
        val interpolation = DisplayInterpolation()
        interpolation.durationChanged = true
        interpolation.startChanged = true
        interpolation.tick(10, 0, 10) { DisplayState(DisplayTransformation(Vec3f(0.0f))) }
        interpolation.stateChanged = true
        interpolation.tick(11, 0, 10) { DisplayState(DisplayTransformation(Vec3f(2.0f, 0.0f, 0.0f), scale = Vec3f(3.0f))) }
        val state = interpolation.shown(DisplayInterpolation.progress(15, 10, 10, 0.0f))!!
        assertVec(Vec3f(1.0f, 0.0f, 0.0f), state.transformation.translation)
        assertVec(Vec3f(2.0f), state.transformation.scale)
        // the block model drawn at the interpolated transformation: translate 1, scale 2
        val matrix = MMat4f().apply { DisplayRenderLogic.transformation(this, state.transformation) }.unsafe
        assertVec(Vec3f(3.0f, 2.0f, 2.0f), matrix * Vec3f(1.0f))
    }

    @Test
    fun rotationsSlerp() {
        val half = (PI / 4).toFloat()
        val target = Vec4f(0.0f, sin(half), 0.0f, cos(half)) // 90 degrees around Y
        val middle = DisplayTransformation.slerp(0.5f, DisplayTransformation.IDENTITY, target)
        val matrix = MMat4f().apply { DisplayRenderLogic.rotate(this, middle) }.unsafe
        val expected = MMat4f().apply { rotateYAssign(rad(45.0f)) }.unsafe
        assertVec(expected * Vec3f(1.0f, 0.0f, 0.0f), matrix * Vec3f(1.0f, 0.0f, 0.0f))
        assertVec(expected * Vec3f(0.0f, 0.0f, 1.0f), matrix * Vec3f(0.0f, 0.0f, 1.0f))
    }

    @Test
    fun transformationOrder() {
        val quarter = (PI / 4).toFloat()
        val left = Vec4f(0.0f, 0.0f, sin(quarter), cos(quarter)) // 90 degrees around Z
        val right = Vec4f(sin(quarter), 0.0f, 0.0f, cos(quarter)) // 90 degrees around X
        val transformation = DisplayTransformation(Vec3f(0.5f, 0.8125f, 0.5f), left, Vec3f(2.0f, 1.0f, 1.0f), right)
        val matrix = MMat4f().apply { DisplayRenderLogic.transformation(this, transformation) }.unsafe
        val expected = MMat4f().apply {
            translateAssign(Vec3f(0.5f, 0.8125f, 0.5f)); rotateZAssign(rad(90.0f)); scaleAssign(Vec3f(2.0f, 1.0f, 1.0f)); rotateXAssign(rad(90.0f))
        }.unsafe
        for (point in listOf(Vec3f(1.0f, 0.0f, 0.0f), Vec3f(0.0f, 1.0f, 0.0f), Vec3f(0.0f, 0.0f, 1.0f))) assertVec(expected * point, matrix * point)
    }

    @Test
    fun displayShadow() {
        val state = DisplayState(shadowRadius = 1.0f).interpolate(DisplayState(shadowRadius = 3.0f), 0.25f)
        assertEquals(1.5f, state.shadowRadius, delta)
        assertEquals(1.5f, EntityRenderLogic.displayShadow(1.0f, 3.0f, 0.25f), delta)
    }

    @Test
    fun textOpacity() {
        // shown 100, received 200 (signed −56)
        assertEquals(22, DisplayState(textOpacity = 100).interpolate(DisplayState(textOpacity = 200.toByte().toInt()), 0.5f).textOpacity)
        assertEquals(-56, DisplayState(textOpacity = 100).interpolate(DisplayState(textOpacity = -56), 1.0f).textOpacity)
        assertEquals(200, DisplayRenderLogic.textAlpha(-56))
        assertEquals(255, DisplayRenderLogic.textAlpha(-1))
    }

    @Test
    fun backgroundColour() {
        // per channel a + floor(0.5 × (b − a)): alpha floor(127.5) = 0x7F
        assertEquals(0x7F402010, DisplayState.color(0.5f, 0x00000000, 0xFF804020.toInt()))
        // black at trunc(o × 255): o = 0.25 with the chat-only option gives 63, 0.5 gives 127
        assertEquals(0x3F000000, DisplayRenderLogic.background(DisplayRenderLogic.DEFAULT_BACKGROUND, 0x12345678, chatOnly = true, opacity = 0.9f))
        assertEquals(0x7F000000, DisplayRenderLogic.background(DisplayRenderLogic.DEFAULT_BACKGROUND, 0x12345678, chatOnly = false, opacity = 0.5f))
        assertEquals(0x12345678, DisplayRenderLogic.background(0, 0x12345678, chatOnly = true, opacity = 0.5f))
    }

    @Test
    fun oneLine() {
        val height = DisplayRenderLogic.height(1)
        assertEquals(9, height)
        val (start, end) = DisplayRenderLogic.backgroundCorners(40.0f, height)
        assertEquals(-1.0f, start.x); assertEquals(-1.0f, start.y)
        assertEquals(40.0f, end.x); assertEquals(9.0f, end.y)
        assertEquals(0, DisplayRenderLogic.lineY(0))
        val offset = DisplayRenderLogic.blockOffset(40.0f, height)
        assertEquals(-19.0f, offset.x); assertEquals(-9.0f, offset.y)
        assertEquals(10.0f, TextDisplayFeature.properties(0).let { it.lineHeight + it.lineSpacing })
    }

    @Test
    fun twoLines() {
        assertEquals(19, DisplayRenderLogic.height(2))
        assertEquals(10, DisplayRenderLogic.lineY(1) - DisplayRenderLogic.lineY(0))
        // an empty text still counts as one line
        assertEquals(9, DisplayRenderLogic.height(0))
    }

    @Test
    fun alignment() {
        assertEquals(HorizontalAlignments.LEFT, DisplayRenderLogic.alignment(0x18))
        assertEquals(HorizontalAlignments.RIGHT, DisplayRenderLogic.alignment(0x10))
        assertEquals(HorizontalAlignments.CENTER, DisplayRenderLogic.alignment(0x01))
        assertEquals(0.0f, DisplayRenderLogic.lineX(HorizontalAlignments.LEFT, 40.0f, 10.0f))
        assertEquals(30.0f, DisplayRenderLogic.lineX(HorizontalAlignments.RIGHT, 40.0f, 10.0f))
        assertEquals(15.0f, DisplayRenderLogic.lineX(HorizontalAlignments.CENTER, 40.0f, 10.0f))
    }

    @Test
    fun textScale() {
        assertEquals(-0.025f, DisplayRenderLogic.TEXT_SCALE)
        val matrix = MMat4f().apply { DisplayRenderLogic.textPose(this) }.unsafe
        // 180 degrees around Y, then −0.025 on each axis
        assertVec(Vec3f(0.025f, 0.0f, 0.0f), matrix * Vec3f(1.0f, 0.0f, 0.0f))
        assertVec(Vec3f(0.0f, -0.025f, 0.0f), matrix * Vec3f(0.0f, 1.0f, 0.0f))
        assertVec(Vec3f(0.0f, 0.0f, 0.025f), matrix * Vec3f(0.0f, 0.0f, 1.0f))
    }

    @Test
    fun itemDisplay() {
        val matrix = MMat4f().apply { DisplayRenderLogic.itemTurn(this) }.unsafe
        assertVec(Vec3f(-1.0f, 0.0f, 0.0f), matrix * Vec3f(1.0f, 0.0f, 0.0f))
        assertVec(Vec3f(0.0f, 0.0f, -1.0f), matrix * Vec3f(0.0f, 0.0f, 1.0f))
        assertEquals(DisplayPositions.GROUND, DisplayRenderLogic.context(7))
        assertEquals(DisplayPositions.ON_SHELF, DisplayRenderLogic.context(9))
        assertNull(DisplayRenderLogic.context(0))
        assertNull(DisplayRenderLogic.context(12))
    }

    @Test
    fun brightness() {
        assertNull(DisplayRenderLogic.brightness(-1))
        assertEquals(LightLevel(15, 15), DisplayRenderLogic.brightness(-16))
        assertEquals(LightLevel(3, 7), DisplayRenderLogic.brightness(3 * 16 + 7 * 1048576))
    }
}
