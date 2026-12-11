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


package org.libreblock.gui.rendering.entities.renderer.projectile

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.projectile.Fireball
import org.libreblock.data.entities.entities.projectile.FireworkRocketEntity
import org.libreblock.data.entities.entities.projectile.IceBall
import org.libreblock.data.entities.entities.projectile.LargeFireball
import org.libreblock.data.entities.entities.projectile.SmallFireball
import org.libreblock.data.entities.entities.projectile.ThrowableItemProjectile
import org.libreblock.data.entities.entities.projectile.ThrownEgg
import org.libreblock.data.entities.entities.projectile.ThrownEnderPearl
import org.libreblock.data.entities.entities.projectile.ThrownExperienceBottle
import org.libreblock.data.entities.entities.projectile.ThrownEyeOfEnder
import org.libreblock.data.entities.entities.projectile.ThrownSnowball
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import kotlin.time.Duration

/** Behavior 83: thrown items and the firework rocket, camera-facing item models at the ground display context. */
class ThrownItemRenderer<E : Entity>(renderer: EntitiesRenderer, entity: E, private val config: Config<E>) : EntityRenderer<E>(renderer, entity) {
    val item = ItemFeature(this, null, DisplayPositions.GROUND, many = false).register()

    override fun updateMatrix(delta: Duration) {
        super.updateMatrix(delta)
        item.stack = config.stack(entity)
        val camera = renderer.context.camera.view.view.rotation
        item.transform = MMat4f(matrix).apply {
            transform(this, config.scale, camera.yaw, camera.pitch)
            config.extra(entity, this)
        }
    }

    override fun getCurrentLight(): LightLevel = super.getCurrentLight().let { if (config.fullBright) it.with(block = LightLevel.MAX_LEVEL) else it }

    /** A registration: scale factor, full-bright and the drawn item. */
    class Config<E : Entity>(
        override val identifier: ResourceLocation,
        val scale: Float,
        val fullBright: Boolean,
        val extra: (E, MMat4f) -> Unit = { _, _ -> },
        val stack: (E) -> ItemStack?,
    ) : RegisteredEntityModelFactory<E> {
        override fun create(renderer: EntitiesRenderer, entity: E) = ThrownItemRenderer(renderer, entity, this)
    }

    companion object {
        private fun thrown(identifier: ResourceLocation) = Config<ThrowableItemProjectile>(identifier, 1.0f, false) { it.item }
        private fun fireball(identifier: ResourceLocation, scale: Float) = Config<Fireball>(identifier, scale, true) { it.item }

        val SNOWBALL = thrown(ThrownSnowball.identifier)
        val EGG = thrown(ThrownEgg.identifier)
        val ENDER_PEARL = thrown(ThrownEnderPearl.identifier)
        val EXPERIENCE_BOTTLE = thrown(ThrownExperienceBottle.identifier)
        val SPLASH_POTION = thrown(minecraft("splash_potion"))
        val LINGERING_POTION = thrown(minecraft("lingering_potion"))
        val ICE_BALL = thrown(IceBall.identifier)
        val EYE_OF_ENDER = Config<ThrownEyeOfEnder>(ThrownEyeOfEnder.identifier, 1.0f, true) { it.item }
        val FIREBALL = fireball(LargeFireball.identifier, 3.0f)
        val SMALL_FIREBALL = fireball(SmallFireball.identifier, 0.75f)
        val FIREWORK_ROCKET = Config<FireworkRocketEntity>(FireworkRocketEntity.identifier, 1.0f, false, { entity, matrix -> if (entity.isShotAtAngle) angled(matrix) }) { it.fireworkItem }

        val FACTORIES = listOf(SNOWBALL, EGG, ENDER_PEARL, EXPERIENCE_BOTTLE, SPLASH_POTION, LINGERING_POTION, ICE_BALL, EYE_OF_ENDER, FIREBALL, SMALL_FIREBALL, FIREWORK_ROCKET)

        /** Scale, then the camera orientation: Y by 180 minus the camera yaw, X by minus the camera pitch (degrees). */
        fun transform(matrix: MMat4f, scale: Float, cameraYaw: Float, cameraPitch: Float) {
            matrix.scaleAssign(Vec3f(scale))
            matrix.rotateYAssign(rad(180.0f - cameraYaw))
            matrix.rotateXAssign(rad(-cameraPitch))
        }

        /** A firework rocket shot at an angle: Z by 180, Y by 180 and X by 90 degrees. */
        fun angled(matrix: MMat4f) {
            matrix.rotateZAssign(rad(180.0f))
            matrix.rotateYAssign(rad(180.0f))
            matrix.rotateXAssign(rad(90.0f))
        }
    }
}
