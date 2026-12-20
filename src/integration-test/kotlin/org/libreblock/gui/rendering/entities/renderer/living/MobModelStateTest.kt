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

package org.libreblock.gui.rendering.entities.renderer.living

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.animal.Bee
import org.libreblock.data.entities.entities.animal.IronGolem
import org.libreblock.data.entities.entities.animal.water.Squid
import org.libreblock.data.entities.entities.monster.Allay
import org.libreblock.data.entities.entities.monster.Skeleton
import org.libreblock.data.entities.entities.monster.Warden
import org.libreblock.data.entities.entities.monster.Zombie
import org.libreblock.data.entities.entities.monster.piglin.Piglin
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelDrawFeature
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.MobItems
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.TimeSource

/** rendering/entity-models behaviors 44, 46, 94, 110, 111, 115 and 151 with the client state of entity/mob-client-ticks 22, 23, 26, 27 and 40. */
@Test(groups = ["entity_renderer", "rendering"])
class MobModelStateTest {

    private fun LivingModelRenderer<*>.draw(partial: Float): ModelDrawFeature.Draw {
        TickTimer.GAME.withResidual(partial) { update(TimeSource.Monotonic.markNow(), Duration.ZERO) }
        return (opaque.draws + translucent.draws).first()
    }

    private fun ModelDrawFeature.Draw.rotation(path: String) = poses[path]!!.rotation!!

    fun `squid tentacles and body take the interpolated client simulation`() {
        val squid = EntityRendererTestUtil.create().create(Squid) as LivingModelRenderer<Squid>
        squid.entity::oldTentacleAngle.forceSet(0.4f)
        squid.entity::tentacleAngle.forceSet(0.6f)
        assertEquals(squid.draw(0.5f).rotation("root.tentacle0").x, 0.5f, 1.0E-5f)
        assertEquals(squid.draw(0.0f).rotation("root.tentacle7").x, 0.4f, 1.0E-5f)

        val upright = squid.draw(0.0f).matrix * Vec3f(0.0f, 1.0f, 0.0f) - squid.draw(0.0f).matrix * Vec3f.EMPTY
        assertEquals(abs(upright.y), 1.0f, 1.0E-4f)
        squid.entity::oldBodyPitch.forceSet(-90.0f)
        squid.entity::bodyPitch.forceSet(-90.0f)
        val lying = squid.draw(0.0f).matrix * Vec3f(0.0f, 1.0f, 0.0f) - squid.draw(0.0f).matrix * Vec3f.EMPTY
        assertEquals(lying.y, 0.0f, 1.0E-4f)
    }

    private fun Bee.setRoll(roll: Float) {
        for (name in arrayOf("oldRoll", "roll")) Bee::class.java.getDeclaredField(name).apply { isAccessible = true }.setFloat(this, roll)
    }

    fun `bee bone pitch follows the roll amount`() {
        val bee = EntityRendererTestUtil.create().create(Bee) as LivingModelRenderer<Bee>
        bee.entity.setRoll(0.5f)
        assertEquals(bee.draw(0.0f).rotation("root.bone").x, 1.635066f, 1.0E-5f)
        bee.entity.setRoll(1.0f)
        assertEquals(bee.draw(0.0f).rotation("root.bone").x, 3.0915928f, 1.0E-5f)
    }

    fun `allay arms follow the holding progress`() {
        val allay = EntityRendererTestUtil.create().create(Allay) as LivingModelRenderer<Allay>
        assertEquals(allay.draw(0.0f).rotation("root.allay_root.body.right_arm").x, 0.0f, 1.0E-5f)
        allay.entity::oldHoldTicks.forceSet(5.0f)
        allay.entity::holdTicks.forceSet(2.5f)
        assertEquals(allay.draw(0.0f).rotation("root.allay_root.body.right_arm").x, (-PI / 3.0).toFloat(), 1.0E-5f)
        assertEquals(allay.draw(0.5f).rotation("root.allay_root.body.right_arm").x, (-PI / 3.0 * 0.75).toFloat(), 1.0E-5f)
    }

