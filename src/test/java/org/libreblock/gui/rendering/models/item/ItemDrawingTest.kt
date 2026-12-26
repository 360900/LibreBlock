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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelEmitter
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.models.block.element.FaceBaker
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.models.item.ItemTestUtil.stack
import org.libreblock.gui.rendering.models.raw.light.GUILights
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager

class ItemDrawingTest {

    private fun pixel(layer: Int) = GeneratedItemModel.faces(layer, 16, 16, listOf(GeneratedItemModel.Frame { x, y -> if (x == 0 && y == 0) 255 else 0 }))

    private fun GeneratedItemModel.Face.single(direction: Directions) = this.direction == direction

    private fun GeneratedItemModel.Face.range(axis: Int) = (0 until 4).map { positions[it * 3 + axis] }.let { floatArrayOf(it.min(), it.max()) }

    private fun GeneratedItemModel.Face.uvRange(axis: Int) = (0 until 4).map { uvs[it * 2 + axis] * 16.0f }.let { floatArrayOf(it.min(), it.max()) }

    private fun GeneratedItemModel.Face.uvAt(x: Float, y: Float, z: Float): FloatArray {
        val vertex = (0 until 4).single { positions[it * 3] == x && positions[it * 3 + 1] == y && positions[it * 3 + 2] == z }
        return floatArrayOf(uvs[vertex * 2] * 16.0f, uvs[vertex * 2 + 1] * 16.0f)
    }

    private fun assertRange(min: Float, max: Float, actual: FloatArray) = assertArrayEquals(floatArrayOf(min, max), actual, 1.0E-4f)

    @Test
    fun `vector 24 generated layer 0`() {
        val faces = pixel(0)
        assertEquals(6, faces.size)
        val south = faces.single { it.single(Directions.SOUTH) }
        assertRange(0.0f, 16.0f, south.range(0)); assertRange(0.0f, 16.0f, south.range(1)); assertRange(8.49f, 8.49f, south.range(2))
        assertArrayEquals(floatArrayOf(0.0f, 16.0f), south.uvAt(0.0f, 0.0f, 8.49f), 1.0E-4f)
        assertArrayEquals(floatArrayOf(16.0f, 0.0f), south.uvAt(16.0f, 16.0f, 8.49f), 1.0E-4f)
        val north = faces.single { it.single(Directions.NORTH) }
        assertRange(7.51f, 7.51f, north.range(2))
        assertArrayEquals(floatArrayOf(16.0f, 0.0f), north.uvAt(16.0f, 16.0f, 7.51f), 1.0E-4f)

        val up = faces.single { it.single(Directions.UP) }
        assertRange(0.0f, 1.0f, up.range(0)); assertRange(16.0f, 16.0f, up.range(1)); assertRange(7.5f, 8.5f, up.range(2))
        assertRange(0.01f, 0.99f, up.uvRange(0)); assertRange(0.01f, 0.99f, up.uvRange(1))
        val down = faces.single { it.single(Directions.DOWN) }
        assertRange(15.0f, 15.0f, down.range(1))
        val left = faces.single { it.single(Directions.EAST) }
        assertRange(0.0f, 0.0f, left.range(0)); assertRange(15.0f, 16.0f, left.range(1)); assertRange(7.5f, 8.5f, left.range(2))
        assertArrayEquals(floatArrayOf(0.01f, 0.01f), left.uvAt(0.0f, 16.0f, 7.5f), 1.0E-4f)
        assertArrayEquals(floatArrayOf(0.99f, 0.99f), left.uvAt(0.0f, 15.0f, 8.5f), 1.0E-4f)
        val right = faces.single { it.single(Directions.WEST) }
        assertRange(1.0f, 1.0f, right.range(0))
    }

    @Test
    fun `vector 24 generated layer 2`() {
        val faces = pixel(2)
        val up = faces.single { it.single(Directions.UP) }
        assertRange(7.498f, 8.502f, up.range(2))
        assertRange(16.002f, 16.002f, up.range(1))
        assertRange(-0.002f, -0.002f, faces.single { it.single(Directions.EAST) }.range(0))
        assertRange(8.49f, 8.49f, faces.single { it.single(Directions.SOUTH) }.range(2))
    }

