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
package org.libreblock.gui.rendering.entities.renderer.decoration

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.ExperienceOrb
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.projectile.DragonFireball
import org.libreblock.data.entities.entities.projectile.FishingBobber
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.outline.BlockOutlineLogic
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.ModelEntityRenderer
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.SpriteEntityLogic.ExperienceOrb as OrbLogic
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.ScreenLineMeshBuilder
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.time.Duration

/** Camera-facing single quads of behaviors 83 and 84, built as code models with one front face. */
object SpriteQuad {

    /** A 1 by 1 block quad from [x],[y] (blocks, Y up, seen from the camera) textured by the 16 by 16 region at [u],[v] of a [width] by [height] texture, with the up normal. */
    fun mesh(width: Int, height: Int, u: Int, v: Int, x: Float, y: Float): BlockEntityModel = EntityMesh.mesh(width, height) {
        box(u, v, x * 16.0f, -(y + 1.0f) * 16.0f, 0, 16, 16, 0, faces = setOf(Directions.NORTH), normal = Vec3f(0.0f, -1.0f, 0.0f))
    }

    /** Scales by [scale] and turns to the camera orientation; the quad's front then faces the camera. */
    fun billboard(matrix: MMat4f, scale: Float, cameraYaw: Float, cameraPitch: Float) = matrix.apply {
        scaleAssign(Vec3f(scale))
        rotateYAssign(rad(180.0f - cameraYaw))
        rotateXAssign(rad(-cameraPitch))
        scaleAssign(Vec3f(1.0f, -1.0f, -1.0f))
    }

    fun billboard(renderer: EntityRenderer<*>, matrix: MMat4f, scale: Float): MMat4f {
        val camera = renderer.renderer.context.camera.view.view.rotation
        return billboard(matrix, scale, camera.yaw, camera.pitch)
    }
}

/** Behavior 83: the dragon fireball, a 1 by 1 block quad lifted 0.25 blocks, scaled 2, at block light 15. */
class DragonFireballRenderer(renderer: EntitiesRenderer, entity: DragonFireball) : ModelEntityRenderer<DragonFireball>(renderer, entity) {

    override fun submit(base: MMat4f) {
        submit(MODEL.name, MODEL.mesh, null, SpriteQuad.billboard(this, base, SCALE))
    }

    companion object {
        const val SCALE = 2.0f
        val MODEL = Textured("dragon_fireball", SpriteQuad.mesh(16, 16, 0, 0, -0.5f, -0.25f), "enderdragon/dragon_fireball")
        val FACTORY = Factory<DragonFireball>(DragonFireball.identifier, { listOf(MODEL) }) { r, e -> DragonFireballRenderer(r, e) }
    }
}

/** Behavior 84: the experience orb icon by value, translucent at alpha 128 with the pulsing colour and block light plus 7. */
class ExperienceOrbRenderer(renderer: EntitiesRenderer, entity: ExperienceOrb) : ModelEntityRenderer<ExperienceOrb>(renderer, entity) {
    override val shadowStrength get() = OrbLogic.SHADOW_STRENGTH

    override fun submit(base: MMat4f) {
        val model = MODELS[OrbLogic.icon(entity.count)]
        val (red, green, blue) = OrbLogic.colour(age)
        val matrix = SpriteQuad.billboard(this, base.apply { translateYAssign(OrbLogic.LIFT) }, OrbLogic.SCALE)
        submit(model.name, model.mesh, null, matrix, RGBColor(red, green, blue), translucent = true, alpha = OrbLogic.ALPHA / 255.0f)
    }

    companion object {
        val MODELS = List(11) { icon ->
            val (u, v) = OrbLogic.uv(icon)
            Textured("experience_orb_$icon", SpriteQuad.mesh(64, 64, (u * 64).toInt(), (v * 64).toInt(), -0.5f, -0.25f), "experience/experience_orb")
        }
        val FACTORY = Factory<ExperienceOrb>(ExperienceOrb.identifier, { MODELS }) { r, e -> ExperienceOrbRenderer(r, e) }
    }
}

/** Behavior 83: the fishing bobber quad and line, drawn only with a player owner. */
class FishingBobberRenderer(renderer: EntitiesRenderer, entity: FishingBobber) : ModelEntityRenderer<FishingBobber>(renderer, entity) {
    private val line = LineFeature(this).register()
    override val cullingExempt get() = true

    override fun submit(base: MMat4f) {
        val owner = entity.owner as? PlayerEntity
        line.points = owner?.let { line(it) }
        if (owner == null) return
        submit(MODEL.name, MODEL.mesh, null, SpriteQuad.billboard(this, base, SCALE), culled = true)
    }

    private fun line(owner: PlayerEntity): List<Vec3d> {
        val info = owner.renderInfo
        val sign = if (FishingLine.rightArm(owner.mainArm == Arms.RIGHT, owner.equipment[EquipmentSlots.MAIN_HAND]?.item?.identifier == FISHING_ROD)) 1.0f else -1.0f
        val swing = sin(sqrt(owner.swingAnimation(partial)) * Math.PI.toFloat())
        val context = renderer.context
        val local = owner === context.session?.player
        val hand = if (local && context.camera.view.view is FirstPersonView) {
            val view = context.camera.view.view
            val size = context.window.size
            FishingLine.firstPerson(view.eyePosition, view.rotation.yaw, view.rotation.pitch, context.environment.profiles.rendering.camera.fov.toInt(), size.x.toFloat() / size.y, sign, swing)
        } else {
            FishingLine.thirdPerson(info.interpolatedEyePosition(), rad(EntityRenderLogic.rotLerpDegrees(info.partial(), owner.oldBodyYaw, owner.bodyYaw)), owner.attributes[MinecraftAttributes.SCALE].toFloat(), owner.pose == Poses.SNEAKING, sign)
        }
        return FishingLine.points(entity.renderInfo.position, hand)
    }

