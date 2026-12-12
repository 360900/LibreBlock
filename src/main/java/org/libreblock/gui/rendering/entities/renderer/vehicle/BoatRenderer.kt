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
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.entities.model.rotateAxisAssign
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.lerp
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.ModelDrawFeature
import org.libreblock.gui.rendering.entities.model.code.ModelEntityRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

/** Behavior 81: boats, chest boats, the bamboo raft and the bamboo chest raft with paddle animation, hurt and bubble rocking and the depth-only water patch. */
class BoatRenderer(renderer: EntitiesRenderer, entity: Boat, private val model: Textured) : ModelEntityRenderer<Boat>(renderer, entity) {
    private val pose = ModelPose(model.mesh)

    override fun submit(base: MMat4f) {
        pose.reset()
        val controlled = entity.primaryPassenger != null
        paddle(pose["left_paddle"], rowing(entity.isLeftPaddleTurning && controlled, entity.paddlePhases[0], partial), false)
        paddle(pose["right_paddle"], rowing(entity.isRightPaddleTurning && controlled, entity.paddlePhases[1], partial), true)
        val bubble = if (underwater()) 0.0f else lerp(partial, entity.oldBubbleAngle, entity.bubbleAngle)
        val matrix = MMat4f(base).apply { transform(this, entity.renderInfo.rotation.yaw, entity.timeSinceLastHit - partial, max(entity.damageTaken - partial, 0.0f), entity.hitDirection, bubble) }
        submit(model.name, model.mesh, pose, matrix)
        if (patched(model, underwater())) submit(PATCH.name, PATCH.mesh, null, matrix, mode = ModelDrawFeature.Mode.DEPTH)
    }

    /** The underwater boat state of physics/movement 123a: a water surface above the box top + 0.001 in the rows at the box top. */
    private fun underwater(): Boolean {
        val water = entity.session.registries.fluid[WaterFluid] ?: return false
        val world = entity.session.world
        val box = entity.physics.aabb ?: return false
        val top = box.max.y + 0.001
        for (x in floor(box.min.x).toInt() until ceil(box.max.x).toInt()) for (y in floor(box.max.y).toInt() until ceil(top).toInt()) for (z in floor(box.min.z).toInt() until ceil(box.max.z).toInt()) {
            val position = BlockPosition(x, y, z)
            val state = world[position]
            if (!water.matches(state)) continue
            val height = if (water.matches(world[position + Directions.UP])) 1.0f else water.getHeight(state)
            if (y + height > top) return true
        }
        return false
    }

