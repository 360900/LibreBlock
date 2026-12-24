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

package org.libreblock.gui.rendering.entities.renderer.decoration

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.enums.inline.IntInlineSet
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.LightningBolt
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.renderer.item.FallingBlockEntityRenderer
import org.libreblock.gui.rendering.entities.renderer.vehicle.BoatRenderer
import org.libreblock.gui.rendering.models.item.ItemDefinition
import org.libreblock.gui.rendering.models.item.ItemModelNode
import org.libreblock.gui.rendering.models.item.ItemTestUtil
import org.libreblock.gui.rendering.models.raw.display.ModelDisplay
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.VersionTypes
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Item frames, the falling block, the lightning re-flash and the boat water patch of rendering/entity-models behaviors 81, 84 and 85. */
class FramesBoltsAndBlocksTest {

    private class TestBlock(id: String) : Block(minecraft(id), BlockSettings(Version("26.4", 778, 778, VersionTypes.RELEASE, lazy { error("") })))

    private fun state(id: String) = BlockState(TestBlock(id), emptyMap(), IntInlineSet())

    @Test
    fun frameSubtractsItsRenderOffsetBeforeTheFacingStep() {
        assertEquals(Vec3f(0.0f, -0.25f, 0.3f), ItemFrameRenderer.renderOffset(Directions.SOUTH))
        assertEquals(Vec3f(-0.3f, -0.25f, 0.0f), ItemFrameRenderer.renderOffset(Directions.WEST))
        assertEquals(Vec3f(0.0f, -0.25f, 0.0f), ItemFrameRenderer.renderOffset(Directions.UP))
        val placed = MMat4f().apply { ItemFrameRenderer.place(this, Vec3f(2.0f, 3.0f, 4.0f), Directions.SOUTH) }.unsafe
        val origin = placed * Vec4f(0.0f, 0.0f, 0.0f, 1.0f)
        assertEquals(2.0f, origin.x, 1e-6f); assertEquals(3.0f, origin.y, 1e-6f); assertEquals(4.0f + 0.46875f, origin.z, 1e-6f)
        val turned = placed * Vec4f(1.0f, 0.0f, 0.0f, 1.0f)
        assertEquals(1.0f, turned.x, 1e-6f)
    }

    @Test
    fun glowFrameMapIsTurnedScaledAndFullBright() {
        val matrix = MMat4f().apply { ItemFrameRenderer.applyMapContentTransform(this, itemRotation = 3, invisible = false) }.unsafe
        val origin = matrix * Vec4f(0.0f, 0.0f, 0.0f, 1.0f)
        assertEquals(0.4375f - 1.0f / 128.0f, origin.z, 1e-6f)
        val corner = matrix * Vec4f(64.0f, 64.0f, 1.0f, 1.0f)
        assertEquals(0.0f, corner.x, 1e-4f); assertEquals(0.0f, corner.y, 1e-4f); assertEquals(0.4375f, corner.z, 1e-6f)
        val edge = matrix * Vec4f(192.0f, 64.0f, 1.0f, 1.0f)
        assertEquals(0.0f, edge.x, 1e-4f); assertEquals(1.0f, edge.y, 1e-4f)
        assertEquals(15728850, org.libreblock.gui.rendering.map.MapGeometry.GLOW_FRAME_MAP_LIGHT)
        assertEquals(15728880, org.libreblock.gui.rendering.map.MapGeometry.FULL_BRIGHT_LIGHT)
    }

    @Test
    fun southFrameItemIsTurnedAndScaled() {
        val matrix = MMat4f()
        ItemFrameRenderer.applyFramePlacement(matrix, Directions.SOUTH)
        val placed = matrix.unsafe * Vec4f(0.0f, 0.0f, 0.0f, 1.0f)
        assertEquals(0.46875f, placed.z, 1e-6f)
        val turned = matrix.unsafe * Vec4f(1.0f, 0.0f, 0.0f, 1.0f)
        assertEquals(-1.0f, turned.x, 1e-6f)

        ItemFrameRenderer.applyItemContentTransform(matrix, itemRotation = 1, invisible = false)
        val center = matrix.unsafe * Vec4f(0.0f, 0.0f, 0.0f, 1.0f)
        assertEquals(0.46875f - 0.4375f, center.z, 1e-6f)
        val edge = matrix.unsafe * Vec4f(1.0f, 0.0f, 0.0f, 1.0f)
        val half = (0.5 * kotlin.math.cos(PI / 4)).toFloat()
        assertEquals(-half, edge.x, 1e-6f)
        assertEquals(half, edge.y, 1e-6f)

        val invisible = MMat4f().apply { ItemFrameRenderer.applyItemContentTransform(this, 0, invisible = true) }
        assertEquals(0.5f, (invisible.unsafe * Vec4f(0.0f, 0.0f, 0.0f, 1.0f)).z, 1e-6f)
    }

