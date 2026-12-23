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
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.banner.BannerBlockEntity
import org.libreblock.data.entities.block.BeehiveBlockEntity
import org.libreblock.data.entities.block.DecoratedPotBlockEntity
import org.libreblock.data.entities.block.container.storage.ChestBlockEntity
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.block.skull.SkullBlockEntity
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.predicates.AdventurePredicates
import org.libreblock.data.predicates.BlockEntitySave
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.blocks.updates.ShapeUpdates
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.chunk.update.WorldUpdateEvent
import org.libreblock.data.world.chunk.update.block.SingleBlockUpdate
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil.center
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.input.interaction.InteractionManager.Keys
import org.libreblock.input.interaction.InteractionSpecUtil.entity
import org.libreblock.input.interaction.InteractionSpecUtil.modify
import org.libreblock.input.interaction.InteractionSpecUtil.packets
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.block.BlockInteractC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PunchC2SP
import org.libreblock.protocol.packets.c2s.play.item.UseItemC2SP
import org.libreblock.protocol.packets.s2c.play.container.SetPlayerInventoryS2CP
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.ItemComponentCodecs
import org.libreblock.protocol.protocol.buffers.codec.NetworkCodec
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.test.testGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** block/adventure-predicates: action, placement override and held-stack vectors. */
@Test(groups = ["interaction"])
class AdventureActionIT {
    private fun modern(floor: Boolean = true): LocalPlayerEntity = InteractionSpecUtil.create().apply {
        session.registries.parent = CreativeTestUtil.vanilla
        session.features = CreativeTestUtil.VANILLA
        if (floor) for (x in -8..8) for (z in -8..8) session.world[BlockPosition(x, 63, z)] = state(session, "stone")
    }

    private fun state(session: PlaySession, name: String, vararg props: Pair<String, String>): BlockState {
        val block = session.registries.block[minecraft(name)] ?: error("Missing block $name")
        var state = block.states.default
        val manager = block.states as? PropertyStateManager ?: return state
        for ((name, value) in props) {
            val property = state.properties.keys.firstOrNull { it.name == name } ?: error("Missing property $name on $name")
            val resolved = manager.value(property, value) ?: error("Bad value $value for $name")
            state = state.withProperties(property to resolved)
        }
        return state
    }

    private fun property(state: BlockState, name: String): String? {
        val property = state.properties.keys.firstOrNull { it.name == name } ?: return null
        val manager = state.block.states as? PropertyStateManager ?: return state.properties[property]?.toString()?.lowercase()
        return manager.name(property, state.properties[property]!!)
    }

    private fun decode(session: PlaySession, id: String, value: Any?): Any? {
        val codec = ItemComponentCodecs[id] as NetworkCodec<Any?>
        val out = PlayOutByteBuffer(session)
        codec.write(out, value)
        return codec.read(PlayInByteBuffer(out.toArray(), session))
    }

    private fun prop(name: String, exact: String? = null, min: String? = null, max: String? = null) =
        linkedMapOf<String, Any?>("name" to name, "exact" to (exact != null), "value" to exact, "min" to min, "max" to max)

    private fun predicate(
        blocks: Any? = null,
        state: List<Map<String, Any?>>? = null,
        nbt: Any? = null,
        components: List<Map<String, Any?>> = emptyList(),
        predicates: List<Map<String, Any?>> = emptyList(),
    ) = linkedMapOf<String, Any?>("blocks" to blocks, "state" to state, "nbt" to nbt, "components" to components, "predicates" to predicates)

    private fun predicates(session: PlaySession, vararg alternatives: Map<String, Any?>): Any? =
        decode(session, "minecraft:can_break", alternatives.toList())

    private fun placeOn(session: PlaySession, vararg alternatives: Map<String, Any?>): Any? =
        decode(session, "minecraft:can_place_on", alternatives.toList())

    private fun blocks(session: PlaySession, vararg names: String) = Codecs.IdSet(null, names.map { session.registries.block.getId(session.registries.block[minecraft(it)]!!) }.toIntArray())

    private fun stack(
        session: PlaySession,
        name: String,
        count: Int = 1,
        components: Map<ResourceLocation, Any?> = emptyMap(),
    ): ItemStack = ItemStack(InteractionSpecUtil.item(session, name), count, components = ItemComponents(components))

    private fun canBreakStack(session: PlaySession, vararg alternatives: Map<String, Any?>): ItemStack =
        stack(session, "stone", components = mapOf(InteractionComponents.CAN_BREAK to predicates(session, *alternatives)))

    private fun allowStone(session: PlaySession) = predicate(blocks = blocks(session, "stone"))

    private fun presencePredicate(session: PlaySession, name: String = "custom_name") = linkedMapOf<String, Any?>(
        "direct" to false,
        "type" to BuiltinRegistries["data_component_type"].id(minecraft(name)),
        "value" to emptyMap<String, Any>(),
    )

    private fun directPredicate(session: PlaySession, name: String, value: Any?) = linkedMapOf<String, Any?>(
        "direct" to true,
        "type" to BuiltinRegistries["data_component_predicate_type"].id(minecraft(name)),
        "value" to value,
    )

    private fun LocalPlayerEntity.adventure() {
        testGamemode(Gamemodes.ADVENTURE)
        abilities = abilities.copy(mayBuild = false)
    }

    private fun LocalPlayerEntity.give(stack: ItemStack?, slot: EquipmentSlots = EquipmentSlots.MAIN_HAND) {
        items.inventory[slot] = stack
    }

    private fun LocalPlayerEntity.aim(position: BlockPosition, face: Directions = Directions.NORTH, hit: Vec3d? = null) {
        val current = session.world[position] ?: state(session, "air")
        val point = hit ?: Vec3d(position.x + 0.5 + face.x * 0.5, position.y + 0.5 + face.y * 0.5, position.z + 0.5 + face.z * 0.5)
        session.camera.target::result.forceSet(BlockTarget(point, 1.0, face, current, session.world.getBlockEntityOrNull(position), position))
    }

    private fun LocalPlayerEntity.sneak(sneak: Boolean = true) {
        input = PlayerMovementInput(sneak = sneak)
    }

    private fun PlaySession.actions(): List<String> = packets().mapNotNull { packet ->
        when (packet) {
            is BlockInteractC2SP -> "on ${packet.sequence}"
            is UseItemC2SP -> "use ${packet.sequence}"
            is PunchC2SP -> "punch"
            is PlayerActionC2SP -> when (packet.action) {
                PlayerActionC2SP.Actions.START_DIGGING -> "start ${packet.sequence}"
                PlayerActionC2SP.Actions.CHANGE_FACE -> "turn ${packet.sequence}"
                PlayerActionC2SP.Actions.CANCELLED_DIGGING -> "abort ${packet.sequence}"
                PlayerActionC2SP.Actions.FINISHED_DIGGING -> "stop ${packet.sequence}"
                else -> null
            }

            else -> null
        }
    }

    private fun LocalPlayerEntity.rate(state: BlockState, target: Float) {
        val base = session.camera.interactions.breaking.progress(state)
        require(base > 0.0f) { "Zero base progress" }
        modify(MinecraftAttributes.BLOCK_BREAK_SPEED, (target / base).toDouble() - 1.0)
    }

    private fun PlaySession.setInventory(player: LocalPlayerEntity, stack: ItemStack?) {
        val slot = player.items.hotbar
        val buffer = PlayOutByteBuffer(this).apply {
            writeVarInt(slot)
            writeItemStack(stack)
        }
        SetPlayerInventoryS2CP(PlayInByteBuffer(buffer.toArray(), this)).handle(this)
    }

