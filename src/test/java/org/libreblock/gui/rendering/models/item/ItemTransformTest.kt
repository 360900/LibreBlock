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

package org.libreblock.gui.rendering.models.item

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.gui.rendering.models.item.ItemTestUtil.display
import org.libreblock.gui.rendering.models.item.ItemTestUtil.json
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions

class ItemTransformTest {

    private fun assertPoint(expected: Vec3f, matrix: Mat4f, x: Float, y: Float, z: Float) {
        val point = ItemTransform.transformPoint(matrix, x, y, z)
        assertEquals(expected.x, point.x, 1.0E-5f, "x")
        assertEquals(expected.y, point.y, 1.0E-5f, "y")
        assertEquals(expected.z, point.z, 1.0E-5f, "z")
    }

    private fun transformation(text: String) = ItemTransform.parseTransformation(json("""{"t":$text}""")["t"])

    @Test
    fun `matrix form is row major`() {
        assertPoint(Vec3f(5.0f, 0.0f, 0.0f), transformation("[1,0,0,5, 0,1,0,0, 0,0,1,0, 0,0,0,1]"), 0.0f, 0.0f, 0.0f)
        assertThrows<ItemDefinitionParseException> { transformation("[1,0,0]") }
    }

    @Test
    fun `object form is translation times left rotation times scale times right rotation`() {
        assertPoint(Vec3f(3.0f, 0.0f, 0.0f), transformation("""{"translation":[1,0,0],"scale":[2,2,2]}"""), 1.0f, 0.0f, 0.0f)
        val rotated = transformation("""{"translation":[1,0,0],"left_rotation":[0,0.70710677,0,0.70710677],"scale":[2,1,1],"right_rotation":{"angle":1.5707964,"axis":[0,1,0]}}""")
        // right rotation: (1,0,0) -> (0,0,-1); scale x: unchanged; left rotation: (0,0,-1) -> (-1,0,0); translation: (0,0,0)
        assertPoint(Vec3f(0.0f, 0.0f, 0.0f), rotated, 1.0f, 0.0f, 0.0f)
    }

    @Test
    fun `quaternions are normalized`() {
        assertPoint(Vec3f(0.0f, 0.0f, -1.0f), transformation("""{"left_rotation":[0,2,0,2]}"""), 1.0f, 0.0f, 0.0f)
    }

    @Test
    fun `inner transformation acts first`() {
        val parent = transformation("""{"translation":[1,0,0]}""")
        val child = transformation("""{"scale":[2,2,2]}""")
        assertPoint(Vec3f(3.0f, 0.0f, 0.0f), ItemTransform.compose(parent, child), 1.0f, 0.0f, 0.0f)
    }

    @Test
    fun `display context indices`() {
        assertEquals((0..9).toList(), DisplayContext.entries.map { it.index })
        assertEquals(listOf("none", "thirdperson_lefthand", "thirdperson_righthand", "firstperson_lefthand", "firstperson_righthand", "head", "gui", "ground", "fixed", "on_shelf"), DisplayContext.entries.map { it.id })
        assertEquals(listOf(DisplayContext.THIRD_PERSON_LEFT_HAND, DisplayContext.FIRST_PERSON_LEFT_HAND), DisplayContext.entries.filter { it.leftHanded })
    }

    @Test
    fun `display translation and scale are clamped`() {
        val display = display("""{"translation":[100,-100,16],"scale":[-10,10,0.5]}""")
        assertEquals(Vec3f(5.0f, -5.0f, 1.0f), display.translation)
        assertEquals(Vec3f(-4.0f, 4.0f, 0.5f), display.scale)
    }

    @Test
    fun `display transform order`() {
        val display = display("""{"translation":[1,0,0],"scale":[2,2,2]}""")
        assertPoint(Vec3f(1.0625f, 0.0f, 0.0f), ItemTransform.displayMatrix(display, DisplayContext.GUI), 1.0f, 0.5f, 0.5f)
        val rotated = display("""{"rotation":[90,90,0]}""")
        assertPoint(Vec3f(0.0f, 0.5f, 0.0f), ItemTransform.displayMatrix(rotated, DisplayContext.GUI), 1.0f, 0.5f, 0.5f)
    }

    @Test
    fun `left handed contexts negate y and z rotation and x translation`() {
        val display = display("""{"rotation":[0,90,0],"translation":[16,0,0]}""")
        assertPoint(Vec3f(1.0f, 0.0f, -0.5f), ItemTransform.displayMatrix(display, DisplayContext.THIRD_PERSON_RIGHT_HAND), 1.0f, 0.5f, 0.5f)
        assertPoint(Vec3f(-1.0f, 0.0f, 0.5f), ItemTransform.displayMatrix(display, DisplayContext.THIRD_PERSON_LEFT_HAND), 1.0f, 0.5f, 0.5f)
    }

