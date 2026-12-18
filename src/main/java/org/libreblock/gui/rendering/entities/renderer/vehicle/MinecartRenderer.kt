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


package org.libreblock.gui.rendering.entities.renderer.vehicle

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.data.entities.entities.vehicle.ChestMinecart
import org.libreblock.data.entities.entities.vehicle.CommandBlockMinecart
import org.libreblock.data.entities.entities.vehicle.FurnaceMinecart
import org.libreblock.data.entities.entities.vehicle.HopperMinecart
import org.libreblock.data.entities.entities.vehicle.Minecart
import org.libreblock.data.entities.entities.vehicle.SpawnerMinecart
import org.libreblock.data.entities.entities.vehicle.TNTMinecart
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.feature.block.flashing.FlashingBlockFeature
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.deg
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.ModelEntityRenderer
import org.libreblock.gui.rendering.entities.renderer.item.TNTRenderLogic
import org.libreblock.tags.block.MinecraftBlockTags.isIn
import org.libreblock.util.math.SineTable
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt

/** Behaviors 82 and 126: every minecart with its display block, placed by the old (default) rail rule or the new experimental one. */
class MinecartRenderer(renderer: EntitiesRenderer, entity: AbstractMinecart) : ModelEntityRenderer<AbstractMinecart>(renderer, entity) {
    private val block = FlashingBlockFeature(this, null).register()

    override fun cullingBox(partial: Float): AABB? {
        val box = super.cullingBox(partial) ?: return null
        if (displayBlock() == null) return box
        return box.extend(y = entity.blockYOffset * 0.75 / 16.0)
    }

    override val usesCullingBox get() = true

    /** New-behaviour render position: the interpolated cart position minus the entity render position while track steps run. */
    override val renderOffset: Vec3f get() = step()?.let { offset(it.position, entity.renderInfo.position) } ?: Vec3f.EMPTY

    private fun step() = if (entity.experimental) entity.trackStep(entity.renderInfo.partial) else null

    override fun submit(base: MMat4f) {
        val position = entity.renderInfo.position
        val rotation = entity.renderInfo.rotation
        val matrix = MMat4f(base)
        offset(matrix, entity.id ?: 0)
        if (entity.experimental) {
            val step = step()
            if (step != null) matrix.translateAssign(offset(step.position, position))
            val current = entity.physics.rotation
            placement(matrix, step?.yaw ?: current.yaw, step?.pitch ?: current.pitch)
        } else {
            placement(matrix, ::rail, position, rotation.yaw, rotation.pitch)
        }
        rock(matrix, entity.shakingPower - partial, max(entity.shakingMultiplier - partial, 0.0f), entity.shakingDirection)

        val state = displayBlock()
        block.state = state
        if (state != null) {
            val contents = MMat4f(matrix).apply { display(this, entity.blockYOffset) }
            var flash = 0.0f
            if (entity is TNTMinecart) {
                val fuse = fuseRemaining(entity.fuse, partial)
                swell(contents, fuse)
                if (TNTRenderLogic.flashes(fuse)) flash = TNTRenderLogic.FLASH
            }
            block.flash = flash
            block.transform = contents
        }
        submit(MODEL.name, MODEL.mesh, null, matrix.apply { scaleAssign(Vec3f(-1.0f, -1.0f, 1.0f)) })
    }

    private fun displayBlock(): BlockState? {
        val state = entity.blockId ?: return null
        if (state.block.identifier == AIR) return null
        val entity = entity
        if (entity is FurnaceMinecart && entity.hasFuel) state.properties.keys.find { it.name == "lit" }?.let { return state.withProperties(it to true) }
        return state
    }

    private fun rail(x: Int, y: Int, z: Int): String? {
        val state = entity.session.world[BlockPosition(x, y, z)] ?: return null
        if (!state.isIn(entity.session.tags, RAILS)) return null
        return state.properties.entries.find { it.key.name == "shape" }?.value?.toString()?.lowercase()
    }

    /** The rail shape name at a block cell when that block is in `minecraft:rails`, else null. */
    fun interface RailLookup {
        fun shape(x: Int, y: Int, z: Int): String?
    }

    data class Exit(val x: Int, val y: Int, val z: Int)

