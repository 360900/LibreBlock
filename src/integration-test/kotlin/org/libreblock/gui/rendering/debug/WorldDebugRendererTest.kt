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

package org.libreblock.gui.rendering.debug

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.i.Vec3i
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.EntityTestUtil
import org.libreblock.data.entities.entities.animal.Sheep
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.fluid.Fluid
import org.libreblock.data.registries.fluid.FluidStates.fluidContent
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** Solid faces, supporting block and water level visualizers. */
@Test(groups = ["gui"])
class WorldDebugRendererTest {

    private val skySections = listOf(minecraft("visualize_sky_light_sections"))

    private fun s(name: String, vararg properties: Pair<String, String>): BlockState {
        var state = CreativeTestUtil.vanilla.block[minecraft(name)]!!.states.default
        for ((key, value) in properties) {
            val property = state.properties.keys.first { it.name == key }
            state = state.withProperties(property to (state.block.states as PropertyStateManager).value(property, value)!!)
        }
        return state
    }

    fun `solid faces are the full sturdy faces only`() {
        assertEquals(WorldDebugRenderer.solidFaces(s("stone")), Directions.VALUES.toList())
        assertEquals(WorldDebugRenderer.solidFaces(s("oak_slab", "type" to "bottom")), listOf(Directions.DOWN))
        assertEquals(WorldDebugRenderer.solidFaces(s("oak_fence")), emptyList<Directions>())
    }

    fun `sky light surrounds one data section with a 48 block light only cube`() {
        val engine = createSession(light = true).world.light
        val view = SkyLightSections()
        engine.setEmpty(2, 4, -3, false)
        assertTrue(view.update(skySections, engine, 0) { SectionPosition(2, 4, -3) })
        val (data, active) = view.surfaces
        assertEquals(data.faces.size, 6)
        assertEquals(data.faces.map { it.minimum }.toSet(), setOf(Vec3i(32, 64, -48)))
        assertEquals(active.faces.size, 54)
        for ((surface, size) in listOf(data to 16, active to 48)) {
            assertEquals(surface.edges.size, 12)
            for ((start, end) in surface.edges) {
                val length = end - start
                assertEquals(length.x + length.y + length.z, size)
            }
        }
        assertEquals(active.edges.first().start, Vec3i(16, 48, -64))
    }

    fun `sky light keeps diagonal edges and cuts the shape at the sampling boundary`() {
        val engine = createSession(light = true).world.light
        val view = SkyLightSections()
        engine.setEmpty(10, 0, 0, false)
        engine.setEmpty(10, 1, 1, false)
        engine.setEmpty(11, -3, -3, false)
        view.update(skySections, engine, 0) { SectionPosition.EMPTY }
        val (data, active) = view.surfaces
        assertEquals(data.faces.size, 12)
        assertTrue(SkyLightSections.Edge(Vec3i(160, 16, 16), Vec3i(176, 16, 16)) in data.edges)
        assertTrue(data.faces.any { it.minimum.x == 160 && it.direction == Directions.EAST })
        assertTrue(active.faces.any { it.minimum.x == 160 && it.direction == Directions.EAST })
        assertTrue(active.edges.all { it.end.x <= 176 })
    }

    fun `sky light resamples after 500 milliseconds or when enabled entries change`() {
        val engine = createSession(light = true).world.light
        val view = SkyLightSections()
        engine.setEmpty(0, 4, 0, false)
        assertTrue(view.update(skySections, engine, 0) { SectionPosition(0, 4, 0) })
        val initial = view.surfaces
        engine.setEmpty(0, 4, 0, true)
        engine.setEmpty(20, 4, 0, false)
        assertFalse(view.update(skySections, engine, 500_000_000L) { error("Sampled too early") })
        assertEquals(view.surfaces, initial)
        assertTrue(view.update(skySections, engine, 500_000_001L) { SectionPosition(20, 4, 0) })
        assertEquals(view.surfaces.first().faces.first().minimum, Vec3i(320, 64, 0))
        engine.setEmpty(20, 4, 0, true)
        assertTrue(view.update(skySections + minecraft("fps"), engine, 500_000_002L) { SectionPosition(20, 4, 0) })
        assertTrue(view.surfaces.all { it.faces.isEmpty() && it.edges.isEmpty() })
    }

