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

package org.libreblock.input.interaction

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.AgeableMob
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.horse.AbstractChestedHorse
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.properties.riding.VehicleEquipment
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.input.interaction.use.UseHandler.Results
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.testGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** other/gaps-5 test vectors, Part 2. */
@Test(groups = ["interaction"])
class MountInteractionsIT {
    private val registries: Registries get() = CreativeTestUtil.vanilla

    private class Draws : Random() {
        val draws = ArrayList<Char>()

        override fun nextDouble(): Double {
            draws += 'd'
            return 0.5
        }

        override fun nextFloat(): Float {
            draws += 'f'
            return 0.5f
        }
    }

    private class Seeds : Random() {
        var draws = 0

        override fun nextLong(): Long = (100L + draws++)
    }

    private class Setup(val session: PlaySession, val player: LocalPlayerEntity, val particles: LevelEventTestUtil.Recorder) {
        val hand get() = player.items.inventory[Hands.MAIN]

        fun interact(mount: Entity, hand: Hands = Hands.MAIN): Results {
            val target = EntityTarget(mount.physics.position, 2.0, Directions.SOUTH, mount)
            return session.camera.interactions.use.interact(target, hand, player.items.inventory[hand])
        }

        fun sneak(sneak: Boolean = true) {
            player.input = PlayerMovementInput(sneak = sneak)
        }

        fun seeds() = Seeds().also { session.world::soundSeeds.forceSet(it) }
    }