    @Test
    fun `runs merge and frames are combined`() {
        val row = GeneratedItemModel.Frame { _, y -> if (y == 0) 255 else 0 }
        val faces = GeneratedItemModel.faces(0, 4, 4, listOf(row))
        val up = faces.single { it.direction == Directions.UP }
        assertEquals(16.0f, up.range(0)[1])
        assertEquals(1, faces.count { it.direction == Directions.EAST })
        val other = GeneratedItemModel.Frame { _, y -> if (y == 3) 255 else 0 }
        assertEquals(2, GeneratedItemModel.faces(0, 4, 4, listOf(row, other)).count { it.direction == Directions.UP })
        assertEquals(1, GeneratedItemModel.faces(0, 4, 4, listOf(row, row)).count { it.direction == Directions.UP })
    }

    @Test
    fun `translucency`() {
        assertFalse(GeneratedItemModel.translucent(2, 2, listOf(GeneratedItemModel.Frame { x, _ -> if (x == 0) 255 else 0 })))
        assertTrue(GeneratedItemModel.translucent(2, 2, listOf(GeneratedItemModel.Frame { _, _ -> 128 })))
    }

    private fun assertLight(expected: Vec3f, actual: Vec3f) {
        assertEquals(expected.x, actual.x, 1.0E-4f)
        assertEquals(expected.y, actual.y, 1.0E-4f)
        assertEquals(expected.z, actual.z, 1.0E-4f)
    }

    @Test
    fun `gui light directions`() {
        assertLight(Vec3f(-0.22252f, 0.17150f, 0.95973f), ItemLighting.FLAT[0])
        assertLight(Vec3f(-0.21501f, 0.97183f, 0.09657f), ItemLighting.FLAT[1])
        assertLight(Vec3f(-0.93344f, 0.26270f, -0.24430f), ItemLighting.BLOCK[0])
        assertLight(Vec3f(-0.10357f, 0.97661f, 0.18845f), ItemLighting.BLOCK[1])
    }

    @Test
    fun `vector 19 and 20 diffuse`() {
        assertEquals(1.0f, ItemLighting.diffuse(Vec3f(0.0f, 0.0f, 1.0f), ItemLighting.lights(GUILights.FRONT)))
        assertEquals(1.0f, ItemLighting.diffuse(Vec3f(0.0f, 0.86603f, 0.5f), ItemLighting.lights(GUILights.SIDE)))
        assertEquals(0.4f, ItemLighting.diffuse(Vec3f(0.0f, -1.0f, 0.0f), ItemLighting.FLAT), 1.0E-6f)
        assertEquals(0.4f, ItemLighting.diffuse(Vec3f(1.0f, 0.0f, 0.0f), ItemLighting.BLOCK), 1.0E-6f)
    }

    @Test
    fun `rule 31 normals of block faces and special model quads`() {
        for (direction in Directions.VALUES) {
            val own = FaceBaker.corners(direction, floatArrayOf(0.0f, 0.0f, 0.0f), floatArrayOf(1.0f, 1.0f, 1.0f))
            val emission = FloatArray(12).apply { for (index in 0 until 4) own.copyInto(this, index * 3, BakedFace.corner(index) * 3, BakedFace.corner(index) * 3 + 3) }
            assertLight(direction.vectorf, ItemStackDrawer.normal(emission))
        }
        val quads = CodeModelEmitter.quads(BlockEntityModels.SHIELD, ItemTransform.IDENTITY)
        assertEquals(12, quads.size)
        for (quad in quads) assertLight(quad.direction.vectorf, ItemStackDrawer.normal(quad.positions, own = true))
    }

