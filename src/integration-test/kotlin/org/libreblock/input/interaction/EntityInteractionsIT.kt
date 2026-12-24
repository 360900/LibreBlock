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
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.AgeableMob
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.Mooshroom
import org.libreblock.data.entities.entities.animal.Panda
import org.libreblock.data.entities.entities.animal.Sheep
import org.libreblock.data.entities.entities.animal.Wolf
import org.libreblock.data.entities.entities.animal.water.Dolphin
import org.libreblock.data.entities.entities.animal.water.Tadpole
import org.libreblock.data.entities.entities.monster.Allay
import org.libreblock.data.entities.entities.monster.SulfurCube
import org.libreblock.data.entities.entities.npc.villager.Villager
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.properties.riding.VehicleEquipment
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.vehicle.FurnaceMinecart
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.audio.EntityFollowingSound
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.input.interaction.InteractionSpecUtil.packets
import org.libreblock.input.interaction.use.EntityInteractions
import org.libreblock.input.interaction.use.UseHandler.Results
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.play.entity.interact.EntityInteractPositionC2SP
import org.libreblock.protocol.packets.c2s.play.item.UseItemC2SP
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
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
import kotlin.math.sqrt

/** entity/interaction-results test vectors. */
@Test(groups = ["interaction"])
class EntityInteractionsIT {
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
        val values = ArrayList<Long>()