    fun `sky light view is empty without skylight`() {
        val engine = createSession(dimension = DimensionProperties(skyLight = false)).world.light
        val view = SkyLightSections()
        engine.setEmpty(0, 4, 0, false)
        assertFalse(view.update(skySections, engine, 0) { error("Sampled without skylight") })
        assertTrue(view.surfaces.isEmpty())
    }

    fun `supporting block is the player's support with its collision shape`() {
        val session = createSession(1)
        session.registries.parent = CreativeTestUtil.vanilla
        val player = createPlayer(session)
        val slab = s("oak_slab", "type" to "bottom")
        session.world[BlockPosition(0, 63, 0)] = s("stone")
        session.world[BlockPosition(1, 64, 0)] = slab
        assertNull(WorldDebugRenderer.supportShape(session.world, player))
        player.physics::supportingBlock.forceSet(BlockPosition(1, 64, 0))
        val (position, shape) = WorldDebugRenderer.supportShape(session.world, player)!!
        assertEquals(position, BlockPosition(1, 64, 0))
        assertEquals(shape, WorldDebugRenderer.collisionShape(slab, BlockPosition(1, 64, 0), session))
    }

    fun `strider standing on lava shows the lava standing shape as its support`() {
        val session = createSession(1)
        session.registries.parent = CreativeTestUtil.vanilla
        createPlayer(session)
        val lava = BlockPosition(0, 64, 0)
        session.world[lava] = s("lava")
        val strider = session.registries.entityType[minecraft("strider")]!!.build(session, Vec3d(0.5, 64.6, 0.5), EntityRotation.EMPTY, null, UUID.randomUUID())!!
        strider.init()
        strider.physics.move(Vec3d(0.0, -0.2, 0.0))
        assertEquals(strider.physics.supportingBlock, lava)
        val (position, shape) = WorldDebugRenderer.supportShape(session.world, strider)!!
        assertEquals(position, lava)
        assertEquals(shape, AABB(Vec3d(0.0, 0.0, 0.0), Vec3d(1.0, 0.5, 1.0)))
        assertNull(WorldDebugRenderer.collisionShape(s("lava"), lava, session))
    }

    fun `supporting blocks are red for the player and green for other entities`() {
        val session = createSession(1)
        session.registries.parent = CreativeTestUtil.vanilla
        val player = createPlayer(session)
        val sheep = EntityTestUtil.createEntity(session, Sheep)!!.apply { init() }
        session.world.entities.add(2, null, sheep)
        session.world[BlockPosition(0, 63, 0)] = s("stone")
        session.world[BlockPosition(4, 63, 0)] = s("stone")
        player.physics::supportingBlock.forceSet(BlockPosition(0, 63, 0))
        sheep.physics::supportingBlock.forceSet(BlockPosition(4, 63, 0))
        val shapes = WorldDebugRenderer.supportShapes(session.world, player).associate { it.first to it.third }
        assertEquals(shapes, mapOf(BlockPosition(0, 63, 0) to 0xFFFF0000.toInt(), BlockPosition(4, 63, 0) to 0xFF00FF00.toInt()))
    }

    fun `debug collision shape applies position offsets`() {
        val session = createSession(1)
        session.registries.parent = CreativeTestUtil.vanilla
        val bamboo = s("bamboo", "leaves" to "large")
        val position = BlockPosition(0, 64, 0)
        val shape = WorldDebugRenderer.collisionShape(bamboo, position, session) as AABB
        assertEquals(shape.min.x, 2.5 / 16.0)
        assertEquals(shape.max.x, 5.5 / 16.0)
        assertEquals(shape.min.z, 2.5 / 16.0)
        assertEquals(shape.max.z, 5.5 / 16.0)
    }

