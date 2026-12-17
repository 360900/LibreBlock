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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.Breeze
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.ambient.Bat
import org.libreblock.data.entities.entities.animal.Armadillo
import org.libreblock.data.entities.entities.animal.Cat
import org.libreblock.data.entities.entities.animal.Chicken
import org.libreblock.data.entities.entities.animal.CopperGolem
import org.libreblock.data.entities.entities.animal.Fox
import org.libreblock.data.entities.entities.animal.Frog
import org.libreblock.data.entities.entities.animal.Panda
import org.libreblock.data.entities.entities.animal.Parrot
import org.libreblock.data.entities.entities.animal.Rabbit
import org.libreblock.data.entities.entities.animal.Sheep
import org.libreblock.data.entities.entities.animal.Sniffer
import org.libreblock.data.entities.entities.animal.Wolf
import org.libreblock.data.entities.entities.animal.horse.Camel
import org.libreblock.data.entities.entities.monster.Creaking
import org.libreblock.data.entities.entities.monster.Creeper
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.registries.entities.variants.CatVariant
import org.libreblock.data.registries.entities.variants.FrogVariant
import org.libreblock.data.registries.entities.variants.MobVariant
import org.libreblock.data.registries.entities.variants.WolfVariant
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelRenderer.PartPose
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.createEntity
import org.libreblock.gui.rendering.entities.model.code.EntityShadows
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelDrawFeature
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.feature.FeatureDrawable
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.model.code.ModelEntityRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.living.animal.SnifferAnimation
import org.libreblock.gui.rendering.entities.renderer.living.animal.SnifferRenderer
import org.libreblock.gui.rendering.entities.renderer.living.creature.CreatureAnimation
import org.libreblock.gui.rendering.entities.renderer.living.creature.CreatureMeshes
import org.libreblock.gui.rendering.entities.renderer.living.monster.BreezeRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.CreakingRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.CreeperRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.MonsterAnimation
import org.libreblock.gui.rendering.entities.renderer.living.monster.MonsterKeyframes
import org.libreblock.gui.rendering.entities.renderer.living.monster.RavagerRenderer
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.PetAnimations
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.PetKeyframes
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.PetMeshes
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.WolfRenderer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Regression tests for entity render state wiring and animation defects. */
@Test(groups = ["entity_renderer", "rendering"])
class MobAnimationStateTest {

    private fun LivingModelRenderer<*>.draws(partial: Float): List<ModelDrawFeature.Draw> {
        update(entity.lastTickTime + (partial * 50.0f).toDouble().milliseconds, Duration.ZERO)
        return opaque.draws + translucent.draws
    }

    private fun LivingModelRenderer<*>.draw(partial: Float): ModelDrawFeature.Draw = draws(partial).first()

    private fun ModelEntityRenderer<*>.draw(partial: Float): ModelDrawFeature.Draw {
        update(entity.lastTickTime + (partial * 50.0f).toDouble().milliseconds, Duration.ZERO)
        return (opaque.draws + translucent.draws).first()
    }

    private fun ModelDrawFeature.Draw.part(name: String): PartPose = poses.entries.first { it.key == name || it.key.endsWith(".$name") }.value

    private fun Entity.setData(name: String, value: Any?) {
        var registries: Registries? = session.registries
        while (registries != null) {
            registries.entityDataIndexMap.entries.firstOrNull { name in it.key.names }?.let {
                data[it.value] = value
                return
            }
            registries = registries.parent
        }
        error("Cannot find entity data field $name")
    }

    private fun EntitiesRenderer.registerChickenVariant() {
        session.registries.chickenVariants.add(null, MobVariant(minecraft("temperate"), mapOf("asset_id" to "minecraft:entity/chicken/chicken")))
    }

    private fun EntitiesRenderer.registerWolfVariant() {
        val assets = mapOf("wild" to "minecraft:entity/wolf/wolf", "tame" to "minecraft:entity/wolf/wolf_tame", "angry" to "minecraft:entity/wolf/wolf_angry")
        session.registries.wolfVariants.add(null, WolfVariant(minecraft("pale"), mapOf("assets" to assets, "baby_assets" to assets)))
    }

    private fun EntitiesRenderer.registerCatVariant() {
        session.registries.catVariants.add(null, CatVariant(minecraft("black"), mapOf("asset_id" to "minecraft:entity/cat/black")))
    }

    private fun EntitiesRenderer.registerFrogVariant() {
        session.registries.frogVariants.add(null, FrogVariant(minecraft("temperate"), mapOf("asset_id" to "minecraft:entity/frog/frog_temperate")))
    }

