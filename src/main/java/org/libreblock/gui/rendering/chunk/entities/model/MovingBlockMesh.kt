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

package org.libreblock.gui.rendering.chunk.entities.model

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.enums.inline.IntInlineSet
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.dimension.CardinalLight
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.light.section.SectionLight
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.chunk.mesher.TerrainSeeds
import org.libreblock.gui.rendering.chunk.mesher.light.TerrainLightAccess
import org.libreblock.gui.rendering.chunk.mesher.light.TerrainLightUtil
import org.libreblock.gui.rendering.chunk.mesher.light.TerrainLighting
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.models.block.state.render.WorldRenderProps
import org.libreblock.gui.rendering.models.item.SortedItemMesh
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import java.util.Random

/** The mesh of a moved, transient or falling block: its state stands alone at the lookup position, only the light levels around it are the level's. */
internal class MovingBlockMesh(private val context: RenderContext) {
    private var cached: Cached? = null

    fun get(state: BlockState, lookup: BlockPosition, biome: Biome?): Mesh? {
        val previous = cached
        val current = bake(state, lookup, biome)
        if (current === previous) return current?.mesh
        current?.mesh?.load()
        previous?.mesh?.dispose()
        return current?.mesh
    }

    /** Bakes without touching the render system: the caller loads the returned mesh and disposes the one it replaces. */
    fun prepare(state: BlockState, lookup: BlockPosition, biome: Biome?, seed: BlockPosition) = bake(state, lookup, biome, seed)?.mesh

    fun forget() {
        cached = null
    }

    private fun bake(state: BlockState, lookup: BlockPosition, biome: Biome?, seedPosition: BlockPosition = lookup): Cached? {
        val model = state.block.model ?: state.model ?: return null.also { cached = null }
        val world = context.requireSession().world
        val tint = context.tints.getMovingBlockTint(state, lookup, biome)
        val key = Key(state, model, seedPosition, tint?.array?.asList(), world.dimension.cardinalLight, context.profile.light.ambientOcclusion, context.textures.static.revision)
        val previous = cached
        if (previous != null && previous.key == key && previous.matches(world, lookup)) return previous

        val access = LightAccess(world, state, lookup)
        val lighting = TerrainLighting(access, key.cardinal)
        val seed = TerrainSeeds.seedPosition(state, seedPosition).hash
        val random = Random(seed)
        lighting.begin(state, lookup, key.smooth && model.ambientOcclusion(random))
        random.setSeed(seed)

        val builder = Builder(context)
        val lights = ByteArray(Directions.SIZE + 1) {
            val position = if (it == Directions.SIZE) lookup else lookup + Directions[it]
            access.light(position.x, position.y, position.z).toByte()
        }
        val props = WorldRenderProps(Vec3f.EMPTY, builder, random, arrayOfNulls(Directions.SIZE), lights, IntInlineSet(0), lighting, tags = world.session.tags)
        model.render(props, lookup, state, null, tint)
        val mesh = if ((builder._data?.size ?: 0) > 0) builder.bake(model.translucent) else null.also { builder.drop() }
        return Cached(key, access, mesh).also { cached = it }
    }

    fun dispose() {
        cached?.mesh?.dispose()
        cached = null
    }

    private data class Key(val state: BlockState, val model: BlockRender, val seed: BlockPosition, val tint: List<Int>?, val cardinal: CardinalLight, val smooth: Boolean, val textures: Int)

    private class Cached(val key: Key, private var access: LightAccess, val mesh: Mesh?) {

        fun matches(world: World, lookup: BlockPosition): Boolean {
            access = access.at(world, lookup) ?: return false
            return true
        }
    }

    private class LightAccess(private val world: World, private val state: BlockState, private val lookup: BlockPosition) : TerrainLightAccess {
        private val sections = HashMap<SectionPosition, SectionSamples>()

        private fun section(position: BlockPosition) = sections.getOrPut(position.sectionPosition) { SectionSamples(world, position.sectionPosition) }