    private fun setup(gamemode: Gamemodes = Gamemodes.SURVIVAL): Setup {
        val session = createSession(1)
        session.registries.parent = registries
        val particles = LevelEventTestUtil.setup(session).first
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(0.5, 64.0, 2.5))
        session.camera.interactions.init()
        player.testGamemode(gamemode)
        fun <T : RegistryItem> tags(registry: (String) -> T?, vararg tags: Pair<String, List<String>>) = TagList(tags.associate { (tag, values) -> minecraft(tag) to Tag(values.map { registry(it)!! }.toSet()) })
        session.tags = TagManager(
            mapOf(
                MinecraftTagTypes.ITEM to tags(
                    { registries.item[minecraft(it)] },
                    "horse_food" to listOf("wheat", "sugar", "hay_block", "apple", "carrot", "golden_carrot", "golden_apple", "enchanted_golden_apple", "bread"),
                    "zombie_horse_food" to listOf("red_mushroom"), "llama_food" to listOf("wheat", "hay_block"), "camel_food" to listOf("cactus"), "camel_husk_food" to listOf("rabbit_foot"),
                    "pig_food" to listOf("carrot", "potato", "beetroot"), "strider_food" to listOf("warped_fungus"), "happy_ghast_food" to listOf("snowball"),
                    "nautilus_food" to listOf("cod", "pufferfish_bucket"), "nautilus_taming_items" to listOf("pufferfish"), "nautilus_bucket_food" to listOf("pufferfish_bucket"),
                ),
                MinecraftTagTypes.ENTITY_TYPE to tags(
                    { registries.entityType[minecraft(it)] },
                    "can_equip_saddle" to listOf("horse", "skeleton_horse", "zombie_horse", "donkey", "mule", "pig", "strider", "camel", "camel_husk", "nautilus", "zombie_nautilus"),
                    "can_wear_horse_armor" to listOf("horse", "zombie_horse"), "can_wear_nautilus_armor" to listOf("nautilus", "zombie_nautilus"), "can_equip_harness" to listOf("happy_ghast"),
                    "cannot_be_age_locked" to listOf("strider"),
                ),
            ).unsafeCast(),
        )
        return Setup(session, player, particles)
    }

    private fun stack(name: String, count: Int = 1, components: Map<String, Any?> = emptyMap()) = ItemStack(registries.item[minecraft(name)]!!, count, components = ItemComponents(components.mapKeys { minecraft(it.key) }))

    private fun Setup.hold(name: String?, count: Int = 1, hand: Hands = Hands.MAIN, components: Map<String, Any?> = emptyMap()) {
        player.items.inventory[hand] = name?.let { stack(it, count, components) }
    }

    private fun <T : Entity> Setup.spawn(name: String, id: Int = 10, position: Vec3d = Vec3d(0.5, 64.0, 0.5)): T {
        val entity = registries.entityType[minecraft(name)]!!.build(session, position, EntityRotation.EMPTY, EntityData(session), UUID.randomUUID())!!
        entity.init()
        session.world.entities.add(id, null, entity)
        entity._id = id
        return entity.unsafeCast()
    }

    private fun Entity.set(name: String, value: Any?) {
        var registries: Registries? = session.registries
        while (registries != null) {
            registries.entityDataIndexMap.entries.firstOrNull { name in it.key.names }?.let { return data.set(it.value, value) }
            registries = registries.parent
        }
        throw NoSuchElementException(name)
    }

    private fun LivingEntity.health(health: Float, max: Double) {
        attributes.getOrCreate(MinecraftAttributes.MAX_HEALTH, max)
        assertEquals(attributes[MinecraftAttributes.MAX_HEALTH], max)
        set("LIVING_ENTITY_HEALTH", health)
    }

    private fun AbstractHorse.tame() = set("ABSTRACT_HORSE_FLAGS", 0x02.toByte())
    private fun AgeableMob.baby() = set("AGEABLE_IS_BABY", true)
    private fun Entity.draws() = Draws().also { random = it }.draws

    private fun Setup.horse(name: String = "horse", health: Float = 20.0f, tame: Boolean = true): AbstractHorse {
        val horse: AbstractHorse = spawn(name)
        horse.health(health, 20.0)
        if (tame) horse.tame()
        return horse
    }

    fun `golden apples heal a hurt horse`() {
        val setup = setup()
        val horse = setup.horse(health = 10.0f)
        val draws = horse.draws()
        setup.hold("golden_apple", 3)
        assertEquals(setup.interact(horse), Results.SUCCESS_NO_SWING)
        assertEquals(horse.health, 20.0)
        assertEquals(setup.hand!!.count, 2)
        assertEquals(draws, listOf('f', 'f'))
        assertEquals(setup.particles.spawns.size, 0)

        draws.clear()
        assertEquals(setup.interact(horse), Results.SUCCESS_NO_SWING)
        assertEquals(horse.health, 20.0)
        assertEquals(setup.hand!!.count, 2)
        assertEquals(draws.size, 0)
    }

    fun `wheat heals to the maximum`() {
        val setup = setup()
        val horse = setup.horse(health = 19.5f)
        setup.hold("wheat", 2)
        assertEquals(setup.interact(horse), Results.SUCCESS_NO_SWING)
        assertEquals(horse.health, 20.0)
        assertEquals(setup.hand!!.count, 1)
    }

    fun `a silent horse draws no pitch and creative keeps the count`() {
        val setup = setup(Gamemodes.CREATIVE)
        val horse = setup.horse(health = 10.0f)
        horse.set("ENTITY_SILENT", true)
        val draws = horse.draws()
        setup.hold("sugar", 2)
        assertEquals(setup.interact(horse), Results.SUCCESS_NO_SWING)
        assertEquals(horse.health, 11.0)
        assertEquals(setup.hand!!.count, 2)
        assertEquals(draws.size, 0)
    }

    fun `food without a row heals nothing`() {
        val setup = setup()
        val horse = setup.horse(health = 10.0f)
        setup.hold("bread", 2)
        assertEquals(setup.interact(horse), Results.SUCCESS_NO_SWING)
        assertEquals(horse.health, 10.0)
        assertEquals(setup.hand!!.count, 2)
    }

    fun `a full health baby horse only shows a particle`() {
        val setup = setup()
        val horse = setup.horse()
        horse.baby()
        val draws = horse.draws()
        setup.hold("sugar", 3)
        assertEquals(setup.interact(horse), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 3)
        val particle = setup.particles.spawns.single()
        assertEquals(particle.type, minecraft("happy_villager"))
        assertEquals(particle.velocity, Vec3d.EMPTY)
        assertEquals(particle.position.x, 0.5)
        assertEquals(particle.position.y, 64.0 + horse.dimensions.y * 0.5 + 0.5, 1.0E-6)
        assertEquals(draws, listOf('d', 'd', 'd'))

        horse.ageLocked = true
        assertEquals(setup.interact(horse), Results.SUCCESS_NO_SWING)
        assertEquals(setup.particles.spawns.size, 1)
        horse.ageLocked = false
        setup.hold("red_mushroom")
        val zombie: AbstractHorse = setup.spawn("zombie_horse", 11)
        zombie.health(20.0f, 20.0)
        zombie.baby()
        assertEquals(setup.interact(zombie), Results.SUCCESS_NO_SWING)
        assertEquals(setup.particles.spawns.size, 1)
    }

    fun `a baby horse with a golden dandelion in a hand takes the baby step`() {
        val setup = setup()
        val horse = setup.horse(health = 10.0f)
        horse.baby()
        setup.hold("golden_dandelion", hand = Hands.OFF)
        setup.hold("sugar", 3)
        assertEquals(setup.interact(horse), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 2)
        assertEquals(horse.health, 10.0)
        assertEquals(setup.particles.spawns.size, 0)

        horse.ageLocked = true
        assertEquals(setup.interact(horse), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 2)
    }

    fun `golden dandelion toggles the age lock`() {
        val setup = setup()
        val horse = setup.horse()
        horse.baby()
        val draws = horse.draws()
        setup.hold("golden_dandelion", 3)
        assertEquals(setup.interact(horse), Results.SUCCESS)
        assertTrue(horse.ageLocked)
        assertEquals(horse.dandelionCooldown, 40)
        assertEquals(setup.hand!!.count, 2)
        assertEquals(draws.size, 0)
        assertEquals(setup.interact(horse), Results.PASS)
        assertEquals(setup.hand!!.count, 2)
        repeat(39) { horse.tick() }
        assertEquals(horse.dandelionCooldown, 1)
        horse.tick()
        horse.tick()
        assertEquals(horse.dandelionCooldown, 0)
        assertEquals(setup.interact(horse), Results.SUCCESS)
        assertFalse(horse.ageLocked)

        val strider: AgeableMob = setup.spawn("strider", 11)
        strider.baby()
        assertEquals(setup.interact(strider), Results.PASS)
        assertFalse(strider.ageLocked)
        val adult = setup.horse("mule")
        assertEquals(setup.interact(adult), Results.SUCCESS)
        assertFalse(adult.ageLocked)
    }

    fun `an untamed horse takes any item`() {
        val setup = setup()
        val horse = setup.horse(tame = false)
        horse.data[AbstractHorse.FLAGS_DATA] = 0x30.toByte()
        horse.standCounter = 12
        setup.hold("stick", 2)
        assertEquals(setup.interact(horse), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 2)
        assertTrue(horse.isRearing)
        assertEquals(horse.standCounter, 12)
        setup.hold("saddle")
        assertEquals(setup.interact(horse), Results.SUCCESS)
        assertNull(horse.equipment[EquipmentSlots.SADDLE])
    }

    fun `a chest on a tame donkey`() {
        val setup = setup()
        val donkey: AbstractChestedHorse = setup.horse("donkey").unsafeCast()
        val draws = donkey.draws()
        setup.hold("chest", 2)
        assertEquals(setup.interact(donkey), Results.SUCCESS)
        assertTrue(donkey.hasChest)
        assertEquals(setup.hand!!.count, 1)
        assertEquals(draws, listOf('f', 'f'))
        assertEquals(setup.interact(donkey), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 1)
        assertEquals(draws, listOf('f', 'f'))
    }

    fun `horse armor on a tame horse`() {
        for (gamemode in listOf(Gamemodes.SURVIVAL, Gamemodes.CREATIVE)) {
            val setup = setup(gamemode)
            val horse = setup.horse()
            horse.data[AbstractHorse.FLAGS_DATA] = 0x32.toByte()
            setup.hold("iron_horse_armor")
            assertTrue(VehicleEquipment.wearable(horse, setup.hand!!, EquipmentSlots.BODY))
            assertEquals(setup.interact(horse), Results.SUCCESS)
            assertEquals(horse.equipment[EquipmentSlots.BODY]!!.item.identifier, minecraft("iron_horse_armor"))
            assertEquals(horse.equipment[EquipmentSlots.BODY]!!.count, 1)
            assertEquals(setup.hand?.count, if (gamemode == Gamemodes.CREATIVE) 1 else null)
            assertTrue(horse.isRearing)

            setup.hold("iron_horse_armor")
            assertEquals(setup.interact(horse), Results.SUCCESS)
            assertEquals(setup.hand!!.count, 1)
            assertFalse(horse.isRearing)
            assertFalse(horse.isEating)
        }
    }

    fun `a saddle on a tame llama reaches the riding step`() {
        val setup = setup()
        val llama = setup.horse("llama")
        llama.data[AbstractHorse.FLAGS_DATA] = 0x32.toByte()
        setup.hold("saddle")
        assertFalse(VehicleEquipment.wearable(llama, setup.hand!!, EquipmentSlots.SADDLE))
        assertFalse(VehicleEquipment.wearable(llama, setup.hand!!, EquipmentSlots.BODY))
        assertEquals(setup.interact(llama), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 1)
        assertNull(llama.equipment[EquipmentSlots.SADDLE])
        assertFalse(llama.isRearing)
        setup.hold("white_carpet")
        assertEquals(setup.interact(llama), Results.SUCCESS)
        assertEquals(llama.equipment[EquipmentSlots.BODY]!!.item.identifier, minecraft("white_carpet"))
        assertNull(setup.hand)
    }

    fun `a saddle on a tame horse is equipped by the server`() {
        val setup = setup()
        val horse = setup.horse()
        horse.data[AbstractHorse.FLAGS_DATA] = 0x32.toByte()
        setup.hold("saddle")
        assertEquals(setup.interact(horse), Results.SUCCESS)
        assertNull(horse.equipment[EquipmentSlots.SADDLE])
        assertEquals(setup.hand!!.count, 1)
        assertTrue(horse.isRearing)
        setup.sneak()
        assertEquals(setup.interact(horse), Results.SUCCESS)
        assertTrue(horse.isRearing)
    }

    fun `skeleton horses`() {
        val setup = setup()
        val skeleton = setup.horse("skeleton_horse", health = 10.0f, tame = false)
        setup.hold("wheat", 2)
        assertEquals(setup.interact(skeleton), Results.PASS)
        skeleton.tame()
        skeleton.data[AbstractHorse.FLAGS_DATA] = 0x32.toByte()
        assertEquals(setup.interact(skeleton), Results.SUCCESS)
        assertEquals(skeleton.health, 10.0)
        assertEquals(setup.hand!!.count, 2)
        assertFalse(skeleton.isRearing)
        skeleton.baby()
        assertEquals(setup.interact(skeleton), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 2)
    }

    fun pigs() {
        val setup = setup()
        val pig: AgeableMob = setup.spawn("pig")
        setup.hold("saddle")
        assertEquals(setup.interact(pig), Results.SUCCESS)
        assertNull(pig.equipment[EquipmentSlots.SADDLE])
        assertEquals(setup.hand!!.count, 1)

        setup.hold("carrot", 5)
        assertEquals(setup.interact(pig), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 5)
        setup.hold("stick")
        assertEquals(setup.interact(pig), Results.PASS)

        pig.equipment[EquipmentSlots.SADDLE] = stack("saddle")
        assertEquals(setup.interact(pig), Results.SUCCESS)
        setup.hold(null)
        assertEquals(setup.interact(pig), Results.SUCCESS)
        setup.sneak()
        assertEquals(setup.interact(pig), Results.PASS)
        setup.sneak(false)

        val baby: AgeableMob = setup.spawn("pig", 11)
        baby.baby()
        val draws = baby.draws()
        setup.hold("carrot", 5)
        assertEquals(setup.interact(baby), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 4)
        assertEquals(draws.size, 0)
        setup.hold("saddle")
        assertEquals(setup.interact(baby), Results.PASS)
    }

    fun `a pig sound variant with an eat sound draws its pitch`() {
        val setup = setup()
        setup.session.registries.syncedData[minecraft("pig_sound_variant")] = mapOf(minecraft("classic") to mapOf("adult_sounds" to emptyMap<String, Any>(), "baby_sounds" to mapOf("eat_sound" to "minecraft:entity.baby_pig.eat")))
        val baby: AgeableMob = setup.spawn("pig")
        baby.baby()
        val draws = baby.draws()
        setup.hold("carrot", 5)
        val seeds = setup.seeds()
        assertEquals(setup.interact(baby), Results.SUCCESS)
        assertEquals(draws, listOf('f', 'f'))
        assertEquals(seeds.draws, 1)
        val silent: AgeableMob = setup.spawn("pig", 11)
        silent.baby()
        silent.set("ENTITY_SILENT", true)
        val silentDraws = silent.draws()
        assertEquals(setup.interact(silent), Results.SUCCESS)
        assertEquals(silentDraws, listOf('f', 'f'))
        assertEquals(seeds.draws, 1)
    }

    fun striders() {
        val setup = setup()
        val strider: AgeableMob = setup.spawn("strider")
        strider.baby()
        val draws = strider.draws()
        setup.hold("warped_fungus", 2)
        assertEquals(setup.interact(strider), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 1)
        assertEquals(draws, listOf('f', 'f'))
        strider.set("AGEABLE_IS_BABY", false)
        assertEquals(setup.interact(strider), Results.SUCCESS_NO_SWING)
        assertEquals(draws.size, 4)
        assertEquals(setup.hand!!.count, 1)
    }

    fun camels() {
        val setup = setup()
        val camel = setup.horse("camel")
        val draws = camel.draws()
        setup.hold("cactus", 3)
        assertEquals(setup.interact(camel), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 3)
        assertEquals(draws.size, 0)

        camel.health(15.0f, 20.0)
        assertEquals(setup.interact(camel), Results.SUCCESS_NO_SWING)
        assertEquals(camel.health, 17.0)
        assertEquals(setup.hand!!.count, 2)
        assertEquals(draws, listOf('f', 'f'))

        camel.set("LIVING_ENTITY_HEALTH", 20.0f)
        camel.baby()
        draws.clear()
        assertEquals(setup.interact(camel), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 1)
        assertEquals(draws, listOf('d', 'd', 'd', 'f', 'f'))
        assertEquals(setup.particles.spawns.size, 1)

        setup.hold("stick")
        assertEquals(setup.interact(camel), Results.PASS)
        setup.hold("golden_dandelion")
        assertEquals(setup.interact(camel), Results.SUCCESS)
        assertTrue(camel.ageLocked)

        camel.set("AGEABLE_IS_BABY", false)
        camel.data[AbstractHorse.FLAGS_DATA] = 0x30.toByte()
        setup.hold("stick")
        assertEquals(setup.interact(camel), Results.SUCCESS_NO_SWING)
        assertFalse(camel.isRearing)
        setup.sneak()
        assertEquals(setup.interact(camel), Results.SUCCESS)
    }

    fun `shears take the saddle off a pig`() {
        val setup = setup()
        val pig: AgeableMob = setup.spawn("pig")
        pig.equipment[EquipmentSlots.SADDLE] = stack("saddle")
        setup.hold("shears")
        setup.sneak()
        assertEquals(setup.interact(pig), Results.PASS)
        assertEquals(pig.equipment[EquipmentSlots.SADDLE]!!.item.identifier, minecraft("saddle"))
        setup.sneak(false)
        assertEquals(setup.interact(pig), Results.SUCCESS)
        assertNull(pig.equipment[EquipmentSlots.SADDLE])
        assertEquals(setup.hand!!.count, 1)
    }

    fun `shears cut the leashes held by the mount`() {
        val setup = setup()
        val horse = setup.horse()
        val near: Entity = setup.spawn("pig", 11, Vec3d(10.5, 64.0, 0.5))
        val far: Entity = setup.spawn("pig", 12, Vec3d(40.5, 64.0, 0.5))
        near.attachment.link(10)
        far.attachment.link(10)
        horse.equipment[EquipmentSlots.SADDLE] = stack("saddle")
        setup.hold("shears")
        assertEquals(setup.interact(horse), Results.SUCCESS)
        assertNull(near.attachment.leashHolder)
        assertEquals(far.attachment.leashHolder, horse)
        assertEquals(horse.equipment[EquipmentSlots.SADDLE]!!.item.identifier, minecraft("saddle"))

        horse.attachment.link(11)
        assertEquals(setup.interact(horse), Results.SUCCESS)
        assertNull(horse.attachment.leashHolder)
        assertEquals(horse.equipment[EquipmentSlots.SADDLE]!!.item.identifier, minecraft("saddle"))
    }

    fun `leads and leashed mounts`() {
        val setup = setup()
        val horse = setup.horse(tame = false)
        setup.hold("lead", 3)
        assertEquals(setup.interact(horse), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 3)
        horse.attachment.attached = setup.player
        horse.data[AbstractHorse.FLAGS_DATA] = 0x30.toByte()
        assertEquals(setup.interact(horse), Results.SUCCESS)
        assertTrue(horse.isRearing)
    }

    fun `generic steps`() {
        val setup = setup()
        val horse = setup.horse(health = 10.0f)
        setup.hold("pig_spawn_egg")
        assertEquals(setup.interact(horse), Results.SUCCESS_NO_SWING)
        setup.hold("name_tag")
        horse.data[AbstractHorse.FLAGS_DATA] = 0x32.toByte()
        assertEquals(setup.interact(horse), Results.SUCCESS)
        assertFalse(horse.isRearing)
        horse.data[AbstractHorse.FLAGS_DATA] = 0x32.toByte()
        setup.hold("name_tag", components = mapOf("custom_name" to "name"))
        assertEquals(setup.interact(horse), Results.SUCCESS)
        assertTrue(horse.isRearing)
        horse.set("LIVING_ENTITY_HEALTH", 0.0f)
        setup.hold("golden_apple")
        assertEquals(setup.interact(horse), Results.PASS)
        assertEquals(setup.hand!!.count, 1)
    }

    fun nautiluses() {
        val setup = setup()
        val nautilus: AgeableMob = setup.spawn("nautilus")
        nautilus.set("TAMABLE_ENTITY_FLAGS", 0x04.toByte())
        nautilus.health(5.0f, 15.0)
        val draws = nautilus.draws()
        setup.hold("cod", 3, components = mapOf("food" to mapOf("nutrition" to 2, "saturation" to 0.4f)))
        assertEquals(setup.interact(nautilus), Results.SUCCESS)
        assertEquals(nautilus.health, 9.0)
        assertEquals(setup.hand!!.count, 2)
        assertEquals(draws, listOf('f', 'f'))

        nautilus.set("LIVING_ENTITY_HEALTH", 15.0f)
        assertEquals(setup.interact(nautilus), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 2)
        setup.hold("stick")
        assertEquals(setup.interact(nautilus), Results.SUCCESS)
        setup.sneak()
        assertEquals(setup.interact(nautilus), Results.SUCCESS)
        setup.sneak(false)

        nautilus.set("LIVING_ENTITY_HEALTH", 14.5f)
        setup.hold("pufferfish_bucket")
        assertEquals(setup.interact(nautilus), Results.SUCCESS)
        assertEquals(nautilus.health, 15.0)
        assertEquals(setup.hand!!.item.identifier, minecraft("water_bucket"))

        nautilus.set("TAMABLE_ENTITY_FLAGS", 0x00.toByte())
        setup.hold("pufferfish", 2)
        assertEquals(setup.interact(nautilus), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 2)
        setup.hold("cod", 2)
        assertEquals(setup.interact(nautilus), Results.PASS)
        setup.hold("saddle")
        assertEquals(setup.interact(nautilus), Results.PASS)
        nautilus.set("TAMABLE_ENTITY_FLAGS", 0x04.toByte())
        assertEquals(setup.interact(nautilus), Results.SUCCESS)
    }

    fun `happy ghasts`() {
        val setup = setup()
        val ghast: AgeableMob = setup.spawn("happy_ghast")
        setup.hold("white_harness")
        assertEquals(setup.interact(ghast), Results.SUCCESS)
        assertNull(ghast.equipment[EquipmentSlots.BODY])
        setup.hold("snowball", 2)
        assertEquals(setup.interact(ghast), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 2)
        setup.hold(null)
        assertEquals(setup.interact(ghast), Results.PASS)
        ghast.equipment[EquipmentSlots.BODY] = stack("white_harness")
        assertEquals(setup.interact(ghast), Results.SUCCESS)
        setup.sneak()
        assertEquals(setup.interact(ghast), Results.PASS)
        setup.sneak(false)
        ghast.baby()
        setup.hold("snowball", 2)
        assertEquals(setup.interact(ghast), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 1)
    }

    fun `mount muted sounds draw their seeds`() {
        run {
            val setup = setup()
            val horse = setup.horse(health = 10.0f)
            val seeds = setup.seeds()
            setup.hold("golden_apple")
            assertEquals(setup.interact(horse), Results.SUCCESS_NO_SWING)
            assertEquals(seeds.draws, 1)
        }
        run {
            val setup = setup()
            val horse = setup.horse(health = 10.0f)
            horse.set("ENTITY_SILENT", true)
            val seeds = setup.seeds()
            setup.hold("sugar")
            assertEquals(setup.interact(horse), Results.SUCCESS_NO_SWING)
            assertEquals(seeds.draws, 0)
        }
        run {
            val setup = setup()
            val donkey: AbstractChestedHorse = setup.horse("donkey").unsafeCast()
            val seeds = setup.seeds()
            setup.hold("chest")
            assertEquals(setup.interact(donkey), Results.SUCCESS)
            assertEquals(seeds.draws, 1)
        }
        run {
            val setup = setup()
            val camel = setup.horse("camel")
            camel.health(15.0f, 20.0)
            val seeds = setup.seeds()
            setup.hold("cactus")
            assertEquals(setup.interact(camel), Results.SUCCESS_NO_SWING)
            assertEquals(seeds.draws, 1)
        }
        run {
            val setup = setup()
            val strider: AgeableMob = setup.spawn("strider")
            strider.baby()
            val seeds = setup.seeds()
            setup.hold("warped_fungus")
            assertEquals(setup.interact(strider), Results.SUCCESS)
            assertEquals(seeds.draws, 1)
        }
        run {
            val setup = setup()
            val nautilus: AgeableMob = setup.spawn("nautilus")
            nautilus.set("TAMABLE_ENTITY_FLAGS", 0x04.toByte())
            nautilus.health(5.0f, 15.0)
            val seeds = setup.seeds()
            setup.hold("cod")
            assertEquals(setup.interact(nautilus), Results.SUCCESS)
            assertEquals(seeds.draws, 1)
        }
        run {
            val setup = setup()
            val nautilus: AgeableMob = setup.spawn("nautilus")
            nautilus.baby()
            val seeds = setup.seeds()
            setup.hold("cod")
            assertEquals(setup.interact(nautilus), Results.SUCCESS)
            assertEquals(seeds.draws, 1)
        }
        run {
            val setup = setup()
            setup.session.registries.syncedData[minecraft("pig_sound_variant")] = mapOf(
                minecraft("classic") to mapOf("adult_sounds" to emptyMap<String, Any>(), "baby_sounds" to mapOf("eat_sound" to "minecraft:entity.baby_pig.eat")),
            )
            val pig: AgeableMob = setup.spawn("pig")
            pig.baby()
            val seeds = setup.seeds()
            setup.hold("carrot")
            assertEquals(setup.interact(pig), Results.SUCCESS)
            assertEquals(seeds.draws, 1)
        }
        run {
            val setup = setup()
            val horse = setup.horse()
            horse.baby()
            val seeds = setup.seeds()
            setup.hold("golden_dandelion")
            assertEquals(setup.interact(horse), Results.SUCCESS)
            assertEquals(seeds.draws, 1)
        }
        run {
            val setup = setup()
            val pig: AgeableMob = setup.spawn("pig")
            pig.equipment[EquipmentSlots.SADDLE] = stack("saddle")
            val seeds = setup.seeds()
            setup.hold("shears")
            assertEquals(setup.interact(pig), Results.SUCCESS)
            assertEquals(seeds.draws, 1)
        }
    }

    fun `slot table`() {
        val setup = setup()
        val saddle = stack("saddle")
        fun saddle(name: String, id: Int, prepare: (AgeableMob) -> Unit = {}) = setup.spawn<AgeableMob>(name, id).also(prepare).let { VehicleEquipment.wearable(it, saddle, EquipmentSlots.SADDLE) }
        assertTrue(saddle("horse", 20))
        assertTrue(saddle("skeleton_horse", 21) { it.baby() })
        assertFalse(saddle("donkey", 22))
        assertTrue(saddle("mule", 23) { (it as AbstractHorse).tame() })
        assertFalse(saddle("mule", 24) { (it as AbstractHorse).tame(); it.baby() })
        assertTrue(saddle("camel", 25))
        assertFalse(saddle("camel", 26) { it.baby() })
        assertTrue(saddle("camel_husk", 27) { it.baby() })
        assertFalse(saddle("camel_husk", 28) { it.set("LIVING_ENTITY_HEALTH", 0.0f) })
        assertTrue(saddle("pig", 29))
        assertFalse(saddle("strider", 30) { it.baby() })
        assertFalse(saddle("nautilus", 31))
        assertTrue(saddle("zombie_nautilus", 32) { it.set("TAMABLE_ENTITY_FLAGS", 0x04.toByte()) })
        assertFalse(saddle("llama", 33))
        assertFalse(saddle("happy_ghast", 34))
        val harness = stack("white_harness")
        assertTrue(VehicleEquipment.wearable(setup.spawn("happy_ghast", 35), harness, EquipmentSlots.BODY))
        assertFalse(VehicleEquipment.wearable(setup.spawn<AgeableMob>("happy_ghast", 36).also { it.baby() }, harness, EquipmentSlots.BODY))
        assertFalse(VehicleEquipment.wearable(setup.spawn("donkey", 37), stack("iron_horse_armor"), EquipmentSlots.BODY))
        assertTrue(VehicleEquipment.wearable(setup.spawn("zombie_horse", 38), stack("iron_horse_armor"), EquipmentSlots.BODY))
    }
}