    fun `baby age scale uses the entity attachment scale for state and shadow`() {
        val camel = EntityRendererTestUtil.create().create(Camel) as LivingModelRenderer<Camel>
        camel.entity.data[16] = true
        camel.draw(0.0f)
        assertEquals(camel.state.ageScale, 0.6f, 1.0E-6f)
        assertEquals(EntityShadows.radius(camel.entity), 0.7f * 0.6f, 1.0E-6f)
    }

    fun `rabbit renderer uses the entity hop and idle head tilt trackers`() {
        val hop = EntityRendererTestUtil.create().create(Rabbit) as LivingModelRenderer<Rabbit>
        hop.entity.hop.start(0)
        hop.entity.age = 10
        val expectedHop = ModelPose(PetMeshes.rabbit()).also { PetKeyframes.RABBIT_HOP.apply(it, 0.5f) }
        assertEquals(hop.draw(0.0f).part("body").rotation!!.x, expectedHop["body"].pitch, 1.0E-4f)

        val idle = EntityRendererTestUtil.create().create(Rabbit) as LivingModelRenderer<Rabbit>
        idle.entity.idleHeadTilt.start(0)
        idle.entity.age = 20
        val expectedIdle = ModelPose(PetMeshes.rabbit()).also { PetKeyframes.RABBIT_IDLE.apply(it, 1.0f) }
        assertEquals(idle.draw(0.0f).part("body").rotation!!.x, expectedIdle["body"].pitch, 1.0E-4f)
        val head = idle.draw(0.0f).part("head")
        assertEquals(head.rotation!!.x, expectedIdle["head"].pitch, 1.0E-4f)
    }

    fun `sheep renderer applies the eating head position and angle`() {
        val sheep = EntityRendererTestUtil.create().create(Sheep) as LivingModelRenderer<Sheep>
        sheep.entity.handleEvent(10)
        val head = sheep.draw(0.5f).part("head")
        assertEquals(head.rotation!!.x, (PI / 5.0).toFloat(), 1.0E-5f)
        assertEquals(head.translation!!.y, 0.125f * 9.0f * 1.0f, 1.0E-4f)
    }

    fun `chicken wings use the interpolated entity flap angle`() {
        val renderer = EntityRendererTestUtil.create()
        renderer.registerChickenVariant()
        val chicken = renderer.create(Chicken) as LivingModelRenderer<Chicken>
        chicken.entity.physics.onGround = false
        chicken.entity.flap.tick(chicken.entity, true)
        val draw = chicken.draw(0.5f)
        val angle = (sin(chicken.entity.flap.flapAt(0.5f)) + 1.0f) * chicken.entity.flap.speedAt(0.5f)
        assertEquals(draw.part("right_wing").rotation!!.z, angle, 1.0E-5f)
        assertEquals(draw.part("left_wing").rotation!!.z, -angle, 1.0E-5f)
        assertTrue(angle > 0.5f)
    }

    fun `parrot flying bob and wing roll use the interpolated entity flap angle`() {
        val parrot = EntityRendererTestUtil.create().create(Parrot) as LivingModelRenderer<Parrot>
        parrot.entity.physics.onGround = false
        parrot.entity.flap.tick(parrot.entity, true)
        val draw = parrot.draw(0.5f)
        val angle = (sin(parrot.entity.flap.flapAt(0.5f)) + 1.0f) * parrot.entity.flap.speedAt(0.5f)
        assertEquals(draw.part("head").translation!!.y, angle * 0.3f, 1.0E-4f)
        assertEquals(draw.part("right_wing").rotation!!.z, 0.0873f + angle, 1.0E-4f)
        assertEquals(draw.part("left_wing").rotation!!.z, -0.0873f - angle, 1.0E-4f)
    }

    fun `fox faceplant flag drives the faceplant animation and metadata`() {
        val fox = EntityRendererTestUtil.create().create(Fox) as LivingModelRenderer<Fox>
        fox.entity.setData("FOX_FLAGS", 0x40.toByte())
        assertTrue(fox.entity.isFaceplanted)
        val draw = fox.draw(0.0f)
        val expected = kotlin.math.cos(0.4662f * 0.67f) * 0.1f
        assertEquals(draw.part("right_hind_leg").rotation!!.x, expected, 1.0E-4f)
        assertEquals(draw.part("left_front_leg").rotation!!.x, expected, 1.0E-4f)
    }