        override fun nextLong(): Long = (100L + values.size).also { values += it }
    }

    private class Setup(val session: PlaySession, val player: LocalPlayerEntity, val particles: LevelEventTestUtil.Recorder, val audio: LevelEventTestUtil.Audio) {
        val hand get() = player.items.inventory[Hands.MAIN]
        val inventory get() = player.items.inventory

        fun interact(entity: Entity, hand: Hands = Hands.MAIN): Results {
            val target = EntityTarget(entity.physics.position, 2.0, Directions.SOUTH, entity)
            return session.camera.interactions.use.interact(target, hand, player.items.inventory[hand])
        }

        fun sneak(sneak: Boolean = true) {
            player.input = PlayerMovementInput(sneak = sneak)
        }

        fun levelDraws() = Draws().also { LevelEventTestUtil.setRandom(session, it) }.draws
        fun seeds() = Seeds().also { session.world::soundSeeds.forceSet(it) }

        fun count(name: String) = (0 until 46).sumOf { slot -> inventory.items[slot]?.takeIf { it.item.identifier == minecraft(name) }?.count ?: 0 }
    }

    private fun setup(gamemode: Gamemodes = Gamemodes.SURVIVAL): Setup {
        val session = createSession(1)
        session.registries.parent = registries
        val (particles, audio) = LevelEventTestUtil.setup(session)
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(0.5, 64.0, 2.5))
        session.camera.interactions.init()
        player.testGamemode(gamemode)
        session.tags = tags()
        return Setup(session, player, particles, audio)
    }

    /** The fixture tags, with [cannotBeAgeLocked] as the entity types that refuse the golden dandelion. */
    private fun tags(cannotBeAgeLocked: List<String> = listOf("zombie_horse", "skeleton_horse", "villager")): TagManager {
        fun <T : RegistryItem> tags(registry: (String) -> T?, vararg tags: Pair<String, List<String>>) = TagList(tags.associate { (tag, values) -> minecraft(tag) to Tag(values.map { registry(it)!! }.toSet()) })
        val dyes = listOf("white_dye", "red_dye", "blue_dye")
        return TagManager(
            mapOf(
                MinecraftTagTypes.ITEM to tags(
                    { registries.item[minecraft(it)] },
                    "furnace_minecart_fuel" to listOf("coal", "charcoal"), "cow_food" to listOf("wheat"), "sheep_food" to listOf("wheat"), "goat_food" to listOf("wheat"),
                    "frog_food" to listOf("slime_ball"), "fox_food" to listOf("sweet_berries"), "sulfur_cube_food" to listOf("slime_ball"), "cat_food" to listOf("cod", "salmon"), "ocelot_food" to listOf("cod", "salmon"),
                    "parrot_poisonous_food" to listOf("cookie"), "parrot_food" to listOf("wheat_seeds"), "chicken_food" to listOf("wheat_seeds"), "duplicates_allays" to listOf("amethyst_shard"),
                    "creeper_igniters" to listOf("flint_and_steel", "fire_charge"), "shearable_from_copper_golem" to listOf("poppy"),
                    "sheep_wool_dyes" to dyes, "wolf_collar_dyes" to dyes, "cat_collar_dyes" to dyes, "wolf_food" to listOf("beef"), "repairs_wolf_armor" to listOf("armadillo_scute"),
                    "sniffer_food" to listOf("torchflower_seeds"), "axolotl_food" to listOf("tropical_fish_bucket"), "sulfur_cube_swallowable" to listOf("blue_ice", "magma_block"),
                    "fishes" to listOf("cod", "salmon"), "bee_food" to listOf("wither_rose", "poppy", "open_eyeblossom"), "armadillo_food" to listOf("spider_eye"), "panda_food" to listOf("bamboo"),
                    "piglin_loved" to listOf("gold_ingot"),
                ),
                MinecraftTagTypes.ENTITY_TYPE to tags({ registries.entityType[minecraft(it)] }, "cannot_be_age_locked" to cannotBeAgeLocked),
            ).unsafeCast(),
        )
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
        set("LIVING_ENTITY_HEALTH", health)
    }

    private fun Entity.baby() = set("AGEABLE_IS_BABY", true)
    private fun Entity.draws() = Draws().also { random = it }.draws
    private fun Setup.tame(entity: Entity, flags: Int = 0x04, owner: UUID? = player.uuid) {
        entity.set("TAMABLE_ENTITY_FLAGS", flags.toByte())
        entity.set("TAMABLE_ENTITY_OWNER_UUID", owner)
    }

    private fun Setup.followed() = audio.started.filterIsInstance<EntityFollowingSound>()
    private fun ItemStack.bucketData() = components[minecraft("bucket_entity_data")] as Map<*, *>

    // Part 1 and Part 2

    fun `cooldown passes before the own step`() {
        val setup = setup()
        val villager: Villager = setup.spawn("villager")
        villager.baby()
        setup.hold("stick")
        setup.player.items.cooldown[minecraft("stick")] = 20
        assertEquals(setup.interact(villager), Results.PASS)
        assertEquals(villager.unhappyTimer, 0)
    }

    fun `a spawn egg is a no-swing success on every mob`() {
        val setup = setup()
        setup.hold("cow_spawn_egg")
        assertEquals(setup.interact(setup.spawn("zombie")), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 1)
    }

    fun `a lead on an unleashed sheep`() {
        val setup = setup()
        setup.hold("lead", 2)
        assertEquals(setup.interact(setup.spawn("sheep")), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 2)
    }

    fun `a boat leashed to the local player`() {
        val setup = setup()
        val boat: Boat = setup.spawn("oak_boat")
        boat.attachment.attached = setup.player
        setup.sneak()
        setup.hold("stick")
        assertEquals(setup.interact(boat), Results.SUCCESS)
        setup.hold(null)
        assertEquals(setup.interact(boat), Results.SUCCESS)
    }

    fun `shears take wolf armor when the wolf is owned`() {
        val setup = setup()
        val wolf: Wolf = setup.spawn("wolf")
        setup.tame(wolf)
        wolf.equipment[EquipmentSlots.BODY] = stack("wolf_armor")
        val rider: Entity = setup.spawn("pig", 11)
        rider.attachment.vehicle = wolf
        setup.hold("shears")
        assertEquals(setup.interact(wolf), Results.SUCCESS)
        assertNull(wolf.equipment[EquipmentSlots.BODY])

        val other: Wolf = setup.spawn("wolf", 12)
        setup.tame(other, owner = UUID.randomUUID())
        other.equipment[EquipmentSlots.BODY] = stack("wolf_armor")
        assertEquals(setup.interact(other), Results.PASS)
        assertEquals(other.equipment[EquipmentSlots.BODY]!!.item.identifier, minecraft("wolf_armor"))
    }

    fun `shears never take a villager's equipment`() {
        val setup = setup()
        val villager: Villager = setup.spawn("villager")
        villager.equipment[EquipmentSlots.BODY] = stack("wolf_armor")
        setup.hold("shears")
        assertEquals(setup.interact(villager), Results.SUCCESS)
        assertEquals(villager.equipment[EquipmentSlots.BODY]!!.item.identifier, minecraft("wolf_armor"))
    }

    fun `a rolled up armadillo fails and reports pass`() {
        val setup = setup()
        val armadillo: Entity = setup.spawn("armadillo")
        armadillo.set("ARMADILLO_STATE", 1)
        setup.hold("spider_eye")
        assertEquals(setup.interact(armadillo), Results.PASS)
        assertEquals(setup.hand!!.count, 1)
    }

    // Part 3

    fun `item frames`() {
        val setup = setup()
        val frame: Entity = setup.spawn("item_frame")
        assertEquals(setup.interact(frame), Results.PASS)
        setup.hold("stone", 3)
        assertEquals(setup.interact(frame), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 3)
    }

    fun `leash knots`() {
        val setup = setup()
        val knot: Entity = setup.spawn("leash_knot")
        assertEquals(setup.interact(knot), Results.SUCCESS)
        setup.hold("shears")
        assertEquals(setup.interact(knot), Results.SUCCESS)
    }

    fun `armor stands`() {
        val setup = setup()
        val stand: Entity = setup.spawn("armor_stand")
        setup.hold("diamond_helmet")
        assertEquals(setup.interact(stand), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.item.identifier, minecraft("diamond_helmet"))
        setup.hold("name_tag", components = mapOf("custom_name" to "name"))
        assertEquals(setup.interact(stand), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 1)
    }

    fun `cushions and interaction entities`() {
        val setup = setup()
        val cushion: Entity = setup.spawn("cushion")
        assertEquals(setup.interact(cushion), Results.SUCCESS_NO_SWING)
        setup.spawn<Entity>("pig", 11).attachment.vehicle = cushion
        assertEquals(setup.interact(cushion), Results.PASS)

        val interaction: Entity = setup.spawn("interaction", 12)
        assertEquals(setup.interact(interaction), Results.SUCCESS_NO_SWING)
        interaction.set("RESPONSE", true)
        assertEquals(setup.interact(interaction), Results.SUCCESS)
    }

    // Part 4

    fun boats() {
        val setup = setup()
        val boat: Boat = setup.spawn("oak_boat")
        assertEquals(setup.interact(boat), Results.SUCCESS)
        boat.underwaterTicks = 60
        assertEquals(setup.interact(boat), Results.PASS)

        val chest: Boat = setup.spawn("oak_chest_boat", 11)
        assertEquals(setup.interact(chest), Results.SUCCESS)
        setup.sneak()
        assertEquals(setup.interact(chest), Results.SUCCESS)
        chest.underwaterTicks = 60
        setup.sneak(false)
        assertEquals(setup.interact(chest), Results.PASS)
    }

    fun `underwater counter`() {
        val setup = setup()
        val session = setup.session
        session.world.fill(BlockPosition(-2, 62, -2), BlockPosition(2, 67, 2), session.state("water"))
        val boat: Boat = setup.spawn("oak_boat", position = Vec3d(0.5, 64.0, 0.5))
        repeat(3) { boat.forceTick() }
        assertEquals(boat.underwaterTicks, 3)
        session.world.fill(BlockPosition(-2, 62, -2), BlockPosition(2, 67, 2), null)
        boat.forceTick()
        assertEquals(boat.underwaterTicks, 0)
    }

    fun minecarts() {
        val setup = setup()
        val cart: Entity = setup.spawn("minecart")
        assertEquals(setup.interact(cart), Results.SUCCESS_NO_SWING)
        setup.sneak()
        assertEquals(setup.interact(cart), Results.PASS)
        assertEquals(setup.interact(setup.spawn("chest_minecart", 11)), Results.SUCCESS)
        assertEquals(setup.interact(setup.spawn("tnt_minecart", 12)), Results.PASS)
    }

    fun `furnace minecart fuel`() {
        val setup = setup()
        val cart: FurnaceMinecart = setup.spawn("furnace_minecart")
        setup.hold("coal", 9)
        for (k in 1..9) {
            assertEquals(setup.interact(cart), Results.SUCCESS)
            assertEquals(cart.fuel, minOf(k, 8) * EntityInteractions.FUEL_PER_ITEM)
            assertEquals(setup.hand!!.count, 9 - minOf(k, 8))
        }
    }

    fun `command block minecart`() {
        val setup = setup(Gamemodes.CREATIVE)
        val cart: Entity = setup.spawn("command_block_minecart")
        setup.player.permissionLevel = 2
        assertEquals(setup.interact(cart), Results.SUCCESS)
        setup.player.testGamemode(Gamemodes.SURVIVAL)
        assertEquals(setup.interact(cart), Results.PASS)
    }

    // Part 5

    fun villagers() {
        val setup = setup()
        val adult: Villager = setup.spawn("villager")
        assertEquals(setup.interact(adult), Results.SUCCESS)
        assertEquals(adult.unhappyTimer, 0)
        val baby: Villager = setup.spawn("villager", 11)
        baby.baby()
        assertEquals(setup.interact(baby), Results.SUCCESS)
        assertEquals(baby.unhappyTimer, 40)

        baby.unhappyTimer = 0
        baby.set("LIVING_ENTITY_BED_POSITION", BlockPosition(0, 64, 0))
        setup.hold("golden_dandelion")
        assertEquals(setup.interact(baby), Results.PASS)
        assertFalse(baby.ageLocked)
        assertEquals(baby.unhappyTimer, 0)
        assertEquals(setup.hand!!.count, 1)

        setup.session.tags = tags(cannotBeAgeLocked = listOf("zombie_horse", "skeleton_horse"))
        assertEquals(setup.interact(baby), Results.PASS)
        assertTrue(baby.ageLocked)
        assertEquals(baby.dandelionCooldown, 40)
        assertNull(setup.hand)
    }

    private fun Setup.sleepingBaby(): Villager {
        session.tags = tags(cannotBeAgeLocked = listOf("zombie_horse", "skeleton_horse"))
        val baby: Villager = spawn("villager")
        baby.baby()
        baby.set("LIVING_ENTITY_BED_POSITION", BlockPosition(0, 64, 0))
        return baby
    }

    fun `the use key on a sleeping villager takes the last dandelion without an item use`() {
        val setup = setup()
        val session = setup.session
        val baby = setup.sleepingBaby()
        setup.hold("golden_dandelion")
        session.camera.target::result.forceSet(EntityTarget(baby.physics.position, 2.0, Directions.SOUTH, baby))
        session.packets()
        session.camera.interactions.use.start()
        val packets = session.packets()
        val interactions = packets.filterIsInstance<EntityInteractPositionC2SP>()
        assertEquals(interactions.map { it.hand }, listOf(Hands.MAIN, Hands.OFF))
        assertEquals(interactions.first().entityId, baby.id)
        assertTrue(packets.none { it is UseItemC2SP })
        assertTrue(baby.ageLocked)
        assertEquals(baby.dandelionCooldown, 40)
        assertNull(setup.hand)
        assertNull(setup.player.swing.active)
    }

    fun `the last dandelion is not equipped on a sleeping villager after the own step takes it`() {
        val setup = setup()
        val equippable = mapOf("equippable" to mapOf("slot" to "head", "equip_on_interact" to true))
        val baby = setup.sleepingBaby()
        assertTrue(VehicleEquipment.canUse(baby, EquipmentSlots.HEAD))
        setup.hold("golden_dandelion", count = 2, components = equippable)
        assertEquals(setup.interact(baby), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 1)

        val last = setup.sleepingBaby()
        setup.hold("golden_dandelion", components = equippable)
        assertNull(last.equipment[EquipmentSlots.HEAD])
        assertEquals(setup.interact(last), Results.PASS)
        assertTrue(last.ageLocked)
        assertEquals(last.dandelionCooldown, 40)
        assertNull(setup.hand)
    }

    fun `wandering traders and zombie villagers`() {
        val setup = setup()
        assertEquals(setup.interact(setup.spawn("wandering_trader")), Results.SUCCESS_NO_SWING)
        setup.hold("golden_apple", 2)
        val zombie: Entity = setup.spawn("zombie_villager", 11)
        assertEquals(setup.interact(zombie), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 2)
        setup.hold("stick")
        assertEquals(setup.interact(zombie), Results.PASS)
    }

    // Part 6

    fun chickens() {
        val setup = setup()
        val baby: AgeableMob = setup.spawn("chicken")
        baby.baby()
        setup.hold("wheat_seeds", 5)
        assertEquals(setup.interact(baby), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 4)
        setup.hold("wheat_seeds", 5)
        assertEquals(setup.interact(setup.spawn("chicken", 11)), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 5)
    }

    fun `goat eating calls`() {
        val setup = setup()
        val goat: AgeableMob = setup.spawn("goat")
        goat.baby()
        val draws = setup.levelDraws()
        val seeds = setup.seeds()
        setup.hold("wheat")
        assertEquals(setup.interact(goat), Results.SUCCESS)
        assertNull(setup.hand)
        assertEquals(draws, listOf('f'))
        assertEquals(seeds.values.size, 1)

        draws.clear()
        setup.hold("wheat", 2)
        assertEquals(setup.interact(goat), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 1)
        assertEquals(draws, listOf('f', 'f'))
        assertEquals(seeds.values.size, 3)
    }

    fun `sniffer eating call`() {
        val setup = setup()
        val draws = setup.levelDraws()
        val seeds = setup.seeds()
        setup.hold("torchflower_seeds")
        assertEquals(setup.interact(setup.spawn("sniffer")), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 1)
        assertEquals(draws, listOf('f'))
        assertEquals(seeds.values.size, 1)
    }

    // Part 7

    fun `cod bucket`() {
        val setup = setup()
        val cod: LivingEntity = setup.spawn("cod")
        cod.health(3.0f, 3.0)
        setup.hold("water_bucket")
        assertEquals(setup.interact(cod), Results.SUCCESS)
        val bucket = setup.hand!!
        assertEquals(bucket.item.identifier, minecraft("cod_bucket"))
        assertEquals(bucket.bucketData(), mapOf("Health" to 3.0f))
        assertTrue(cod.removed)
        assertNull(setup.session.world.entities[10])
    }

    fun `cod bucket in creative`() {
        val setup = setup(Gamemodes.CREATIVE)
        val cod: LivingEntity = setup.spawn("cod")
        cod.health(3.0f, 3.0)
        setup.inventory.items[10] = ItemStack(registries.item[minecraft("cod_bucket")]!!, 1, components = ItemComponents(mapOf(minecraft("bucket_entity_data") to mapOf("Health" to 3.0f))))
        setup.hold("water_bucket")
        assertEquals(setup.interact(cod), Results.SUCCESS)
        assertEquals(setup.hand!!.item.identifier, minecraft("water_bucket"))
        assertEquals(setup.count("cod_bucket"), 2)
    }

    fun `axolotl buckets and feeding`() {
        val setup = setup()
        val baby: AgeableMob = setup.spawn("axolotl")
        baby.baby()
        setup.hold("water_bucket")
        assertEquals(setup.interact(baby), Results.SUCCESS)
        val data = setup.hand!!.bucketData()
        assertEquals(setup.hand!!.item.identifier, minecraft("axolotl_bucket"))
        assertEquals(data["Age"], -1)
        assertEquals(data["AgeLocked"], 0.toByte())

        val fed: AgeableMob = setup.spawn("axolotl", 11)
        fed.baby()
        setup.hold("tropical_fish_bucket")
        assertEquals(setup.interact(fed), Results.SUCCESS)
        assertEquals(setup.hand!!.item.identifier, minecraft("water_bucket"))

        val adult: AgeableMob = setup.spawn("axolotl", 12)
        setup.hold("tropical_fish_bucket")
        assertEquals(setup.interact(adult), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.item.identifier, minecraft("tropical_fish_bucket"))
    }

    fun `axolotl feeding in creative`() {
        val setup = setup(Gamemodes.CREATIVE)
        val baby: AgeableMob = setup.spawn("axolotl")
        baby.baby()
        setup.hold("tropical_fish_bucket")
        assertEquals(setup.interact(baby), Results.SUCCESS)
        assertEquals(setup.hand!!.item.identifier, minecraft("tropical_fish_bucket"))
        assertEquals(setup.count("water_bucket"), 1)
        assertEquals(setup.interact(baby), Results.SUCCESS)
        assertEquals(setup.count("water_bucket"), 1)
    }

    fun tadpoles() {
        val setup = setup()
        val tadpole: Tadpole = setup.spawn("tadpole")
        setup.hold("slime_ball", 3)
        for ((index, age) in listOf(2400, 4560, 6500).withIndex()) {
            assertEquals(setup.interact(tadpole), Results.SUCCESS)
            assertEquals(tadpole.localAge, age)
            assertEquals(setup.particles.spawns.size, index + 1)
        }
        assertNull(setup.hand)
        assertEquals(setup.particles.spawns.last().type, minecraft("happy_villager"))
        setup.hold("water_bucket")
        assertEquals(setup.interact(tadpole), Results.SUCCESS)
        assertEquals(setup.hand!!.item.identifier, minecraft("tadpole_bucket"))
        assertEquals(setup.hand!!.bucketData()["Age"], 6500)

        val locked: Tadpole = setup.spawn("tadpole", 11)
        locked.ageLocked = true
        setup.hold("slime_ball")
        assertEquals(setup.interact(locked), Results.PASS)
        assertEquals(setup.hand!!.count, 1)
    }

    fun `sulfur cubes`() {
        val setup = setup()
        val baby: SulfurCube = setup.spawn("sulfur_cube")
        baby.baby()
        val draws = baby.draws()
        setup.hold("slime_ball", 2)
        assertEquals(setup.interact(baby), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 1)
        assertEquals(draws, listOf('f', 'f'))

        val adult: SulfurCube = setup.spawn("sulfur_cube", 11)
        adult.equipment[EquipmentSlots.BODY] = stack("magma_block")
        setup.hold("magma_block", 2)
        assertEquals(setup.interact(adult), Results.PASS)
        setup.hold("blue_ice", 2)
        assertEquals(setup.interact(adult), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 1)
        assertEquals(adult.equipment[EquipmentSlots.BODY]!!.item.identifier, minecraft("magma_block"))

        val primed: SulfurCube = setup.spawn("sulfur_cube", 12)
        primed.set("SULFUR_CUBE_MAX_FUSE", 30)
        setup.hold("bucket")
        assertEquals(setup.interact(primed), Results.PASS)

        val empty: SulfurCube = setup.spawn("sulfur_cube", 13)
        assertEquals(setup.interact(empty), Results.SUCCESS)
        assertEquals(setup.hand!!.item.identifier, minecraft("sulfur_cube_bucket"))
        assertEquals(setup.hand!!.bucketData()["age"], 1)
        assertNull(setup.hand!!.components[minecraft("sulfur_cube_content")])
    }

    fun shearing() {
        val setup = setup()
        setup.hold("shears")
        assertEquals(setup.interact(setup.spawn("sheep")), Results.SUCCESS_NO_SWING)
        val golem: Entity = setup.spawn("snow_golem", 11)
        golem.set("SNOW_GOLEM_FLAGS", 0.toByte())
        assertEquals(setup.interact(golem), Results.PASS)
        assertEquals(setup.interact(setup.spawn("snow_golem", 13)), Results.SUCCESS)
        val bogged: Entity = setup.spawn("bogged", 12)
        bogged.set("BOGGED_SHEARED", true)
        assertEquals(setup.interact(bogged), Results.PASS)
    }

    fun `feeding adds the use remainder of a stack that does not run out`() {
        val setup = setup()
        val cow: AgeableMob = setup.spawn("cow")
        cow.baby()
        val bowl = mapOf("use_remainder" to ItemStackTemplate(registries.item.getId(registries.item[minecraft("bowl")]!!), 1, ItemComponents.EMPTY))
        setup.hold("wheat", 2, components = bowl)
        assertEquals(setup.interact(cow), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 1)
        assertEquals(setup.count("bowl"), 1)

        assertEquals(setup.interact(cow), Results.SUCCESS)
        assertEquals(setup.hand!!.item.identifier, minecraft("bowl"))
        assertEquals(setup.count("bowl"), 2)
    }

    fun `milking cows`() {
        val setup = setup()
        setup.hold("bucket")
        assertEquals(setup.interact(setup.spawn("cow")), Results.SUCCESS)
        assertEquals(setup.hand!!.item.identifier, minecraft("milk_bucket"))
        val played = setup.audio.played.single()
        assertEquals(played.sound, minecraft("entity.cow.milk"))
        assertEquals(played.position, setup.player.physics.position)
        assertEquals(played.category, SoundCategories.PLAYER)
    }

    fun `milking cows in creative`() {
        val setup = setup(Gamemodes.CREATIVE)
        setup.hold("bucket", 2)
        assertEquals(setup.interact(setup.spawn("cow")), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 2)
        assertEquals(setup.count("milk_bucket"), 1)
    }

    fun mooshrooms() {
        val setup = setup()
        val brown: Mooshroom = setup.spawn("mooshroom")
        brown.set("MOOSHROOM_VARIANT", 1)
        setup.hold("oxeye_daisy", 2)
        assertEquals(setup.interact(brown), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 1)
        val regeneration = setup.session.registries.statusEffect.getId(setup.session.registries.statusEffect[minecraft("regeneration")]!!)
        assertEquals(brown.stewEffects, listOf(mapOf("type_id" to regeneration, "duration" to 140)))
        assertEquals(setup.interact(brown), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 1)

        setup.hold("bowl")
        assertEquals(setup.interact(brown), Results.SUCCESS)
        assertEquals(setup.hand!!.item.identifier, minecraft("suspicious_stew"))
        assertEquals(setup.hand!!.components[minecraft("suspicious_stew_effects")], listOf(mapOf("type_id" to regeneration, "duration" to 140)))
        assertNull(brown.stewEffects)
        setup.hold("bowl")
        assertEquals(setup.interact(brown), Results.SUCCESS)
        assertEquals(setup.hand!!.item.identifier, minecraft("mushroom_stew"))

        setup.hold("oxeye_daisy")
        assertEquals(setup.interact(setup.spawn("mooshroom", 11)), Results.PASS)
    }

    // Part 8

    fun `dyeing sheep`() {
        val setup = setup()
        val sheep: Entity = setup.spawn("sheep")
        setup.hold("red_dye")
        assertEquals(setup.interact(sheep), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 1)
        assertEquals((sheep as Sheep).woolDye.ordinal, 0)
        val sound = setup.followed().single()
        assertEquals(sound.sound, minecraft("item.dye.use"))
        assertEquals(sound.category, SoundCategories.PLAYER)
        setup.hold("white_dye")
        assertEquals(setup.interact(sheep), Results.SUCCESS_NO_SWING)
    }

    fun `feeding and dyeing tame wolves`() {
        val setup = setup()
        val wolf: Wolf = setup.spawn("wolf")
        setup.tame(wolf)
        wolf.health(10.0f, 40.0)
        setup.hold("beef")
        assertEquals(setup.interact(wolf), Results.SUCCESS)
        assertEquals(wolf.health, 16.0)
        assertNull(setup.hand)

        setup.hold("blue_dye", 2)
        assertEquals(setup.interact(wolf), Results.SUCCESS)
        assertEquals(wolf.collar, 11)
        assertEquals(setup.hand!!.count, 1)
        assertEquals(setup.followed().single().sound, minecraft("item.dye.use"))

        setup.hold("stick")
        assertEquals(setup.interact(wolf), Results.SUCCESS)
    }

    fun `wolf armor repair in creative`() {
        val setup = setup(Gamemodes.CREATIVE)
        val wolf: Wolf = setup.spawn("wolf")
        setup.tame(wolf, 0x05)
        wolf.equipment[EquipmentSlots.BODY] = stack("wolf_armor", components = mapOf("damage" to 20))
        setup.hold("armadillo_scute", 3)
        assertEquals(setup.interact(wolf), Results.SUCCESS)
        assertEquals(wolf.equipment[EquipmentSlots.BODY]!!.components[minecraft("damage")], 12)
        assertEquals(setup.hand!!.count, 3)
    }

    fun `wolf armor on an owned adult wolf`() {
        val setup = setup()
        val wolf: Wolf = setup.spawn("wolf")
        setup.tame(wolf)
        setup.hold("wolf_armor")
        assertEquals(setup.interact(wolf), Results.SUCCESS)
        assertEquals(wolf.equipment[EquipmentSlots.BODY]!!.item.identifier, minecraft("wolf_armor"))
        assertNull(setup.hand)
    }

    fun `wild wolves and cats`() {
        val setup = setup()
        setup.hold("bone")
        assertEquals(setup.interact(setup.spawn("wolf")), Results.PASS)
        setup.hold("cod")
        assertEquals(setup.interact(setup.spawn("cat", 11)), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 1)
    }

    fun ocelots() {
        val setup = setup()
        val position = setup.player.physics.position
        setup.hold("cod", 2)
        assertEquals(setup.interact(setup.spawn("ocelot", 10, position + Vec3d(sqrt(8.99), 0.0, 0.0))), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 1)
        assertEquals(setup.interact(setup.spawn("ocelot", 11, position + Vec3d(3.0, 0.0, 0.0))), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 1)
    }

    fun `feeding a wild ocelot takes the food at once`() {
        val setup = setup()
        val position = setup.player.physics.position
        for ((id, baby) in listOf(20 to false, 21 to true)) {
            val ocelot: Entity = setup.spawn("ocelot", id, position + Vec3d(2.0, 0.0, 0.0))
            if (baby) ocelot.baby()
            setup.hold("cod", 5)
            assertEquals(setup.interact(ocelot), Results.SUCCESS)
            assertEquals(setup.hand!!.count, 4)
        }
        val locked: Entity = setup.spawn("ocelot", 22, position + Vec3d(2.0, 0.0, 0.0))
        locked.baby()
        locked.set("AGEABLE_AGE_LOCKED", true)
        setup.hold("cod", 5)
        assertEquals(setup.interact(locked), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 4)
    }

    fun `an ocelot out of reach or trusting keeps the food`() {
        val setup = setup()
        val position = setup.player.physics.position
        setup.hold("cod", 5)
        assertEquals(setup.interact(setup.spawn("ocelot", 20, position + Vec3d(3.0, 0.0, 0.0))), Results.SUCCESS_NO_SWING)
        val trusting: Entity = setup.spawn("ocelot", 21, position + Vec3d(2.0, 0.0, 0.0))
        trusting.set("OCELOT_IS_TRUSTING", true)
        assertEquals(setup.interact(trusting), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 5)
    }

    fun `taming wolves and cats keeps the item`() {
        val setup = setup()
        setup.hold("bone", 3)
        assertEquals(setup.interact(setup.spawn("wolf", 20)), Results.PASS)
        assertEquals(setup.hand!!.count, 3)
        setup.hold("cod", 3)
        assertEquals(setup.interact(setup.spawn("cat", 21)), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 3)
    }

    fun `feeding tame pets of the player and of others`() {
        val setup = setup()
        val stranger = UUID(1L, 2L)
        val hurt: Wolf = setup.spawn("wolf", 20)
        setup.tame(hurt, owner = stranger)
        hurt.health(10.0f, 40.0)
        setup.hold("beef", 3)
        assertEquals(setup.interact(hurt), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 2)
        assertEquals(hurt.health, 16.0)

        val healthy: Wolf = setup.spawn("wolf", 21)
        setup.tame(healthy, owner = stranger)
        healthy.health(40.0f, 40.0)
        assertEquals(setup.interact(healthy), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 2)

        setup.hold("cod", 3)
        val cat: LivingEntity = setup.spawn("cat", 22)
        setup.tame(cat, owner = stranger)
        cat.health(10.0f, 10.0)
        assertEquals(setup.interact(cat), Results.SUCCESS_NO_SWING)
        val owned: LivingEntity = setup.spawn("cat", 23)
        setup.tame(owned)
        owned.health(5.0f, 10.0)
        assertEquals(setup.interact(owned), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 3)

        val parrot: Entity = setup.spawn("parrot", 24)
        setup.tame(parrot)
        parrot.physics.onGround = true
        setup.hold("wheat_seeds", 3)
        assertEquals(setup.interact(parrot), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 3)
    }

    fun parrots() {
        val setup = setup()
        val wild: Entity = setup.spawn("parrot")
        val draws = wild.draws()
        setup.hold("wheat_seeds", 3)
        assertEquals(setup.interact(wild), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 2)
        assertEquals(draws, listOf('f', 'f'))

        val parrot: LivingEntity = setup.spawn("parrot", 11)
        setup.hold("cookie", 2)
        assertEquals(setup.interact(parrot), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 1)
        val poison = parrot.effects[setup.session.registries.statusEffect[minecraft("poison")]]!!
        assertEquals(poison.amplifier, 0)
        assertEquals(poison.remaining, 900)
    }

    // Part 9

    fun allays() {
        val setup = setup()
        val allay: Allay = setup.spawn("allay")
        setup.hold("amethyst_shard", 5)
        assertEquals(setup.interact(allay), Results.SUCCESS)
        assertEquals(allay.equipment[EquipmentSlots.MAIN_HAND]!!.count, 1)
        assertEquals(setup.hand!!.count, 4)
        assertEquals(setup.followed().single().sound, minecraft("entity.allay.item_given"))
        assertEquals(setup.followed().single().volume, 2.0f)

        val holding: Allay = setup.spawn("allay", 11)
        holding.equipment[EquipmentSlots.MAIN_HAND] = stack("stick")
        assertEquals(setup.interact(holding, Hands.OFF), Results.PASS)
        assertEquals(holding.equipment[EquipmentSlots.MAIN_HAND]!!.item.identifier, minecraft("stick"))
        setup.hold(null)
        assertEquals(setup.interact(holding), Results.SUCCESS)
        assertNull(holding.equipment[EquipmentSlots.MAIN_HAND])
        assertEquals(setup.count("stick"), 1)
        assertEquals(holding.swing.active?.hand, Hands.MAIN)
    }

    fun `dancing allay duplication`() {
        val setup = setup()
        val allay: Allay = setup.spawn("allay")
        allay.equipment[EquipmentSlots.MAIN_HAND] = stack("stick")
        allay.set("IS_DANCING", true)
        setup.hold("amethyst_shard", 5)
        assertEquals(setup.interact(allay), Results.SUCCESS)
        assertFalse(allay.canDuplicate)
        assertEquals(setup.hand!!.count, 4)
        assertEquals(setup.followed().single().sound, minecraft("block.amethyst_block.chime"))
        assertEquals(setup.session.world.entities.toList().size, 2)
    }

    fun creepers() {
        val setup = setup()
        val creeper: Entity = setup.spawn("creeper")
        val draws = creeper.draws()
        setup.hold("flint_and_steel")
        assertEquals(setup.interact(creeper), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 1)
        assertEquals(draws, listOf('f'))
        val played = setup.audio.played.single()
        assertEquals(played.sound, minecraft("item.flintandsteel.use"))
        assertEquals(played.category, SoundCategories.HOSTILE)
        assertEquals(played.pitch, 1.0f)
    }

    fun piglins() {
        val setup = setup()
        val piglin: LivingEntity = setup.spawn("piglin")
        setup.hold("gold_ingot")
        assertEquals(setup.interact(piglin), Results.SUCCESS)
        piglin.equipment[EquipmentSlots.OFF_HAND] = stack("gold_ingot")
        assertEquals(setup.interact(piglin), Results.PASS)
        piglin.set("PIGLIN_IS_DANCING", true)
        assertEquals(setup.interact(piglin), Results.SUCCESS)
        assertEquals(setup.interact(setup.spawn("piglin_brute", 11)), Results.PASS)
    }

    fun `iron golems`() {
        val setup = setup()
        val golem: LivingEntity = setup.spawn("iron_golem")
        golem.health(80.0f, 100.0)
        val draws = golem.draws()
        setup.hold("iron_ingot", 2)
        assertEquals(setup.interact(golem), Results.SUCCESS)
        assertEquals(golem.health, 100.0)
        assertEquals(setup.hand!!.count, 1)
        assertEquals(draws, listOf('f', 'f'))
        assertEquals(setup.interact(golem), Results.PASS)
        assertEquals(draws.size, 2)
    }

    fun pandas() {
        val setup = setup()
        val panda: Panda = setup.spawn("panda")
        panda.set("PANDA_FLAGS", 0x10.toByte())
        assertEquals(setup.interact(panda), Results.SUCCESS)
        assertFalse(panda.isOnBack)
        setup.hold("bamboo")
        assertEquals(setup.interact(panda), Results.PASS)
        assertEquals(setup.hand!!.count, 1)
    }

    fun `adult dolphin takes fish`() {
        val setup = setup()
        val dolphin: Dolphin = setup.spawn("dolphin")
        setup.hold("cod", 2)
        assertEquals(setup.interact(dolphin), Results.SUCCESS)
        assertTrue(dolphin.hasFish)
        assertEquals(setup.hand!!.count, 1)
    }

    fun `baby dolphin growth`() {
        val setup = setup()
        val dolphin: Dolphin = setup.spawn("dolphin")
        dolphin.baby()
        setup.hold("cod", 3)
        assertEquals(setup.interact(dolphin), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 2)
        assertEquals(dolphin.rawAge, -1)
        assertTrue(dolphin.isBaby)
        assertFalse(dolphin.hasFish)
        assertEquals(setup.interact(dolphin), Results.SUCCESS)
        assertEquals(dolphin.rawAge, -1)
        assertTrue(dolphin.isBaby)
    }

    fun `baby dolphin golden dandelion sequence`() {
        val setup = setup()
        val dolphin: Dolphin = setup.spawn("dolphin")
        dolphin.baby()
        val baby = dolphin.dimensions.x
        setup.hold("golden_dandelion", 2)
        assertEquals(setup.interact(dolphin), Results.SUCCESS)
        assertTrue(dolphin.ageLocked)
        assertEquals(dolphin.rawAge, -24000)
        repeat(40) { dolphin.tick() }
        assertEquals(dolphin.dandelionCooldown, 0)
        assertEquals(setup.interact(dolphin), Results.SUCCESS)
        assertFalse(dolphin.ageLocked)
        assertEquals(dolphin.rawAge, -24000)
        setup.hold("cod")
        assertEquals(setup.interact(dolphin), Results.SUCCESS)
        assertEquals(dolphin.rawAge, 0)
        assertFalse(dolphin.isBaby)
        assertTrue(dolphin.dimensions.x > baby)
    }

    fun `age-locked baby dolphin takes fish`() {
        val setup = setup()
        val dolphin: Dolphin = setup.spawn("dolphin")
        dolphin.baby()
        dolphin.ageLocked = true
        dolphin.rawAge = -24000
        setup.hold("cod", 2)
        assertEquals(setup.interact(dolphin), Results.SUCCESS)
        assertTrue(dolphin.hasFish)
        assertEquals(setup.hand!!.count, 1)
        assertEquals(dolphin.rawAge, -24000)
    }

    fun `dolphin growth formula`() {
        assertEquals(EntityInteractions.growth(-200), 0)
        assertEquals(EntityInteractions.growth(-199), -1)
        assertEquals(EntityInteractions.growth(-24000), 0)
        assertEquals(EntityInteractions.growth(0), -1)
    }

    fun bees() {
        val setup = setup()
        setup.hold("wither_rose", 2)
        assertEquals(setup.interact(setup.spawn("bee")), Results.SUCCESS)
        assertEquals(setup.hand!!.count, 1)
        setup.hold("poppy", 2)
        assertEquals(setup.interact(setup.spawn("bee", 11)), Results.SUCCESS_NO_SWING)
        assertEquals(setup.hand!!.count, 2)
    }

    fun `copper golems`() {
        val setup = setup()
        val golem: LivingEntity = setup.spawn("copper_golem")
        golem.equipment[EquipmentSlots.MAIN_HAND] = stack("stick")
        setup.hold("honeycomb")
        assertEquals(setup.interact(golem), Results.PASS)
        setup.hold(null)
        assertEquals(setup.interact(golem), Results.SUCCESS)
        assertNull(golem.equipment[EquipmentSlots.MAIN_HAND])
    }

    fun `played interaction sounds draw seeds from the sound-seed source`() {
        run {
            val setup = setup()
            val seeds = setup.seeds()
            setup.hold("bucket")
            assertEquals(setup.interact(setup.spawn("cow")), Results.SUCCESS)
            val played = setup.audio.played.single()
            assertEquals(played.sound, minecraft("entity.cow.milk"))
            assertEquals(played.seed, seeds.values.single())
        }
        run {
            val setup = setup()
            val seeds = setup.seeds()
            setup.hold("flint_and_steel")
            assertEquals(setup.interact(setup.spawn("creeper")), Results.SUCCESS)
            assertEquals(setup.audio.played.single().seed, seeds.values.single())
        }
        run {
            val setup = setup()
            val seeds = setup.seeds()
            setup.hold("red_dye")
            assertEquals(setup.interact(setup.spawn("sheep")), Results.SUCCESS)
            val sound = setup.followed().single()
            assertEquals(seeds.values.size, 1)
            assertEquals(sound.random.nextLong(), Random(seeds.values.single()).nextLong())
        }
    }

    fun `a baby's eat pitch`() {
        val baby: SulfurCube = setup().spawn("sulfur_cube")
        baby.baby()
        val floats = ArrayDeque(listOf(0.75f, 0.25f))
        baby.random = object : Random() {
            override fun nextFloat() = floats.removeFirst()
        }
        assertEquals(with(EntityEffects) { baby.voicePitch() }, 1.6f)
    }

    fun `muted interaction sounds draw their seeds and draws`() {
        run {
            val setup = setup()
            val fox: Entity = setup.spawn("fox")
            fox.baby()
            val seeds = setup.seeds()
            setup.hold("sweet_berries")
            assertEquals(setup.interact(fox), Results.SUCCESS)
            assertEquals(seeds.values.size, 1)
        }
        run {
            val setup = setup()
            val frog: Entity = setup.spawn("frog")
            frog.baby()
            val seeds = setup.seeds()
            setup.hold("slime_ball")
            assertEquals(setup.interact(frog), Results.SUCCESS_NO_SWING)
            assertEquals(seeds.values.size, 0)
        }
        run {
            val setup = setup()
            setup.session.registries.syncedData[minecraft("cat_sound_variant")] = mapOf(
                minecraft("classic") to mapOf("adult_sounds" to emptyMap<String, Any>(), "baby_sounds" to mapOf("eat_sound" to "minecraft:entity.baby_cat.eat")),
            )
            val cat: LivingEntity = setup.spawn("cat")
            cat.health(10.0f, 10.0)
            setup.tame(cat)
            cat.baby()
            val seeds = setup.seeds()
            setup.hold("cod")
            assertEquals(setup.interact(cat), Results.SUCCESS)
            assertEquals(seeds.values.size, 1)
            val silent: Entity = setup.spawn("cat", 11)
            setup.tame(silent)
            silent.baby()
            silent.set("ENTITY_SILENT", true)
            assertEquals(setup.interact(silent), Results.SUCCESS)
            assertEquals(seeds.values.size, 1)
        }
        run {
            val setup = setup()
            val armadillo: Entity = setup.spawn("armadillo")
            armadillo.baby()
            val draws = armadillo.draws()
            val seeds = setup.seeds()
            setup.hold("spider_eye")
            assertEquals(setup.interact(armadillo), Results.SUCCESS)
            assertEquals(draws, listOf('f', 'f'))
            assertEquals(seeds.values.size, 1)
        }
        run {
            val setup = setup()
            val armadillo: Entity = setup.spawn("armadillo")
            armadillo.baby()
            armadillo.set("ENTITY_SILENT", true)
            val draws = armadillo.draws()
            val seeds = setup.seeds()
            setup.hold("spider_eye")
            assertEquals(setup.interact(armadillo), Results.SUCCESS)
            assertEquals(draws, listOf('f', 'f'))
            assertEquals(seeds.values.size, 0)
        }
        run {
            val setup = setup()
            val cod: LivingEntity = setup.spawn("cod")
            cod.health(3.0f, 3.0)
            val seeds = setup.seeds()
            setup.hold("water_bucket")
            assertEquals(setup.interact(cod), Results.SUCCESS)
            assertEquals(seeds.values.size, 1)
            val silent: LivingEntity = setup.spawn("cod", 11)
            silent.health(3.0f, 3.0)
            silent.set("ENTITY_SILENT", true)
            setup.hold("water_bucket")
            assertEquals(setup.interact(silent), Results.SUCCESS)
            assertEquals(seeds.values.size, 1)
        }
        run {
            val setup = setup()
            val cow: Mooshroom = setup.spawn("mooshroom")
            cow.set("MOOSHROOM_VARIANT", 1)
            val seeds = setup.seeds()
            setup.hold("oxeye_daisy")
            assertEquals(setup.interact(cow), Results.SUCCESS)
            assertEquals(seeds.values.size, 1)
            setup.hold("bowl")
            assertEquals(setup.interact(cow), Results.SUCCESS)
            assertEquals(seeds.values.size, 2)
        }
        run {
            val setup = setup()
            val wolf: Wolf = setup.spawn("wolf")
            setup.tame(wolf, 0x05)
            wolf.equipment[EquipmentSlots.BODY] = stack("wolf_armor", components = mapOf("damage" to 20))
            val seeds = setup.seeds()
            setup.hold("armadillo_scute")
            assertEquals(setup.interact(wolf), Results.SUCCESS)
            assertEquals(seeds.values.size, 1)
        }
        run {
            val setup = setup()
            val wolf: Wolf = setup.spawn("wolf")
            setup.tame(wolf)
            wolf.equipment[EquipmentSlots.BODY] = stack("wolf_armor")
            val seeds = setup.seeds()
            setup.hold("shears")
            assertEquals(setup.interact(wolf), Results.SUCCESS)
            assertEquals(seeds.values.size, 1)
        }
        run {
            val setup = setup()
            val parrot: LivingEntity = setup.spawn("parrot")
            val draws = parrot.draws()
            val seeds = setup.seeds()
            setup.hold("wheat_seeds")
            assertEquals(setup.interact(parrot), Results.SUCCESS)
            assertEquals(draws, listOf('f', 'f'))
            assertEquals(seeds.values.size, 1)
        }
        run {
            val setup = setup()
            val golem: LivingEntity = setup.spawn("iron_golem")
            golem.health(80.0f, 100.0)
            val draws = golem.draws()
            val seeds = setup.seeds()
            setup.hold("iron_ingot")
            assertEquals(setup.interact(golem), Results.SUCCESS)
            assertEquals(draws, listOf('f', 'f'))
            assertEquals(seeds.values.size, 1)
        }
        run {
            val setup = setup()
            val baby: SulfurCube = setup.spawn("sulfur_cube")
            baby.baby()
            val draws = baby.draws()
            val seeds = setup.seeds()
            setup.hold("slime_ball")
            assertEquals(setup.interact(baby), Results.SUCCESS)
            assertEquals(draws, listOf('f', 'f'))
            assertEquals(seeds.values.size, 1)
            val adult: SulfurCube = setup.spawn("sulfur_cube", 11)
            adult.equipment[EquipmentSlots.BODY] = stack("magma_block")
            setup.hold("blue_ice")
            assertEquals(setup.interact(adult), Results.SUCCESS_NO_SWING)
            assertEquals(seeds.values.size, 2)
            val empty: SulfurCube = setup.spawn("sulfur_cube", 12)
            setup.hold("bucket")
            assertEquals(setup.interact(empty), Results.SUCCESS)
            assertEquals(seeds.values.size, 3)
        }
        run {
            val setup = setup()
            val baby: SulfurCube = setup.spawn("sulfur_cube")
            baby.baby()
            baby.set("ENTITY_SILENT", true)
            val draws = baby.draws()
            val seeds = setup.seeds()
            setup.hold("slime_ball")
            assertEquals(setup.interact(baby), Results.SUCCESS)
            assertEquals(draws, listOf('f', 'f'))
            assertEquals(seeds.values.size, 0)
        }
        run {
            val setup = setup()
            val chicken: AgeableMob = setup.spawn("chicken")
            chicken.baby()
            val seeds = setup.seeds()
            setup.hold("golden_dandelion", 2)
            assertEquals(setup.interact(chicken), Results.SUCCESS)
            chicken.dandelionCooldown = 0
            assertEquals(setup.interact(chicken), Results.SUCCESS)
            assertEquals(seeds.values.size, 2)
        }
    }
}
