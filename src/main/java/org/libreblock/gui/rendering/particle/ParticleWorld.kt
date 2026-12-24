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

package org.libreblock.gui.rendering.particle

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.data.registries.blocks.flags.FluidContent
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.ShapeContext
import org.libreblock.data.registries.blocks.shapes.shapeProperties
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.gui.rendering.tint.TintedBlock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.models.item.DisplayContext
import org.libreblock.gui.rendering.models.item.ItemOwnerView
import org.libreblock.gui.rendering.models.item.ItemRenderUtil.getModel
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import java.util.*
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** World queries the particle ticks of spec `rendering/particles` make. */
object ParticleWorld {

    fun position(x: Double, y: Double, z: Double) = BlockPosition(floor(x).toInt().clampX(), floor(y).toInt().clampY(), floor(z).toInt().clampZ())

    fun state(session: PlaySession, position: BlockPosition): BlockState? = if (session.world.isValidPosition(position)) session.world[position] else null

    fun isAir(state: BlockState?) = state.isAir()

    fun fluid(state: BlockState?): FluidContent = state?.stateFlags?.fluid ?: FluidContent.EMPTY

    fun fluid(session: PlaySession, position: BlockPosition) = fluid(state(session, position))

    /** The height of a fluid state within its block, 0 to 1. */
    fun height(fluid: FluidContent) = if (fluid.empty) 0.0f else fluid.level / 9.0f

    fun boxes(shape: Shape?): List<AABB> = when (shape) {
        is AABB -> listOf(shape)
        is AABBList -> shape.aabbs.toList()
        else -> emptyList()
    }

    fun collision(state: BlockState?): List<AABB> = if (state.isAir()) emptyList() else boxes(state.stateFlags?.collision)

    fun collision(state: BlockState?, position: BlockPosition, context: ShapeContext): List<AABB> {
        if (state.isAir()) return emptyList()
        val shape = BlockShapes[state.block.identifier]
        return boxes(if (shape != null) shape.collision(state.shapeProperties(), position, context) else state.stateFlags?.collision)
    }

    /** The collision-shape top of the column at the fractions [fx] and [fz], negative infinity where the column has no solid cell. */
    fun shapeTop(state: BlockState?, position: BlockPosition, fx: Double, fz: Double): Double {
        var top = Double.NEGATIVE_INFINITY
        for (box in collision(state, position, ShapeContext.EMPTY)) {
            if (fx < box.min.x || fx >= box.max.x || fz < box.min.z || fz >= box.max.z) continue
            if (box.max.y > top) top = box.max.y
        }
        return top
    }

    fun shapeTop(state: BlockState?) = collision(state).maxOfOrNull { it.max.y } ?: Double.NEGATIVE_INFINITY

    fun isWater(fluid: FluidContent) = fluid.kind == FluidKind.WATER

    fun camera(session: PlaySession): Vec3d? = session.world.particle?.camera ?: session.camera.entity?.physics?.position

    fun distanceDelay(session: PlaySession, position: Vec3d): Int {
        val camera = camera(session) ?: return 0
        val squared = Vec3dUtil.distance2(position, camera)
        if (squared <= 100.0) return 0
        return ((sqrt(squared) / 40.0) * 20.0).toInt()
    }

    fun play(session: PlaySession, sound: ResourceLocation, position: Vec3d, category: SoundCategories, volume: Float, pitch: Float, delay: Boolean = false) {
        val seed = session.world.random.nextLong()
        session.world.audio?.playLevel(sound, position, category, volume, pitch, delay = if (delay) distanceDelay(session, position) else 0, seed = seed)
    }

    /** The local player's eye position while scoping in first person, rule 127. */
    fun scoping(session: PlaySession): Vec3d? {
        val context = Rendering.current ?: return null
        if (!context.camera.view.view.renderOverlays) return null
        val player = session.player
        val hand = player.using?.hand ?: return null
        if (player.items.inventory[hand]?.item?.identifier != SPYGLASS) return null
        val position = player.physics.position
        return Vec3d(position.x, position.y + player.eyeHeight, position.z)
    }

    fun blockSprite(state: BlockState, position: BlockPosition): Texture? = (state.block.model ?: state.model)?.getParticleTexture(Random(0L), position)