    fun `cat renderer uses the sleep offset and entity lie amounts`() {
        val renderer = EntityRendererTestUtil.create()
        renderer.registerCatVariant()
        val cat = renderer.create(Cat) as LivingModelRenderer<Cat>
        cat.entity.setData("CAT_IS_LYING", true)
        val sleeper = renderer.createEntity(RemotePlayerEntity)
        sleeper.forceTeleport(Vec3d(1.0, 1.0, 1.0))
        sleeper.setData("LIVING_ENTITY_BED_POSITION", BlockPosition(1, 1, 1))
        assertTrue(sleeper.isSleeping)
        renderer.session.world.entities.add(null, null, sleeper)
        cat.entity.tick()
        cat.entity.tick()
        assertTrue(cat.entity.lyingOnSleepingPlayer)

        val withPlayer = cat.draw(0.0f).matrix * Vec3f.EMPTY
        renderer.session.world.entities.remove(sleeper)
        cat.entity.tick()
        assertFalse(cat.entity.lyingOnSleepingPlayer)
        val withoutPlayer = cat.draw(0.0f).matrix * Vec3f.EMPTY
        val difference = abs(withPlayer.x - withoutPlayer.x) + abs(withPlayer.y - withoutPlayer.y) + abs(withPlayer.z - withoutPlayer.z)
        assertTrue(difference > 1.0E-3f, "expected a lie-down translation difference, got $difference")
    }

    fun `wolf renderer uses wet tint smooth head roll shake, anger and armor cracks`() {
        val renderer = EntityRendererTestUtil.create()
        renderer.registerWolfVariant()
        val wolf = renderer.create(Wolf) as LivingModelRenderer<Wolf>
        val entity = wolf.entity
        entity.wet = true
        entity.oldShake = 0.3f
        entity.shake = 0.7f
        entity.setData("WOLF_IS_BEGGING", true)
        entity.tick()
        entity.tick()
        assertEquals(entity.oldInterested, 0.4f, 1.0E-5f)
        assertEquals(entity.interested, 0.64f, 1.0E-5f)
        val draw = wolf.draw(0.5f)
        val shade = minOf(0.75f + 0.5f / 2.0f * 0.25f, 1.0f)
        val tint = (shade * 255.0f).toInt()
        assertEquals(draw.tint.red, tint)
        assertEquals(draw.tint.green, tint)
        assertEquals(draw.tint.blue, tint)
        val expectedRoll = (0.4f + 0.5f * (0.64f - 0.4f)) * 0.15f * PI.toFloat() + PetAnimations.Wolf.shakeRoll(0.5f, 0.0f)
        assertEquals(draw.part("real_head").rotation!!.z, expectedRoll, 1.0E-4f)

        entity.setData("WOLF_ANGER_TIME", entity.session.world.time.age + 100L)
        assertTrue(entity.isAngry)
        val variant = entity.variant
        val angry = wolf.draw(0.0f)
        assertEquals(angry.name, WolfRenderer.SKINS[variant]!![2][false].name)

        val item = object : Item(minecraft("wolf_armor")) {}
        entity.equipment[EquipmentSlots.BODY] = ItemStack(item, components = ItemComponents(added = mapOf(
            minecraft("equippable") to mapOf("slot" to "body", "asset_id" to "minecraft:armadillo_scute"),
            minecraft("max_damage") to 64,
            minecraft("damage") to 50,
        )))
        assertTrue(wolf.draws(0.0f).any { it.name == WolfRenderer.CRACK_HIGH.name })
    }

    /** A name tag sits in bucket 0 and the wolf collar in bucket 1: every bucket 0 drawable of a layer runs before the collar, and only buckets with draws are collected. */
    fun `wolf collar draws in order bucket 1 after the bucket 0 name tags`() {
        val renderer = EntityRendererTestUtil.create()
        renderer.registerWolfVariant()
        val wolf = renderer.create(Wolf) as LivingModelRenderer<Wolf>
        wolf.entity.loadOwner(UUID(1, 2))
        wolf.draws(0.0f)
        val collar = WolfRenderer.COLLAR[false].name
        assertEquals(wolf.opaque.buckets.map { it.order }, listOf(0, 1))
        assertEquals(wolf.opaque.draws(1).map { it.name }, listOf(collar))
        assertEquals(wolf.opaque.draws.last().name, collar)
        assertTrue(collar !in wolf.opaque.draws(0).map { it.name })
        assertEquals(wolf.opaque.buckets.map { it.layer }, listOf(EntityLayer.Opaque, EntityLayer.Opaque))
        assertTrue(wolf.translucent.buckets.isEmpty())

        val tag = object : FeatureDrawable {
            override val layer get() = EntityLayer.Translucent
            override val priority get() = BillboardTextFeature.PRIORITY
            override val sort get() = BillboardTextFeature.PRIORITY
            override val distance2 get() = 0.0
            override fun draw() = Unit
        }
        val (base, ring) = wolf.opaque.buckets
        assertEquals(listOf(ring, tag, base).sorted(), listOf(base, tag, ring))

        val drawer = EntityDrawer(renderer)
        wolf.opaque.collect(drawer)
        wolf.translucent.collect(drawer)
        drawer.prepare()
        assertEquals(drawer.size, 2)

        wolf.entity.loadOwner(null)
        wolf.draws(0.0f)
        assertEquals(wolf.opaque.buckets.map { it.order }, listOf(0))
        assertTrue(wolf.opaque.draws(1).isEmpty())
    }