    @Test
    fun `shield front face is fully lit in the gui`() {
        val flip = MMat4f().apply { scaleAssign(Vec3f(1.0f, -1.0f, -1.0f)) }.unsafe
        val front = CodeModelEmitter.quads(BlockEntityModels.SHIELD, flip).first { it.part == "plate" && it.direction == Directions.NORTH }
        val normal = ItemStackDrawer.normal(front.positions, own = true)
        assertLight(Vec3f(0.0f, 0.0f, 1.0f), normal)
        assertEquals(1.0f, ItemLighting.diffuse(normal, ItemLighting.FLAT))
    }

    @Test
    fun `vector 21 light emission`() {
        assertEquals(8388672, ItemLighting.emit(8388672, 0))
        assertEquals(8388704, ItemLighting.emit(8388672, 6))
        assertEquals(12583104, ItemLighting.emit(8388672, 12))
    }

    @Test
    fun `vector 15 and 16 glint offsets`() {
        assertEquals(ItemGlint.Offset(0.0f, 0.0f), ItemGlint.offset(0))
        val ten = ItemGlint.offset(10000)
        assertEquals(0.363636f, ten.a, 1.0E-6f)
        assertEquals(0.333333f, ten.b, 1.0E-6f)
        val wrap = ItemGlint.offset(27500)
        assertEquals(0.0f, wrap.a)
        assertEquals(0.666667f, wrap.b, 1.0E-6f)
        val fast = ItemGlint.offset(3750, 1.0f)
        assertEquals(0.272727f, fast.a, 1.0E-6f)
        assertEquals(0.0f, fast.b)
        assertEquals(ItemGlint.Offset(0.0f, 0.0f), ItemGlint.offset(123456, 0.0f))
    }

    @Test
    fun `vector 17 standard glint`() {
        val uv = ItemGlint.transformUV(0.5f, 0.25f, ItemGlint.SCALE_ITEM, 0.0f, 0.0f)
        assertEquals(3.5919347f, uv.x, 1.0E-5f)
        assertEquals(2.6642082f, uv.y, 1.0E-5f)
    }

    @Test
    fun `vector 18 special glint`() {
        val south = Vec3f(0.0f, 0.0f, 1.0f)
        val decal = ItemGlint.specialDecalUV(1.0f, 1.0f, 0.3f, south, DisplayContext.GUI)
        assertEquals(0.015625f, decal.x, 1.0E-6f)
        assertEquals(-0.015625f, decal.y, 1.0E-6f)
        val uv = ItemGlint.specialGlintUV(1.0f, 1.0f, 0.3f, south, DisplayContext.GUI, 0.0f, 0.0f)
        assertEquals(0.144807f, uv.x, 1.0E-6f)
        assertEquals(-0.101395f, uv.y, 1.0E-6f)
        assertEquals(0.75f, ItemGlint.decalScale(DisplayContext.FIRST_PERSON_LEFT_HAND))
        assertEquals(1.0f, ItemGlint.decalScale(DisplayContext.GROUND))
        assertEquals(Directions.DOWN, ItemGlint.nearestDirection(0.0f, 0.0f, 0.0f))
        assertEquals(Directions.SOUTH, ItemGlint.nearestDirection(-0.7071f, 0.0f, 0.7071f))
        assertEquals(Directions.WEST, ItemGlint.nearestDirection(-0.8f, 0.0f, 0.6f))
    }