    @Test
    fun framedItemIsCentredByItsFixedDisplayTransform() {
        val turned = ItemFrameRenderer.itemPlacement(ModelDisplay(rotation = Vec3f(0.0f, PI.toFloat(), 0.0f)))
        val center = turned * Vec4f(0.5f, 0.5f, 0.5f, 1.0f)
        assertEquals(0.0f, center.x, 1e-6f); assertEquals(0.0f, center.y, 1e-6f); assertEquals(0.0f, center.z, 1e-6f)
        val corner = turned * Vec4f(1.0f, 1.0f, 1.0f, 1.0f)
        assertEquals(-0.5f, corner.x, 1e-6f); assertEquals(0.5f, corner.y, 1e-6f); assertEquals(-0.5f, corner.z, 1e-6f)
        val plain = ItemFrameRenderer.itemPlacement(null) * Vec4f(0.5f, 0.5f, 0.5f, 1.0f)
        assertEquals(0.0f, plain.x, 1e-6f); assertEquals(0.0f, plain.z, 1e-6f)
        val shifted = ItemFrameRenderer.itemPlacement(ModelDisplay(translation = Vec3f(0.0f, 0.0f, 0.125f), scale = Vec3f(2.0f))) * Vec4f(1.0f, 0.5f, 0.5f, 1.0f)
        assertEquals(1.0f, shifted.x, 1e-6f); assertEquals(0.125f, shifted.z, 1e-6f)
    }

    private fun framedBed(transformation: String, depth: Int, x: Float, y: Float, z: Float): Vec3f {
        val definition = ItemDefinition.parse(ItemTestUtil.json("""{"model":{"type":"minecraft:model","model":"minecraft:block/bed"$transformation}}"""))
        val display = ItemTestUtil.display("""{"rotation":[270,180,0],"translation":[0,4,$depth],"scale":[0.5,0.5,0.5]}""")
        val matrix = MMat4f()
        ItemFrameRenderer.applyFramePlacement(matrix, Directions.SOUTH)
        ItemFrameRenderer.applyItemContentTransform(matrix, itemRotation = 0, invisible = false)
        matrix *= ItemFrameRenderer.itemPlacement(display)
        matrix *= (definition.model as ItemModelNode.Model).transformation
        val point = matrix.unsafe * Vec4f(x, y, z, 1.0f)
        return Vec3f(point.x, point.y, point.z - 0.03125f)
    }

    private fun assertPoint(x: Float, y: Float, z: Float, actual: Vec3f) {
        assertEquals(x, actual.x, 1e-6f); assertEquals(y, actual.y, 1e-6f); assertEquals(z, actual.z, 1e-6f)
    }

    @Test
    fun framedBeds() {
        val coloured = ""","transformation":{"translation":[0,0,1]}"""
        val head = ""","transformation":{"translation":[1,0,1],"left_rotation":[0,1,0,0]}"""
        val foot = ""","transformation":{"translation":[1,0,2],"left_rotation":[0,1,0,0]}"""
        for ((x, y, z) in listOf(Triple(0.0f, 0.0f, 0.0f), Triple(1.0f, 0.5f, 1.0f), Triple(0.25f, 0.5625f, 0.75f))) {
            fun point(z: Float, f: Float, actual: Vec3f) = assertPoint(0.25f * (x - 0.5f), 0.125f - 0.25f * (z - 0.5f), f + 0.25f * (y - 0.5f), actual)
            point(z, 0.0625f, framedBed("", -2, x, y, z))
            point(z + 1.0f, 0.0625f, framedBed(coloured, -2, x, y, z))
            point(z, 0.09375f, framedBed(head, -3, 1.0f - x, y, 1.0f - z))
            point(z + 1.0f, 0.09375f, framedBed(foot, -3, 1.0f - x, y, 1.0f - z))
        }
        assertEquals(0.09375f, framedBed(head, -3, 0.0f, 0.5f, 0.0f).z, 1e-6f)
    }