    fun `water levels include waterlogged blocks`() {
        val water = CreativeTestUtil.vanilla.fluid[WaterFluid]!!
        val slab = s("oak_slab", "waterlogged" to "true")
        assertFalse(slab.properties.keys.any { it.name == "level" })
        assertEquals(WorldDebugRenderer.fluid(slab, water), water)
        assertEquals(water.getHeight(slab), Fluid.MAX_LEVEL)
        assertEquals(water.getHeight(s("water", "level" to "3")), (Fluid.LEVELS - 3) / Fluid.DIVIDER)
        assertEquals(WorldDebugRenderer.fluid(s("water"), water), water)
        assertNull(WorldDebugRenderer.fluid(s("oak_slab"), water))
    }

    fun `water level labels give the fluid amount`() {
        assertEquals(s("water").fluidContent.level, 8)
        assertEquals(s("water", "level" to "3").fluidContent.level, 5)
        assertEquals(s("water", "level" to "9").fluidContent.level, 8)
        assertEquals(s("oak_slab", "waterlogged" to "true").fluidContent.level, 8)
    }

    fun `water levels show the water tag, only water without fluid tags`() {
        val water = CreativeTestUtil.vanilla.fluid[WaterFluid]!!
        val lava = CreativeTestUtil.vanilla.fluid[LavaFluid]!!
        assertTrue(WorldDebugRenderer.isWater(water, water, null))
        assertFalse(WorldDebugRenderer.isWater(lava, water, null))
        assertTrue(WorldDebugRenderer.isWater(lava, water, true))
        assertFalse(WorldDebugRenderer.isWater(water, water, false))
    }

    fun `light levels cover the blocks within 10 blocks except opaque and unloaded ones`() {
        val session = createSession(1, light = true)
        session.registries.parent = CreativeTestUtil.vanilla
        val center = BlockPosition(8, 64, 8)
        session.world.fill(center, center, s("glowstone"))
        session.world[BlockPosition(8, 60, 8)] = s("stone")
        session.world.light.run()
        val levels = WorldDebugRenderer.lightLevels(session.world, center).toMap()
        assertEquals(levels[BlockPosition(9, 64, 8)]!!.block, 14)
        assertEquals(levels[BlockPosition(8, 64, 18)]!!.block, 5)
        assertEquals(levels[BlockPosition(9, 64, 8)]!!.sky, 15)
        assertFalse(BlockPosition(8, 60, 8) in levels)
        assertFalse(BlockPosition(8, 64, 19) in levels)
        assertFalse(BlockPosition(16, 72, 8) in levels)
        assertTrue(WorldDebugRenderer.lightLevels(session.world, BlockPosition(1000, 64, 1000)).isEmpty())
    }

    fun `light level labels are coloured by level`() {
        assertEquals(WorldDebugRenderer.lightColor(0), RGBColor(0xFF0000))
        assertEquals(WorldDebugRenderer.lightColor(15), RGBColor(0x00FF00))
        assertEquals((0..15).map { WorldDebugRenderer.lightColor(it) }.toSet().size, 16)
    }

    fun `chunk labels show missing and empty chunks`() {
        val session = createSession(1)
        session.registries.parent = CreativeTestUtil.vanilla
        assertEquals(ServerChunksRenderer.status(null), "Client: 0n/a")
        val chunk = session.world.chunks[ChunkPosition(0, 0)]!!
        assertEquals(ServerChunksRenderer.status(chunk), "Client:  E")
        session.world[BlockPosition(1, 64, 1)] = s("stone")
        assertEquals(ServerChunksRenderer.status(chunk), "Client: ")
    }
}