        override fun state(x: Int, y: Int, z: Int) = if (BlockPosition(x, y, z) == lookup) state else null

        override fun light(x: Int, y: Int, z: Int): Int {
            val position = BlockPosition(x, y, z)
            return section(position).light(position.inSectionPosition)
        }

        /** The access at [lookup] if every cell sampled so far has the same light there, else null. */
        fun at(world: World, lookup: BlockPosition): LightAccess? {
            if (this.world !== world) return null
            if (this.lookup == lookup) return takeIf { sections.values.all { it.matches(world) } }
            val moved = LightAccess(world, state, lookup)
            val x = lookup.x - this.lookup.x
            val y = lookup.y - this.lookup.y
            val z = lookup.z - this.lookup.z
            return moved.takeIf { sections.values.all { section -> section.all { position, light -> moved.light(position.x + x, position.y + y, position.z + z) == light } } }
        }
    }

    /** Recheck just the sampled cells when their section's published light layers change. */
    private class SectionSamples(world: World, private val position: SectionPosition) {
        private val sectionLight = world.chunks[position.chunkPosition]?.light?.section(position.y)
        private var snapshot = sectionLight?.snapshot() ?: SectionLight.snapshot(world.light, position)
        private val lights = HashMap<InSectionPosition, Int>()

        fun light(position: InSectionPosition) = lights.getOrPut(position) { snapshot[position].index }

        inline fun all(predicate: (BlockPosition, Int) -> Boolean) = lights.all { (cell, light) -> predicate(BlockPosition.of(position, cell), light) }

        fun matches(world: World): Boolean {
            val currentLight = sectionLight?.snapshot() ?: SectionLight.snapshot(world.light, position)
            if (!snapshot.sameLayers(currentLight) && lights.any { (position, light) -> currentLight[position].index != light }) return false
            snapshot = currentLight
            return true
        }
    }

    private class Builder(context: RenderContext) : QuadMeshBuilder(context, Vertex, estimate = 16), BlockVertexConsumer {
        private val fullBrightness = IntArray(4) { 255 }
        private val centres = ArrayList<Float>()

        /** A translucent block writes depth: its quads are drawn back to front, else the outer ones hide those inside, such as a slime block's inner cube. */
        fun bake(translucent: Boolean): Mesh {
            val index = _index
            if (!translucent || index == null) return bake()
            val indices = IntArray(index.size) { index[it] }
            return SortedItemMesh(bake(), indices, centres.toFloatArray(), BooleanArray(centres.size / 3) { true })
        }

        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
            val level = LightLevel(light.toByte())
            val packed = TerrainLightUtil.pack(level.block, level.sky)
            addQuad(offset, positions, uv, texture, texture.transparency, IntArray(4) { packed }, tint.rgb, fullBrightness)
        }

        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, transparency: TextureTransparencies, light: IntArray, tint: Int, brightness: IntArray) {
            ensureSize(1)
            for (vertex in 0 until 4) {
                val index = vertex * 3
                data.add(
                    offset.x + positions[index], offset.y + positions[index + 1], offset.z + positions[index + 2],
                    uv[vertex].raw, texture.shaderId.buffer(), tint.buffer(),
                    TerrainLightUtil.block(light[vertex]).toFloat(), TerrainLightUtil.sky(light[vertex]).toFloat(), brightness[vertex] / 255.0f,
                )
            }
            centres += offset.x + (positions[0] + positions[6]) / 2.0f
            centres += offset.y + (positions[1] + positions[7]) / 2.0f
            centres += offset.z + (positions[2] + positions[8]) / 2.0f
            addIndexQuad()
        }
    }

    private data class Vertex(val position: Vec3f, val uv: PackedUV, val texture: ShaderTexture, val tint: RGBColor, val light: Vec2f, val brightness: Float) {
        companion object : MeshStruct(Vertex::class)
    }
}
