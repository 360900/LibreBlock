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

package org.libreblock.gui.rendering.camera

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.CameraDefinition.NEAR_PLANE
import org.libreblock.gui.rendering.camera.fog.FogType
import org.libreblock.gui.rendering.camera.fov.FieldOfView
import org.libreblock.gui.rendering.camera.shaking.CameraShaking
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.events.CameraMatrixChangeEvent
import org.libreblock.gui.rendering.events.CameraPositionChangeEvent
import org.libreblock.gui.rendering.shader.types.CameraPositionShader
import org.libreblock.gui.rendering.shader.types.ViewProjectionShader

class MatrixHandler(
    private val context: RenderContext,
    private val camera: Camera,
) : ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    private val session = context.requireSession()
    private val profile = context.environment.profiles.rendering.camera
    val shaking = CameraShaking(camera, profile)

    private var matrixPosition = Vec3f.EMPTY
    private var shaderPosition = Vec3f.EMPTY

    /** The camera position relative to the world offset */
    val position get() = matrixPosition

    /** The camera position in world coordinates, updated on every [draw] even when the view did not change */
    var eyePosition = Vec3d.EMPTY
        private set
    private var previousFOV = 0.0f
    private var previousFar = 0.0f

    private var front = Vec3f.EMPTY
    private var right = Vec3f(0.0f, 0.0f, -1.0f)
    private var up = Vec3f(0.0f, 1.0f, 0.0f)

    var zoom = 0.0f
        set(value) {
            field = value
            invalidate()
        }

    /** World field of view of this frame in degrees (spec rendering/camera rule 22). */
    var fov = 0.0f
        private set

    /** Hand field of view of this frame in degrees (rule 22). */
    var handFov = FieldOfView.HAND
        private set

    private var invalid = false
    private var shaken = false

    var viewMatrix = Mat4f()
        private set
    var projectionMatrix = Mat4f()
        private set
    var viewProjectionMatrix = projectionMatrix * viewMatrix
        private set
    var cullingMatrix = viewProjectionMatrix
        private set

    val far: Float
        get() = farPlane(session.world.view.viewDistance, context.environment.profiles.rendering.sky.clouds.range)

    /** Rules 22 and 24, once per frame before the camera is placed. */
    fun updateFov() {
        val entity = session.camera.entity
        val effects = profile.fovEffects
        val partial = entity.renderInfo.partial()
        val death = (entity as? LivingEntity)?.takeIf { it.isDeadOrDying }?.let { it.deathTime + partial }
        val fluid = camera.fog.state.type == FogType.WATER || camera.fog.state.type == FogType.LAVA
        fov = if (context.panoramic) FieldOfView.PANORAMIC else FieldOfView.world(profile.fov, camera.ticker.fov(entity), effects, death, fluid) / (zoom + 1.0f)
        handFov = FieldOfView.apply(FieldOfView.HAND, effects, death, fluid)
    }

    /** Rule 23, the target of the renderer tick. */
    fun fovTarget() = fovTarget(session.camera.entity, camera.view.view is FirstPersonView, profile.fovEffects)

    private fun updateViewMatrix(position: Vec3f, front: Vec3f, up: Vec3f) {
        this.viewMatrix = CameraUtil.lookAt(position, position + front, up)
    }

    fun perspective(fov: Float, screenDimensions: Vec2f = Vec2f(context.window.size)) = CameraUtil.perspective(fov.rad, screenDimensions.x / maxOf(screenDimensions.y, 1.0f), NEAR_PLANE, far, context.system.zeroToOneDepth)

    private fun calculateProjectionMatrix(fov: Float, screenDimensions: Vec2f = Vec2f(context.window.size)) {
        val projection = perspective(fov, screenDimensions)
        val shaking = if (camera.view.view.shaking) shaking.transform else null
        projectionMatrix = if (shaking == null) projection else projection * shaking
    }

    fun init() {
        context.window::size.observe(this, true) {
            calculateProjectionMatrix(fov, Vec2f(it))
            invalidate()
        }
        draw() // set initial values
    }

    fun draw() {
        shaking.draw()
        val fov = this.fov
        val far = this.far
        val view = camera.view.view
        val eyePosition = view.eyePosition
        context.camera.offset.draw()
        val matrixPosition = Vec3f(eyePosition - context.camera.offset.offset)
        val front = view.front
        val up = view.rotation.up
        val useEyePosition = if (view.updateFrustum) eyePosition else session.camera.entity.renderInfo.eyePosition
        this.eyePosition = useEyePosition
        if (!invalid && matrixPosition == this.matrixPosition && front == this.front && up == this.up && fov == previousFOV && far == previousFar && shaking.isEmpty && !shaken) {
            return
        }
        this.matrixPosition = matrixPosition
        shaken = !shaking.isEmpty
        this.front = front
        calculateProjectionMatrix(fov)
        previousFOV = fov
        previousFar = far

        updateFront(front, up)
        updateViewMatrix(matrixPosition, front, up)
        updateViewProjectionMatrix()

        val useMatrixPosition = if (view.updateFrustum) matrixPosition else Vec3f(session.camera.entity.renderInfo.eyePosition - camera.offset.offset)

        if (view.updateFrustum) camera.frustum.recalculate()

        context.events.fire(CameraPositionChangeEvent(context, useEyePosition))

        context.events.fire(CameraMatrixChangeEvent(
            context = context,
            viewMatrix = viewMatrix,
            projectionMatrix = projectionMatrix,
            viewProjectionMatrix = viewProjectionMatrix,
        ))

        shaderPosition = useMatrixPosition
        updateShaders()
        invalid = false
    }

    private fun updateViewProjectionMatrix() {
        viewProjectionMatrix = projectionMatrix * viewMatrix
        cullingMatrix = cullingProjection(maxOf(fov, profile.fov), Vec2f(context.window.size), far) * CameraUtil.lookAt(Vec3f.EMPTY, front, up)
    }

    private fun updateFront(front: Vec3f, up: Vec3f) {
        this.front = front
        this.right = (front cross up).unsafe.apply { normalizeAssign() }.unsafe
        this.up = up
    }

    /** Gives every shader the current view; called on its changes and for shaders loaded in between. */
    fun updateShaders() {
        for (shader in context.system.shader) {
            if (shader is ViewProjectionShader) {
                shader.viewProjectionMatrix = viewProjectionMatrix
            }
            if (shader is CameraPositionShader) {
                shader.cameraPosition = shaderPosition
            }
        }
    }

    fun invalidate() {
        invalid = true
    }

    companion object {
        private val BOW = minecraft("bow")
        private val SPYGLASS = minecraft("spyglass")

        fun fovTarget(entity: Entity, firstPerson: Boolean, effects: Float): Float {
            if (entity !is PlayerEntity) return 1.0f
            val abilities = (entity as? LocalPlayerEntity)?.abilities ?: Abilities()
            val item = entity.usingItem?.item?.identifier
            val bow = if (item == BOW) entity.usingTicks else null
            val scoping = item == SPYGLASS && firstPerson
            return FieldOfView.playerModifier(abilities.flying, abilities.walkingSpeed, entity.attributes[MinecraftAttributes.MOVEMENT_SPEED].toFloat(), bow, scoping, effects)
        }

        fun farPlane(renderDistance: Int, cloudRange: Int) = maxOf(renderDistance * 64.0f, cloudRange * 16.0f)

        /** The cull frustum projection of spec other/gaps-8 statement 24.2: near 0.05, clip depth −1 to 1 whatever the device uses. */
        fun cullingProjection(fov: Float, window: Vec2f, far: Float) = CameraUtil.perspective(fov.rad, window.x / maxOf(window.y, 1.0f), NEAR_PLANE, far, false)
    }
}