    @Test
    fun `glint presence and kind`() {
        assertFalse(ItemGlint.hasGlint(stack("stick")))
        assertTrue(ItemGlint.hasGlint(stack("stick", components = mapOf(ItemStackComponents.ENCHANTMENT_GLINT_OVERRIDE to true))))
        assertFalse(ItemGlint.hasGlint(stack("stick", components = mapOf(ItemStackComponents.ENCHANTMENTS to mapOf(1 to 1), ItemStackComponents.ENCHANTMENT_GLINT_OVERRIDE to false))))
        assertTrue(ItemGlint.hasGlint(stack("stick", components = mapOf(ItemStackComponents.ENCHANTMENTS to mapOf(1 to 1)))))
        assertFalse(ItemGlint.hasGlint(stack("stick", components = mapOf(ItemStackComponents.ENCHANTMENTS to emptyMap<Int, Int>()))))
        val lodestone = mapOf(ItemStackComponents.LODESTONE_TRACKER to mapOf("tracked" to true))
        assertTrue(ItemGlint.hasGlint(stack("compass", components = lodestone)))
        assertFalse(ItemGlint.hasGlint(stack("recovery_compass", components = lodestone)))
        assertTrue(ItemGlint.hasGlint(stack("nether_star")))
        assertFalse(ItemGlint.hasGlint(stack("nether_star", components = mapOf(ItemStackComponents.ENCHANTMENT_GLINT_OVERRIDE to false))))
        assertFalse(ItemGlint.hasGlint(stack("nether_star", removed = setOf(ItemStackComponents.ENCHANTMENT_GLINT_OVERRIDE))))
        val glint = mapOf(ItemStackComponents.ENCHANTMENT_GLINT_OVERRIDE to true)
        val compasses = { it: org.libreblock.data.container.stack.ItemStack -> it.item.identifier.path.endsWith("compass") }
        assertEquals(GlintKind.SPECIAL, ItemGlint.kindForModel(stack("clock", components = glint), compasses))
        assertEquals(GlintKind.SPECIAL, ItemGlint.kindForModel(stack("recovery_compass", components = glint), compasses))
        assertEquals(GlintKind.STANDARD, ItemGlint.kindForModel(stack("stick", components = glint), compasses))
        assertEquals(GlintKind.STANDARD, ItemGlint.kindForSpecial(stack("shield", components = glint), minecraft("shield"), compasses))
        assertEquals(GlintKind.NONE, ItemGlint.kindForSpecial(stack("chest", components = glint), minecraft("chest"), compasses))
        val tagged = stack("stick")
        val environment = object : ItemModelEnvironment {
            override val missing = TestEnvironment().missing
            override fun definition(id: ResourceLocation) = null
            override val tags = TagManager(mapOf(MinecraftTagTypes.ITEM to TagList(mapOf(ItemGlint.COMPASSES to Tag(setOf<RegistryItem>(tagged.item))))))
        }
        assertTrue(environment.compass(tagged))
        assertFalse(environment.compass(stack("compass")))
    }

    @Test
    fun `vector 10 to 12 durability bar`() {
        assertEquals(7, ItemDecorations.width(125, 250))
        assertEquals(0xFFFFFF00.toInt(), ItemDecorations.color(125, 250))
        assertEquals(0, ItemDecorations.width(249, 250))
        assertEquals(0xFFFF0200.toInt(), ItemDecorations.color(249, 250))
        assertEquals(13, ItemDecorations.width(1, 1561))
        assertEquals(0xFF00FF00.toInt(), ItemDecorations.color(1, 1561))
    }

    @Test
    fun `durability bar visibility`() {
        val tool = { damage: Int -> stack("tool", components = mapOf(ItemStackComponents.DAMAGE to damage, ItemStackComponents.MAX_DAMAGE to 250)) }
        assertEquals(null, ItemDecorations.bar(tool(0), null))
        assertArrayEquals(intArrayOf(7, 0xFFFFFF00.toInt()), ItemDecorations.bar(tool(125), null))
        assertEquals(null, ItemDecorations.bar(stack("tool", components = mapOf(ItemStackComponents.DAMAGE to 125, ItemStackComponents.MAX_DAMAGE to 250, ItemStackComponents.UNBREAKABLE to Unit)), null))
    }

