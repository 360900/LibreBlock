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
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.decoration.GlowItemFrame
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.chunk.light.engine.LightLayer
import org.libreblock.data.world.chunk.light.engine.LightStorage
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.map.MapPin
import org.libreblock.data.world.map.MapPinTypes
import org.libreblock.data.world.map.MapRecord
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.data.world.map.WorldMaps
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.setInvisible
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.EntityRenderFeature
import org.libreblock.gui.rendering.entities.feature.FeatureDrawable
import org.libreblock.gui.rendering.entities.feature.OutlinedMeshFeature
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.entities.renderer.EntityDisplay
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.map.MapGeometry
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.models.block.state.baked.BakedModel
import org.libreblock.gui.rendering.models.block.state.baked.Shades.Companion.shade
import org.libreblock.gui.rendering.models.util.CuboidUtil
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.reflect.full.declaredMemberProperties
import kotlin.reflect.jvm.isAccessible

@Test(groups = ["map"])
class ItemFrameMapTest {

    private class DummyItem(name: String) : Item(minecraft(name))

    @Test
    fun `frame draws map only when stack has map_id and record exists`() {
        val maps = WorldMaps()
        val stone = DummyItem("stone")
        val filledMap = DummyItem("filled_map")

        val noId = ItemStack(filledMap)
        val unknownId = ItemStack(filledMap, components = ItemComponents(mapOf(minecraft("map_id") to 3)))
        val stoneWithMapId = ItemStack(stone, components = ItemComponents(mapOf(minecraft("map_id") to 3)))

        assertFalse(ItemFrameRenderer.shouldDrawAsMap(null, maps))
        assertFalse(ItemFrameRenderer.shouldDrawAsMap(noId, maps))
        assertFalse(ItemFrameRenderer.shouldDrawAsMap(unknownId, maps))
        assertFalse(ItemFrameRenderer.shouldDrawAsMap(stoneWithMapId, maps))

        maps.getOrCreate(3, 0, false)
        assertTrue(ItemFrameRenderer.shouldDrawAsMap(unknownId, maps))
        assertTrue(ItemFrameRenderer.shouldDrawAsMap(stoneWithMapId, maps))
    }

    @Test
    fun `frame placement rotation and map content transform`() {
        // Glow item frame map rotation 3 -> (3 mod 4) * 90 = 270 degrees, light 15728850
        assertEquals(ItemFrameRenderer.mapRotationDegrees(3), 270.0f, 1e-5f)
        assertEquals(ItemFrameRenderer.mapRotationDegrees(4), 0.0f, 1e-5f)
        assertEquals(ItemFrameRenderer.mapRotationDegrees(5), 90.0f, 1e-5f)
        assertEquals(MapGeometry.GLOW_FRAME_MAP_LIGHT, 15728850)
        assertEquals(MapGeometry.FULL_BRIGHT_LIGHT, 15728880)

        // South-facing frame at entity pos (0, 0, 0) with rotation 0, visible
        val m = MMat4f()
        ItemFrameRenderer.applyFramePlacement(m, Directions.SOUTH)
        ItemFrameRenderer.applyMapContentTransform(m, itemRotation = 0, invisible = false)

        // Map center (64, 64, 0) should land at x=0, y=0, z = 0.46875 - 0.4375 + 1/128 = 0.0390625
        val center = m.unsafe * Vec4f(64.0f, 64.0f, 0.0f, 1.0f)
        assertEquals(center.x, 0.0f, 1e-4f)
        assertEquals(center.y, 0.0f, 1e-4f)
        assertEquals(center.z, 0.46875f - 0.4375f + 1.0f / 128.0f, 1e-4f)

        // Map (128, 0, 0) (east/top-right in map space) should map to +0.5 X (viewer right), +0.5 Y (top)
        val topRight = m.unsafe * Vec4f(128.0f, 0.0f, 0.0f, 1.0f)
        assertEquals(topRight.x, 0.5f, 1e-4f)
        assertEquals(topRight.y, 0.5f, 1e-4f)

        // Invisible frame moves content from 0.4375 to 0.5 along facing
        val inv = MMat4f()
        ItemFrameRenderer.applyFramePlacement(inv, Directions.SOUTH)
        ItemFrameRenderer.applyMapContentTransform(inv, itemRotation = 0, invisible = true)
        val invCenter = inv.unsafe * Vec4f(64.0f, 64.0f, 0.0f, 1.0f)
        assertEquals(invCenter.z, 0.46875f - 0.5f + 1.0f / 128.0f, 1e-4f)
    }