    companion object {
        const val SHADOW = 0.8f
        const val LIFT = 0.375f
        val WOODS = listOf("oak", "spruce", "birch", "jungle", "acacia", "cherry", "dark_oak", "pale_oak", "mangrove", "poplar")

        private fun EntityMesh.PartBuilder.paddles(left: Pair<Int, Int>, right: Pair<Int, Int>, y: Number) {
            val roll = PI / 16
            part("left_paddle", 3, y, 9, roll = roll) {
                box(left.first, left.second, -1, 0, -5, 2, 2, 18)
                box(left.first, left.second, -1.001f, -3, 8, 1, 6, 7)
            }
            part("right_paddle", 3, y, -9, yaw = PI, roll = roll) {
                box(right.first, right.second, -1, 0, -5, 2, 2, 18)
                box(right.first, right.second, 0.001f, -3, 8, 1, 6, 7)
            }
        }

        private fun EntityMesh.PartBuilder.chest(y: Float) {
            part("chest_bottom", -2, -5 + y, -6, yaw = -PI / 2) { box(0, 76, 0, 0, 0, 12, 8, 12) }
            part("chest_lid", -2, -9 + y, -6, yaw = -PI / 2) { box(0, 59, 0, 0, 0, 12, 4, 12) }
            part("chest_lock", -1, -6 + y, -1, yaw = -PI / 2) { box(0, 59, 0, 0, 0, 2, 4, 1) }
        }

        private fun boat(height: Int, chest: Boolean) = EntityMesh.mesh(128, height) {
            part("bottom", 0, 3, 1, pitch = PI / 2) { box(0, 0, -14, -9, -3, 28, 16, 3) }
            part("back", -15, 4, 4, yaw = 3 * PI / 2) { box(0, 19, -13, -7, -1, 18, 6, 2) }
            part("front", 15, 4, 0, yaw = PI / 2) { box(0, 27, -8, -7, -1, 16, 6, 2) }
            part("right", 0, 4, -9, yaw = PI) { box(0, 35, -14, -7, -1, 28, 6, 2) }
            part("left", 0, 4, 9) { box(0, 43, -14, -7, -1, 28, 6, 2) }
            paddles(62 to 0, 62 to 20, -5)
            if (chest) chest(0.0f)
        }

        private fun raft(height: Int, chest: Boolean) = EntityMesh.mesh(128, height) {
            part("bottom", 0, -2.1f, 1, pitch = 1.5708f) {
                box(0, 0, -14, -11, -4, 28, 20, 4)
                box(0, 0, -14, -9, -8, 28, 16, 4)
            }
            paddles(0 to 24, 40 to 24, -4)
            if (chest) chest(-5.1f)
        }

        /** The water patch, written to depth only; its texture only has to be opaque where the box samples it. */
        val PATCH = Textured("boat_water_patch", EntityMesh.mesh(128, 64) { part("water_patch", 0, -3, 1, pitch = PI / 2) { box(0, 0, -14, -9, -3, 28, 16, 3) } }, "boat/oak")

        /** Boats and chest boats that are not underwater hide the water inside their hull; rafts do not. */
        fun patched(model: Textured, underwater: Boolean = false) = !underwater && (model.mesh === BOAT || model.mesh === CHEST_BOAT)

        val BOAT = boat(64, false)
        val CHEST_BOAT = boat(128, true)
        val RAFT = raft(64, false)
        val CHEST_RAFT = raft(128, true)

        /** The textured model of a boat entity type such as `oak_chest_boat` or `bamboo_raft`. */
        fun model(type: String): Textured = when (type) {
            "bamboo_raft" -> Textured("raft", RAFT, "boat/bamboo")
            "bamboo_chest_raft" -> Textured("chest_raft", CHEST_RAFT, "chest_boat/bamboo")
            else -> if (type.endsWith("_chest_boat")) Textured("chest_boat", CHEST_BOAT, "chest_boat/${type.removeSuffix("_chest_boat")}") else Textured("boat", BOAT, "boat/${type.removeSuffix("_boat")}")
        }

        val TYPES = WOODS.flatMap { listOf("${it}_boat", "${it}_chest_boat") } + listOf("bamboo_raft", "bamboo_chest_raft")

        val FACTORIES = TYPES.map { type ->
            val model = model(type)
            Factory<Boat>(minecraft(type), { listOf(model, PATCH) }) { r, e -> BoatRenderer(r, e, model) }
        }

        /** The rowing time of one side: 0 unless [rowing], else the phase interpolated from phase − π/8 to phase. */
        fun rowing(rowing: Boolean, phase: Float, partial: Float) = if (rowing) lerp(partial, phase - Boat.PADDLE_STEP, phase) else 0.0f

        /** Paddle pitch and yaw for rowing time [t]; the right paddle's yaw is π minus the left value. */
        fun paddle(part: ModelPose.Part, t: Float, right: Boolean) {
            part.pitch = (-PI / 3 + ((sin(-t) + 1.0f) / 2.0f) * (-PI / 12 + PI / 3)).toFloat()
            val yaw = (-PI / 4 + ((sin(-t + 1.0f) + 1.0f) / 2.0f) * (PI / 2)).toFloat()
            part.yaw = if (right) PI.toFloat() - yaw else yaw
        }

        /** The render transform: lift, yaw turn, hurt rock, bubble wobble, −1 X and Y flip and the 90 degree turn. */
        fun transform(matrix: MMat4f, yaw: Float, hurt: Float, damage: Float, direction: Int, bubble: Float) {
            matrix.translateAssign(Vec3f(0.0f, LIFT, 0.0f))
            matrix.rotateYAssign(rad(180.0f - yaw))
            if (hurt > 0.0f) matrix.rotateXAssign(rad(MinecartRenderer.rockAngle(hurt, damage, direction)))
            if (bubble != 0.0f) matrix.rotateAxisAssign(Vec3f(1.0f, 0.0f, 1.0f), rad(bubble))
            matrix.scaleAssign(Vec3f(-1.0f, -1.0f, 1.0f))
            matrix.rotateYAssign(rad(90.0f))
        }
    }
}