    @Test
    fun `stack size and durability follow the components, not the item class`() {
        val durable = object : org.libreblock.data.registries.item.items.Item(minecraft("durable")), org.libreblock.data.registries.item.items.DurableItem, org.libreblock.data.registries.item.stack.StackableItem {
            override val maxDurability = 100
            override val maxStackSize = 16
        }
        durable.defaults = mapOf("minecraft:max_damage" to 250, "minecraft:damage" to 0, "minecraft:max_stack_size" to 1)
        val stack = { components: Map<org.libreblock.data.registries.identified.ResourceLocation, Any?> -> org.libreblock.data.container.stack.ItemStack(durable, components = org.libreblock.data.container.stack.ItemComponents(components)) }
        assertEquals(null, ItemDecorations.bar(stack(emptyMap()), null))
        assertEquals(1, ItemStackComponents.maxStackSize(stack(emptyMap())))
        assertArrayEquals(intArrayOf(7, 0xFFFFFF00.toInt()), ItemDecorations.bar(stack(mapOf(ItemStackComponents.DAMAGE to 125)), null))
        assertArrayEquals(intArrayOf(3, 0xFFFF7F00.toInt()), ItemDecorations.bar(stack(mapOf(ItemStackComponents.DAMAGE to 75, ItemStackComponents.MAX_DAMAGE to 100)), null))
        assertEquals(null, ItemDecorations.bar(stack(mapOf(ItemStackComponents.DAMAGE to 125, ItemStackComponents.UNBREAKABLE to Unit)), null))
        assertEquals(99, ItemStackComponents.maxStackSize(stack(mapOf(ItemStackComponents.MAX_STACK_SIZE to 99))))
        assertEquals(125, org.libreblock.gui.rendering.entities.renderer.item.ItemCluster.damage(stack(mapOf(ItemStackComponents.DAMAGE to 125))))
    }

    @Test
    fun `vector 13 bundle bar`() {
        val half = ItemDecorations.Weight(1, 2)
        assertEquals(7, ItemDecorations.bundleWidth(half))
        assertEquals(0xFF7087FF.toInt(), ItemDecorations.bundleColor(half))
        val full = ItemDecorations.Weight(1, 1)
        assertEquals(13, ItemDecorations.bundleWidth(full))
        assertEquals(0xFFFF5454.toInt(), ItemDecorations.bundleColor(full))
        val bundle = stack("bundle", components = mapOf(ItemStackComponents.BUNDLE_CONTENTS to listOf(stack("apple", count = 32))))
        assertArrayEquals(intArrayOf(7, 0xFF7087FF.toInt()), ItemDecorations.bar(bundle, null))
        assertEquals(null, ItemDecorations.bar(stack("bundle", components = mapOf(ItemStackComponents.BUNDLE_CONTENTS to emptyList<Any>())), null))
        val nested = stack("bundle", components = mapOf(ItemStackComponents.BUNDLE_CONTENTS to listOf(bundle)))
        assertEquals(ItemDecorations.Weight(9, 16), ItemDecorations.bundleWeight(nested, null))
    }

    @Test
    fun `nested bundle fullness uses the effective contents component`() {
        val redBundle = object : Item(minecraft("red_bundle")) {}.apply {
            defaults = mapOf("minecraft:max_stack_size" to 1, "minecraft:bundle_contents" to emptyList<Any>())
        }
        val empty = ItemStack(redBundle)
        val outer = stack("bundle", components = mapOf(ItemStackComponents.BUNDLE_CONTENTS to listOf(empty)))
        val context = ItemResolveContext(outer, DisplayContext.GUI, null, null, 0, TestEnvironment())

        assertEquals(0.0625f, ItemRangeProperty.BundleFullness.get(context))
        assertArrayEquals(intArrayOf(1, 0xFF7087FF.toInt()), ItemDecorations.bar(outer, null))

        val removed = empty.copy(components = ItemComponents(removed = setOf(ItemStackComponents.BUNDLE_CONTENTS)))
        val ordinary = stack("bundle", components = mapOf(ItemStackComponents.BUNDLE_CONTENTS to listOf(removed)))
        assertEquals(1.0f, ItemRangeProperty.BundleFullness.get(context.with(ordinary)))
    }

    @Test
    fun `oversized gui items`() {
        assertEquals(null, ItemDecorations.oversized(ItemBounds(-0.5f, -0.5f, 0.0f, 0.5f, 0.5f, 0.0f), 10, 20))
        assertArrayEquals(intArrayOf(10 - 16 + 8, 20 - 8 + 8, 32, 24), ItemDecorations.oversized(ItemBounds(-1.0f, -1.0f, 0.0f, 1.0f, 0.5f, 0.0f), 10, 20))
    }