    private fun LivingModelRenderer<*>.holdSpear() {
        val session = entity.session
        val spear = session.registries.item[minecraft("stick")]!!
        session.tags = session.tags.with(mapOf(MinecraftTagTypes.ITEM to TagList(mapOf(MobItems.SPEARS to Tag(listOf(spear))))))
        entity.equipment[EquipmentSlots.MAIN_HAND] = ItemStack(spear)
    }

    fun `a zombie holding a spear takes the spear arm pose instead of the zombie arms`() {
        val zombie = EntityRendererTestUtil.create().create(Zombie) as LivingModelRenderer<Zombie>
        assertEquals(zombie.draw(0.0f).rotation("root.right_arm").x, (-PI / 2.25).toFloat(), 1.0E-5f)
        zombie.holdSpear()
        val right = zombie.draw(0.0f).rotation("root.right_arm")
        assertEquals(right.x, (-PI / 2.0 + 0.8).toFloat(), 1.0E-5f)
        assertEquals(right.y, -0.1f, 1.0E-5f)
        assertEquals(zombie.draw(0.0f).rotation("root.left_arm").x, 0.0f, 1.0E-5f)
    }

    fun `a zombie stab swing takes the spear arm pose`() {
        val zombie = EntityRendererTestUtil.create().create(Zombie) as LivingModelRenderer<Zombie>
        zombie.entity.startSwing(Hands.MAIN, SwingTypes.STAB, 10)
        val right = zombie.draw(0.0f).rotation("root.right_arm")
        assertEquals(right.x, (-PI / 2.0 + 0.8).toFloat(), 1.0E-5f)
        assertEquals(zombie.draw(0.0f).rotation("root.left_arm").x, 0.0f, 1.0E-5f)
    }

    fun `iron golem arms take the attack and flower counters`() {
        val golem = EntityRendererTestUtil.create().create(IronGolem) as LivingModelRenderer<IronGolem>
        golem.entity.handleEvent(11)
        assertEquals(golem.draw(0.0f).rotation("root.right_arm").x, -0.8f + 0.025f * (-2.5f / 17.5f), 1.0E-5f)
        assertEquals(golem.draw(0.0f).rotation("root.left_arm").x, 0.0f, 1.0E-5f)
        golem.entity.handleEvent(4)
        assertEquals(golem.draw(0.5f).rotation("root.right_arm").x, -0.8f, 1.0E-5f)
        assertEquals(golem.draw(0.5f).rotation("root.left_arm").x, -0.8f, 1.0E-5f)
    }

    fun `warden sonic boom animation runs from event 62`() {
        val warden = EntityRendererTestUtil.create().create(Warden) as LivingModelRenderer<Warden>
        warden.entity.age = 100
        val rest = warden.draw(0.5f).rotation("root.bone.body.right_ribcage").y
        warden.entity.handleEvent(62)
        warden.entity.age = 137
        assertEquals(warden.draw(0.5f).rotation("root.bone.body.right_ribcage").y - rest, (125.0 * PI / 180.0).toFloat(), 1.0E-3f)
    }

    fun `a skeleton holding a spear takes the spear arm pose`() {
        val skeleton = EntityRendererTestUtil.create().create(Skeleton) as LivingModelRenderer<Skeleton>
        assertEquals(skeleton.draw(0.0f).rotation("root.right_arm").x, 0.0f, 1.0E-5f)
        skeleton.holdSpear()
        assertEquals(skeleton.draw(0.0f).rotation("root.right_arm").x, (-PI / 2.0 + 0.8).toFloat(), 1.0E-5f)
    }

    fun `a piglin holding a spear takes the humanoid spear arm pose`() {
        val piglin = EntityRendererTestUtil.create().create(Piglin) as LivingModelRenderer<Piglin>
        piglin.holdSpear()
        val arm = piglin.draw(0.0f).rotation("root.right_arm")
        assertEquals(arm.x, (-PI / 2.0 + 0.8).toFloat(), 1.0E-5f)
        assertEquals(arm.y, -0.1f, 1.0E-5f)
    }
}
