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
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.models.util.CuboidUtil
import org.libreblock.gui.rendering.renderer.MeshSwapper
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadConsumer.Companion.iterate
import org.libreblock.gui.rendering.util.mesh.integrated.LineMeshBuilder
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.MinecraftTagTypes

/** Built-in F3 world visualizers (Behavior 8.4) and Game Test block highlights (Behavior 9.6). */
class WorldDebugRenderer(
    val session: PlaySession,
    override val context: RenderContext,
) : WorldRenderer, AsyncRenderer, MeshSwapper<Mesh> {
    override val layers = LayerSettings()
    override var mesh: Mesh? = null
    override var nextMesh: Mesh? = null
    override var unload = false
    private var lastBuild = 0L

    override fun registerLayers() {
        layers.register(DebugLayer, context.shaders.genericColorShader, this::draw) { mesh == null }
    }

    override fun prepareDrawAsync() {
        val debug = context.debug
        val water = debug.isEnabled(VISUALIZE_WATER_LEVELS)
        val heightmap = debug.isEnabled(VISUALIZE_HEIGHTMAP)
        val collision = debug.isEnabled(VISUALIZE_COLLISION_BOXES)
        val supporting = debug.isEnabled(VISUALIZE_ENTITY_SUPPORTING_BLOCKS)
        val solid = debug.isEnabled(VISUALIZE_SOLID_FACES)
        val skyLight = debug.isEnabled(VISUALIZE_SKY_LIGHT_SECTIONS)
        val highlights = session.debugSubscriber.highlights()
        if (!water && !heightmap && !collision && !supporting && !solid && !skyLight && highlights.isEmpty()) {
            unload = true
            return
        }
        val now = System.nanoTime() / 1_000_000
        if (mesh != null && now - lastBuild < 100L) return
        lastBuild = now

        val builder = LineMeshBuilder(context)
        val world = session.world
        val cameraBlock = session.camera.entity.physics.positionInfo.position
        val offset = context.camera.offset.offset

        if (water) {
            val tags = session.tags[MinecraftTagTypes.FLUID]
            for (dy in -10..10) for (dz in -10..10) for (dx in -10..10) {
                val pos = BlockPosition(cameraBlock.x + dx, cameraBlock.y + dy, cameraBlock.z + dz)
                val state = world[pos] ?: continue
                val block = state.block as? FluidBlock ?: continue
                if (tags != null && !tags.isIn(WATER_TAG, block.fluid)) continue
                val height = block.fluid.getHeight(state).toDouble()
                builder.drawFilledAABB(waterLevelBox(pos.x, pos.y, pos.z, height), offset, argb(WATER_COLOR))
            }
        }

        if (heightmap) {
            val center = cameraBlock.chunkPosition
            val minY = world.dimension.minY
            for (dz in -2..2) for (dx in -2..2) {
                val chunk = world.chunks[ChunkPosition(center.x + dx, center.z + dz)] ?: continue
                for (type in HEIGHTMAP_COLORS.indices) {
                    val map = chunk.heightmaps[type] ?: continue
                    val color = argb(HEIGHTMAP_COLORS[type])
                    val baseX = chunk.position.x * 16
                    val baseZ = chunk.position.z * 16
                    for (z in 0 until 16) for (x in 0 until 16) {
                        val h = map[(z shl 4) or x] + minY
                        builder.drawFilledAABB(heightmapBox(baseX + x, h, baseZ + z, type), offset, color)
                    }
                }
            }
        }

        if (collision) {
            for (dy in -6..6) for (dz in -6..6) for (dx in -6..6) {
                val pos = BlockPosition(cameraBlock.x + dx, cameraBlock.y + dy, cameraBlock.z + dz)
                val state = world[pos] ?: continue
                val block = state.block as? CollidableBlock ?: continue
                val shape = block.collisionShape ?: block.getCollisionShape(state) ?: continue
                builder.drawShape(shape, Vec3d(pos.x.toDouble(), pos.y.toDouble(), pos.z.toDouble()), 0.004f, argb(0xFFFFFFFF.toInt()))
            }
        }

        if (supporting) {
            val playerPos = session.player.physics.positionInfo.position + Directions.DOWN
            world[playerPos]?.let { builder.drawShape(AABB.BLOCK + playerPos, color = argb(0xFFFF0000.toInt())) }
        }

        if (solid) {
            val color = argb(0x60FF0000)
            for (dy in -6..6) for (dz in -6..6) for (dx in -6..6) {
                val pos = BlockPosition(cameraBlock.x + dx, cameraBlock.y + dy, cameraBlock.z + dz)
                val state = world[pos] ?: continue
                if (BlockStateFlags.FULL_OPAQUE !in state.flags) continue
                builder.drawFilledAABB(AABB(Vec3d(pos.x - 0.002, pos.y - 0.002, pos.z - 0.002), Vec3d(pos.x + 1.002, pos.y + 1.002, pos.z + 1.002)), offset, color)
            }
        }

        if (skyLight) {
            val center = cameraBlock.chunkPosition
            val chunk = world.chunks[center]
            if (chunk != null) {
                for (sy in chunk.sections.lowest..chunk.sections.highest) {
                    val section = chunk[sy]
                    val color = if (section == null || section.blocks.count == 0) argb(0xFF808080.toInt()) else argb(0xFF00FFFF.toInt())
                    val min = Vec3d((center.x * 16).toDouble(), (sy * 16).toDouble(), (center.z * 16).toDouble())
                    builder.drawShape(AABB(min, min + Vec3d(16.0, 16.0, 16.0)), color = color)
                }
            }
        }

        for (highlight in highlights) {
            builder.drawFilledAABB(gameTestHighlightBox(highlight.absolute), offset, argb(GAME_TEST_COLOR))
        }

        unload = true
        nextMesh = builder.bake()
    }

    private fun LineMeshBuilder.drawFilledAABB(aabb: AABB, offset: BlockPosition, color: RGBAColor) {
        val from = Vec3f(aabb.min - offset)
        val to = Vec3f(aabb.max - offset)
        for (direction in Directions.VALUES) {
            val positions = CuboidUtil.positions(direction, from, to)
            iterate { addVertex(positions, it * Vec3f.LENGTH, color) }
            addIndexQuad()
        }
    }

    private fun draw() {
        mesh?.draw()
    }

    private object DebugLayer : RenderLayer {
        override val settings = RenderSettings(
            blending = true,
            faceCulling = false,
            polygonOffset = true,
            polygonOffsetFactor = -1.0f,
            polygonOffsetUnit = -2.0f,
        )
        override val priority get() = 1502
    }

    companion object : RendererBuilder<WorldDebugRenderer> {
        private val VISUALIZE_WATER_LEVELS = minecraft("visualize_water_levels")
        private val VISUALIZE_HEIGHTMAP = minecraft("visualize_heightmap")
        private val VISUALIZE_COLLISION_BOXES = minecraft("visualize_collision_boxes")
        private val VISUALIZE_ENTITY_SUPPORTING_BLOCKS = minecraft("visualize_entity_supporting_blocks")
        private val VISUALIZE_SOLID_FACES = minecraft("visualize_solid_faces")
        private val VISUALIZE_SKY_LIGHT_SECTIONS = minecraft("visualize_sky_light_sections")
        private val WATER_TAG = minecraft("water")

        const val WATER_COLOR = 0x2600FF00
        const val GAME_TEST_COLOR = 0x6000FF00
        const val HEIGHTMAP_STEP = 0.09375

        val HEIGHTMAP_COLORS = intArrayOf(
            0xFFFFFF00.toInt(),
            0xFF00B200.toInt(),
            0xFFFF00FF.toInt(),
            0xFF00007F.toInt(),
            0xFF004C4C.toInt(),
            0xFF007F7F.toInt(),
        )

        fun waterLevelBox(x: Int, y: Int, z: Int, fluidHeight: Double) =
            AABB(Vec3d(x + 0.01, y + 0.01, z + 0.01), Vec3d(x + 0.99, y + fluidHeight, z + 0.99))

        fun heightmapBox(x: Int, height: Int, z: Int, ordinal: Int): AABB {
            val y = height + ordinal * HEIGHTMAP_STEP
            return AABB(Vec3d(x + 0.25, y, z + 0.25), Vec3d(x + 0.75, y + HEIGHTMAP_STEP, z + 0.75))
        }

        fun gameTestHighlightBox(position: BlockPosition) =
            AABB(Vec3d(position.x - 0.02, position.y - 0.02, position.z - 0.02), Vec3d(position.x + 1.02, position.y + 1.02, position.z + 1.02))

        fun intersectionColor(id: Int): Int = when (id) {
            0 -> 0x6000FF00
            1 -> 0x600000FF
            else -> 0x60333333
        }

        private fun argb(color: Int) = RGBAColor(color ushr 16 and 0xFF, color ushr 8 and 0xFF, color and 0xFF, color ushr 24 and 0xFF)

        override fun build(context: RenderContext): WorldDebugRenderer {
            return WorldDebugRenderer(context.requireSession(), context)
        }
    }
}