    @Test
    fun frameFacings() {
        assertEquals(-90.0f to 180.0f, ItemFrameRenderer.facingAngles(Directions.UP))
        assertEquals(90.0f to 180.0f, ItemFrameRenderer.facingAngles(Directions.DOWN))
        assertEquals(0.0f to 90.0f, ItemFrameRenderer.facingAngles(Directions.WEST))
        assertEquals(0.0f to -90.0f, ItemFrameRenderer.facingAngles(Directions.EAST))
    }

    @Test
    fun glowFrameMapRotation() {
        assertEquals(270.0f, ItemFrameRenderer.mapRotationDegrees(3))
    }

    @Test
    fun fallingBlockDrawsOnlyTheModelShapeAwayFromItsTwin() {
        val sand = state("sand")
        assertTrue(FallingBlockEntityRenderer.drawn(sand, null))
        assertTrue(FallingBlockEntityRenderer.drawn(sand, state("air")))
        assertFalse(FallingBlockEntityRenderer.drawn(sand, sand))
        for (invisible in listOf("air", "cave_air", "void_air", "barrier", "bubble_column", "end_gateway", "end_portal", "light", "water", "lava", "structure_void", "moving_piston")) {
            assertFalse(FallingBlockEntityRenderer.drawn(state(invisible), null))
        }
        assertFalse(FallingBlockEntityRenderer.drawn(null, null))
        assertEquals(0.5f, FallingBlockEntityRenderer.SHADOW)
    }

    @Test
    fun fallingBlockLightComesFromItsBoxTop() {
        assertEquals(BlockPosition(3, 65, -2), FallingBlockEntityRenderer.lightPosition(Vec3d(3.5, 64.2, -1.5), 65.18))
        assertEquals(BlockPosition(3, 64, -2), FallingBlockEntityRenderer.lightPosition(Vec3d(3.5, 64.2, -1.5), null))
    }

    @Test
    fun lightningReflashRedrawsTheShape() {
        var longs = 0L
        var floats = 0
        val flashes = LightningBolt.Flashes({ ++longs * 0x5DEECE66DL }, { 0 }, { floats++; 0.5f })
        val first = flashes.seed
        val shape = SpriteEntityLogic.Lightning.quads(first)
        repeat(2) { flashes.tick(false) { _, _ -> } }
        assertEquals(first, flashes.seed)
        flashes.tick(false) { _, _ -> }
        assertNotEquals(first, flashes.seed)
        val reflashed = SpriteEntityLogic.Lightning.quads(flashes.seed)
        assertEquals(shape.size, reflashed.size)
        assertNotEquals(shape.map { it.map { v -> listOf(v.x, v.z) } }, reflashed.map { it.map { v -> listOf(v.x, v.z) } })
        assertEquals(SpriteEntityLogic.Lightning.quads(first).map { it.toList() }, shape.map { it.toList() })
    }

    @Test
    fun boatWaterPatch() {
        assertTrue(BoatRenderer.patched(BoatRenderer.model("oak_boat")))
        assertTrue(BoatRenderer.patched(BoatRenderer.model("cherry_chest_boat")))
        assertFalse(BoatRenderer.patched(BoatRenderer.model("bamboo_raft")))
        assertFalse(BoatRenderer.patched(BoatRenderer.model("bamboo_chest_raft")))
        assertFalse(BoatRenderer.patched(BoatRenderer.model("oak_boat"), underwater = true))
        val patch = BoatRenderer.PATCH.mesh.find("water_patch")!!
        assertEquals(0.0f, patch.pivot.x); assertEquals(-3.0f, patch.pivot.y); assertEquals(1.0f, patch.pivot.z)
        assertEquals((PI / 2).toFloat(), patch.rotation.x)
        val box = patch.cubes.single()
        assertEquals(listOf(-14.0f, -9.0f, -3.0f), listOf(box.from.x, box.from.y, box.from.z))
        assertEquals(listOf(28.0f, 16.0f, 3.0f), listOf(box.size.x, box.size.y, box.size.z))
    }
}