    companion object {
        const val SHADOW = 0.7f
        const val LIFT = 0.375f
        const val END_DISTANCE = 0.3
        const val PITCH_FACTOR = 73.0
        private val AIR = minecraft("air")
        private val RAILS = minecraft("rails")

        val MESH = EntityMesh.mesh(64, 32) {
            part("bottom", 0, 4, 0, pitch = PI / 2) { box(0, 10, -10, -8, -1, 20, 16, 2) }
            part("front", -9, 4, 0, yaw = 3 * PI / 2) { box(0, 0, -8, -9, -1, 16, 8, 2) }
            part("back", 9, 4, 0, yaw = PI / 2) { box(0, 0, -8, -9, -1, 16, 8, 2) }
            part("left", 0, 4, -7, yaw = PI) { box(0, 0, -8, -9, -1, 16, 8, 2) }
            part("right", 0, 4, 7) { box(0, 0, -8, -9, -1, 16, 8, 2) }
        }
        val MODEL = Textured("minecart", MESH, "minecart/minecart")

        private fun factory(identifier: ResourceLocation) = Factory<AbstractMinecart>(identifier, { listOf(MODEL) }) { r, e -> MinecartRenderer(r, e) }

        val FACTORIES = listOf(Minecart, ChestMinecart, FurnaceMinecart, HopperMinecart, SpawnerMinecart, CommandBlockMinecart, TNTMinecart).map { factory(it.identifier) }

        /** The deterministic sub-pixel offset of an entity id, in blocks per axis. */
        fun offset(id: Int): Vec3f {
            val a = id.toLong() * 493286711L
            val seed = a * a * 4392167121L + a * 98761L
            fun axis(shift: Int) = (((seed shr shift) and 7L).toFloat() + 0.5f) / 8.0f - 0.5f
            return Vec3f(axis(16) * 0.004f, axis(20) * 0.004f, axis(24) * 0.004f)
        }

        fun offset(matrix: MMat4f, id: Int) {
            matrix.translateAssign(offset(id))
        }

        /** Exit cell offsets e0 and e1 of each rail shape. */
        val EXITS: Map<String, Pair<Exit, Exit>> = mapOf(
            "north_south" to (Exit(0, 0, -1) to Exit(0, 0, 1)),
            "east_west" to (Exit(-1, 0, 0) to Exit(1, 0, 0)),
            "ascending_east" to (Exit(-1, -1, 0) to Exit(1, 0, 0)),
            "ascending_west" to (Exit(-1, 0, 0) to Exit(1, -1, 0)),
            "ascending_north" to (Exit(0, 0, -1) to Exit(0, -1, 1)),
            "ascending_south" to (Exit(0, -1, -1) to Exit(0, 0, 1)),
            "south_east" to (Exit(0, 0, 1) to Exit(1, 0, 0)),
            "south_west" to (Exit(0, 0, 1) to Exit(-1, 0, 0)),
            "north_west" to (Exit(0, 0, -1) to Exit(-1, 0, 0)),
            "north_east" to (Exit(0, 0, -1) to Exit(1, 0, 0)),
        )

        private class Rail(val x: Int, val y: Int, val z: Int, val e0: Exit, val e1: Exit, val ascending: Boolean)

        private fun locate(lookup: RailLookup, x: Double, y: Double, z: Double): Rail? {
            val cx = floor(x).toInt()
            var cy = floor(y).toInt()
            val cz = floor(z).toInt()
            if (lookup.shape(cx, cy - 1, cz) != null) cy--
            val shape = lookup.shape(cx, cy, cz) ?: return null
            val (e0, e1) = EXITS[shape] ?: return null
            return Rail(cx, cy, cz, e0, e1, shape.startsWith("ascending_"))
        }

        /** The rail position at a point, or null when no rail is there. */
        fun position(lookup: RailLookup, x: Double, y: Double, z: Double): Vec3d? {
            val rail = locate(lookup, x, y, z) ?: return null
            val p0 = Vec3d(rail.x + 0.5 + rail.e0.x / 2.0, rail.y + 0.0625 + rail.e0.y / 2.0, rail.z + 0.5 + rail.e0.z / 2.0)
            val p1 = Vec3d(rail.x + 0.5 + rail.e1.x / 2.0, rail.y + 0.0625 + rail.e1.y / 2.0, rail.z + 0.5 + rail.e1.z / 2.0)
            val dx = p1.x - p0.x
            val dy = 2.0 * (p1.y - p0.y)
            val dz = p1.z - p0.z
            val progress = when {
                dx == 0.0 -> z - rail.z
                dz == 0.0 -> x - rail.x
                else -> 2.0 * ((x - p0.x) * dx + (z - p0.z) * dz)
            }
            val lift = if (dy < 0.0) 1.0 else if (dy > 0.0) 0.5 else 0.0
            return Vec3d(p0.x + dx * progress, p0.y + dy * progress + lift, p0.z + dz * progress)
        }

        /** The rail end point at signed distance [distance] along the rail from a point, or null when no rail is there. */
        fun end(lookup: RailLookup, x: Double, y: Double, z: Double, distance: Double): Vec3d? {
            val rail = locate(lookup, x, y, z) ?: return null
            var y = rail.y.toDouble() + if (rail.ascending) 1.0 else 0.0
            val hx = (rail.e1.x - rail.e0.x).toDouble()
            val hz = (rail.e1.z - rail.e0.z).toDouble()
            val length = sqrt(hx * hx + hz * hz)
            val x = x + hx / length * distance
            val z = z + hz / length * distance
            val ox = floor(x).toInt() - rail.x
            val oz = floor(z).toInt() - rail.z
            if (rail.e0.y != 0 && ox == rail.e0.x && oz == rail.e0.z) y += rail.e0.y
            else if (rail.e1.y != 0 && ox == rail.e1.x && oz == rail.e1.z) y += rail.e1.y
            return position(lookup, x, y, z)
        }

        /** The old-behaviour placement: rail translation, then the lift and the yaw and pitch turns. */
        fun placement(matrix: MMat4f, lookup: RailLookup, position: Vec3d, yaw: Float, pitch: Float) {
            var yaw = yaw
            var pitch = pitch
            val rail = position(lookup, position.x, position.y, position.z)
            if (rail != null) {
                val front = end(lookup, position.x, position.y, position.z, END_DISTANCE) ?: rail
                val back = end(lookup, position.x, position.y, position.z, -END_DISTANCE) ?: rail
                matrix.translateAssign(Vec3f((rail.x - position.x).toFloat(), ((front.y + back.y) / 2.0 - position.y).toFloat(), (rail.z - position.z).toFloat()))
                val dx = back.x - front.x
                val dy = back.y - front.y
                val dz = back.z - front.z
                val length = sqrt(dx * dx + dy * dy + dz * dz)
                if (length != 0.0) {
                    yaw = deg(atan2(dz / length, dx / length).toFloat())
                    pitch = (atan(dy / length) * PITCH_FACTOR).toFloat()
                }
            }
            matrix.translateAssign(Vec3f(0.0f, LIFT, 0.0f))
            matrix.rotateYAssign(rad(180.0f - yaw))
            matrix.rotateZAssign(rad(-pitch))
        }

        fun offset(cart: Vec3d, render: Vec3d) = Vec3f((cart.x - render.x).toFloat(), (cart.y - render.y).toFloat(), (cart.z - render.z).toFloat())

        /** The new-behaviour placement: the turns around Y by the yaw and around Z by minus the pitch, then the lift. */
        fun placement(matrix: MMat4f, yaw: Float, pitch: Float) {
            matrix.rotateYAssign(rad(yaw))
            matrix.rotateZAssign(rad(-pitch))
            matrix.translateAssign(Vec3f(0.0f, LIFT, 0.0f))
        }

        /** Behaviors 81 and 126, entity/combat-visuals 5: the hurt rock in degrees, with the table sine. */
        fun rockAngle(hurt: Float, damage: Float, direction: Int) = SineTable.sin(hurt.toDouble()) * hurt * damage / 10.0f * direction

        /** The hurt rock around +X while [hurt] is above 0. */
        fun rock(matrix: MMat4f, hurt: Float, damage: Float, direction: Int) {
            if (hurt > 0.0f) matrix.rotateXAssign(rad(rockAngle(hurt, damage, direction)))
        }

        /** The display block transform: scale 0.75, translate −0.5, (offset − 8)/16, 0.5, turn 90 degrees around Y. */
        fun display(matrix: MMat4f, offset: Int) {
            matrix.scaleAssign(Vec3f(0.75f))
            matrix.translateAssign(Vec3f(-0.5f, (offset - 8) / 16.0f, 0.5f))
            matrix.rotateYAssign(rad(90.0f))
        }

        /** A tnt minecart's fuse remaining: fuse + 1 − partial while primed (fuse above −1), else exactly −1. */
        fun fuseRemaining(fuse: Int, partial: Float) = if (fuse > -1) fuse + 1.0f - partial else -1.0f

        /** The tnt minecart contents swell: only while the fuse remaining is above −1 and below 10. */
        fun swell(matrix: MMat4f, fuse: Float) {
            if (fuse <= -1.0f || fuse >= 10.0f) return
            val swell = TNTRenderLogic.swell(fuse)
            matrix.translateAssign(Vec3f(-swell / 2.0f, 0.0f, -swell / 2.0f))
            matrix.scaleAssign(Vec3f(1.0f + swell))
        }
    }
}
