/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.entities.feature.hitbox

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.boss.enderdragon.EnderDragon
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.camera.view.person.CameraPlacement
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.entities.feature.FeatureDrawable
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.ScreenLineMeshBuilder
import kotlin.time.Duration

/** Debug entity hitboxes. */
class HitboxFeature(renderer: EntityRenderer<*>) : MeshedFeature<Mesh>(renderer), FeatureDrawable {
    private val manager = renderer.renderer.features.hitbox

    private var position = Vec3d.EMPTY
    private var current = Vec3d.EMPTY
    private var offset = Vec3d.EMPTY
    private var rotation = EntityRotation.EMPTY
    private var vehicle: Vec3d? = null
    private var aabb: AABB? = null
    private var eyeHeight = 0.0f

    override fun update(delta: Duration) {
        super.update(delta)
        val entity = renderer.entity
        val context = renderer.renderer.context
        if (!manager.enabled || shouldSkip(entity.isInvisible && !manager.profile.showInvisible, entity === context.session?.camera?.entity, context.camera.view.view is FirstPersonView) || renderer.renderer.session.player.reducedDebugInfo) {
            unload = true
            return
        }
        if (updateRenderInfo() || unload || this.mesh == null || entity is EnderDragon) createMesh()
    }

    private fun updateRenderInfo(): Boolean {
        val entity = renderer.entity
        val info = entity.renderInfo
        val position = info.position
        val current = entity.physics.position
        val offset = Vec3d(renderer.renderer.context.camera.offset.offset)
        val rotation = if (entity is LivingEntity && entity !is LocalPlayerEntity) EntityRotation(CameraPlacement.headYaw(info.partial, entity.oldHeadYaw, entity.physics.headYaw), info.rotation.pitch) else info.rotation
        val vehicle = entity.attachment.vehicle?.physics?.position
        val aabb = entity.physics.aabb
        val eyeHeight = entity.eyeHeight
        if (position == this.position && current == this.current && offset == this.offset && rotation == this.rotation && vehicle == this.vehicle && aabb == this.aabb && eyeHeight == this.eyeHeight) return false
        this.position = position
        this.current = current
        this.offset = offset
        this.rotation = rotation
        this.vehicle = vehicle
        this.aabb = aabb
        this.eyeHeight = eyeHeight
        return true
    }

    private fun Vec3d.f() = Vec3f((x - offset.x).toFloat(), (y - offset.y).toFloat(), (z - offset.z).toFloat())

    private fun ScreenLineMeshBuilder.box(aabb: AABB, color: RGBAColor) = addBox(aabb.min.f(), aabb.max.f(), 1.0f, color)

    private fun createMesh() {
        val entity = renderer.entity
        val info = entity.renderInfo
        val interpolation = position - current
        val aabb = entity.physics.aabb?.let { it + interpolation } ?: return
        val mesh = ScreenLineMeshBuilder(renderer.renderer.context)

        mesh.box(aabb, HitboxGeometry.WHITE)
        mesh.addPoint(position.f(), POINT_WIDTH, HitboxGeometry.WHITE)

        val vehicle = entity.attachment.vehicle
        if (vehicle != null) {
            val riding = vehicle.physics.position + vehicle.passengerAttachment(entity) + interpolation
            mesh.box(HitboxGeometry.riding(riding, vehicle.dimensions.x.toDouble(), entity.dimensions.x.toDouble()), HitboxGeometry.YELLOW)
        }
        if (entity is LivingEntity) mesh.box(HitboxGeometry.eye(aabb, entity.eyeHeight.toDouble()), HitboxGeometry.RED)
        if (entity is EnderDragon) for (part in entity.parts) mesh.box(HitboxGeometry.part(part.physics.aabb ?: continue, part.oldPosition, part.position, info.partial), HitboxGeometry.DRAGON)

        for ((start, end) in HitboxGeometry.arrow(position.plus(y = entity.eyeHeight.toDouble()), Vec3d(rotation.front))) {
            mesh.addLine(start.f(), end.f(), 1.0f, HitboxGeometry.BLUE)
        }

        this.mesh = mesh.bake()
    }

    override fun updateVisibility(level: EntityVisibilityLevels) = when {
        level >= EntityVisibilityLevels.VISIBLE -> super.updateVisibility(level)
        else -> {
            unload = true
            super.updateVisibility(level)
        }
    }

    override fun draw(mesh: Mesh) {
        val context = renderer.renderer.context
        val system = context.system
        if (manager.profile.showThroughWalls) {
            system.reset(faceCulling = false, depth = DepthFunctions.ALWAYS)
        } else {
            system.reset(faceCulling = false)
        }
        val shader = manager.shader
        shader.use()
        shader.viewMatrix = context.camera.matrix.viewMatrix
        shader.projectionMatrix = context.camera.matrix.projectionMatrix
        shader.screenSize = Vec2f(context.window.size.x.toFloat(), context.window.size.y.toFloat())
        shader.lineWidth = LINE_WIDTH
        shader.color = HitboxGeometry.WHITE
        shader.clip = true
        super.draw(mesh)
    }

    companion object {
        const val LOOK_LENGTH = 2.0f
        const val WING = 0.70710677f
        const val PASSENGER_BOX_HEIGHT = 0.0625
        /** Lines are 2.5 pixels wide. */
        const val LINE_WIDTH = 2.5f
        /** The feet point is 2 pixels wide. */
        private const val POINT_WIDTH = 2.0f / LINE_WIDTH
        private const val FEET_POINT = 0.02

        /** Whether an entity's hitbox is left out: invisible, or the camera entity in first person. */
        fun shouldSkip(invisible: Boolean, isCameraEntity: Boolean, firstPerson: Boolean) = invisible || (isCameraEntity && firstPerson)

        /** The yellow passenger riding box. */
        fun passengerBox(x: Double, y: Double, z: Double, vehicleWidth: Double, riderWidth: Double): AABB {
            val half = minOf(vehicleWidth, riderWidth) / 2.0
            return AABB(Vec3d(x - half, y, z - half), Vec3d(x + half, y + PASSENGER_BOX_HEIGHT, z + half))
        }
    }
}
