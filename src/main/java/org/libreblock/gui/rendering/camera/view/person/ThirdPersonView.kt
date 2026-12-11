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

package org.libreblock.gui.rendering.camera.view.person

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.camera.view.CameraView

class ThirdPersonView(
    override val camera: Camera,
    val inverse: Boolean,
) : PersonView {
    override val context: RenderContext get() = camera.context

    override var eyePosition: Vec3d = Vec3d.EMPTY

    override var rotation = EntityRotation.EMPTY
    override var front = Vec3f.EMPTY

    override fun onMouse(delta: Vec2f) {
        super.handleMouse(delta) ?: return
        update()
    }

    private fun update() {
        val (position, base) = place(true)
        val rotation = if (inverse) base else CameraPlacement.front(base)
        val size = context.window.size
        val fov = maxOf(camera.matrix.fov, context.environment.profiles.rendering.camera.fov).toDouble()
        val target = context.requireSession().camera.target
        val maxDistance = distance()
        val distance = CameraPlacement.collide(position, rotation, maxDistance, fov, size.x.toDouble() / maxOf(size.y, 1)) { start, direction -> target.raycastBlock(start, direction, maxDistance.toDouble()).first?.distance }

        this.rotation = rotation
        this.eyePosition = CameraPlacement.detach(position, rotation, distance)
        this.front = rotation.front
    }

    private fun distance(): Float {
        val entity = context.requireSession().camera.entity as? LivingEntity ?: return CameraPlacement.BASE_DISTANCE
        val vehicle = entity.attachment.vehicle as? LivingEntity
        return CameraPlacement.distance(entity.scale, entity.cameraDistance, vehicle?.scale, vehicle?.cameraDistance)
    }

    private val LivingEntity.scale get() = attributes[MinecraftAttributes.SCALE].toFloat()
    private val LivingEntity.cameraDistance get() = attributes[MinecraftAttributes.CAMERA_DISTANCE].toFloat()

    override fun onAttach(previous: CameraView?) {
        update()
    }

    override fun draw() {
        update()
    }
}