    @Test
    fun `gui quads are clipped to the cell`() {
        val uv = PackedUVArray(FloatArray(4) { PackedUV.pack(if (it == 1 || it == 2) 1.0f else 0.0f, if (it >= 2) 1.0f else 0.0f) })
        val cell = floatArrayOf(0.0f, 0.0f, 16.0f, 16.0f)
        val emitted = ArrayList<Pair<FloatArray, PackedUVArray>>()
        ItemStackDrawer.clip(floatArrayOf(2.0f, 2.0f, 10.0f, 2.0f, 10.0f, 10.0f, 2.0f, 10.0f), uv, cell) { positions, uvs -> emitted += Pair(positions, uvs) }
        assertEquals(1, emitted.size)
        assertTrue(emitted[0].second.raw === uv.raw)
        emitted.clear()
        ItemStackDrawer.clip(floatArrayOf(0.0f, 0.0f, 32.0f, 0.0f, 32.0f, 32.0f, 0.0f, 32.0f), uv, cell) { positions, uvs -> emitted += Pair(positions, uvs) }
        assertEquals(2, emitted.size)
        for ((positions, uvs) in emitted) for (vertex in 0 until 4) {
            assertTrue(positions[vertex * 2] in 0.0f..16.0f && positions[vertex * 2 + 1] in 0.0f..16.0f)
            assertEquals(positions[vertex * 2] / 32.0f, uvs[vertex].u, 1.0E-3f)
            assertEquals(positions[vertex * 2 + 1] / 32.0f, uvs[vertex].v, 1.0E-3f)
        }
        emitted.clear()
        ItemStackDrawer.clip(floatArrayOf(20.0f, 0.0f, 30.0f, 0.0f, 30.0f, 10.0f, 20.0f, 10.0f), uv, cell) { positions, uvs -> emitted += Pair(positions, uvs) }
        assertTrue(emitted.isEmpty())
    }

    private fun inside(positions: FloatArray, x: Float, y: Float): Boolean {
        val p = floatArrayOf(positions[0], positions[1])
        for ((b, c) in listOf(Pair(1, 2), Pair(2, 3))) {
            val q = floatArrayOf(positions[b * 2], positions[b * 2 + 1])
            val r = floatArrayOf(positions[c * 2], positions[c * 2 + 1])
            val area = (q[1] - r[1]) * (p[0] - r[0]) + (r[0] - q[0]) * (p[1] - r[1])
            if (kotlin.math.abs(area) < 1.0e-9f) continue
            val l1 = ((q[1] - r[1]) * (x - r[0]) + (r[0] - q[0]) * (y - r[1])) / area
            val l2 = ((r[1] - p[1]) * (x - r[0]) + (p[0] - r[0]) * (y - r[1])) / area
            if (l1 > -1.0e-5f && l2 > -1.0e-5f && 1.0f - l1 - l2 > -1.0e-5f) return true
        }
        return false
    }

    private fun shaderTexture(): ShaderTexture =
        java.lang.reflect.Proxy.newProxyInstance(ShaderTexture::class.java.classLoader, arrayOf(ShaderTexture::class.java)) { _, method, _ -> if (method.name == "getShaderId") 0x1000 else null } as ShaderTexture

    private fun guiConsumer(onQuad: (FloatArray, FloatArray) -> Unit): GuiVertexConsumer =
        java.lang.reflect.Proxy.newProxyInstance(GuiVertexConsumer::class.java.classLoader, arrayOf(GuiVertexConsumer::class.java)) { _, method, args ->
            if (method.name.startsWith("addQuad") && args?.size == 6) onQuad(args[0] as FloatArray, args[1] as FloatArray)
            null
        } as GuiVertexConsumer

    private fun renderContext(): RenderContext = UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext

    @Test
    fun `gui item faces are depth ordered across overlapping quads`() {
        val texture = shaderTexture()
        fun quad(x0: Float, x1: Float, y0: Float, y1: Float, z0: Float, z1: Float, uv: Float) = ItemQuad(
            FloatArray(12) { floatArrayOf(x0, y1, z0, x1, y1, z1, x1, y0, z1, x0, y0, z0)[it] + 0.5f },
            FloatArray(8) { uv },
            Directions.SOUTH,
            texture = texture,
        )
        val near = quad(-0.25f, 0.25f, -0.25f, 0.25f, -2.0f, 2.0f, 0.25f)
        val far = quad(0.1f, 0.2f, -0.1f, 0.1f, 0.5f, 0.5f, 0.75f)
        val state = ItemRenderState(DisplayContext.GUI).apply {
            add(ItemRenderState.Layer(quads = listOf(near, far), guiLight = GUILights.FRONT))
        }
        val emitted = ArrayList<Pair<FloatArray, FloatArray>>()
        val consumer = guiConsumer { positions, uv -> emitted += positions to uv }
        ItemStackDrawer.gui(renderContext(), state, ItemTestUtil.stack("a"), Vec2f.EMPTY, Vec2f(16.0f), consumer, null)
        val top = emitted.last { (positions, _) -> inside(positions, 10.4f, 8.0f) }
        assertEquals(0.25f, PackedUVArray(top.second)[0].u, 1.0E-3f)
    }

    @Test
    fun `gui item faces crossing a root plane are split`() {
        val texture = shaderTexture()
        fun quad(x0: Float, x1: Float, y0: Float, y1: Float, z0: Float, z1: Float) = ItemQuad(
            FloatArray(12) { floatArrayOf(x0, y1, z0, x1, y1, z1, x1, y0, z1, x0, y0, z0)[it] },
            FloatArray(8) { 0.5f },
            Directions.SOUTH,
            texture = texture,
        )
        val root = quad(0.25f, 0.75f, 0.25f, 0.75f, 0.0f, 0.0f)
        val crossing = quad(0.4f, 0.6f, 0.4f, 0.6f, -0.0005f, 0.0005f)
        val state = ItemRenderState(DisplayContext.GUI).apply {
            add(ItemRenderState.Layer(quads = listOf(root, crossing), guiLight = GUILights.FRONT))
        }
        var count = 0
        val consumer = guiConsumer { _, _ -> count++ }
        ItemStackDrawer.gui(renderContext(), state, ItemTestUtil.stack("a"), Vec2f.EMPTY, Vec2f(16.0f), consumer, null)
        assertEquals(5, count)
    }

    @Test
    fun `the depth orders of large items do not pile up`() {
        val texture = shaderTexture()
        val cache = GuiItemQuads()
        for (index in 0 until 8) {
            val quad = ItemQuad(floatArrayOf(0.25f, 0.75f, 0.5f, 0.75f, 0.75f, 0.5f, 0.75f, 0.25f, 0.5f, 0.25f, 0.25f, 0.5f), FloatArray(8) { 0.05f + index * 0.01f }, Directions.SOUTH, texture = texture)
            val state = ItemRenderState(DisplayContext.GUI).apply { add(ItemRenderState.Layer(quads = List(100_000) { quad }, guiLight = GUILights.FRONT)); identity += index }
            ItemStackDrawer.gui(renderContext(), state, ItemTestUtil.stack("a"), Vec2f.EMPTY, Vec2f(16.0f), guiConsumer { _, _ -> }, null, cache)
        }
        assertTrue(cache.size in 1..7 && cache.bytes <= 64L shl 20, "${cache.size} ${cache.bytes}")
    }

    @Test
    fun `the memory limit of the depth orders has room for an inventory of large items`() {
        val texture = shaderTexture()
        val cache = GuiItemQuads()
        for (index in 0 until 45) {
            val quad = ItemQuad(floatArrayOf(0.25f, 0.75f, 0.5f, 0.75f, 0.75f, 0.5f, 0.75f, 0.25f, 0.5f, 0.25f, 0.25f, 0.5f), FloatArray(8) { 0.05f + index * 0.01f }, Directions.SOUTH, texture = texture)
            val state = ItemRenderState(DisplayContext.GUI).apply { add(ItemRenderState.Layer(quads = List(2_000) { quad }, guiLight = GUILights.FRONT)); identity += index }
            ItemStackDrawer.gui(renderContext(), state, ItemTestUtil.stack("a"), Vec2f.EMPTY, Vec2f(16.0f), guiConsumer { _, _ -> }, null, cache)
        }
        assertEquals(45, cache.size)
    }