    @Test
    fun `none context and missing entries only center`() {
        val display = display("""{"translation":[16,0,0]}""")
        assertPoint(Vec3f(0.5f, 0.0f, 0.0f), ItemTransform.displayMatrix(display, DisplayContext.NONE), 1.0f, 0.5f, 0.5f)
        assertPoint(Vec3f(0.5f, 0.0f, 0.0f), ItemTransform.displayMatrix(null, DisplayContext.GUI), 1.0f, 0.5f, 0.5f)
    }

    @Test
    fun `left hand entries fall back to the same model's right hand first`() {
        val parent = BlockModel.display(json("""{"thirdperson_lefthand":{"scale":[3,3,3]},"firstperson_lefthand":{"scale":[2,2,2]}}"""), null)
        val child = BlockModel.display(json("""{"thirdperson_righthand":{"scale":[0.5,0.5,0.5]}}"""), parent)!!
        assertEquals(Vec3f(0.5f), child[DisplayPositions.THIRD_PERSON_LEFT_HAND]!!.scale)
        assertEquals(Vec3f(2.0f), child[DisplayPositions.FIRST_PERSON_LEFT_HAND]!!.scale)
        assertFalse(DisplayPositions.GUI in child)
    }

    @Test
    fun `vector 8 generated item on the ground`() {
        val faces = GeneratedItemModel.faces(0, 16, 16, listOf(GeneratedItemModel.Frame { x, y -> if (x == 0 && y == 0) 255 else 0 }))
        val model = ItemTestUtil.model(null, faces.map { ItemQuad(FloatArray(it.positions.size) { index -> it.positions[index] / 16.0f }, FloatArray(8), it.direction) }, mapOf(DisplayPositions.GROUND to display("""{"translation":[0,2,0],"scale":[0.5,0.5,0.5]}""")))
        val bounds = bounds(model)
        assertEquals(-0.125f, bounds.minY, 1.0E-6f)
        assertEquals(0.375f, bounds.maxY, 1.0E-6f)
        assertEquals(0.03125f, bounds.sizeZ, 1.0E-6f)
        assertTrue(ItemEntityLayout.flat(bounds))
        assertEquals(0.1875f, ItemEntityLayout.lift(bounds), 1.0E-6f)
    }

    @Test
    fun `vector 9 block on the ground`() {
        val model = ItemTestUtil.model(null, display = mapOf(DisplayPositions.GROUND to display("""{"translation":[0,3,0],"scale":[0.25,0.25,0.25]}""")))
        val bounds = bounds(model)
        assertEquals(0.0625f, bounds.minY, 1.0E-6f)
        assertEquals(0.3125f, bounds.maxY, 1.0E-6f)
        assertEquals(0.25f, bounds.sizeZ, 1.0E-6f)
        assertFalse(ItemEntityLayout.flat(bounds))
        assertEquals(0.0f, ItemEntityLayout.lift(bounds), 1.0E-6f)
    }

    @Test
    fun `item without model is lifted by a sixteenth`() {
        assertEquals(0.0625f, ItemEntityLayout.lift(ItemBounds.ZERO))
    }

    @Test
    fun `item entity copies`() {
        assertEquals(listOf(1, 1, 2, 2, 3, 3, 4, 4, 5), listOf(0, 1, 2, 16, 17, 32, 33, 48, 49).map { ItemEntityLayout.amount(it) })
        val flat = ItemBounds(0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 0.03125f)
        val copies = ItemEntityLayout.copies(flat, 3, 1L)
        assertEquals(listOf(-0.046875f, 0.0f, 0.046875f), copies.map { it.z })
        assertEquals(Vec3f(0.0f, 0.0f, -0.046875f), copies[0])
        val block = ItemEntityLayout.copies(ItemBounds(0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 1.0f), 2, 1L)
        assertEquals(Vec3f.EMPTY, block[0])
        assertTrue(block[1].x in -0.15f..0.15f)
    }

    @Test
    fun `bounding box uses the local transform before the display transform`() {
        val env = TestEnvironment()
        env.define("moved", """{"model":{"type":"minecraft:model","model":"minecraft:item/moved","transformation":{"translation":[1,0,0]}}}""") { ItemTestUtil.model(it, display = mapOf(DisplayPositions.GUI to display("""{"scale":[0.5,0.5,0.5]}"""))) }
        val bounds = env.resolve(ItemTestUtil.stack("moved")).bounds()
        assertEquals(0.25f, bounds.minX, 1.0E-6f)
        assertEquals(0.75f, bounds.maxX, 1.0E-6f)
    }

    private fun bounds(model: BakedItemModel): ItemBounds {
        val state = ItemRenderState(DisplayContext.GROUND)
        state.add(ItemRenderState.Layer(quads = model.quads, display = model.display?.get(DisplayPositions.GROUND), extents = model.extents))
        return state.bounds()
    }
}