    @Test
    fun `frame filters non-frame decorations and preserves label`() {
        val record = MapRecord(
            id = 5,
            scale = 0,
            locked = false,
            decorations = listOf(
                MapPin(MapPinTypes.PLAYER, 0, 0, 0),
                MapPin(MapPinTypes.FRAME, 0, 0, 0),
                MapPin(MapPinTypes.BANNER_RED, 0, 0, 0, TextComponent("Base")),
            ),
        )
        val drawn = MapGeometry.visibleDecorations(record, frameOnly = true)
        assertEquals(drawn.size, 2)
        assertEquals(drawn[0].type, MapPinTypes.FRAME)
        assertEquals(MapGeometry.decorationZ(0), -0.02f, 1e-6f)
        assertEquals(drawn[1].type, MapPinTypes.BANNER_RED)
        assertEquals(drawn[1].displayName?.message, "Base")
        assertEquals(MapGeometry.decorationZ(1), -0.023f, 1e-6f)
    }

    @Test
    fun `frame model is shaded after its rotation`() {
        val texture = DummyTexture()
        val faces = Array(Directions.SIZE) { side ->
            val direction = Directions[side]
            arrayOf(BakedFace(CuboidUtil.positions(direction, Vec3f.EMPTY, Vec3f(1.0f)), UnpackedUVArray(floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f, 1f, 0f)), direction.shade, -1, null, texture, direction = direction))
        }
        val builder = BlockMeshBuilder(EntityRendererTestUtil.createContext())
        ItemFrameRenderer.frame(builder, BakedModel(faces, arrayOfNulls(Directions.SIZE), null, null))
        val stride = BlockMeshBuilder.BlockMeshStruct.floats
        assertEquals(builder.data.size, Directions.SIZE * 4 * stride)
        for (vertex in 0 until Directions.SIZE * 4) assertEquals(builder.data[vertex * stride + 5].toRawBits(), 0xFFFFFF or BlockMeshBuilder.DIFFUSE)
        for (side in 0 until Directions.SIZE) {
            fun corner(index: Int) = ((side * 4 + index) * stride).let { Vec3f(builder.data[it], builder.data[it + 1], builder.data[it + 2]) }
            val normal = (corner(1) - corner(0)) cross (corner(2) - corner(0))
            assertTrue(normal dot Directions[side].vectorf > 0.0f, "${Directions[side]}")
        }
    }

    @Test
    fun `frame faces keep the shade and tint their model gives them`() {
        fun face(shade: Directions, tint: Int) = BakedFace(
            CuboidUtil.positions(Directions.NORTH, Vec3f.EMPTY, Vec3f(1.0f)), UnpackedUVArray(floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f, 1f, 0f)),
            shade.shade, tint, null, DummyTexture(), direction = Directions.NORTH, shadeDirection = shade,
        )
        val context = EntityRendererTestUtil.createContext()
        val stride = BlockMeshBuilder.BlockMeshStruct.floats
        fun colors(builder: BlockMeshBuilder) = (0 until builder.data.size / stride).map { builder.data[it * stride + 5].toRawBits() }

        // own shade for the overridden face, the normal for the others; the frame has no tint source, so a tint index stays white
        val sides = Array(Directions.SIZE) { emptyArray<BakedFace>() }
        sides[Directions.NORTH.ordinal] = arrayOf(face(Directions.NORTH, -1), face(Directions.DOWN, -1), face(Directions.UP, -1), face(Directions.NORTH, 0))
        val frame = BlockMeshBuilder(context)
        ItemFrameRenderer.frame(frame, BakedModel(sides, arrayOfNulls(Directions.SIZE), null, null))
        val lit = 0xFFFFFF or BlockMeshBuilder.DIFFUSE
        assertEquals(colors(frame), listOf(lit, 0x7F7F7F, 0xFFFFFF, lit).flatMap { color -> List(4) { color } })

        val direct = BlockMeshBuilder(context)
        sides[Directions.NORTH.ordinal][1].render(Vec3f.EMPTY, direct, null, null, null)
        assertEquals((0 until 4 * stride).map { frame.data[4 * stride + it] }, (0 until 4 * stride).map { direct.data[it] })

        val tinted = BlockMeshBuilder(context).apply { diffuse = true }
        for (index in listOf(-1, 0, 1)) face(Directions.NORTH, index).renderUnshaded(Vec3f.EMPTY, tinted, RGBArray(1) { 0x112233.rgb() })
        assertEquals(colors(tinted), listOf(lit, 0x112233 or BlockMeshBuilder.DIFFUSE, lit).flatMap { color -> List(4) { color } })
    }

    @Test
    fun `frame model has the forward z offset`() {
        val renderer = EntityRendererTestUtil.create().create(ItemFrame)
        renderer.updateVisibility(EntityVisibilityLevels.VISIBLE)
        renderer.update(now())
        val feature = renderer.features.filterIsInstance<OutlinedMeshFeature>().single()
        fun scale(name: String) = (feature::class.declaredMemberProperties.single { it.name == name }.apply { isAccessible = true }.getter.call(feature) as MMat4f).let { (it.unsafe * Vec4f(0.0f, 1.0f, 0.0f, 0.0f)).y }
        assertEquals(scale("contentMatrix"), 1.0f, 1.0e-6f)
        assertEquals(scale("frameModelMatrix"), 1.0f + 1.0f / 4096.0f, 1.0e-6f)
    }

    @Test
    fun `frame model is solid whatever the frame holds`() {
        val entities = EntityRendererTestUtil.create()
        val renderer = entities.create(ItemFrame)
        renderer.updateVisibility(EntityVisibilityLevels.VISIBLE)
        renderer.update(now())
        val feature = renderer.features.filterIsInstance<OutlinedMeshFeature>().single()
        val texture = DummyTexture()
        val faces = Array(Directions.SIZE) { side ->
            val direction = Directions[side]
            arrayOf(BakedFace(CuboidUtil.positions(direction, Vec3f.EMPTY, Vec3f(1.0f)), UnpackedUVArray(floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f, 1f, 0f)), direction.shade, -1, null, texture, direction = direction))
        }
        val mesh = BlockMeshBuilder(entities.context).apply { ItemFrameRenderer.frame(this, BakedModel(faces, arrayOfNulls(Directions.SIZE), null, null)) }.bake()
        feature::class.java.getDeclaredField("frameMesh").apply { isAccessible = true }.set(feature, mesh)

        val drawer = EntityDrawer(entities)
        (feature as EntityRenderFeature).collect(drawer)
        @Suppress("UNCHECKED_CAST")
        val layers = EntityDrawer::class.java.getDeclaredField("layers").apply { isAccessible = true }.get(drawer) as Map<EntityLayer, List<FeatureDrawable>>
        entities.context::thread.forceSet(Thread.currentThread())
        val system = entities.context.system as DummyRenderSystem
        val draws = ArrayList<Pair<EntityLayer, Boolean>>()
        try {
            for ((layer, drawables) in layers) for (drawable in drawables) {
                system.onDraw = { draws += layer to system.settings.blending }
                drawable.draw()
            }
        } finally {
            system.onDraw = null
        }
        assertEquals(draws, listOf(EntityLayer.Opaque to false))
    }

    @Test
    fun `spawner spin and scale act on the frame placement`() {
        val renderer = EntityRendererTestUtil.create().create(ItemFrame)
        val transform = BlockEntityRenderLogic.spawnerTransform(90.0f, 0.6f, 1.8f)
        renderer.display = EntityDisplay().apply { draw(transform) }
        renderer.update(now())

        val position = renderer.info.position - renderer.renderer.context.camera.offset.offset
        val origin = renderer.matrix.unsafe * Vec4f(0.0f, 0.0f, 0.0f, 1.0f)
        val expected = transform * Vec4f(0.0f, 0.0f, 0.46875f, 1.0f)
        assertEquals(origin.x, position.x.toFloat() + expected.x, 1e-6f)
        assertEquals(origin.y, position.y.toFloat() + expected.y, 1e-6f)
        assertEquals(origin.z, position.z.toFloat() + expected.z, 1e-6f)
    }

    @Test
    fun `frame body light uses fire after the probe and before the glow floor`() {
        val session = createSession(1, light = true)
        val entities = EntityRendererTestUtil.create(session)
        val ordinary = entities.create(ItemFrame) as ItemFrameRenderer<*>
        val glow = entities.create(GlowItemFrame) as ItemFrameRenderer<*>
        val section = LightLayer(value = 0)
        session.world.light.block.published[LightStorage.key(0, 0, 0)] = section
        for ((renderer, expected) in listOf(ordinary to 15728640, glow to 15728720)) {
            renderer.update(now())
            assertEquals(renderer.packedEntityLight(), expected)
            renderer.entity.burningTime = 20
            renderer.update(now())
            assertEquals(renderer.packedEntityLight(), 15728880)
            renderer.display = EntityDisplay().apply { light = LightLevel(1, 7) }
            renderer.update(now())
            assertEquals(renderer.packedEntityLight(), 7340048)
            renderer.display = null
            renderer.entity.burningTime = 0
        }
        section.fill(12)
        glow.update(now())
        assertEquals(glow.packedEntityLight(), 15728832)
    }

    @Test
    fun `invisible frame still draws its content`() {
        val renderer = EntityRendererTestUtil.create().create(ItemFrame)
        renderer.entity.setInvisible(true)
        assertTrue(renderer.entity.isInvisible)
        assertFalse(renderer.isHidden())
    }
}