    @Test
    fun `a gui item pop animation reuses its depth order`() {
        val texture = shaderTexture()
        val quad = ItemQuad(
            FloatArray(12) { floatArrayOf(-0.25f, 0.25f, 0.0f, 0.25f, 0.25f, 0.0f, 0.25f, -0.25f, 0.0f, -0.25f, -0.25f, 0.0f)[it] + 0.5f },
            FloatArray(8) { 0.5f },
            Directions.SOUTH,
            texture = texture,
        )
        val quads = listOf(quad)
        fun state() = ItemRenderState(DisplayContext.GUI).apply {
            identity += "model"
            add(ItemRenderState.Layer(quads = quads, guiLight = GUILights.FRONT))
        }
        var emitted: FloatArray? = null
        val consumer = guiConsumer { positions, _ -> emitted = positions.copyOf() }
        val context = renderContext()
        val stack = ItemTestUtil.stack("a")
        val cache = GuiItemQuads()
        val baseOffset = Vec2f(3.0f, 5.0f)
        ItemStackDrawer.gui(context, state(), stack, baseOffset, Vec2f(16.0f), consumer, null, cache)
        val base = emitted!!
        assertEquals(1, cache.size)
        val made = cache.get(state()) { error("not kept") }
        val unit = FloatArray(8) { i -> (base[i] - if (i % 2 == 0) baseOffset.x else baseOffset.y) / 16.0f }
        for ((size, offset) in listOf(12.0f to Vec2f(2.0f, 3.0f), 8.0f to Vec2f(4.0f, 6.0f), 16.0f to baseOffset)) {
            emitted = null
            ItemStackDrawer.gui(context, state(), stack, offset, Vec2f(size), consumer, null, cache)
            assertEquals(1, cache.size)
            assertTrue(made === cache.get(state()) { error("not kept") })
            for (i in 0 until 8) {
                val expected = (if (i % 2 == 0) offset.x else offset.y) + unit[i] * size
                assertEquals(expected, emitted!![i], 1.0E-3f)
            }
        }
    }

    @Test
    fun `a full chest keeps gui depth orders cached`() {
        val texture = shaderTexture()
        fun quad(index: Int) = ItemQuad(
            FloatArray(12) { floatArrayOf(-0.25f, 0.25f, 0.0f, 0.25f, 0.25f, 0.0f, 0.25f, -0.25f, 0.0f, -0.25f, -0.25f, 0.0f)[it] + 0.5f },
            FloatArray(8) { 0.05f + index * 0.001f },
            Directions.SOUTH,
            texture = texture,
        )
        val quads = List(90) { listOf(quad(it)) }
        fun state(index: Int) = ItemRenderState(DisplayContext.GUI).apply {
            identity += "model"
            identity += index
            add(ItemRenderState.Layer(quads = quads[index], guiLight = GUILights.FRONT))
        }
        val consumer = guiConsumer { _, _ -> }
        val context = renderContext()
        val stack = ItemTestUtil.stack("a")
        val cache = GuiItemQuads()
        for (index in quads.indices) {
            ItemStackDrawer.gui(context, state(index), stack, Vec2f.EMPTY, Vec2f(16.0f), consumer, null, cache)
        }
        assertEquals(quads.size, cache.size)
        val cached = quads.indices.map { cache.get(state(it)) { error("not kept") } }
        for (index in quads.indices) {
            ItemStackDrawer.gui(context, state(index), stack, Vec2f.EMPTY, Vec2f(16.0f), consumer, null, cache)
        }
        assertEquals(quads.size, cache.size)
        for (index in quads.indices) assertTrue(cached[index] === cache.get(state(index)) { error("not kept") })
    }
}
