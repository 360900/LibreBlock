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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.SpecialModel
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.feature.item.ItemShader
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.input.key.manager.binding.BindingsManager
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.gui.rendering.models.block.element.FaceBaker
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.models.raw.light.GUILights
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import java.lang.reflect.Proxy

class ItemWorldDrawingTest {
    private fun blank(type: Class<*>): Any = UnsafeUtil.UNSAFE.allocateInstance(type)

    private fun set(target: Any, name: String, value: Any) = target.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(target, value)

    private object Texture : ShaderTexture {
        override val shaderId = 0
        override val transparency = TextureTransparencies.OPAQUE
        override fun transformUV(uv: Vec2f) = uv
        override fun transformUV(u: Float, v: Float) = PackedUV(u, v)
        override fun transformU(u: Float) = u
        override fun transformV(v: Float) = v
        override fun transformUV(uv: PackedUV) = uv
    }

    private class Captured(val positions: FloatArray, val tint: RGBAColor, val emission: Int)

    private class Capture : BlockVertexConsumer {
        val quads = ArrayList<Captured>()
        override fun ensureSize(primitives: Int) = Unit
        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) = addQuad(offset, positions, uv, texture, light, tint.rgba(), ao, 0, null)
        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBAColor, ao: IntArray, emission: Int, glintUV: FloatArray?) {
            quads += Captured(positions.copyOf(), tint, emission)
        }
    }

    private fun face(direction: Directions): FloatArray {
        val own = FaceBaker.corners(direction, floatArrayOf(0.0f, 0.0f, 0.0f), floatArrayOf(1.0f, 1.0f, 1.0f))
        return FloatArray(12).apply { for (index in 0 until 4) own.copyInto(this, index * 3, BakedFace.corner(index) * 3, BakedFace.corner(index) * 3 + 3) }
    }

    private fun draw(quads: List<ItemQuad>, diffuse: Boolean): List<Captured> {
        val state = ItemRenderState(DisplayContext.NONE).apply { add(ItemRenderState.Layer(quads = quads)) }
        val capture = Capture()
        ItemStackDrawer.world(blank(RenderContext::class.java) as RenderContext, state, ItemTestUtil.stack("a"), Vec3f.EMPTY, capture, diffuse = diffuse)
        return capture.quads
    }

    @Test
    fun `quads carry their element light emission`() {
        val quads = draw(listOf(ItemQuad(face(Directions.UP), FloatArray(8), Directions.UP, lightEmission = 6, texture = Texture)), true)
        assertEquals(listOf(6), quads.map { it.emission })
    }

    private fun plane(z: Float): ItemQuad {
        val positions = face(Directions.SOUTH)
        val current = (positions[2] + positions[5] + positions[8] + positions[11]) * 0.25f
        for (index in 2 until 12 step 3) positions[index] += z - current
        return ItemQuad(positions, FloatArray(8), Directions.SOUTH, texture = Texture)
    }

    @Test
    fun `world emits quads in layer order`() {
        val state = ItemRenderState(DisplayContext.NONE).apply {
            add(ItemRenderState.Layer(quads = listOf(plane(-1.0f)), renderType = ItemLayerRenderType.TRANSLUCENT))
            add(ItemRenderState.Layer(quads = listOf(plane(-3.0f)), renderType = ItemLayerRenderType.TRANSLUCENT))
        }
        val capture = Capture()
        ItemStackDrawer.world(blank(RenderContext::class.java) as RenderContext, state, ItemTestUtil.stack("a"), Vec3f(0.0f, 0.0f, 2.0f), capture)
        assertEquals(listOf(-1.5f, -3.5f), capture.quads.map { (it.positions[2] + it.positions[5] + it.positions[8] + it.positions[11]) / 4.0f })
    }

    @Test
    fun `world quads force grass tints opaque and preserve packed dye and firework defaults`() {
        val context = blank(RenderContext::class.java) as RenderContext
        val tints = TintManager(context)
        set(context, "tints", tints)
        val translucent = 0x80112233.toInt()
        tints.grass.pixels = intArrayOf(0x00112233)
        val cases = listOf(
            ItemTintSource.Constant(0x00123456) to 0xFF123456.toInt(),
            ItemTintSource.Dye(0x00A06540) to 0x00A06540,
            ItemTintSource.Grass(1.0f, 1.0f) to 0xFF112233.toInt(),
            ItemTintSource.Grass(0.5f, 1.0f) to 0xFFFF00FF.toInt(),
            ItemTintSource.Firework(translucent) to translucent,
            ItemTintSource.Potion(0xFF385DC6.toInt()) to 0xFFABCDEF.toInt(),
            ItemTintSource.Team(-1) to 0xFFFFAA00.toInt(),
            ItemTintSource.CustomModelData(1, 0xFF111111.toInt()) to 0xFF334455.toInt(),
        )
        val id = libreblock("test")
        val positions = face(Directions.SOUTH)
        val quads = (-1..cases.size).map { ItemQuad(positions, FloatArray(8), Directions.SOUTH, tintIndex = it, texture = Texture) }
        val model = ItemModelNode.Model(id, cases.map { it.first }, ItemTransform.IDENTITY).apply {
            baked = BakedItemModel(quads, null, GUILights.FRONT, Texture, ItemLayerRenderType.TRANSLUCENT, id = id)
        }
        val stack = ItemTestUtil.stack("a", components = mapOf(
            ItemStackComponents.POTION_CONTENTS to mapOf("custom_color" to 0x00ABCDEF),
            ItemStackComponents.CUSTOM_MODEL_DATA to mapOf("colors" to listOf(0x222222, 0x334455)),
        ))
        val state = ItemRenderState(DisplayContext.GROUND)
        val owner = TestOwner(teamColor = 0xFFAA00)
        model.resolve(state, ItemResolveContext(stack, state.context, null, owner, 0, ItemModels(context)), ItemTransform.IDENTITY)
        val capture = Capture()
        ItemStackDrawer.world(context, state, stack, Vec3f.EMPTY, capture, diffuse = true)
        assertEquals(listOf(-1) + cases.map { it.second } + -1, capture.quads.map { it.tint.argb })
    }

    @Test
    fun `the item shader shades, so nothing is baked`() {
        assertEquals(listOf(0xFFFFFF), draw(listOf(ItemQuad(face(Directions.NORTH), FloatArray(8), Directions.NORTH, texture = Texture)), true).map { it.tint.rgb and 0xFFFFFF })
        assertTrue(draw(listOf(ItemQuad(face(Directions.NORTH), FloatArray(8), Directions.NORTH, texture = Texture)), false).single().tint.rgb and 0xFFFFFF != 0xFFFFFF)
    }

    @Test
    fun `layer render type picks the entity layer`() {
        val cutout = ItemRenderState(DisplayContext.GROUND).apply { add(ItemRenderState.Layer(renderType = ItemLayerRenderType.CUTOUT)) }
        val translucent = ItemRenderState(DisplayContext.GROUND).apply { add(ItemRenderState.Layer(renderType = ItemLayerRenderType.CUTOUT)); add(ItemRenderState.Layer(renderType = ItemLayerRenderType.TRANSLUCENT)) }
        assertFalse(ItemFeature.translucent(cutout))
        assertTrue(ItemFeature.translucent(translucent))
    }

    @Test
    fun `special models blend, draw and cull like their render type`() {
        val cutout = ItemRenderState(DisplayContext.GROUND).apply { add(ItemRenderState.Layer(special = ResourceLocation.of("minecraft:shulker_box"), specialModel = SpecialModel.Shulker("entity/shulker/shulker"))) }
        val translucent = ItemRenderState(DisplayContext.GROUND).apply { add(ItemRenderState.Layer(special = ResourceLocation.of("minecraft:chest"), specialModel = SpecialModel.Chest(ChestTypes.SINGLE, "entity/chest/normal"), renderType = ItemLayerRenderType.TRANSLUCENT)) }
        val head = ItemRenderState(DisplayContext.GROUND).apply { add(ItemRenderState.Layer(special = ResourceLocation.of("minecraft:player_head"), specialModel = SpecialModel.PlayerHead(ResourceLocation.of("minecraft:skin")))) }
        assertFalse(ItemFeature.translucent(cutout))
        assertTrue(ItemFeature.translucent(head))
        for (state in listOf(translucent, head)) assertTrue(ItemFeature.blended(state))
        fun special(model: SpecialModel) = ItemRenderState(DisplayContext.GROUND).apply { add(ItemRenderState.Layer(special = ResourceLocation.of("minecraft:special"), specialModel = model)) }
        for (model in listOf(SpecialModel.Chest(ChestTypes.SINGLE, "entity/chest/normal"), SpecialModel.Head("skeleton"), SpecialModel.Head("player"), SpecialModel.Bell, SpecialModel.Conduit, SpecialModel.Pot(), SpecialModel.Trident, SpecialModel.Shield(null))) {
            assertFalse(ItemFeature.blended(special(model)))
        }
        for (model in listOf(SpecialModel.Banner(false, DyeColors.RED), SpecialModel.Shield(DyeColors.RED), SpecialModel.Shield(null, listOf("minecraft:creeper" to DyeColors.RED)))) {
            assertTrue(ItemFeature.blended(special(model)))
            assertFalse(ItemFeature.translucent(special(model)))
        }
        assertFalse(ItemFeature.blended(cutout))
        assertTrue(ItemFeature.translucent(translucent))
        assertFalse(ItemFeature.culled(cutout))
        assertFalse(ItemFeature.settings(true, ItemFeature.culled(cutout)).faceCulling)
        assertTrue(ItemFeature.culled(translucent))
        assertTrue(ItemFeature.settings(true, ItemFeature.culled(translucent)).faceCulling)
    }

    @Test
    fun `held and worn items add the display context index`() {
        assertEquals(12, ItemFeature.seed(10, true, DisplayContext.THIRD_PERSON_RIGHT_HAND))
        assertEquals(11, ItemFeature.seed(10, true, DisplayContext.THIRD_PERSON_LEFT_HAND))
        assertEquals(15, ItemFeature.seed(10, true, DisplayContext.HEAD))
        assertEquals(10, ItemFeature.seed(10, false, DisplayContext.GROUND))
    }

    @Test
    fun `keybind_down reads every client key mapping`() {
        val context = blank(RenderContext::class.java) as RenderContext
        val input = blank(InputManager::class.java)
        val bindings = blank(BindingsManager::class.java)
        set(bindings, "pressed", mutableSetOf(libreblock("local_inventory"), libreblock("hotbar_slot_3"), libreblock("friends")))
        set(input, "bindings", bindings)
        set(context, "input", input)
        val models = ItemModels(context)
        assertTrue(models.keyDown("key.inventory"))
        assertTrue(models.keyDown("key.hotbar.3"))
        assertFalse(models.keyDown("key.chat"))
        assertFalse(models.keyDown("key.friends")) // packs may name it, LibreBlock has no such key
    }

    private fun model(json: String) = BlockModel.deserialize(null, ItemTestUtil.json(json))

    private val items: (ResourceLocation) -> Boolean = { it.path.startsWith("item/") }

    @Test
    fun `a model sampling both atlases fails`() {
        fun cube(second: String) = model("""{"textures":{"a":"minecraft:item/stick","b":"$second"},"elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{"up":{"texture":"#a"},"down":{"texture":"#b"}}}]}""")
        assertTrue(cube("minecraft:block/stone").let { ItemModels.mixedAtlases(it, it.bakedTextures, items) })
        assertFalse(cube("minecraft:item/apple").let { ItemModels.mixedAtlases(it, it.bakedTextures, items) })
    }

    @Test
    fun `only baked faces count towards the atlases`() {
        val plane = model("""{"textures":{"a":"minecraft:item/stick","b":"minecraft:block/stone"},"elements":[{"from":[0,0,8],"to":[16,16,8],"faces":{"north":{"texture":"#a"},"south":{"texture":"#a"},"up":{"texture":"#b"}}}]}""")
        assertEquals(listOf("#a"), plane.bakedTextures)
        assertFalse(ItemModels.mixedAtlases(plane, plane.bakedTextures, items))
        assertTrue(ItemModels.mixedAtlases(plane, listOf("#a", "#b"), items))
    }

    @Test
    fun `generated layers sampling both atlases fail`() {
        val generated = model("""{"textures":{"layer0":"minecraft:item/stick","layer1":"minecraft:block/stone"}}""")
        assertTrue(ItemModels.mixedAtlases(generated, listOf("#layer0", "#layer1"), items))
        assertFalse(ItemModels.mixedAtlases(generated, listOf("#layer0"), items))
    }

    @Test
    fun `an unresolved texture samples the blocks atlas missing sprite`() {
        val model = model("""{"textures":{"a":"minecraft:item/stick"},"elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{"up":{"texture":"#a"},"down":{"texture":"#nothing"}}}]}""")
        assertTrue(ItemModels.mixedAtlases(model, model.bakedTextures, items))
    }

    @Test
    fun `the item shader cuts out alpha below 0_1 and shades with the level lights`() {
        val defines = HashMap<String, Any>()
        val native = Proxy.newProxyInstance(NativeShader::class.java.classLoader, arrayOf(NativeShader::class.java)) { _, method, _ ->
            if (method.name == "getDefines") defines else throw UnsupportedOperationException(method.name)
        } as NativeShader
        ItemShader.defines(native)
        assertEquals(0.1f, ItemGlint.ALPHA_CUTOUT)
        assertEquals(0.1f, defines["ALPHA_CUTOUT"].toString().removeSuffix("f").toFloat())
        assertTrue("ITEM_DIFFUSE" in defines)
    }
}