    /** The 16 black line segments with the line render type, in world coordinates relative to the camera offset. */
    class LineFeature(renderer: FishingBobberRenderer) : MeshedFeature<Mesh>(renderer) {
        @Volatile
        var points: List<Vec3d>? = null

        override fun update(delta: Duration) {
            super.update(delta)
            val points = points ?: run { mesh = null; return }
            val offset = renderer.renderer.context.camera.offset.offset
            val mesh = ScreenLineMeshBuilder(renderer.renderer.context)
            for (i in 0 until points.size - 1) {
                mesh.addLine(Vec3f(points[i] - offset), Vec3f(points[i + 1] - offset), 1.0f, ChatColors.BLACK)
            }
            this.mesh = mesh.bake()
        }

        override fun draw(mesh: Mesh) {
            val context = renderer.renderer.context
            val size = context.window.size
            context.system.reset(faceCulling = false)
            val shader = renderer.renderer.features.hitbox.shader
            shader.use()
            shader.viewMatrix = context.camera.matrix.viewMatrix
            shader.projectionMatrix = context.camera.matrix.projectionMatrix
            shader.screenSize = Vec2f(size.x.toFloat(), size.y.toFloat())
            shader.lineWidth = FishingLine.width(size.x)
            shader.color = ChatColors.WHITE
            shader.clip = false
            super.draw(mesh)
        }
    }

    companion object {
        const val SCALE = 0.5f
        private val FISHING_ROD = minecraft("fishing_rod")
        val MODEL = Textured("fishing_hook", SpriteQuad.mesh(16, 16, 0, 0, -0.5f, -0.5f), "fishing/fishing_hook")
        val FACTORY = Factory<FishingBobber>(FishingBobber.identifier, { listOf(MODEL) }) { r, e -> FishingBobberRenderer(r, e) }
    }
}

/** Behavior 83: the fishing line hand position and its 17 points. */
object FishingLine {
    const val SEGMENTS = 16

    /** The holding arm: the main arm when the main hand holds a fishing rod, otherwise the opposite arm. */
    fun rightArm(mainRight: Boolean, rodInMainHand: Boolean) = if (rodInMainHand) mainRight else !mainRight

    /** The window's line width in pixels for a framebuffer [width] pixels wide (rendering/shaders-core 38). */
    fun width(width: Int) = BlockOutlineLogic.lineWidth(width)

    /** The third-person hand: eye position plus the body-yaw [yaw] (radians) turned offsets scaled by the owner [scale]. */
    fun thirdPerson(eye: Vec3d, yaw: Float, scale: Float, crouching: Boolean, sign: Float): Vec3d {
        val r = sign * 0.35 * scale
        val f = 0.8 * scale
        val y = if (crouching) -0.1875 else 0.0
        return Vec3d(eye.x - cos(yaw) * r - sin(yaw) * f, eye.y + y - 0.45 * scale, eye.z - sin(yaw) * r + cos(yaw) * f)
    }

    /** The first-person hand on the near plane, from the camera yaw and pitch (degrees), the field of view [fov] in whole degrees and the window [aspect]. */
    fun firstPerson(eye: Vec3d, yaw: Float, pitch: Float, fov: Int, aspect: Float, sign: Float, swing: Float): Vec3d {
        val y = rad(yaw).toDouble()
        val p = rad(pitch).toDouble()
        val forward = Vec3d(-sin(y) * cos(p), -sin(p), cos(y) * cos(p))
        val up = Vec3d(-sin(y) * -sin(p), cos(p), cos(y) * -sin(p))
        val left = Vec3d(cos(y), 0.0, sin(y))
        val h = Math.tan(Math.toRadians(fov / 2.0)) * 0.05
        val point = forward * 0.05 + up * (h * -0.1) - left * (h * aspect * (sign * 0.525))
        var x = point.x * 960.0 / fov
        var py = point.y * 960.0 / fov
        var z = point.z * 960.0 / fov
        val a = swing * 0.5
        val nx = x * cos(a) + z * sin(a)
        z = z * cos(a) - x * sin(a)
        x = nx
        val b = -swing * 0.7
        val ny = py * cos(b) + z * sin(b)
        z = z * cos(b) - py * sin(b)
        py = ny
        return Vec3d(eye.x + x, eye.y + py, eye.z + z)
    }

    /** The line points relative to the world, from the bobber [position] toward the [hand]. */
    fun points(position: Vec3d, hand: Vec3d): List<Vec3d> {
        val d = hand - (position + Vec3d(0.0, 0.25, 0.0))
        return List(SEGMENTS + 1) { i ->
            val a = i.toDouble() / SEGMENTS
            Vec3d(position.x + d.x * a, position.y + d.y * (a * a + a) / 2.0 + 0.25, position.z + d.z * a)
        }
    }
}