    fun `outline main hand and attack denial`() {
        val off = modern().apply {
            adventure()
            session.world[BlockPosition(0, 65, 2)] = state(session, "stone")
            give(stack(session, "stone", components = mapOf(InteractionComponents.CAN_PLACE_ON to placeOn(session, predicate(blocks = blocks(session, "stone"))))), EquipmentSlots.OFF_HAND)
            aim(BlockPosition(0, 65, 2))
            session.packets()
            session.camera.interactions.attack.start()
            assertEquals(session.actions(), listOf("punch"))
            assertFalse(AdventurePredicates.outline(session, items.inventory[EquipmentSlots.MAIN_HAND], BlockPosition(0, 65, 2)))
            assertNotNull(session.world[BlockPosition(0, 65, 2)])
        }
        off.session.actions()
        val main = modern().apply {
            adventure()
            session.world[BlockPosition(0, 65, 2)] = state(session, "stone")
            give(stack(session, "stone", components = mapOf(InteractionComponents.CAN_PLACE_ON to placeOn(session, predicate(blocks = blocks(session, "stone"))))))
            aim(BlockPosition(0, 65, 2))
            session.packets()
            session.camera.interactions.attack.start()
            assertEquals(session.actions(), listOf("punch"))
            assertTrue(AdventurePredicates.outline(session, items.inventory[EquipmentSlots.MAIN_HAND], BlockPosition(0, 65, 2)))
            assertNotNull(session.world[BlockPosition(0, 65, 2)])
        }
    }

    fun `survival without build ability is not break restricted`() {
        val player = modern()
        player.abilities = player.abilities.copy(mayBuild = false)
        player.session.world[BlockPosition(0, 65, 2)] = state(player.session, "stone")
        assertFalse(player.session.camera.interactions.breaking.restricted(BlockPosition(0, 65, 2)))
    }

