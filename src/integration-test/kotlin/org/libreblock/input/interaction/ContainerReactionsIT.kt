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
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.block.BeehiveBlockEntity
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.animal.Bee
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.test.testEntryGamemode
import org.libreblock.util.KUtil.startInit
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import java.util.Random
import java.util.UUID
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.BlockPredicates
import org.libreblock.data.registries.item.behavior.PlayerInventoryOps
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil.center
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.item
import org.libreblock.input.interaction.InteractionSpecUtil.packets
import org.libreblock.input.interaction.InteractionSpecUtil.stone
import org.libreblock.input.interaction.use.ContainerReactions
import org.libreblock.modding.event.events.OpenBlockEditorEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ParticleStatuses
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.play.block.BlockInteractC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.HotbarSlotC2SP
import org.libreblock.protocol.packets.c2s.play.item.UseItemC2SP
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.test.testGamemode
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** block/reactions-containers test vectors. */
@Test(groups = ["interaction"])
class ContainerReactionsIT {
    private val position = BlockPosition(2, 64, 2)

    data class Played(val sound: ResourceLocation, val position: Vec3d?, val volume: Float, val pitch: Float, val category: SoundCategories)

    class Sounds : AbstractAudioPlayer {
        val played = ArrayList<Played>()
        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) {
            played += Played(sound, position, volume, pitch, category)
        }

        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }

    private fun PlaySession.sounds() = Sounds().also { world.audio = it }

    private fun player(): LocalPlayerEntity = create().apply { session.registries.parent = CreativeTestUtil.vanilla }

    private fun LocalPlayerEntity.stack(name: String, count: Int = 1, components: Map<String, Any?> = emptyMap()) =
        ItemStack(item(session, name), count, components = ItemComponents(components.mapKeys { minecraft(it.key) }))

    private fun LocalPlayerEntity.hold(name: String?, count: Int = 1, slot: EquipmentSlots = EquipmentSlots.MAIN_HAND, components: Map<String, Any?> = emptyMap()) {
        items.inventory[slot] = name?.let { stack(it, count, components) }
    }

    private val LocalPlayerEntity.main get() = items.inventory[EquipmentSlots.MAIN_HAND]
    private val LocalPlayerEntity.off get() = items.inventory[EquipmentSlots.OFF_HAND]

    private fun LocalPlayerEntity.sneak(sneak: Boolean = true) {
        input = PlayerMovementInput(sneak = sneak)
    }

    private fun PlaySession.state(name: String, vararg properties: Pair<String, String>): BlockState {
        val block = registries.block[minecraft(name)]!!
        return block.states.first { state -> properties.all { (key, value) -> with(BlockPredicates) { state.value(key) } == value } && (properties.isNotEmpty() || state == block.states.default) }
    }

    private fun PlaySession.place(name: String, vararg properties: Pair<String, String>) = state(name, *properties).also { world[position] = it }

    /** Starts a use on [at] hit at [hit] (relative to its minimum corner) on [face]; returns the interaction packets sent. */
    private fun PlaySession.use(face: Directions = Directions.UP, at: BlockPosition = position, hit: Vec3d? = null): List<C2SPacket> {
        val point = hit?.let { Vec3d(at.x + it.x, at.y + it.y, at.z + it.z) } ?: (at.center + Vec3d(face.vectord.x * 0.5, face.vectord.y * 0.5, face.vectord.z * 0.5))
        camera.target::result.forceSet(BlockTarget(point, 1.0, face, world[at]!!, null, at))
        packets()
        camera.interactions.use.start()
        return packets().filterNot { it is HotbarSlotC2SP }
    }

    private fun PlaySession.tag(type: ResourceLocation, name: String, vararg members: String) {
        val registry: (String) -> RegistryItem = when (type) {
            MinecraftTagTypes.ITEM -> { it -> item(this, it) }
            MinecraftTagTypes.BLOCK -> { it -> registries.block[minecraft(it)]!! }
            else -> { it -> registries.fluid[minecraft(it)]!! }
        }
        val existing = tags[type]
        val list = existing?.identifiers.orEmpty().associateWith { existing!![it]!! } + (minecraft(name) to Tag(members.map(registry).toSet()))
        tags = tags.with(mapOf(type to TagList(list)))
    }

    private fun List<C2SPacket>.hands() = filterIsInstance<BlockInteractC2SP>().map { it.hand }
    private fun List<C2SPacket>.kinds() = map { it::class }

    fun `chest opens from the main hand`() {
        val player = player()
        val session = player.session
        val sounds = session.sounds()
        val chest = session.place("chest", "facing" to "north", "type" to "single", "waterlogged" to "false")
        player.hold("stone", 5)
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertEquals(player.main?.count, 5)
        assertEquals(session.world[position], chest)
        assertNull(session.world[position + Directions.UP])
        assertTrue(sounds.played.isEmpty())

        player.sneak()
        session.use()
        assertEquals(session.world[position + Directions.UP], stone(session))
        assertEquals(player.main?.count, 4)
    }

    fun `a block with disabled features fails`() {
        val player = player()
        val session = player.session
        session.features = emptySet()
        session.place("chest", "facing" to "north", "type" to "single", "waterlogged" to "false")
        player.hold("stone", 5, EquipmentSlots.OFF_HAND)
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertNull(player.swing.active)
        assertEquals(player.off?.count, 5)
    }

    fun `ender chest under stone`() {
        val player = player()
        val session = player.session
        session.place("ender_chest", "facing" to "north", "waterlogged" to "false")
        session.world[position + Directions.UP] = stone(session)
        assertEquals(session.use(Directions.NORTH).hands(), listOf(Hands.MAIN))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
    }

    fun `containers and workstations`() {
        for (name in listOf("barrel", "furnace", "crafting_table", "anvil", "white_shulker_box", "shulker_box", "oxidized_copper_chest", "waxed_copper_chest", "beacon", "loom")) {
            val player = player()
            player.session.place(name)
            assertEquals(player.session.use(Directions.NORTH).hands(), listOf(Hands.MAIN), name)
            assertEquals(player.swing.active?.hand, Hands.MAIN, name)
        }
        val player = player()
        player.session.place("fletching_table")
        assertEquals(player.session.use(Directions.NORTH).hands(), listOf(Hands.MAIN, Hands.OFF))
        assertNull(player.swing.active)
    }

    fun `undescribed blocks with a block entity use the defaults`() {
        val player = player()
        val session = player.session
        session.world[position] = TestBlocks.ENTITY2.states.default
        assertEquals(session.use(Directions.NORTH).hands(), listOf(Hands.MAIN, Hands.OFF))
        assertNull(player.swing.active)
        player.hold("stone", 2)
        session.use()
        assertEquals(session.world[position + Directions.UP], stone(session))
        assertEquals(player.main?.count, 1)
    }

    fun `empty main hand with an off-hand stone on a chest`() {
        val player = player()
        val session = player.session
        session.place("chest", "facing" to "north", "type" to "single", "waterlogged" to "false")
        player.hold("stone", 3, EquipmentSlots.OFF_HAND)
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertNull(session.world[position + Directions.UP])

        player.sneak()
        assertEquals(session.use().hands(), listOf(Hands.MAIN, Hands.OFF))
        assertEquals(session.world[position + Directions.UP], stone(session))
        assertEquals(player.off?.count, 2)
    }

    fun `sneaking with empty hands keeps reactions`() {
        val player = player()
        val session = player.session
        player.sneak()
        session.place("barrel", "facing" to "up", "open" to "false")
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        player.food(18)
        session.place("cake", "bites" to "0")
        session.use()
        assertEquals(session.world[position], session.state("cake", "bites" to "1"))
    }

    fun `creative counts`() {
        val player = player()
        val session = player.session
        player.testEntryGamemode(Gamemodes.CREATIVE)
        player.abilities = Abilities(invulnerable = true, infiniteMaterials = true)
        session.tag(MinecraftTagTypes.ITEM, "candles", "candle")
        session.world[position] = session.state("respawn_anchor", "charges" to "0")
        player.hold("glowstone", 5)
        session.use(Directions.NORTH)
        assertEquals(session.world[position], session.state("respawn_anchor", "charges" to "1"))
        assertEquals(player.main?.count, 5)

        session.place("cake", "bites" to "0")
        player.hold("candle", 5)
        session.use(Directions.NORTH)
        assertEquals(session.world[position], session.state("candle_cake", "lit" to "false"))
        assertEquals(player.main?.count, 5)

        session.hive()
        player.hold("glass_bottle", 1)
        player.hands.height[0] = 1.0f
        session.use(Directions.NORTH)
        assertEquals(player.main?.item?.identifier, minecraft("honey_bottle"))
        assertEquals(player.hands.height[0], 1.0f)
        session.hive()
        player.hold("glass_bottle", 3)
        session.use(Directions.NORTH)
        assertEquals(player.main?.count, 2)
        assertEquals(player.hands.height[0], 0.0f)
    }

    fun `command block editor`() {
        val player = player()
        val session = player.session
        session.place("command_block")
        var opened = 0
        session.events.listen<OpenBlockEditorEvent> { opened++ }
        player.testEntryGamemode(Gamemodes.CREATIVE)
        player.abilities = Abilities(infiniteMaterials = true, invulnerable = true)
        player.permissionLevel = 2
        assertEquals(session.use(Directions.NORTH).kinds(), listOf(BlockInteractC2SP::class))
        assertEquals(opened, 1)
        assertEquals(player.swing.active?.hand, Hands.MAIN)

        val survival = player()
        survival.session.place("command_block")
        survival.session.events.listen<OpenBlockEditorEvent> { opened++ }
        assertEquals(survival.session.use(Directions.NORTH).hands(), listOf(Hands.MAIN, Hands.OFF))
        assertEquals(opened, 1)
        assertNull(survival.swing.active)
    }

    fun `light block consumes`() {
        val player = player()
        val session = player.session
        val light = session.place("light", "level" to "15", "waterlogged" to "false")
        player.testEntryGamemode(Gamemodes.CREATIVE)
        player.abilities = Abilities(infiniteMaterials = true, invulnerable = true)
        player.hold("light")
        player.hands.height[0] = 1.0f
        assertEquals(session.use(Directions.NORTH).kinds(), listOf(BlockInteractC2SP::class))
        assertNull(player.swing.active)
        assertEquals(player.hands.height[0], 0.0f)
        assertEquals(session.world[position], light)
        assertNull(session.world[position + Directions.NORTH])
    }

    private val waterPotion = mapOf("potion_contents" to mapOf("potion_id" to 0, "custom_color" to null, "custom_effects" to emptyList<Any>(), "custom_name" to null))

    fun `glass bottle on a water cauldron`() {
        val player = player()
        val session = player.session
        val cauldron = session.place("water_cauldron", "level" to "2")
        player.hold("glass_bottle", 4)
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertEquals(player.main?.count, 4)
        assertEquals(session.world[position], cauldron)
    }

    fun `water potion on a full water cauldron drinks`() {
        val player = player()
        val session = player.session
        session.place("water_cauldron", "level" to "3")
        player.hold("potion", components = waterPotion)
        assertEquals(session.use().kinds(), listOf(BlockInteractC2SP::class, UseItemC2SP::class))
        assertEquals(player.using?.hand, Hands.MAIN)

        val other = player()
        other.session.place("cauldron")
        other.hold("potion", components = waterPotion)
        assertEquals(other.session.use().hands(), listOf(Hands.MAIN))
        assertEquals(other.swing.active?.hand, Hands.MAIN)
        other.session.place("water_cauldron", "level" to "2")
        assertEquals(other.session.use().hands(), listOf(Hands.MAIN))
    }

    fun `bucket on a water cauldron below full`() {
        val player = player()
        val session = player.session
        session.place("water_cauldron", "level" to "2")
        player.hold("bucket")
        assertEquals(session.use().kinds(), listOf(BlockInteractC2SP::class, UseItemC2SP::class, BlockInteractC2SP::class))
        assertNull(player.swing.active)

        session.place("water_cauldron", "level" to "3")
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertEquals(player.main?.item?.identifier, minecraft("bucket"))
        session.place("powder_snow_cauldron", "level" to "2")
        assertEquals(session.use().kinds().size, 3)
        session.place("lava_cauldron")
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
    }

    fun `lava bucket under water`() {
        val player = player()
        val session = player.session
        session.tag(MinecraftTagTypes.FLUID, "water", "water")
        session.place("cauldron")
        session.world[position + Directions.UP] = session.state("water", "level" to "0")
        player.hold("lava_bucket")
        assertEquals(session.use(Directions.NORTH).hands(), listOf(Hands.MAIN))
        assertNull(player.swing.active)
        assertEquals(session.world[position], session.state("cauldron"))

        session.world[position + Directions.UP] = session.state("oak_slab", "type" to "bottom", "waterlogged" to "true")
        session.use(Directions.NORTH)
        assertNull(player.swing.active)

        session.world[position + Directions.UP] = null
        session.use(Directions.NORTH)
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertEquals(player.main?.item?.identifier, minecraft("lava_bucket"))
    }

    fun `lava bucket under a fluid the server tags as water`() {
        val player = player()
        val session = player.session
        session.tag(MinecraftTagTypes.FLUID, "water", "lava")
        session.place("cauldron")
        session.world[position + Directions.UP] = session.state("lava", "level" to "0")
        player.hold("lava_bucket")
        session.use(Directions.NORTH)
        assertNull(player.swing.active)

        session.world[position + Directions.UP] = session.state("water", "level" to "0")
        session.use(Directions.NORTH)
        assertEquals(player.swing.active?.hand, Hands.MAIN)
    }

    fun `dye removal and banners`() {
        val player = player()
        val session = player.session
        session.tag(MinecraftTagTypes.ITEM, "cauldron_can_remove_dye", "leather_helmet", "bucket")
        session.place("water_cauldron", "level" to "3")
        player.hold("leather_helmet")
        assertEquals(session.use().kinds(), listOf(BlockInteractC2SP::class, UseItemC2SP::class))
        player.hold("leather_helmet", components = mapOf("dyed_color" to 0x123456))
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        player.hold("bucket")
        assertEquals(session.use().kinds(), listOf(BlockInteractC2SP::class, UseItemC2SP::class, BlockInteractC2SP::class))

        player.hold("white_banner", components = mapOf("banner_patterns" to listOf(mapOf("pattern" to 1, "color" to 2), mapOf("pattern" to 3, "color" to 4))))
        val sounds = session.sounds()
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertEquals(player.main?.count, 1)
        assertTrue(sounds.played.isEmpty())
        player.hold("white_banner")
        session.use()
        assertEquals(session.world[position + Directions.UP]?.block?.identifier, minecraft("white_banner"))
        session.world[position + Directions.UP] = null
        player.hold("red_shulker_box")
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        player.hold("shulker_box")
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertEquals(session.world[position + Directions.UP]?.block?.identifier, minecraft("shulker_box"))
    }

    private fun PlaySession.particles() = LevelEventTestUtil.setup(this).first

    fun `shovel douses a lit campfire`() {
        val player = player()
        val session = player.session
        val particles = session.particles()
        session.tag(MinecraftTagTypes.ITEM, "douses_campfires", "iron_shovel")
        val properties = arrayOf("facing" to "north", "signal_fire" to "false", "waterlogged" to "false")
        session.place("campfire", "lit" to "true", *properties)
        player.hold("iron_shovel", components = mapOf("damage" to 3))
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertEquals(session.world[position], session.state("campfire", "lit" to "false", *properties))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertEquals(player.main, player.stack("iron_shovel", components = mapOf("damage" to 3)))
        assertEquals(particles.spawns.map { it.type }, List(20) { listOf(minecraft("campfire_cosy_smoke"), minecraft("smoke")) }.flatten())
        assertTrue(particles.spawns.all { it.position.x in 2.16..2.84 && it.position.z in 2.16..2.84 && it.position.y in 64.0..66.0 })

        particles.spawns.clear()
        session.place("soul_campfire", "lit" to "true", "facing" to "north", "signal_fire" to "true", "waterlogged" to "true")
        session.use()
        assertEquals(session.world[position], session.state("soul_campfire", "lit" to "false", "facing" to "north", "signal_fire" to "true", "waterlogged" to "true"))
        assertEquals(particles.spawns.count { it.type == minecraft("campfire_signal_smoke") }, 20)

        particles.spawns.clear()
        session.use()
        assertTrue(particles.spawns.isEmpty())
    }

    fun `shovel douse smoke is forced on the minimal particle setting`() {
        val player = player()
        val session = player.session
        // The shared test profiles must not carry Minimal into other tests.
        session::profiles.forceSet(createProfiles())
        val particles = session.particles()
        session.profiles.particle.status = ParticleStatuses.MINIMAL
        session.tag(MinecraftTagTypes.ITEM, "douses_campfires", "iron_shovel")
        val properties = arrayOf("facing" to "north", "signal_fire" to "false", "waterlogged" to "false")
        player.hold("iron_shovel")
        val random = object : Random(0L) {
            val bounds = ArrayList<Int>()
            override fun nextInt(bound: Int): Int {
                bounds += bound
                return 1
            }
        }
        LevelEventTestUtil.setRandom(session, random)
        session.place("campfire", "lit" to "true", *properties)
        session.use()
        assertEquals(random.bounds, List(20) { 10 })
        assertEquals(particles.spawns.map { it.type }, List(20) { minecraft("campfire_cosy_smoke") })
    }

    fun `campfire input consumes`() {
        val player = player()
        val session = player.session
        val particles = session.particles()
        val campfire = session.place("campfire", "lit" to "true", "facing" to "north", "signal_fire" to "false", "waterlogged" to "false")
        player.hold("beef", 3)
        assertEquals(session.use().kinds().size, 3)
        player.items.recipes.propertySets = mapOf(minecraft("campfire_input") to setOf(session.registries.item.getId(item(session, "beef"))))
        assertEquals(session.use().kinds(), listOf(BlockInteractC2SP::class))
        assertNull(player.swing.active)
        assertEquals(player.main?.count, 3)
        assertEquals(session.world[position], campfire)
        assertTrue(particles.spawns.isEmpty())

        player.hold(null)
        assertEquals(session.use().hands(), listOf(Hands.MAIN, Hands.OFF))
        player.items.recipes.propertySets = mapOf(minecraft("campfire_input") to setOf(0))
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertNull(player.swing.active)
    }

    private fun LocalPlayerEntity.food(food: Int, saturation: Float = 0.0f) {
        healthCondition = healthCondition.copy(hunger = food, saturation = saturation)
    }

    fun `eating cake`() {
        val player = player()
        val session = player.session
        session.place("cake", "bites" to "0")
        player.food(18)
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertEquals(player.healthCondition.hunger, 20)
        assertEquals(player.healthCondition.saturation.toDouble(), 0.4000000059604645)
        assertEquals(session.world[position], session.state("cake", "bites" to "1"))
        assertEquals(player.swing.active?.hand, Hands.MAIN)

        session.place("cake", "bites" to "6")
        player.food(10, 3.0f)
        session.use()
        assertEquals(player.healthCondition.hunger, 12)
        assertEquals(player.healthCondition.saturation.toDouble(), 3.4000000953674316)
        assertNull(session.world[position])
    }

    fun `full player and cake`() {
        val player = player()
        val session = player.session
        val cake = session.place("cake", "bites" to "2")
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertNull(player.swing.active)
        assertEquals(session.world[position], cake)

        player.hold("stone", 2)
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertEquals(session.world[position + Directions.UP], stone(session))
        assertEquals(session.world[position], cake)

        player.hold(null)
        player.testEntryGamemode(Gamemodes.CREATIVE)
        player.abilities = Abilities(invulnerable = true, infiniteMaterials = true)
        player.food(20, 19.8f)
        session.use(Directions.NORTH)
        assertEquals(player.healthCondition, player.healthCondition.copy(hunger = 20, saturation = 20.0f))
        assertEquals(session.world[position], session.state("cake", "bites" to "3"))
    }

    fun `candle on a cake`() {
        val player = player()
        val session = player.session
        session.tag(MinecraftTagTypes.ITEM, "candles", "candle", "red_candle")
        session.place("cake", "bites" to "0")
        player.hold("red_candle", 3)
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertEquals(session.world[position], session.state("red_candle_cake", "lit" to "false"))
        assertEquals(player.main?.count, 2)
        assertEquals(player.swing.active?.hand, Hands.MAIN)

        session.place("cake", "bites" to "1")
        player.food(18)
        session.use()
        assertEquals(session.world[position], session.state("cake", "bites" to "2"))
        assertEquals(player.main?.count, 2)

        player.food(20)
        session.use(Directions.NORTH)
        assertEquals(session.world[position], session.state("cake", "bites" to "2"))
    }

    fun `candle tags (other corrections-1 section 7)`() {
        val player = player()
        val session = player.session
        session.tag(MinecraftTagTypes.BLOCK, "candles", "candle", "white_candle")
        session.tag(MinecraftTagTypes.BLOCK, "candle_cakes", "candle_cake")
        player.hold("flint_and_steel")
        session.place("candle", "candles" to "1", "lit" to "false", "waterlogged" to "false")
        session.use()
        assertEquals(session.world[position], session.state("candle", "candles" to "1", "lit" to "true", "waterlogged" to "false"))
        assertNull(session.world[position + Directions.UP])

        session.world[position + Directions.NORTH + Directions.DOWN] = session.state("stone")
        session.place("candle", "candles" to "1", "lit" to "false", "waterlogged" to "true")
        session.use(Directions.NORTH)
        assertEquals(session.world[position], session.state("candle", "candles" to "1", "lit" to "false", "waterlogged" to "true"))
        assertEquals(session.world[position + Directions.NORTH]?.block?.identifier, minecraft("fire"))

        session.place("candle_cake", "lit" to "false")
        session.use()
        assertEquals(session.world[position], session.state("candle_cake", "lit" to "true"))

        session.tag(MinecraftTagTypes.ITEM, "candles", "white_candle")
        session.place("cake", "bites" to "0")
        player.hold("white_candle", 3)
        session.use()
        assertEquals(session.world[position], session.state("white_candle_cake", "lit" to "false"))

        session.tag(MinecraftTagTypes.ITEM, "candles")
        session.place("cake", "bites" to "0")
        player.food(18)
        session.use()
        assertEquals(session.world[position], session.state("cake", "bites" to "1"))
        assertEquals(player.main?.count, 2)
    }

    fun `dye removal tag before the per-item entries`() {
        val player = player()
        val session = player.session
        session.tag(MinecraftTagTypes.ITEM, "cauldron_can_remove_dye", "leather_chestplate")
        session.place("water_cauldron", "level" to "3")
        player.hold("leather_chestplate", components = mapOf("dyed_color" to 0x123456))
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        player.hold("leather_chestplate")
        assertEquals(session.use().kinds(), listOf(BlockInteractC2SP::class, UseItemC2SP::class))
    }

    fun `blowing out a candle cake`() {
        val player = player()
        val session = player.session
        val particles = session.particles()
        session.place("candle_cake", "lit" to "true")
        assertEquals(session.use(Directions.NORTH, hit = Vec3d(0.5, 0.75, 0.0625)).hands(), listOf(Hands.MAIN))
        assertEquals(session.world[position], session.state("candle_cake", "lit" to "false"))
        val smoke = particles.spawns.single()
        assertEquals(smoke.type, minecraft("smoke"))
        assertEquals(smoke.position, Vec3d(2.5, 65.0, 2.5))
        assertEquals(smoke.velocity, Vec3d(0.0, 0.10000000149011612, 0.0))
        assertEquals(player.swing.active?.hand, Hands.MAIN)

        val full = player()
        val other = full.session
        other.place("candle_cake", "lit" to "true")
        assertEquals(other.use(hit = Vec3d(0.5, 0.5, 0.5)).hands(), listOf(Hands.MAIN, Hands.OFF))
        assertEquals(other.world[position], other.state("candle_cake", "lit" to "true"))
        assertNull(full.swing.active)

        full.food(18)
        assertEquals(other.use(hit = Vec3d(0.5, 0.5, 0.5)).hands(), listOf(Hands.MAIN))
        assertEquals(full.healthCondition.hunger, 20)
        assertEquals(full.healthCondition.saturation.toDouble(), 0.4000000059604645)
        assertEquals(other.world[position], other.state("cake", "bites" to "1"))
    }

    fun `blowing out candles`() {
        val player = player()
        val session = player.session
        val particles = session.particles()
        session.place("candle", "candles" to "3", "lit" to "true", "waterlogged" to "false")
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertEquals(session.world[position], session.state("candle", "candles" to "3", "lit" to "false", "waterlogged" to "false"))
        assertEquals(particles.spawns.map { it.position }, listOf(Vec3d(2.5, 64.3125, 2.625), Vec3d(2.375, 64.4375, 2.5), Vec3d(2.5625, 64.5, 2.4375)))
        assertTrue(particles.spawns.all { it.type == minecraft("smoke") && it.velocity == Vec3d(0.0, 0.10000000149011612, 0.0) })

        val adventure = player()
        adventure.abilities = Abilities(mayBuild = false)
        val lit = adventure.session.place("candle", "candles" to "3", "lit" to "true", "waterlogged" to "false")
        assertEquals(adventure.session.use().hands(), listOf(Hands.MAIN, Hands.OFF))
        assertEquals(adventure.session.world[position], lit)
    }

    fun composter() {
        val player = player()
        val session = player.session
        val sounds = session.sounds()
        session.place("composter", "level" to "8")
        player.hold("stone", 2)
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertEquals(session.world[position], session.state("composter", "level" to "0"))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertTrue(sounds.played.isEmpty())
        assertEquals(player.main?.count, 2)

        val seeds = player()
        val composter = seeds.session.place("composter", "level" to "3")
        seeds.hold("wheat_seeds", 5)
        assertEquals(seeds.session.use().hands(), listOf(Hands.MAIN))
        assertEquals(seeds.session.world[position], composter)
        assertEquals(seeds.main?.count, 5)
        seeds.session.place("composter", "level" to "7")
        assertEquals(seeds.session.use().hands(), listOf(Hands.MAIN))
    }

    fun `empty main hand with an off-hand stone on a composter`() {
        val player = player()
        val session = player.session
        val composter = session.place("composter", "level" to "3")
        player.hold("stone", 2, EquipmentSlots.OFF_HAND)
        assertEquals(session.use().hands(), listOf(Hands.MAIN, Hands.OFF))
        assertEquals(session.world[position + Directions.UP], stone(session))
        assertEquals(session.world[position], composter)
        assertEquals(player.off?.count, 1)
    }

    private fun PlaySession.hive(level: Int = 5) = place("beehive", "facing" to "north", "honey_level" to "$level")

    fun `honey harvest`() {
        val player = player()
        val session = player.session
        val sounds = session.sounds()
        session.hive()
        player.hold("glass_bottle", 3)
        player.hands.height[0] = 1.0f
        assertEquals(session.use(Directions.NORTH).hands(), listOf(Hands.MAIN))
        assertEquals(player.main?.count, 2)
        assertTrue(PlayerInventoryOps(player.items.inventory).containsSameItemAndComponents(player.stack("honey_bottle")))
        assertEquals(sounds.played, listOf(Played(minecraft("item.bottle.fill"), Vec3d(0.5, 64.0, 0.5), 1.0f, 1.0f, SoundCategories.BLOCK)))
        assertEquals(session.world[position], session.state("beehive", "facing" to "north", "honey_level" to "0"))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertEquals(player.hands.height[0], 0.0f)

        val single = player()
        single.session.hive()
        single.hold("glass_bottle")
        single.hands.height[0] = 1.0f
        single.session.use(Directions.NORTH)
        assertEquals(single.main?.item?.identifier, minecraft("honey_bottle"))
        assertEquals(single.hands.height[0], 1.0f)

        val shears = player()
        shears.session.hive()
        shears.hold("shears")
        assertEquals(shears.session.use(Directions.NORTH).kinds(), listOf(BlockInteractC2SP::class, UseItemC2SP::class, BlockInteractC2SP::class))
        assertNull(shears.swing.active)
        assertEquals(shears.session.world[position], shears.session.state("beehive", "facing" to "north", "honey_level" to "5"))
    }

    class Draws : java.util.Random() {
        val bounds = ArrayList<Int>()
        var next = 0
        override fun nextInt(bound: Int): Int {
            bounds += bound
            return next
        }
    }

    private fun PlaySession.draws() = Draws().also { world::random.forceSet(it) }

    private val AABB_FIELD = EntityPhysics::class.java.getDeclaredField("aabb").apply { isAccessible = true }

    private fun PlaySession.bee(id: Int): Bee {
        val at = Vec3d(4.5, 64.0, 4.5)
        val bee = Bee.build(this, registries.entityType[Bee]!!, EntityData(this, Int2ObjectOpenHashMap()), at, EntityRotation.EMPTY)
        bee.startInit()
        world.entities.add(id, null, bee)
        AABB_FIELD.set(bee.physics, AABB(at.x - 0.35, at.y, at.z - 0.35, at.x + 0.35, at.y + 0.6, at.z + 0.35))
        return bee
    }

    private fun PlaySession.remote(id: Int, gamemode: Gamemodes = Gamemodes.SURVIVAL, at: Vec3d = Vec3d(3.5, 64.0, 3.5)): RemotePlayerEntity {
        val remote = RemotePlayerEntity(this, registries.entityType[PlayerEntity]!!, EntityData(this), at, EntityRotation.EMPTY, PlayerAdditional("Other"))
        remote.init()
        world.entities.add(id, UUID.randomUUID(), remote)
        remote.testGamemode(gamemode)
        AABB_FIELD.set(remote.physics, AABB(at.x - 0.3, at.y, at.z - 0.3, at.x + 0.3, at.y + 1.8, at.z + 0.3))
        return remote
    }

    private val occupants = listOf(mapOf("ticks_in_hive" to 10, "min_ticks_in_hive" to 600), mapOf("ticks_in_hive" to 20, "min_ticks_in_hive" to 600))

    private fun occupied(): LocalPlayerEntity {
        val player = player()
        val session = player.session
        session.tag(MinecraftTagTypes.BLOCK, "campfires", "campfire", "soul_campfire")
        session.hive()
        (session.world.getBlockEntity(position) as BeehiveBlockEntity).occupy(occupants)
        player.hold("glass_bottle", 8)
        return player
    }

    private fun LocalPlayerEntity.refill() = session.hive().also { hold("glass_bottle", 8) }
    private fun PlaySession.occupants() = (world.getBlockEntity(position) as BeehiveBlockEntity).bees.size

    fun `server hive draws nothing`() {
        val player = player()
        val session = player.session
        val draws = session.draws()
        session.hive()
        session.bee(20)
        session.remote(21)
        player.hold("glass_bottle", 2)
        session.use(Directions.NORTH)
        assertEquals(draws.bounds, emptyList<Int>())
        assertEquals(session.world[position], session.state("beehive", "facing" to "north", "honey_level" to "0"))
        assertEquals(session.world.entities.count { it is Bee }, 1)
    }

    fun `placed hive keeps its occupants`() {
        val player = player()
        val session = player.session
        session.world[position + Directions.DOWN] = stone(session)
        player.hold("beehive", components = mapOf("bees" to occupants))
        session.use(Directions.UP, at = position + Directions.DOWN)
        assertEquals(session.world[position]?.block?.identifier, minecraft("beehive"))
        assertEquals(session.occupants(), 2)
    }

    fun `smoke test`() {
        val player = occupied()
        val session = player.session
        val draws = session.draws()
        session.bee(20)
        session.world[BlockPosition(2, 62, 2)] = session.state("campfire", "lit" to "true", "facing" to "north", "signal_fire" to "false", "waterlogged" to "false")
        session.use(Directions.NORTH)
        assertEquals(draws.bounds, emptyList<Int>())
        assertEquals(session.world[position], session.state("beehive", "facing" to "north", "honey_level" to "0"))
        assertEquals(session.occupants(), 2)

        player.refill()
        session.world[BlockPosition(2, 63, 2)] = stone(session)
        session.world[BlockPosition(2, 62, 2)] = null
        session.world[BlockPosition(2, 61, 2)] = session.state("campfire", "lit" to "true", "facing" to "north", "signal_fire" to "false", "waterlogged" to "false")
        session.use(Directions.NORTH)
        assertEquals(draws.bounds, listOf(1))
    }

    fun `bee anger draws`() {
        val player = occupied()
        val session = player.session
        val draws = session.draws()
        session.use(Directions.NORTH)
        assertEquals(draws.bounds, emptyList<Int>())

        player.refill()
        val bee = session.bee(20)
        session.remote(21)
        draws.next = 1
        session.use(Directions.NORTH)
        assertEquals(draws.bounds, listOf(2))
        assertEquals(session.world[position], session.state("beehive", "facing" to "north", "honey_level" to "0"))
        assertEquals(session.world.entities.count { it is Bee }, 1)
        assertEquals(session.occupants(), 2)
        assertTrue(bee.target is RemotePlayerEntity)
    }

    fun `spectators are not counted`() {
        val player = occupied()
        val session = player.session
        val draws = session.draws()
        val bee = session.bee(20)
        session.remote(21, Gamemodes.SPECTATOR)
        session.use(Directions.NORTH)
        assertEquals(draws.bounds, listOf(1))
        assertTrue(bee.target === player)

        val far = occupied()
        val other = far.session
        val none = other.draws()
        other.bee(20)
        other.remote(21, Gamemodes.SPECTATOR)
        far.forceTeleport(Vec3d(30.5, 64.0, 30.5))
        other.use(Directions.NORTH)
        assertEquals(none.bounds, emptyList<Int>())
    }

    fun `creative players are no target`() {
        val player = occupied()
        val session = player.session
        val draws = session.draws()
        val bee = session.bee(20)
        player.testEntryGamemode(Gamemodes.CREATIVE)
        player.abilities = Abilities(invulnerable = true, infiniteMaterials = true)
        session.use(Directions.NORTH)
        assertEquals(draws.bounds, listOf(1))
        assertNull(bee.target)
        player.refill()
        session.use(Directions.NORTH)
        assertEquals(draws.bounds, listOf(1, 1))
    }

    fun `a valid target draws once`() {
        val player = occupied()
        val session = player.session
        val draws = session.draws()
        val bee = session.bee(20)
        session.use(Directions.NORTH)
        player.refill()
        session.use(Directions.NORTH)
        assertEquals(draws.bounds, listOf(1))
        assertTrue(bee.target === player)
    }

    private fun PlaySession.anchor(charges: Int) = state("respawn_anchor", "charges" to "$charges")

    fun `charging a respawn anchor`() {
        val player = player()
        val session = player.session
        val sounds = session.sounds()
        session.world[position] = session.anchor(2)
        player.hold("glowstone", 5)
        assertEquals(session.use(Directions.NORTH).hands(), listOf(Hands.MAIN))
        assertEquals(session.world[position], session.anchor(3))
        assertEquals(player.main?.count, 4)
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertTrue(sounds.played.isEmpty())

        val full = player()
        full.session.world[position] = full.session.anchor(4)
        full.hold("glowstone", 5)
        assertEquals(full.session.use(Directions.NORTH).hands(), listOf(Hands.MAIN))
        assertNull(full.swing.active)
        assertEquals(full.main?.count, 5)
        full.hold(null)
        full.session.world[position] = full.session.anchor(0)
        assertEquals(full.session.use(Directions.NORTH).hands(), listOf(Hands.MAIN, Hands.OFF))
    }

    fun `glowstone in the off hand`() {
        val player = player()
        val session = player.session
        session.world[position] = session.anchor(1)
        player.hold("glowstone", 2, EquipmentSlots.OFF_HAND)
        assertEquals(session.use().hands(), listOf(Hands.MAIN, Hands.OFF))
        assertEquals(session.world[position], session.anchor(2))
        assertEquals(player.off?.count, 1)
        assertEquals(player.swing.active?.hand, Hands.OFF)

        val stone = player()
        stone.session.world[position] = stone.session.anchor(1)
        stone.hold("stone", 3)
        stone.hold("glowstone", 2, EquipmentSlots.OFF_HAND)
        assertEquals(stone.session.use().hands(), listOf(Hands.MAIN))
        assertEquals(stone.session.world[position + Directions.UP], stone(stone.session))
        assertEquals(stone.session.world[position], stone.session.anchor(1))
        assertEquals(stone.off?.count, 2)
    }

    fun `flower pots`() {
        val player = player()
        val session = player.session
        session.place("flower_pot")
        player.hold("poppy", 2)
        assertEquals(session.use(Directions.NORTH).hands(), listOf(Hands.MAIN))
        assertEquals(session.world[position], session.state("potted_poppy"))
        assertEquals(player.main?.count, 1)
        assertEquals(player.swing.active?.hand, Hands.MAIN)

        player.hold("dandelion")
        assertEquals(session.use(Directions.NORTH).hands(), listOf(Hands.MAIN))
        assertEquals(session.world[position], session.state("potted_poppy"))
        assertEquals(player.main?.count, 1)

        player.hold(null)
        assertEquals(session.use(Directions.NORTH).hands(), listOf(Hands.MAIN))
        assertEquals(session.world[position], session.state("flower_pot"))
        assertTrue(PlayerInventoryOps(player.items.inventory).containsSameItemAndComponents(player.stack("poppy")))

        val stone = player()
        stone.session.place("flower_pot")
        stone.hold("stone", 2)
        assertEquals(stone.session.use().hands(), listOf(Hands.MAIN))
        assertNull(stone.swing.active)
        assertNull(stone.session.world[position + Directions.UP])
        assertEquals(stone.main?.count, 2)

        stone.hold("azalea", 2)
        stone.session.use()
        assertEquals(stone.session.world[position], stone.session.state("potted_azalea_bush"))
        stone.testEntryGamemode(Gamemodes.CREATIVE)
        stone.abilities = Abilities(invulnerable = true, infiniteMaterials = true)
        stone.session.place("flower_pot")
        stone.hold("flowering_azalea", 2)
        stone.session.use()
        assertEquals(stone.session.world[position], stone.session.state("potted_flowering_azalea_bush"))
        assertEquals(stone.main?.count, 2)
    }

    private fun front(path: String, rotation: Int?, facing: Directions?, player: Vec3d) = ContainerReactions.facesFront(ContainerReactions.playerAngle(player.x - 0.5, player.z - 0.5), ContainerReactions.signAngle(path, rotation, facing)!!)

    fun `sign facing side`() {
        assertTrue(front("oak_wall_hanging_sign", null, Directions.SOUTH, Vec3d(0.5, 64.0, 3.5)))
        assertEquals(ContainerReactions.playerAngle(0.0, 3.0), 0.0f)
        assertTrue(!front("oak_wall_hanging_sign", null, Directions.SOUTH, Vec3d(0.5, 64.0, -2.5)))
        assertTrue(front("oak_hanging_sign", 4, null, Vec3d(-2.5, 64.0, 0.5)))
        assertTrue(!front("oak_hanging_sign", 4, null, Vec3d(3.5, 64.0, 0.5)))
        assertEquals(ContainerReactions.signAngle("oak_hanging_sign", 8, null), -180.0f)
        assertTrue(front("oak_hanging_sign", 8, null, Vec3d(0.5, 64.0, -2.5)))
        val nine = ContainerReactions.signAngle("oak_hanging_sign", 9, null)!!
        assertEquals(nine, -157.5f)
        assertTrue(!ContainerReactions.facesFront(-67.5f + Math.scalb(1.0f, -17), nine))
        assertTrue(ContainerReactions.facesFront(-67.5f + Math.scalb(1.0f, -17) - 1.0e-4f, nine))
        assertTrue(ContainerReactions.facesFront(0.0f, ContainerReactions.signAngle("oak_hanging_sign", 12, null)!!))
        assertEquals(ContainerReactions.signAngle("oak_hanging_sign", 7, null), 157.5f)
    }

    fun `sweet berry bush`() {
        val player = player()
        val session = player.session
        session.place("sweet_berry_bush", "age" to "2")
        player.hold("bone_meal", 4)
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertEquals(player.swing.active?.hand, Hands.MAIN)

        val ripe = player()
        val bush = ripe.session.place("sweet_berry_bush", "age" to "3")
        val sounds = ripe.session.sounds()
        ripe.hold("bone_meal", 4)
        assertEquals(ripe.session.use().hands(), listOf(Hands.MAIN))
        assertEquals(ripe.session.world[position], bush)
        assertEquals(ripe.main?.count, 4)
        assertEquals(ripe.swing.active?.hand, Hands.MAIN)
        assertTrue(sounds.played.isEmpty())

        val young = player()
        young.session.place("sweet_berry_bush", "age" to "1")
        assertEquals(young.session.use().hands(), listOf(Hands.MAIN, Hands.OFF))
        assertNull(young.swing.active)
    }

    fun `cave vines`() {
        val player = player()
        val session = player.session
        val sounds = session.sounds()
        val plant = session.place("cave_vines_plant", "berries" to "true")
        assertEquals(session.use(Directions.NORTH).hands(), listOf(Hands.MAIN))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertEquals(session.world[position], plant)
        assertTrue(sounds.played.isEmpty())

        val stone = player()
        val vines = stone.session.place("cave_vines", "age" to "3", "berries" to "true")
        stone.hold("stone", 2)
        assertEquals(stone.session.use(Directions.NORTH).hands(), listOf(Hands.MAIN))
        assertEquals(stone.swing.active?.hand, Hands.MAIN)
        assertEquals(stone.session.world[position], vines)
        assertNull(stone.session.world[position + Directions.NORTH])
        assertEquals(stone.main?.count, 2)

        val bare = player()
        bare.session.place("cave_vines", "age" to "3", "berries" to "false")
        assertEquals(bare.session.use(Directions.NORTH).hands(), listOf(Hands.MAIN, Hands.OFF))
        assertNull(bare.swing.active)
    }

    private fun PlaySession.bookshelf(facing: String, vararg occupied: Int) = place("chiseled_bookshelf", "facing" to facing, *(0..5).map { "slot_${it}_occupied" to "${it in occupied}" }.toTypedArray())

    fun `chiseled bookshelf slots`() {
        assertEquals(ContainerReactions.slot(Directions.NORTH, Directions.NORTH, 0.2, 0.8, 0.0, 2, 3), 2)
        assertEquals(ContainerReactions.slot(Directions.EAST, Directions.EAST, 1.0, 0.3, 0.5, 2, 3), 4)
        assertEquals(ContainerReactions.slot(Directions.EAST, Directions.UP, 1.0, 0.3, 0.5, 2, 3), null)
        assertEquals(ContainerReactions.slot(Directions.SOUTH, Directions.SOUTH, 0.0, 0.0, 1.0, 2, 3), 3)
        assertEquals(ContainerReactions.slot(Directions.SOUTH, Directions.SOUTH, 1.0, 1.0, 1.0, 2, 3), 2)
        assertEquals(ContainerReactions.slot(Directions.WEST, Directions.WEST, 0.0, 0.5, 0.7, 1, 3), 2)
    }

    fun `chiseled bookshelf`() {
        val player = player()
        val session = player.session
        session.tag(MinecraftTagTypes.ITEM, "bookshelf_books", "book")
        val shelf = session.bookshelf("north", 0)
        player.hold("book", 2)
        assertEquals(session.use(Directions.NORTH, hit = Vec3d(0.2, 0.8, 0.0)).hands(), listOf(Hands.MAIN))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertEquals(session.world[position], shelf)
        assertEquals(player.main?.count, 2)

        val east = player()
        east.session.tag(MinecraftTagTypes.ITEM, "bookshelf_books", "book")
        east.session.bookshelf("east", 4)
        assertEquals(east.session.use(Directions.EAST, hit = Vec3d(1.0, 0.3, 0.5)).hands(), listOf(Hands.MAIN))
        assertEquals(east.swing.active?.hand, Hands.MAIN)
        val empty = player()
        empty.session.bookshelf("east", 4)
        assertEquals(empty.session.use(Directions.EAST, hit = Vec3d(1.0, 0.8, 0.5)).hands(), listOf(Hands.MAIN))
        assertNull(empty.swing.active)
        assertEquals(empty.session.use(Directions.UP, hit = Vec3d(0.5, 1.0, 0.5)).hands(), listOf(Hands.MAIN, Hands.OFF))

        east.hold("book")
        assertEquals(east.session.use(Directions.EAST, hit = Vec3d(1.0, 0.3, 0.5)).hands(), listOf(Hands.MAIN))
        assertEquals(east.session.use(Directions.UP, hit = Vec3d(0.5, 1.0, 0.5)).kinds(), listOf(BlockInteractC2SP::class, UseItemC2SP::class, BlockInteractC2SP::class))
    }

    fun shelves() {
        val player = player()
        val session = player.session
        session.place("oak_shelf", "facing" to "north", "powered" to "false", "waterlogged" to "false")
        assertEquals(session.use(Directions.NORTH).hands(), listOf(Hands.MAIN, Hands.OFF))
        assertNull(player.swing.active)
        player.hold("stone", 2)
        assertEquals(session.use(Directions.NORTH).hands(), listOf(Hands.MAIN))
        assertNull(player.swing.active)
        assertNull(session.world[position + Directions.NORTH])
        assertEquals(player.main?.count, 2)
    }

    fun `decorated pot`() {
        val player = player()
        val session = player.session
        val particles = session.particles()
        val pot = session.place("decorated_pot", "cracked" to "false", "facing" to "north", "waterlogged" to "false")
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertEquals(session.world[position], pot)
        assertTrue(particles.spawns.isEmpty())
    }

    fun vault() {
        val player = player()
        val session = player.session
        session.place("vault", "facing" to "north", "ominous" to "false", "vault_state" to "active")
        player.hold("stone", 2)
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertNull(player.swing.active)
        assertNull(session.world[position + Directions.UP])
        player.hold(null)
        assertEquals(session.use().hands(), listOf(Hands.MAIN, Hands.OFF))

        session.place("vault", "facing" to "north", "ominous" to "false", "vault_state" to "inactive")
        player.hold("trial_key")
        assertEquals(session.use().kinds(), listOf(BlockInteractC2SP::class, UseItemC2SP::class, BlockInteractC2SP::class))
    }

    fun beds() {
        val player = player()
        val session = player.session
        session.place("red_bed", "facing" to "north", "occupied" to "false", "part" to "foot")
        player.hold("stone", 2)
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertNull(player.swing.active)
        assertNull(session.world[position + Directions.UP])
        assertEquals(player.main?.count, 2)

        session.place("straw_bed", "facing" to "north", "occupied" to "false", "part" to "head")
        player.hold(null)
        player.hold("stone", 2, EquipmentSlots.OFF_HAND)
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertEquals(player.off?.count, 2)
    }

    private fun PlaySession.statue(name: String, pose: String = "star", waterlogged: Boolean = false) = place(name, "facing" to "north", "copper_golem_pose" to pose, "waterlogged" to "$waterlogged")

    fun `copper golem statues`() {
        val player = player()
        val session = player.session
        session.tag(MinecraftTagTypes.ITEM, "axes", "iron_axe")
        session.statue("copper_golem_statue")
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertEquals(session.world[position], session.state("copper_golem_statue", "facing" to "north", "copper_golem_pose" to "standing", "waterlogged" to "false"))

        session.statue("copper_golem_statue", waterlogged = true)
        player.hold("iron_axe")
        assertEquals(session.use().hands(), listOf(Hands.MAIN))
        assertEquals(session.world[position], session.state("water", "level" to "0"))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertTrue(session.world.entities.none { it.type.identifier == minecraft("copper_golem") })

        session.statue("copper_golem_statue")
        session.use()
        assertNull(session.world[position])

        player.hold("iron_axe", slot = EquipmentSlots.OFF_HAND)
        val waxed = session.statue("waxed_copper_golem_statue")
        assertEquals(session.use().kinds(), listOf(BlockInteractC2SP::class, UseItemC2SP::class, BlockInteractC2SP::class, UseItemC2SP::class))
        assertEquals(session.world[position], waxed)
        val exposed = session.statue("exposed_copper_golem_statue")
        assertEquals(session.use().kinds(), listOf(BlockInteractC2SP::class, UseItemC2SP::class, BlockInteractC2SP::class, UseItemC2SP::class))
        assertEquals(session.world[position], exposed)
    }

    fun `dragon egg`() {
        val player = player()
        val session = player.session
        val particles = session.particles()
        val egg = session.place("dragon_egg")
        assertEquals(session.use(Directions.NORTH).hands(), listOf(Hands.MAIN))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertEquals(session.world[position], egg)
        assertTrue(particles.spawns.isEmpty())
    }

    fun pumpkin() {
        val player = player()
        val session = player.session
        val pumpkin = session.place("pumpkin")
        player.hold("shears", components = mapOf("damage" to 5))
        assertEquals(session.use(Directions.NORTH).hands(), listOf(Hands.MAIN))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertEquals(session.world[position], pumpkin)
        assertEquals(player.main, player.stack("shears", components = mapOf("damage" to 5)))

        player.hold("stone", 2)
        session.use()
        assertEquals(session.world[position + Directions.UP], stone(session))
    }

    fun `lead on a fence`() {
        val player = player()
        val session = player.session
        session.place("oak_fence")
        player.hold("lead")
        assertEquals(session.use(Directions.NORTH).kinds(), listOf(BlockInteractC2SP::class, UseItemC2SP::class, BlockInteractC2SP::class))
        assertNull(player.swing.active)
    }

    fun `every pot content has a potted block`() {
        val session = player().session
        val potted = session.registries.block.filter { it.identifier.path.startsWith("potted_") }.map { it.identifier.path }.toSet()
        assertEquals(potted.size, 39)
        for (name in potted) {
            session.place(name)
            val player = session.player
            player.hold(null)
            session.use(Directions.NORTH)
            assertEquals(session.world[position], session.state("flower_pot"), name)
        }
    }
}
