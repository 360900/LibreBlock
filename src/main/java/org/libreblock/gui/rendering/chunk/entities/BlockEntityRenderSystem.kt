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

package org.libreblock.gui.rendering.chunk.entities

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.chunk.entities.renderer.end.EndCubeRenderer
import org.libreblock.gui.rendering.chunk.entities.shader.BeamShader
import org.libreblock.gui.rendering.chunk.entities.shader.EndPortalShader
import org.libreblock.gui.rendering.chunk.shader.ChunkShader
import org.libreblock.gui.rendering.entities.feature.block.BlockShader
import org.libreblock.protocol.network.session.play.tick.TickUtil
import java.util.*

/** Per context state shared by block entity renderers: shaders, partial tick and lighting. */
class BlockEntityRenderSystem private constructor(val context: RenderContext) {
    val block = context.system.shader.create(libreblock("entities/features/block"), ::BlockShader)
    val beam = context.system.shader.create(libreblock("block_entities/beam"), ::BeamShader)
    val portal = context.system.shader.create(libreblock("block_entities/end_portal"), ::EndPortalShader)
    val text = context.system.shader.create(libreblock("chunk"), ::ChunkShader).apply { native.defines["DISABLE_MIPMAPS"] = ""; native.defines["ALPHA_CUTOUT"] = "0.1f" }
    private var loaded = false

    /** The unit cube with all six faces, for end portal and end gateway block-state forms. */
    val endCube by lazy { EndCubeRenderer.cube(context, Directions.VALUES.toSet())!!.apply { load() } }

    @Volatile
    private var tick = now()

    init {
        context.session?.ticker?.plusAssign { tick = now() }
    }

    val partial: Float get() = ((now() - tick) / TickUtil.TIME_PER_TICK).toFloat().coerceIn(0.0f, 1.0f)

    val gameTime: Long get() = context.session?.world?.time?.age ?: 0L

    fun load() {
        if (loaded) return
        block.load()
        beam.load()
        portal.load()
        text.load()
        loaded = true
    }

    /** Whether the local player is looking through a spyglass in first person. */
    val scoping: Boolean
        get() {
            val player = context.session?.player ?: return false
            val hand = player.using?.hand ?: return false
            if (context.camera.view.view !is FirstPersonView) return false
            return player.items.inventory[hand]?.item?.identifier == SPYGLASS
        }

    fun camera(position: BlockPosition): Vec3f {
        val offset = context.camera.offset.offset
        return Vec3f(position.x - offset.x, position.y - offset.y, position.z - offset.z)
    }

    /** Block and sky light at [position], with full sky light above the heightmap. */
    fun light(position: BlockPosition): LightLevel {
        val world = context.session?.world ?: return LightLevel.MAX
        val chunk = world.chunks[position.chunkPosition] ?: return LightLevel.MAX
        var light = chunk.light[position.inChunkPosition]
        if (position.y >= chunk.light.heightmap[position.inChunkPosition]) light = light.with(sky = LightLevel.MAX_LEVEL)
        return light
    }

    fun color(light: LightLevel) = context.light.map.buffer[light.index]

    companion object {
        private val systems = WeakHashMap<RenderContext, BlockEntityRenderSystem>()
        private val SPYGLASS = minecraft("spyglass")

        fun of(context: RenderContext): BlockEntityRenderSystem = synchronized(systems) { systems.getOrPut(context) { BlockEntityRenderSystem(context) } }
    }
}