    fun `panda renderer zeroes the roll amount for a baby`() {
        val adult = EntityRendererTestUtil.create().create(Panda) as LivingModelRenderer<Panda>
        adult.entity.setData("PANDA_FLAGS", 0x04.toByte())
        adult.entity.tick()
        adult.entity.tick()
        val adultRoll = adult.entity.oldRollAmount + 0.5f * (adult.entity.rollAmount - adult.entity.oldRollAmount)
        assertTrue(adultRoll > 0.0f)
        val expectedHead = PetAnimations.Panda.lerp(adultRoll, 0.0f, 2.0561945f)
        assertEquals(adult.entity.oldRollAmount, 0.15f, 1.0E-6f)
        assertEquals(adult.entity.rollAmount, 0.3f, 1.0E-6f)
        assertEquals(adult.draw(0.5f).part("head").rotation!!.x, expectedHead, 1.0E-4f)

        val baby = EntityRendererTestUtil.create().create(Panda) as LivingModelRenderer<Panda>
        baby.entity.data[16] = true
        baby.entity.setData("PANDA_FLAGS", 0x04.toByte())
        baby.entity.tick()
        baby.entity.tick()
        assertTrue(baby.entity.rollAmount > 0.0f)
        assertEquals(baby.draw(0.5f).part("head").rotation!!.x, 0.0f, 1.0E-5f)
    }

    fun `camel renderer uses the entity animation trackers and jump cooldown`() {
        val camel = EntityRendererTestUtil.create().create(Camel) as LivingModelRenderer<Camel>
        camel.entity.dashCooldown = 55
        val tilted = camel.draw(0.0f).part("head")
        assertEquals(tilted.rotation!!.x, (PI / 4.0).toFloat(), 1.0E-5f)

        val idle = EntityRendererTestUtil.create().create(Camel) as LivingModelRenderer<Camel>
        idle.entity.idle.start(0)
        idle.entity.age = 40
        assertEquals(idle.draw(0.0f).part("head").rotation!!.x, Math.toRadians(-2.5).toFloat(), 1.0E-4f)
    }

    fun `copper golem renderer uses the entity idle tracker`() {
        val golem = EntityRendererTestUtil.create().create(CopperGolem) as LivingModelRenderer<CopperGolem>
        golem.entity.idle.start(0)
        golem.entity.age = 20
        assertEquals(golem.draw(0.0f).part("body").rotation!!.y, Math.toRadians(35.0).toFloat(), 1.0E-4f)
    }

    fun `sniffer renderer uses the entity sniffing tracker`() {
        val sniffer = EntityRendererTestUtil.create().create(Sniffer) as LivingModelRenderer<Sniffer>
        sniffer.entity.sniffing.start(0)
        sniffer.entity.age = 15
        val draw = sniffer.draw(0.0f)
        val expected = ModelPose(SnifferRenderer.SKIN.adult.mesh).also { SnifferAnimation.LONG_SNIFF.apply(it, 0.75f) }
        assertEquals(draw.part("nose").scale!!.y, expected["nose"].sy, 1.0E-4f)
    }

    fun `frog renderer uses the entity croak tracker`() {
        val renderer = EntityRendererTestUtil.create()
        renderer.registerFrogVariant()
        val frog = renderer.create(Frog) as LivingModelRenderer<Frog>
        frog.entity.croak.start(0)
        frog.entity.age = 12
        val draw = frog.draw(0.0f)
        val expected = ModelPose(CreatureMeshes.frog()).also { CreatureAnimation.FROG_CROAK.apply(it, 0.6f) }
        assertEquals(draw.part("croaking_body").rotation!!.x, expected["croaking_body"].pitch, 1.0E-4f)
        assertEquals(draw.part("croaking_body").scale!!.x, expected["croaking_body"].sx, 1.0E-4f)
    }