    fun `attack observes the block now at the hit position`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(0, 65, 2)
        session.world[position] = state(session, "stone")
        player.aim(position)
        session.world[position] = null
        session.packets()
        assertFalse(session.camera.interactions.attack.start())
        assertEquals(session.actions(), listOf("punch"))
        assertEquals(session.camera.interactions.missTime, 10)
        session.camera.interactions.missTime = 0
        session.camera.interactions.attack.continueAttack(true)
        assertEquals(session.actions(), emptyList<String>())
    }

    fun `disabled items and clicked blocks`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 3)
        session.world[position] = state(session, "oak_trapdoor", "open" to "false")
        player.aim(position)
        session.features = emptySet()
        player.give(stack(session, "stone"))
        session.packets()
        assertFalse(session.camera.interactions.attack.start())
        session.camera.interactions.use.start()
        assertEquals(session.actions(), emptyList<String>())

        player.give(null)
        session.camera.interactions.use.start()
        assertEquals(session.actions(), listOf("on 1"))
        assertEquals(property(session.world[position]!!, "open"), "false")
        assertNull(player.swing.active)
    }

    fun `placement draws one sound seed`() {
        val player = modern()
        val session = player.session
        session.registries.syncedData[minecraft("block_sound_set")] = mapOf(minecraft("stone") to mapOf("place_sound" to "minecraft:block.stone.place"))
        player.give(stack(session, "stone", 2))
        player.aim(BlockPosition(0, 63, 2), Directions.UP)
        session.world.soundSeeds.setSeed(7)
        session.camera.interactions.use.start()
        assertEquals(session.world[BlockPosition(0, 64, 2)]?.block?.identifier, minecraft("stone"))
        assertEquals(session.world.soundSeeds.nextLong(), java.util.Random(7).apply { nextLong() }.nextLong())
    }

    fun `block use equip animation for each ending`() {
        val player = modern()
        val session = player.session
        player.give(stack(session, "stone", 2))
        player.aim(BlockPosition(0, 63, 2), Directions.UP)
        player.hands.height[0] = 1.0f
        session.camera.interactions.use.start()
        assertEquals(session.world[BlockPosition(0, 64, 2)]?.block?.identifier, minecraft("stone"))
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 1)
        assertEquals(player.hands.height[0], 0.0f)

        player.aim(BlockPosition(1, 63, 2), Directions.UP)
        player.hands.height[0] = 1.0f
        session.camera.interactions.use.start()
        assertEquals(session.world[BlockPosition(1, 64, 2)]?.block?.identifier, minecraft("stone"))
        assertNull(player.items.inventory[EquipmentSlots.MAIN_HAND])
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertEquals(player.hands.height[0], 1.0f)

        player.testGamemode(Gamemodes.CREATIVE)
        player.abilities = player.abilities.copy(infiniteMaterials = true)
        player.give(stack(session, "stone", 2))
        player.aim(BlockPosition(2, 63, 2), Directions.UP)
        player.hands.height[0] = 1.0f
        session.camera.interactions.use.start()
        assertEquals(session.world[BlockPosition(2, 64, 2)]?.block?.identifier, minecraft("stone"))
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 2)
        assertEquals(player.hands.height[0], 0.0f)
    }

    private fun orePlayer(rate: Float): LocalPlayerEntity {
        val player = modern()
        val session = player.session
        player.adventure()
        val ore = state(session, "redstone_ore", "lit" to "false")
        session.world[BlockPosition(0, 65, 2)] = ore
        player.give(canBreakStack(session, predicate(blocks = blocks(session, "redstone_ore"), state = listOf(prop("lit", exact = "false")))))
        player.rate(ore, rate)
        player.aim(BlockPosition(0, 65, 2))
        return player
    }

    fun `unlit ore lights and denies destruction`() {
        val player = orePlayer(1.0f)
        val session = player.session
        val position = BlockPosition(0, 65, 2)
        session.packets()
        session.camera.interactions.attack.start()
        session.camera.interactions.attack.start()
        assertEquals(session.actions(), listOf("start 1", "punch", "punch"))
        assertEquals(property(session.world[position]!!, "lit"), "true")
    }

    fun `held ore continuation faces and completion denial`() {
        val player = orePlayer(0.5f)
        val session = player.session
        val position = BlockPosition(0, 65, 2)
        player.aim(position, Directions.NORTH)
        session.packets()
        session.camera.interactions.attack.continueAttack(true)
        assertEquals(session.actions(), listOf("start 1", "punch"))
        player.aim(position, Directions.EAST)
        session.camera.interactions.attack.continueAttack(true)
        assertEquals(session.actions(), listOf("turn 0", "punch"))
        session.camera.interactions.attack.continueAttack(true)
        assertEquals(session.actions(), listOf("stop 2", "punch"))
        assertEquals(property(session.world[position]!!, "lit"), "true")
        assertEquals(session.camera.interactions.breaking.progress, 0.0f)
        assertEquals(session.camera.interactions.breaking.delay, 5)
    }

    fun `fresh press and hold ore`() {
        val player = orePlayer(0.5f)
        val session = player.session
        val position = BlockPosition(0, 65, 2)
        player.aim(position, Directions.NORTH)
        session.packets()
        session.camera.interactions.attack.start()
        session.camera.interactions.attack.continueAttack(true)
        assertEquals(session.actions(), listOf("start 1", "punch", "punch"))
        assertEquals(session.camera.interactions.breaking.progress, 0.5f)
        player.aim(position, Directions.EAST)
        session.camera.interactions.attack.continueAttack(true)
        assertEquals(session.actions(), listOf("stop 2", "punch"))
        assertEquals(property(session.world[position]!!, "lit"), "true")
    }

    fun `denied switch keeps active break and later completion is denied`() {
        val player = modern()
        val session = player.session
        player.adventure()
        val position = BlockPosition(0, 65, 2)
        val stone = state(session, "stone")
        session.world[position] = stone
        player.give(canBreakStack(session, predicate(blocks = blocks(session, "stone"))))
        player.rate(stone, 0.5f)
        player.aim(position, Directions.NORTH)
        session.packets()
        session.camera.interactions.attack.start()
        session.camera.interactions.attack.continueAttack(true)
        assertEquals(session.camera.interactions.breaking.progress, 0.5f)
        val dirt = BlockPosition(1, 65, 2)
        session.world[dirt] = state(session, "dirt")
        player.aim(dirt, Directions.NORTH)
        session.packets()
        session.camera.interactions.attack.continueAttack(true)
        assertTrue(session.actions().isEmpty())
        assertTrue(session.camera.interactions.breaking.destroying)
        assertEquals(session.camera.interactions.breaking.progress, 0.5f)
        session.world[position] = state(session, "dirt")
        player.aim(position, Directions.NORTH)
        session.camera.interactions.attack.continueAttack(true)
        assertEquals(session.actions(), listOf("stop 2", "punch"))
        assertEquals(session.world[position], state(session, "dirt"))
    }

    fun `trapdoor reaction before item gate`() {
        val position = BlockPosition(2, 64, 3)
        val normal = modern().apply {
            adventure()
            session.world[position] = state(session, "oak_trapdoor", "open" to "false")
            give(stack(session, "stone"))
            aim(position)
            session.packets()
            session.camera.interactions.use.start()
            assertEquals(session.actions(), listOf("on 1"))
            assertEquals(property(session.world[position]!!, "open"), "true")
            assertEquals(swing.active?.hand, Hands.MAIN)
        }
        val sneaking = modern().apply {
            adventure()
            sneak()
            session.world[position] = state(session, "oak_trapdoor", "open" to "false")
            give(stack(session, "stone"))
            aim(position)
            session.packets()
            session.camera.interactions.use.start()
            assertEquals(session.actions(), listOf("on 1", "use 2", "on 3"))
            assertEquals(property(session.world[position]!!, "open"), "false")
            assertNull(swing.active)
        }
    }

    private fun framePlayer(permit: String?): Pair<LocalPlayerEntity, BlockPosition> {
        val player = modern()
        val session = player.session
        player.adventure()
        val position = BlockPosition(2, 64, 3)
        session.world[position] = state(session, "white_carpet")
        session.world[position + Directions.UP] = null
        val stack = stack(session, "item_frame", 2, mapOf(InteractionComponents.CAN_PLACE_ON to placeOn(session, predicate(blocks = blocks(session, permit ?: "white_carpet")))))
        player.give(stack)
        player.aim(position, Directions.UP)
        return player to position
    }

    fun `item frames consume or pass`() {
        val (supported, position) = framePlayer(null)
        val session = supported.session
        session.packets()
        session.camera.interactions.use.start()
        assertEquals(session.actions(), listOf("on 1"))
        assertNull(supported.swing.active)
        assertEquals(supported.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 2)
        assertTrue(session.world.entities.none { it.type.identifier.path.endsWith("item_frame") })

        val (denied, deniedPos) = framePlayer("air")
        val deniedSession = denied.session
        deniedSession.world[deniedPos] = state(deniedSession, "white_carpet")
        denied.aim(deniedPos, Directions.UP)
        deniedSession.packets()
        deniedSession.camera.interactions.use.start()
        assertEquals(deniedSession.actions(), listOf("on 1", "use 2", "on 3"))
        assertNull(denied.swing.active)
        assertEquals(denied.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 2)
    }

    fun `the Fixed tag of a frame item does not replace its support`() {
        for (block in listOf("short_grass", "stone")) {
            val player = modern()
            val session = player.session
            val position = BlockPosition(2, 64, 3)
            session.world[position] = state(session, block)
            player.give(stack(session, "item_frame", 2, mapOf(minecraft("entity_data") to mapOf("entity_type" to session.registries.entityType.getId(session.registries.entityType[minecraft("item_frame")]!!), "data" to mapOf("Fixed" to 1.toByte())))))
            player.aim(position, Directions.NORTH)
            session.packets()
            session.camera.interactions.use.start()
            assertEquals(player.swing.active != null, block == "stone")
            assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, if (block == "stone") 1 else 2)
            assertTrue(session.world.entities.none { it.type.identifier.path == "item_frame" })
        }
    }

    fun `item frame prerequisite failure and offhand use`() {
        val height = modern()
        val hs = height.session
        height.adventure()
        val high = BlockPosition(2, hs.world.dimension.maxY, 3)
        hs.world[high] = state(hs, "stone")
        height.give(stack(hs, "item_frame", 2, mapOf(InteractionComponents.CAN_PLACE_ON to placeOn(hs, predicate(blocks = blocks(hs, "stone"))))))
        height.aim(high, Directions.UP)
        hs.packets()
        hs.camera.interactions.use.start()
        assertEquals(hs.actions(), listOf("on 1"))
        assertNull(height.swing.active)
        assertEquals(height.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 2)

        val offhand = modern()
        val os = offhand.session
        offhand.adventure()
        val pos = BlockPosition(2, 64, 3)
        os.world[pos] = state(os, "stone")
        os.world[pos + Directions.UP] = null
        offhand.give(stack(os, "item_frame", 2, mapOf(InteractionComponents.CAN_PLACE_ON to placeOn(os, predicate(blocks = blocks(os, "stone"))))), EquipmentSlots.OFF_HAND)
        offhand.aim(pos, Directions.UP)
        os.packets()
        os.camera.interactions.use.start()
        assertEquals(os.actions(), listOf("on 1", "on 2"))
        assertEquals(offhand.swing.active?.hand, Hands.OFF)
        assertEquals(offhand.items.inventory[EquipmentSlots.OFF_HAND]?.count, 1)
        assertTrue(os.world.entities.none { it.type.identifier.path.endsWith("item_frame") })
    }

    private fun LocalPlayerEntity.aimAboveFence(position: BlockPosition, pitch: Float = 90f) {
        forceTeleport(Vec3d(position.x + 0.5, position.y + 2.0, position.z + 0.5))
        physics.forceSetRotation(org.libreblock.data.entities.EntityRotation(0.0f, pitch))
        val hit = session.camera.target.fluidRay(org.libreblock.camera.target.TargetHandler.FluidModes.NONE) as BlockTarget
        session.camera.target::result.forceSet(hit)
    }

    private fun fencePermission(session: PlaySession, north: String = "true", waterlogged: String? = "false") = predicate(
        blocks = blocks(session, "oak_fence"),
        state = listOfNotNull(
            prop("north", exact = north),
            waterlogged?.let { prop("waterlogged", exact = it) },
        ),
    )

    fun `water bucket fence permission and pickup`() {
        val position = BlockPosition(2, 64, 3)
        val player = modern()
        val session = player.session
        player.adventure()
        val fence = state(session, "oak_fence", "north" to "true", "waterlogged" to "false")
        session.world[position] = fence
        player.give(stack(session, "water_bucket", 1, mapOf(InteractionComponents.CAN_PLACE_ON to placeOn(session, fencePermission(session)))))
        player.aimAboveFence(position)
        session.packets()
        session.camera.interactions.use.start()
        assertEquals(session.actions(), listOf("on 1", "use 2"))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertEquals(session.world[position], fence)
        assertTrue(session.predictions.size == 0)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.item?.identifier, minecraft("bucket"))
        assertTrue(player.items.inventory[EquipmentSlots.MAIN_HAND]?.components?.added?.isEmpty() == true)

        val denied = modern()
        val ds = denied.session
        denied.adventure()
        ds.world[position] = fence
        denied.give(stack(ds, "water_bucket", 1, mapOf(InteractionComponents.CAN_PLACE_ON to placeOn(ds, fencePermission(ds, north = "low")))))
        denied.aimAboveFence(position)
        ds.packets()
        ds.camera.interactions.use.start()
        assertEquals(ds.actions(), listOf("on 1", "use 2", "on 3"))
        assertNull(denied.swing.active)
        assertEquals(ds.world[position], fence)
        assertEquals(denied.items.inventory[EquipmentSlots.MAIN_HAND]?.item?.identifier, minecraft("water_bucket"))
    }

    fun `water bucket sneaking retry places above`() {
        val position = BlockPosition(2, 64, 3)
        val player = modern()
        val session = player.session
        player.adventure()
        player.sneak()
        val fence = state(session, "oak_fence", "north" to "true", "waterlogged" to "false")
        session.world[position] = fence
        player.give(stack(session, "water_bucket", 1, mapOf(InteractionComponents.CAN_PLACE_ON to placeOn(session, fencePermission(session, waterlogged = null)))))
        player.aimAboveFence(position)
        session.packets()
        session.camera.interactions.use.start()
        assertEquals(session.actions(), listOf("on 1", "use 2"))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertEquals(session.world[position], fence)
        assertEquals(session.world[position + Directions.UP]!!.block.identifier, minecraft("water"))
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.item?.identifier, minecraft("bucket"))
    }

    fun `secondary may use item with build ability`() {
        val player = modern()
        val session = player.session
        player.forceTeleport(Vec3d(0.5, 64.0, 0.5))
        player.physics.forceSetRotation(org.libreblock.data.entities.EntityRotation(0.0f, 0.0f))
        val source = BlockPosition(0, 65, 2)
        val stone = BlockPosition(0, 65, 4)
        session.world[source] = state(session, "water")
        session.world[stone] = state(session, "stone")
        player.give(stack(session, "bucket", 1))
        session.camera.target::result.forceSet(BlockTarget(Vec3d(0.5, 65.6, 4.0), 1.0, Directions.NORTH, session.world[stone]!!, null, stone))
        session.packets()
        session.camera.interactions.use.start()
        assertEquals(session.actions(), listOf("on 1", "use 2"))
        assertNull(session.world[source])
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.item?.identifier, minecraft("water_bucket"))
    }

    fun `secondary may use item denies without permission`() {
        val player = modern()
        val session = player.session
        player.adventure()
        player.forceTeleport(Vec3d(0.5, 64.0, 0.5))
        player.physics.forceSetRotation(org.libreblock.data.entities.EntityRotation(0.0f, 0.0f))
        val source = BlockPosition(0, 65, 2)
        val stone = BlockPosition(0, 65, 4)
        session.world[source] = state(session, "water")
        session.world[stone] = state(session, "stone")
        player.give(stack(session, "bucket", 1))
        session.camera.target::result.forceSet(BlockTarget(Vec3d(0.5, 65.6, 4.0), 1.0, Directions.NORTH, session.world[stone]!!, null, stone))
        session.packets()
        session.camera.interactions.use.start()
        assertEquals(session.actions(), listOf("on 1", "use 2", "on 3"))
        assertNotNull(session.world[source])
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.item?.identifier, minecraft("bucket"))
        assertNull(player.swing.active)
    }

    fun `empty bucket pickup source and waterlogged fence`() {
        val player = modern()
        val session = player.session
        player.adventure()
        player.forceTeleport(Vec3d(0.5, 64.0, 0.5))
        player.physics.forceSetRotation(org.libreblock.data.entities.EntityRotation(0.0f, 0.0f))
        val source = BlockPosition(0, 65, 2)
        val stone = BlockPosition(0, 65, 4)
        session.world[source] = state(session, "water")
        session.world[stone] = state(session, "stone")
        player.give(stack(session, "bucket", 1, mapOf(InteractionComponents.CAN_PLACE_ON to placeOn(session, predicate(blocks = blocks(session, "water"))))))
        val stoneTarget = BlockTarget(Vec3d(0.5, 65.6, 4.0), 1.0, Directions.NORTH, session.world[stone]!!, null, stone)
        session.camera.target::result.forceSet(stoneTarget)
        session.packets()
        session.camera.interactions.use.start()
        assertEquals(session.actions(), listOf("on 1", "use 2"))
        assertNull(session.world[source])
        assertEquals(session.world[stone]!!.block.identifier, minecraft("stone"))
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.item?.identifier, minecraft("water_bucket"))
        assertEquals(player.swing.active?.hand, Hands.MAIN)

        val wet = modern()
        val ws = wet.session
        wet.adventure()
        wet.forceTeleport(Vec3d(0.5, 64.0, 0.5))
        wet.physics.forceSetRotation(org.libreblock.data.entities.EntityRotation(0.0f, 0.0f))
        val fencePos = BlockPosition(0, 65, 2)
        val fence = state(ws, "oak_fence", "north" to "true", "waterlogged" to "true")
        ws.world[fencePos] = fence
        wet.give(stack(ws, "bucket", 1, mapOf(InteractionComponents.CAN_PLACE_ON to placeOn(ws, fencePermission(ws, waterlogged = "true")))))
        val hit = ws.camera.target.fluidRay(org.libreblock.camera.target.TargetHandler.FluidModes.SOURCE_ONLY) as BlockTarget
        ws.camera.target::result.forceSet(hit)
        ws.packets()
        ws.camera.interactions.use.start()
        assertEquals(ws.actions(), listOf("on 1", "use 2"))
        assertEquals(property(ws.world[fencePos]!!, "waterlogged"), "false")
        assertEquals(property(ws.world[fencePos]!!, "north"), "true")
        assertEquals(wet.items.inventory[EquipmentSlots.MAIN_HAND]?.item?.identifier, minecraft("water_bucket"))
    }

    private fun slabPlayer(count: Int, permissionType: String?, overrides: List<Pair<String, String>> = emptyList()): Pair<LocalPlayerEntity, BlockPosition> {
        val player = modern()
        val session = player.session
        player.adventure()
        val position = BlockPosition(2, 64, 3)
        session.world[position] = state(session, "stone_slab", "type" to "bottom", "waterlogged" to "false")
        val canPlace = if (permissionType == null) {
            placeOn(session, predicate(blocks = blocks(session, "stone_slab")))
        } else {
            placeOn(session, predicate(blocks = blocks(session, "stone_slab"), state = listOf(prop("type", exact = permissionType))))
        }
        val components = LinkedHashMap<ResourceLocation, Any?>()
        components[InteractionComponents.CAN_PLACE_ON] = canPlace
        if (overrides.isNotEmpty()) components[InteractionComponents.BLOCK_STATE] = overrides.map { linkedMapOf("name" to it.first, "value" to it.second) }
        player.give(stack(session, "stone_slab", count, components))
        val hit = Vec3d(position.x + 0.5, position.y + 0.5, position.z + 0.5)
        player.aim(position, Directions.UP, hit)
        return player to position
    }

    fun `slab merging and overrides`() {
        val (player, position) = slabPlayer(2, "bottom")
        val session = player.session
        session.packets()
        session.camera.interactions.use.start()
        session.camera.interactions.use.start()
        assertEquals(session.actions(), listOf("on 1", "on 2", "use 3", "on 4"))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 1)
        assertEquals(property(session.world[position]!!, "type"), "double")
        assertEquals(property(session.world[position]!!, "waterlogged"), "false")
        assertNull(session.world[position + Directions.UP])
        assertEquals(session.predictions.size, 1)
        assertEquals(session.predictions[position]?.sequence, 1)

        val (any, anyPos) = slabPlayer(2, null)
        val asession = any.session
        asession.packets()
        asession.camera.interactions.use.start()
        asession.camera.interactions.use.start()
        assertEquals(asession.actions(), listOf("on 1", "on 2"))
        assertEquals(property(asession.world[anyPos]!!, "type"), "double")
        assertEquals(property(asession.world[anyPos + Directions.UP]!!, "type"), "bottom")
        assertNull(any.items.inventory[EquipmentSlots.MAIN_HAND])

        val (bottom, bottomPos) = slabPlayer(2, "bottom", listOf("type" to "bottom"))
        val bsession = bottom.session
        bsession.packets()
        bsession.camera.interactions.use.start()
        bsession.camera.interactions.use.start()
        assertEquals(bsession.actions(), listOf("on 1", "on 2"))
        assertNull(bottom.items.inventory[EquipmentSlots.MAIN_HAND])
        assertEquals(property(bsession.world[bottomPos]!!, "type"), "bottom")
        assertEquals(bsession.predictions[bottomPos]?.sequence, 2)
        assertEquals(property(bsession.predictions[bottomPos]!!.state!!, "type"), "bottom")

        val (mixed, mixedPos) = slabPlayer(2, "bottom", listOf("type" to "single", "waterlogged" to "true", "extra" to "1"))
        val msession = mixed.session
        msession.packets()
        msession.camera.interactions.use.start()
        msession.camera.interactions.use.start()
        assertEquals(msession.actions(), listOf("on 1", "on 2", "use 3", "on 4"))
        assertEquals(mixed.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 1)
        assertEquals(property(msession.world[mixedPos]!!, "type"), "double")
        assertEquals(property(msession.world[mixedPos]!!, "waterlogged"), "true")

        val (single, singlePos) = slabPlayer(1, "bottom")
        val ssession = single.session
        ssession.packets()
        ssession.camera.interactions.use.start()
        ssession.camera.interactions.use.start()
        assertEquals(ssession.actions(), listOf("on 1", "on 2", "on 3"))
        assertEquals(property(ssession.world[singlePos]!!, "type"), "double")
        assertNull(single.items.inventory[EquipmentSlots.MAIN_HAND])
        assertNull(single.items.inventory[EquipmentSlots.OFF_HAND])
    }

    private fun placementPlayer(blockItem: String, components: Map<ResourceLocation, Any?> = emptyMap(), creativeOperator: Boolean = false): Triple<LocalPlayerEntity, BlockPosition, BlockPosition> {
        val player = modern(floor = false)
        val session = player.session
        if (!creativeOperator) {
            // survival can build
        } else {
            player.testGamemode(Gamemodes.CREATIVE)
            player.abilities = player.abilities.copy(infiniteMaterials = true, mayBuild = true)
            player.permissionLevel = 2
        }
        val floor = BlockPosition(2, 64, 3)
        val placed = floor + Directions.UP
        session.world[floor] = state(session, "stone")
        player.give(stack(session, blockItem, 1, components))
        player.aim(floor, Directions.UP)
        return Triple(player, floor, placed)
    }

    private fun countUpdates(session: PlaySession, position: BlockPosition): () -> Int {
        var count = 0
        session.events.listen<WorldUpdateEvent> { event ->
            val update = event.update
            if (update is SingleBlockUpdate && update.position == position) count++
        }
        return { count }
    }

    fun `placement ignores removed entities`() {
        val (player, _, placed) = placementPlayer("stone")
        val session = player.session
        val entity = session.entity(AABB(2.1, 65.1, 3.1, 2.9, 65.9, 3.9))
        session.camera.interactions.use.start()
        assertNull(session.world[placed])
        entity.removed = true
        session.camera.interactions.use.start()
        assertEquals(session.world[placed]?.block?.identifier, minecraft("stone"))
    }

    fun `placement overrides and test block mode`() {
        val (slab, _, slabPos) = placementPlayer("stone_slab", mapOf(InteractionComponents.BLOCK_STATE to listOf(
            mapOf("name" to "type", "value" to "single"),
            mapOf("name" to "waterlogged", "value" to "true"),
            mapOf("name" to "extra", "value" to "1"),
        )))
        val sUpdates = countUpdates(slab.session, slabPos)
        slab.session.packets()
        slab.session.camera.interactions.use.start()
        assertEquals(slabsOrUpdate(slab.session.world[slabPos]), "slab")
        assertEquals(property(slab.session.world[slabPos]!!, "type"), "bottom")
        assertEquals(property(slab.session.world[slabPos]!!, "waterlogged"), "true")
        assertEquals(sUpdates(), 2)

        val (repeater, _, repeaterPos) = placementPlayer("repeater", mapOf(InteractionComponents.BLOCK_STATE to listOf(
            mapOf("name" to "facing", "value" to "up"),
            mapOf("name" to "delay", "value" to "+03"),
            mapOf("name" to "powered", "value" to "TRUE"),
            mapOf("name" to "Facing", "value" to "east"),
        )))
        val rUpdates = countUpdates(repeater.session, repeaterPos)
        repeater.session.packets()
        repeater.session.camera.interactions.use.start()
        val repeaterState = repeater.session.world[repeaterPos]!!
        assertEquals(property(repeaterState, "facing"), "north")
        assertEquals(property(repeaterState, "delay"), "3")
        assertEquals(property(repeaterState, "powered"), "false")
        assertEquals(rUpdates(), 2)

        val (repeatInvalid, _, invalidPos) = placementPlayer("repeater", mapOf(InteractionComponents.BLOCK_STATE to listOf(
            mapOf("name" to "delay", "value" to "4"),
            mapOf("name" to "delay", "value" to "5"),
            mapOf("name" to "powered", "value" to "false"),
        )))
        val iUpdates = countUpdates(repeatInvalid.session, invalidPos)
        repeatInvalid.session.packets()
        repeatInvalid.session.camera.interactions.use.start()
        val invalidState = repeatInvalid.session.world[invalidPos]!!
        assertEquals(property(invalidState, "delay"), "1")
        assertEquals(iUpdates(), 1)

        val (log, _, logPos) = placementPlayer("test_block", mapOf(InteractionComponents.BLOCK_STATE to listOf(mapOf("name" to "mode", "value" to "log"))), creativeOperator = true)
        val lUpdates = countUpdates(log.session, logPos)
        log.session.packets()
        log.session.camera.interactions.use.start()
        assertEquals(property(log.session.world[logPos]!!, "mode"), "log")
        assertEquals(lUpdates(), 1)

        val (compare, _, comparePos) = placementPlayer("test_block", mapOf(InteractionComponents.BLOCK_STATE to listOf(mapOf("name" to "mode", "value" to "compare"))), creativeOperator = true)
        val cUpdates = countUpdates(compare.session, comparePos)
        compare.session.packets()
        compare.session.camera.interactions.use.start()
        assertEquals(property(compare.session.world[comparePos]!!, "mode"), "start")
        assertEquals(cUpdates(), 1)
    }

    fun `block state override runs neighbor shape updates`() {
        val (player, _, placed) = placementPlayer("oak_stairs", mapOf(InteractionComponents.BLOCK_STATE to listOf(
            mapOf("name" to "facing", "value" to "east"),
        )))
        val session = player.session
        val neighbor = placed + Directions.NORTH
        session.world[neighbor] = state(session, "oak_stairs", "facing" to "south", "half" to "bottom", "shape" to "straight")
        session.world.neighborShapeUpdater = ShapeUpdates.UPDATER
        session.camera.interactions.use.start()
        assertEquals(property(session.world[placed]!!, "facing"), "east")
        assertEquals(property(session.world[neighbor]!!, "shape"), "outer_left")
    }

    private fun slabsOrUpdate(state: BlockState?): String = if (state?.block?.identifier == minecraft("stone_slab")) "slab" else "other"

    private fun holdStone(session: PlaySession, player: LocalPlayerEntity, stack: ItemStack, position: BlockPosition): LocalPlayerEntity {
        player.adventure()
        val stone = state(session, "stone")
        session.world[position] = stone
        player.give(stack)
        player.rate(stone, 0.5f)
        player.aim(position, Directions.NORTH)
        session.packets()
        session.camera.interactions.attack.start()
        session.camera.interactions.attack.continueAttack(true)
        session.actions()
        assertEquals(session.camera.interactions.breaking.progress, 0.5f)
        return player
    }

    fun `held stack replacement identity cases`() {
        val position = BlockPosition(0, 65, 2)
        fun restartCase(expectRemoved: Boolean = false, stack: (PlaySession) -> ItemStack) {
            val player = modern()
            val session = player.session
            val stack = stack(session)
            holdStone(session, player, stack, position)
            session.setInventory(player, stack)
            session.packets()
            session.camera.interactions.attack.continueAttack(true)
            if (expectRemoved) {
                assertEquals(session.actions(), listOf("stop 2", "punch"))
                assertNull(session.world[position])
            } else {
                assertEquals(session.actions(), listOf("abort 0", "start 2", "punch"))
                assertEquals(session.camera.interactions.breaking.progress, 0.0f)
                assertTrue(session.camera.interactions.breaking.destroying)
                assertNotNull(session.world[position])
            }
        }

        // presence test for custom_name
        restartCase { session ->
            canBreakStack(session, predicate(blocks = blocks(session, "stone"), predicates = listOf(presencePredicate(session))))
        }
        // partial enchantments empty / stored_enchantments one empty test
        restartCase { session ->
            canBreakStack(session, predicate(blocks = blocks(session, "stone"), predicates = listOf(directPredicate(session, "enchantments", emptyList<Any>()))))
        }
        restartCase { session ->
            canBreakStack(session, predicate(blocks = blocks(session, "stone"), predicates = listOf(directPredicate(session, "stored_enchantments", listOf(emptyMap<String, Any>())))))
        }
        // empty contains/count
        restartCase { session ->
            canBreakStack(session, predicate(blocks = blocks(session, "stone"), predicates = listOf(directPredicate(session, "container", mapOf("items" to mapOf("contains" to emptyList<Any>()))))))
        }
        restartCase { session ->
            canBreakStack(session, predicate(blocks = blocks(session, "stone"), predicates = listOf(directPredicate(session, "container", mapOf("items" to mapOf("count" to emptyList<Any>()))))))
        }
        // presence in unreached alternative
        restartCase { session ->
            canBreakStack(session, predicate(blocks = blocks(session, "stone")), predicate(blocks = blocks(session, "dirt"), predicates = listOf(presencePredicate(session))))
        }
        // presence only in can_place_on
        restartCase { session ->
            stack(session, "stone", components = mapOf(
                InteractionComponents.CAN_BREAK to predicates(session, predicate(blocks = blocks(session, "stone"))),
                InteractionComponents.CAN_PLACE_ON to placeOn(session, predicate(blocks = blocks(session, "stone"), predicates = listOf(presencePredicate(session)))),
            ))
        }
        // nested in container item test
        restartCase { session ->
            val itemTest = mapOf("predicates" to mapOf("minecraft:custom_name" to emptyMap<String, Any>()))
            canBreakStack(session, predicate(blocks = blocks(session, "stone"), predicates = listOf(directPredicate(session, "container", mapOf("items" to mapOf("contains" to listOf(itemTest)))))))
        }
    }

    fun `held stack copy retaining components finishes`() {
        val position = BlockPosition(0, 65, 2)
        val player = modern()
        val session = player.session
        val stack = canBreakStack(session, predicate(blocks = blocks(session, "stone"), predicates = listOf(presencePredicate(session))))
        holdStone(session, player, stack, position)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = ItemStack(stack.item, stack.count, components = stack.components)
        session.packets()
        session.camera.interactions.attack.continueAttack(true)
        assertEquals(session.actions(), listOf("stop 2", "punch"))
        assertNull(session.world[position])
    }

    fun `held stack non identity replacements finish`() {
        val position = BlockPosition(0, 65, 2)
        fun finishCase(stack: (PlaySession) -> ItemStack, replacement: (PlaySession, ItemStack) -> ItemStack) {
            val player = modern()
            val session = player.session
            val stack = stack(session)
            holdStone(session, player, stack, position)
            session.setInventory(player, replacement(session, stack))
            session.packets()
            session.camera.interactions.attack.continueAttack(true)
            assertEquals(session.actions(), listOf("stop 2", "punch"))
            assertNull(session.world[position])
        }
        val enchantId = BuiltinRegistries["data_component_type"].id(minecraft("enchantments"))
        val damageId = BuiltinRegistries["data_component_type"].id(minecraft("damage"))
        val maxDamageId = BuiltinRegistries["data_component_type"].id(minecraft("max_damage"))
        finishCase({ session ->
            canBreakStack(session, predicate(blocks = blocks(session, "stone"), components = listOf(mapOf("type" to enchantId, "value" to emptyMap<Int, Int>()))))
        }) { _, stack -> ItemStack(stack.item, stack.count, components = stack.components) }
        finishCase({ session ->
            canBreakStack(session, predicate(blocks = blocks(session, "stone"), predicates = listOf(directPredicate(session, "container", mapOf("items" to emptyMap<String, Any>())))))
        }) { _, stack -> ItemStack(stack.item, stack.count, components = stack.components) }
        finishCase({ session ->
            canBreakStack(session, predicate(blocks = blocks(session, "stone"), predicates = listOf(directPredicate(session, "container", mapOf("items" to mapOf("contains" to listOf(emptyMap<String, Any>())))))))
        }) { _, stack -> ItemStack(stack.item, stack.count, components = stack.components) }
        finishCase({ session ->
            canBreakStack(session, predicate(blocks = blocks(session, "stone"), predicates = listOf(directPredicate(session, "container", mapOf("items" to mapOf("count" to listOf(mapOf("test" to emptyMap<String, Any>(), "count" to 1))))))))
        }) { _, stack -> ItemStack(stack.item, stack.count, components = stack.components) }
        finishCase({ session ->
            canBreakStack(session, predicate(blocks = blocks(session, "stone"), predicates = listOf(
                directPredicate(session, "damage", mapOf("damage" to emptyMap<String, Any>())),
                directPredicate(session, "container", mapOf("items" to emptyMap<String, Any>())),
            )))
        }) { _, stack -> ItemStack(stack.item, stack.count, components = stack.components) }
    }

    fun `held stack exact vs partial ordering and property strings`() {
        val position = BlockPosition(0, 65, 2)
        fun restart(stack: ItemStack, replacement: ItemStack) {
            val player = modern()
            val session = player.session
            holdStone(session, player, stack, position)
            session.setInventory(player, replacement)
            session.packets()
            session.camera.interactions.attack.continueAttack(true)
            assertEquals(session.actions(), listOf("abort 0", "start 2", "punch"))
            assertEquals(session.camera.interactions.breaking.progress, 0.0f)
        }
        fun finish(stack: ItemStack, replacement: ItemStack) {
            val player = modern()
            val session = player.session
            holdStone(session, player, stack, position)
            session.setInventory(player, replacement)
            session.packets()
            session.camera.interactions.attack.continueAttack(true)
            assertEquals(session.actions(), listOf("stop 2", "punch"))
            assertNull(session.world[position])
        }
        val damageId = BuiltinRegistries["data_component_type"].id(minecraft("damage"))
        val maxDamageId = BuiltinRegistries["data_component_type"].id(minecraft("max_damage"))
        val base = modern()
        val session = base.session
        val exact = canBreakStack(session, predicate(blocks = blocks(session, "stone"), components = listOf(
            mapOf("type" to damageId, "value" to 1),
            mapOf("type" to maxDamageId, "value" to 2),
        )))
        val exactReversed = canBreakStack(session, predicate(blocks = blocks(session, "stone"), components = listOf(
            mapOf("type" to maxDamageId, "value" to 2),
            mapOf("type" to damageId, "value" to 1),
        )))
        restart(exact, exactReversed)

        val partial = canBreakStack(session, predicate(blocks = blocks(session, "stone"), predicates = listOf(
            directPredicate(session, "damage", mapOf("damage" to emptyMap<String, Any>())),
            directPredicate(session, "container", mapOf("items" to emptyMap<String, Any>())),
        )))
        val partialReversed = canBreakStack(session, predicate(blocks = blocks(session, "stone"), predicates = listOf(
            directPredicate(session, "container", mapOf("items" to emptyMap<String, Any>())),
            directPredicate(session, "damage", mapOf("damage" to emptyMap<String, Any>())),
        )))
        finish(partial, partialReversed)

        val wireAlternatives = canBreakStack(session,
            predicate(blocks = blocks(session, "stone")),
            predicate(blocks = blocks(session, "redstone_wire"), state = listOf(prop("north", exact = "side"), prop("power", exact = "10"))),
        )
        val wireReversed = canBreakStack(session,
            predicate(blocks = blocks(session, "stone")),
            predicate(blocks = blocks(session, "redstone_wire"), state = listOf(prop("power", exact = "10"), prop("north", exact = "side"))),
        )
        restart(wireAlternatives, wireReversed)
        val wireLeading = canBreakStack(session,
            predicate(blocks = blocks(session, "stone")),
            predicate(blocks = blocks(session, "redstone_wire"), state = listOf(prop("north", exact = "side"), prop("power", exact = "010"))),
        )
        restart(wireAlternatives, wireLeading)
    }

    fun `placement absorbs components into data forms and saved entities`() {
        val probe = modern()
        val probeSession = probe.session
        val stone = probeSession.registries.item[minecraft("stone")]!!
        val dirt = probeSession.registries.item[minecraft("dirt")]!!
        val brick = probeSession.registries.item[minecraft("brick")]!!
        val stoneId = probeSession.registries.item.getId(stone)
        val dirtId = probeSession.registries.item.getId(dirt)
        val brickId = probeSession.registries.item.getId(brick)
        val template = { id: Int, count: Int -> ItemStackTemplate(id, count, ItemComponents.EMPTY) }

        // Lockable container: absorbed fields plus stored remaining components and slot data form.
        val (chestPlayer, _, chestPos) = placementPlayer("chest", mapOf(
            minecraft("custom_name") to decode(probeSession, "minecraft:custom_name", "Box"),
            minecraft("lock") to decode(probeSession, "minecraft:lock", mapOf("count" to mapOf("min" to 1))),
            minecraft("container") to decode(probeSession, "minecraft:container", listOf(template(stoneId, 2), null, template(dirtId, 1))),
            minecraft("custom_data") to decode(probeSession, "minecraft:custom_data", mapOf("answer" to 42)),
            minecraft("banner_patterns") to decode(probeSession, "minecraft:banner_patterns", listOf(
                mapOf("pattern" to Codecs.IdOr(-1, mapOf("asset_id" to "minecraft:base", "translation_key" to "base")), "color" to 4),
            )),
        ))
        val chestSession = chestPlayer.session
        chestSession.packets()
        chestSession.camera.interactions.use.start()
        val chest = chestSession.world.getBlockEntity(chestPos) as ChestBlockEntity
        assertNotNull(chest.customName)
        assertEquals(chest.lock, mapOf("count" to mapOf("min" to 1)))
        assertEquals(chest.items[0]?.item, stone)
        assertEquals(chest.items[0]?.count, 2)
        assertNull(chest.items[1])
        assertEquals(chest.items[2]?.item, dirt)
        assertEquals(chest.items[2]?.count, 1)
        assertNull(chest.items[3])
        val savedChest = BlockEntitySave.save(chestSession, chest)
        assertEquals(savedChest["CustomName"], "Box")
        assertEquals(savedChest["lock"], mapOf("count" to mapOf("min" to 1)))
        val chestItems = savedChest["Items"] as List<*>
        assertEquals(chestItems.size, 2)
        assertEquals((chestItems[0] as Map<*, *>)["Slot"], 0.toByte())
        assertEquals((chestItems[0] as Map<*, *>)["id"], "minecraft:stone")
        assertEquals((chestItems[0] as Map<*, *>)["count"], 2)
        assertEquals((chestItems[0] as Map<*, *>)["components"], null)
        assertEquals((chestItems[1] as Map<*, *>)["Slot"], 2.toByte())
        assertEquals((chestItems[1] as Map<*, *>)["id"], "minecraft:dirt")
        assertEquals(savedChest["components"], mapOf(
            "minecraft:custom_data" to mapOf("answer" to 42),
            "minecraft:banner_patterns" to listOf(mapOf(
                "pattern" to mapOf("asset_id" to "minecraft:base", "translation_key" to "base"),
                "color" to "yellow",
            )),
        ))

        // Container loot remains in the entity fields and replaces saved Items.
        val (lootPlayer, _, lootPos) = placementPlayer("chest", mapOf(
            minecraft("container_loot") to decode(probeSession, "minecraft:container_loot", mapOf("loot_table" to "minecraft:chests/simple_dungeon", "seed" to 5L)),
        ))
        val lootSession = lootPlayer.session
        lootSession.packets()
        lootSession.camera.interactions.use.start()
        val lootChest = lootSession.world.getBlockEntity(lootPos) as ChestBlockEntity
        assertEquals(lootChest.lootTable, "minecraft:chests/simple_dungeon")
        assertEquals(lootChest.lootTableSeed, 5L)
        val savedLoot = BlockEntitySave.save(lootSession, lootChest)
        assertEquals(savedLoot["LootTable"], "minecraft:chests/simple_dungeon")
        assertEquals(savedLoot["LootTableSeed"], 5L)
        assertFalse(savedLoot.containsKey("Items"))

        // Sign side absorption, waxed presence and a retained custom name.
        val front = decode(probeSession, "minecraft:sign_text_front", linkedMapOf(
            "messages" to listOf("A", "B", "C", "D"), "filtered_messages" to null, "color" to 2, "has_glowing_text" to true,
        ))
        val back = decode(probeSession, "minecraft:sign_text_back", linkedMapOf(
            "messages" to listOf("E", "F", "G", "H"), "filtered_messages" to null, "color" to 15, "has_glowing_text" to false,
        ))
        val (signPlayer, _, signPos) = placementPlayer("oak_sign", mapOf(
            minecraft("sign_text_front") to front,
            minecraft("sign_text_back") to back,
            minecraft("waxed") to decode(probeSession, "minecraft:waxed", Unit),
            minecraft("custom_name") to decode(probeSession, "minecraft:custom_name", "SignName"),
        ))
        val signSession = signPlayer.session
        signSession.packets()
        signSession.camera.interactions.use.start()
        val sign = signSession.world.getBlockEntity(signPos) as SignBlockEntity
        assertTrue(sign.waxed)
        assertTrue(sign.front.glowing)
        assertEquals(sign.front.dye.name, "MAGENTA")
        assertEquals(sign.front.text.map { it.message }, listOf("A", "B", "C", "D"))
        assertEquals(sign.back.text.map { it.message }, listOf("E", "F", "G", "H"))
        val savedSign = BlockEntitySave.save(signSession, sign)
        assertEquals(savedSign["is_waxed"], 1.toByte())
        assertEquals(savedSign["front_text"], mapOf(
            "messages" to listOf("A", "B", "C", "D"), "color" to "magenta", "has_glowing_text" to 1.toByte(),
        ))
        assertEquals(savedSign["back_text"], mapOf(
            "messages" to listOf("E", "F", "G", "H"), "color" to "black", "has_glowing_text" to 0.toByte(),
        ))
        assertEquals(savedSign["components"], mapOf("minecraft:custom_name" to "SignName"))

        // Banner patterns and name.
        val patterns = decode(probeSession, "minecraft:banner_patterns", listOf(
            mapOf("pattern" to Codecs.IdOr(-1, mapOf("asset_id" to "minecraft:base", "translation_key" to "base")), "color" to 4),
        ))
        val (bannerPlayer, _, bannerPos) = placementPlayer("white_banner", mapOf(
            minecraft("banner_patterns") to patterns,
            minecraft("custom_name") to decode(probeSession, "minecraft:custom_name", "Banner"),
        ))
        val bannerSession = bannerPlayer.session
        bannerSession.packets()
        bannerSession.camera.interactions.use.start()
        val banner = bannerSession.world.getBlockEntity(bannerPos) as BannerBlockEntity
        assertEquals(banner.patterns.single().pattern, "minecraft:base")
        assertEquals(banner.patterns.single().color.name, "YELLOW")
        val savedBanner = BlockEntitySave.save(bannerSession, banner)
        assertEquals(savedBanner["patterns"], listOf(mapOf("pattern" to mapOf("asset_id" to "minecraft:base", "translation_key" to "base"), "color" to "yellow")))
        assertEquals(savedBanner["CustomName"], "Banner")
        assertEquals(savedBanner["components"], emptyMap<String, Any>())

        // Skull profile data form conversion and sound/name.
        val profile = decode(probeSession, "minecraft:profile", linkedMapOf(
            "complete" to false, "name" to "Steve", "uuid" to null, "properties" to emptyList<Any>(),
            "body" to null, "cape" to null, "elytra" to null, "model" to true,
        ))
        val (skullPlayer, _, skullPos) = placementPlayer("player_head", mapOf(
            minecraft("profile") to profile,
            minecraft("note_block_sound") to decode(probeSession, "minecraft:note_block_sound", "minecraft:block.note_block.pling"),
            minecraft("custom_name") to decode(probeSession, "minecraft:custom_name", "Head"),
        ))
        val skullSession = skullPlayer.session
        skullSession.packets()
        skullSession.camera.interactions.use.start()
        val skull = skullSession.world.getBlockEntity(skullPos) as SkullBlockEntity
        val savedSkull = BlockEntitySave.save(skullSession, skull)
        assertEquals(savedSkull["profile"], mapOf("name" to "Steve", "model" to "slim"))
        assertEquals(savedSkull["note_block_sound"], "minecraft:block.note_block.pling")
        assertEquals(savedSkull["custom_name"], "Head")
        assertEquals(savedSkull["components"], emptyMap<String, Any>())

        // Beehive occupant order and data form.
        val beeType = probeSession.registries.entityType[minecraft("bee")]!!
        val beeId = probeSession.registries.entityType.getId(beeType)
        val bees = decode(probeSession, "minecraft:bees", listOf(
            mapOf("entity_type" to beeId, "entity_data" to mapOf("Age" to 2), "ticks_in_hive" to 10, "min_ticks_in_hive" to 600),
            mapOf("entity_type" to beeId, "entity_data" to emptyMap<String, Any>(), "ticks_in_hive" to 20, "min_ticks_in_hive" to 600),
        ))
        val (hivePlayer, _, hivePos) = placementPlayer("beehive", mapOf(minecraft("bees") to bees))
        val hiveSession = hivePlayer.session
        hiveSession.packets()
        hiveSession.camera.interactions.use.start()
        val hive = hiveSession.world.getBlockEntity(hivePos) as BeehiveBlockEntity
        assertEquals(hive.bees.map { it.ticksInHive }, listOf(10, 20))
        assertEquals(hive.bees[0].entityData, mapOf("Age" to 2, "id" to "minecraft:bee"))
        val savedHive = BlockEntitySave.save(hiveSession, hive)
        assertEquals(savedHive["bees"], listOf(
            mapOf("entity_data" to mapOf("Age" to 2, "id" to "minecraft:bee"), "ticks_in_hive" to 10, "min_ticks_in_hive" to 600),
            mapOf("entity_data" to mapOf("id" to "minecraft:bee"), "ticks_in_hive" to 20, "min_ticks_in_hive" to 600),
        ))
        assertEquals(savedHive["components"], emptyMap<String, Any>())

        // Decorated pot slot 0 and decorations.
        val potContainer = decode(probeSession, "minecraft:container", listOf(template(stoneId, 1)))
        val decorations = decode(probeSession, "minecraft:pot_decorations", linkedMapOf(
            "back" to template(brickId, 1), "left" to null, "right" to null, "front" to ItemStackTemplate(brickId, 2, ItemComponents(mapOf(minecraft("damage") to 3))),
        ))
        val (potPlayer, _, potPos) = placementPlayer("decorated_pot", mapOf(
            minecraft("container") to potContainer,
            minecraft("pot_decorations") to decorations,
        ))
        val potSession = potPlayer.session
        potSession.packets()
        potSession.camera.interactions.use.start()
        val pot = potSession.world.getBlockEntity(potPos) as DecoratedPotBlockEntity
        assertEquals(pot.item?.item, stone)
        assertEquals(pot.sherds.mapValues { it.value.count }, mapOf("back" to 1, "front" to 2))
        val savedPot = BlockEntitySave.save(potSession, pot)
        assertEquals(savedPot["item"], mapOf("id" to "minecraft:stone", "count" to 1))
        assertEquals(savedPot["sherds"], mapOf(
            "back" to mapOf("id" to "minecraft:brick"),
            "front" to mapOf("id" to "minecraft:brick", "count" to 2, "components" to mapOf("minecraft:damage" to 3)),
        ))
        assertEquals(savedPot["components"], emptyMap<String, Any>())
    }

    fun `held stack denied new start keeps old break`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(0, 65, 2)
        val stack = canBreakStack(session, predicate(blocks = blocks(session, "stone"), predicates = listOf(presencePredicate(session))))
        holdStone(session, player, stack, position)
        session.setInventory(player, stack)
        session.world[position] = state(session, "dirt")
        session.packets()
        session.camera.interactions.attack.continueAttack(true)
        assertTrue(session.actions().isEmpty())
        assertTrue(session.camera.interactions.breaking.destroying)
        assertEquals(session.camera.interactions.breaking.progress, 0.5f)
    }
}