    /** The item particle sprite chosen by the item model resolver. */
    fun itemSprite(session: PlaySession, item: Item?, stack: ItemStack?, random: Random): Texture? {
        val missing = Rendering.current?.textures?.static?.sprite(TextureAtlasType.ITEMS, MissingTexture.ID)
        val models = Rendering.current?.models?.item?.models
        if (models != null && models.loaded) {
            val target = stack ?: item?.let { ItemStack(it) } ?: return missing
            return models.resolve(target, DisplayContext.GROUND, null as ItemOwnerView?, 0).particle(random) as? Texture ?: missing
        }
        val model = item?.getModel(session)
        return (if (model is BlockRender) model.getParticleTexture(random, BlockPosition.EMPTY) else model?.particle) ?: missing
    }

    fun tint(state: BlockState, position: BlockPosition) = Rendering.current?.tints?.getParticleTint(state, position)

    /** The block tint when a tint source applies, otherwise the base map color of the state, spec `block/state-flags`. */
    fun dustColor(state: BlockState, position: BlockPosition): Int {
        if (BlockStateFlags.TINTED in state.flags && (state.block as? TintedBlock)?.tintProvider != null) Rendering.current?.tints?.getParticleTint(state, position)?.let { return it.rgb }
        val properties = state.stateFlags?.properties ?: return 0
        return MAP_COLORS.getOrElse(BlockFlags[state.block.identifier]?.mapColor(properties) ?: 0) { 0 }
    }

    /** Whether the segment from start to end touches a block collision box; fluids are ignored. */
    fun hitsBlock(session: PlaySession, startX: Double, startY: Double, startZ: Double, endX: Double, endY: Double, endZ: Double): Boolean {
        for (bx in floor(min(startX, endX)).toInt()..floor(max(startX, endX)).toInt()) {
            for (by in floor(min(startY, endY)).toInt()..floor(max(startY, endY)).toInt()) {
                for (bz in floor(min(startZ, endZ)).toInt()..floor(max(startZ, endZ)).toInt()) {
                    val position = BlockPosition(bx.clampX(), by.clampY(), bz.clampZ())
                    for (box in collision(state(session, position), position, ShapeContext.EMPTY)) {
                        if (segment(startX - bx, startY - by, startZ - bz, endX - bx, endY - by, endZ - bz, box)) return true
                    }
                }
            }
        }
        return false
    }

    private fun segment(sx: Double, sy: Double, sz: Double, ex: Double, ey: Double, ez: Double, box: AABB): Boolean {
        var low = 0.0
        var high = 1.0
        for ((start, delta, range) in listOf(Triple(sx, ex - sx, box.min.x to box.max.x), Triple(sy, ey - sy, box.min.y to box.max.y), Triple(sz, ez - sz, box.min.z to box.max.z))) {
            if (delta == 0.0) {
                if (start < range.first || start > range.second) return false
                continue
            }
            val a = (range.first - start) / delta
            val b = (range.second - start) / delta
            low = max(low, min(a, b))
            high = min(high, max(a, b))
            if (low > high) return false
        }
        return true
    }

    private val SPYGLASS = minecraft("spyglass")
    private val MAP_COLORS = intArrayOf(
        0x000000, 0x7FB238, 0xF7E9A3, 0xC7C7C7, 0xFF0000, 0xA0A0FF, 0xA7A7A7, 0x007C00, 0xFFFFFF, 0xA4A8B8, 0x976D4D, 0x707070, 0x4040FF, 0x8F7748, 0xFFFCF5, 0xD87F33,
        0xB24CD8, 0x6699D8, 0xE5E533, 0x7FCC19, 0xF27FA5, 0x4C4C4C, 0x999999, 0x4C7F99, 0x7F3FB2, 0x334CB2, 0x664C33, 0x667F33, 0x993333, 0x191919, 0xFAEE4D, 0x5CDBD5,
        0x4A80FF, 0x00D93A, 0x815631, 0x700200, 0xD1B1A1, 0x9F5224, 0x95576C, 0x706C8A, 0xBA8524, 0x677535, 0xA04D4E, 0x392923, 0x876B62, 0x575C5C, 0x7A4958, 0x4C3E5C,
        0x4C3223, 0x4C522A, 0x8E3C2E, 0x251610, 0xBD3031, 0x943F61, 0x5C191D, 0x167E86, 0x3A8E8C, 0x562C3E, 0x14B485, 0x646464, 0xD8AF93, 0x7FA796,
    )
}