    fun `bat renderer uses the entity flight tracker`() {
        val bat = EntityRendererTestUtil.create().create(Bat) as LivingModelRenderer<Bat>
        bat.entity.flying.start(0)
        bat.entity.age = 5
        val draw = bat.draw(0.0f)
        assertEquals(draw.part("body").rotation!!.x, Math.toRadians(52.5).toFloat(), 1.0E-4f)
    }

    fun `armadillo renderer uses the entity peek tracker`() {
        val armadillo = EntityRendererTestUtil.create().create(Armadillo) as LivingModelRenderer<Armadillo>
        armadillo.entity.peek.start(0)
        armadillo.entity.age = 8
        val draw = armadillo.draw(0.0f)
        assertEquals(draw.part("head").rotation!!.x, Math.toRadians(-50.0).toFloat(), 1.0E-4f)
    }

    fun `creeper renderer uses the entity swell`() {
        val creeper = EntityRendererTestUtil.create().create(Creeper) as CreeperRenderer
        creeper.entity.swell = 14
        creeper.entity.oldSwell = 14
        assertEquals(creeper.whiteOverlayProgress, MonsterAnimation.creeperWhite(0.5f), 1.0E-5f)
    }

    fun `breeze renderer uses the entity shoot tracker`() {
        val breeze = EntityRendererTestUtil.create().create(Breeze) as BreezeRenderer
        breeze.entity.shoot.start(0)
        breeze.entity.age = 5
        val draw = breeze.draw(0.0f)
        assertEquals(draw.part("head").rotation!!.x, Math.toRadians(-12.5).toFloat(), 1.0E-4f)
    }

    fun `creaking renderer uses the entity attack tracker`() {
        val creaking = EntityRendererTestUtil.create().create(Creaking) as CreakingRenderer
        creaking.entity.attack.start(0)
        creaking.entity.age = 5
        val draw = creaking.draw(0.0f)
        val expected = ModelPose(CreakingRenderer.BASE.mesh).also { MonsterKeyframes.CREAKING_ATTACK.apply(it, 0.25f) }
        assertEquals(draw.part("upper_body").rotation!!.x, expected["upper_body"].pitch, 1.0E-4f)
        assertNotEquals(draw.part("upper_body").rotation!!.x, 0.0f)
    }

    fun `ravager renderer uses attack stun and roar counters`() {
        val ravagerRenderer = EntityRendererTestUtil.create().create(org.libreblock.data.entities.entities.monster.raid.Ravager) as RavagerRenderer
        val ravager = ravagerRenderer.entity
        ravager.handleEvent(4)
        val attackExpected = ModelPose(RavagerRenderer.MODEL.mesh).also { MonsterAnimation.ravager(it, 0.0f, 0.0f, 0.0f, 0.0f, 9.5f, 0.0f, 0.0f) }
        assertEquals(ravagerRenderer.draw(0.5f).part("mouth").rotation!!.x, attackExpected["mouth"].pitch, 1.0E-4f)

        val stunned = EntityRendererTestUtil.create().create(org.libreblock.data.entities.entities.monster.raid.Ravager) as RavagerRenderer
        stunned.entity.handleEvent(39)
        val stunExpected = ModelPose(RavagerRenderer.MODEL.mesh).also { MonsterAnimation.ravager(it, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 39.5f, 0.0f) }
        assertEquals(stunned.draw(0.5f).part("neck").rotation!!.x, stunExpected["neck"].pitch, 1.0E-4f)
        assertNotEquals(stunned.draw(0.5f).part("neck").rotation!!.x, 0.0f)

        val roaring = EntityRendererTestUtil.create().create(org.libreblock.data.entities.entities.monster.raid.Ravager) as RavagerRenderer
        roaring.entity.handleEvent(39)
        repeat(40) { roaring.entity.tick() }
        assertEquals(roaring.entity.roarTicks, 20)
        repeat(10) { roaring.entity.tick() }
        assertEquals(roaring.entity.roarTicks, 10)
        val roarExpected = ModelPose(RavagerRenderer.MODEL.mesh).also { MonsterAnimation.ravager(it, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.525f) }
        assertEquals(roaring.draw(0.5f).part("mouth").rotation!!.x, roarExpected["mouth"].pitch, 1.0E-4f)
    }
}
