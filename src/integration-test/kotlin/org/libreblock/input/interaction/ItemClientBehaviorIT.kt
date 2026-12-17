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
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Cushion
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.Motif
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.entities.damage.DamageType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.BlockPredicates
import org.libreblock.data.registries.item.behavior.BlockTransformerBehavior
import org.libreblock.data.registries.item.behavior.UseResultKind
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil.center
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.item
import org.libreblock.input.interaction.InteractionSpecUtil.state
import org.libreblock.input.interaction.InteractionSpecUtil.stone
import org.libreblock.input.interaction.use.UseHandler
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.util.KUtil.startInit
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Item client behavior (item/client-behavior) and fire immunity (entity/types). */
@Test(groups = ["interaction"])
class ItemClientBehaviorIT {
    private val transformer = minecraft("block_transformer")

    private fun LocalPlayerEntity.transformers(vararg records: Map<String, Any?>) {
        session.registries.putSynced(transformer, listOf(minecraft("axe") to records.toList()))
    }

    private fun LocalPlayerEntity.stack(name: String, count: Int = 1, components: Map<String, Any?> = emptyMap()) =
        ItemStack(item(session, name), count, components = ItemComponents(components.mapKeys { minecraft(it.key) }))

    private fun LocalPlayerEntity.useOn(position: BlockPosition, face: Directions, hand: Hands = Hands.MAIN): UseHandler.Results {
        val target = BlockTarget(position.center + Vec3d(face.vectord.x * 0.5, face.vectord.y * 0.5, face.vectord.z * 0.5), 1.0, face, session.world[position]!!, null, position)
        return session.camera.interactions.use.predictions.useOn(target, hand, items.inventory[hand]!!)
    }

    private fun record(provider: Any?, vararg extra: Pair<String, Any?>) = mapOf("block_state_provider" to provider) + extra

    fun `transform records in list order`() {
        val player = create()
        val registries = player.session.registries
        player.transformers(
            record(mapOf("id" to "minecraft:dirt"), "disallowed_faces" to listOf("down"), "particle" to "scrape", "consume_on_use" to false),
            record(mapOf("type" to "minecraft:copy_properties", "source" to mapOf("id" to "minecraft:dirt")), "particle" to "wax_off", "transform_type" to "copper_chest"),
        )
        val records = BlockTransformerBehavior.records(player.stack("stick", components = mapOf("block_transformer" to 0)), registries)!!
        assertEquals(BlockTransformerBehavior.match(records, Directions.UP, registries) { true }, BlockTransformerBehavior.Transform(null, 3005, false, false))
        assertEquals(BlockTransformerBehavior.match(records, Directions.DOWN, registries) { true }, BlockTransformerBehavior.Transform(null, 3004, true, true))
        assertNull(BlockTransformerBehavior.records(player.stack("stick"), registries))
    }

    fun `rule based providers`() {
        val player = create()
        val registries = player.session.registries
        val level = player.session.camera.interactions.use.predictions.level
        fun match(provider: Any?) = BlockTransformerBehavior.match(listOf(record(provider)), Directions.UP, registries) { BlockPredicates.test(it, level, BlockPosition(0, 64, 0)) }
        val dirt = mapOf("id" to "minecraft:dirt")
        assertEquals(match(mapOf("type" to "minecraft:rule_based", "rules" to listOf(mapOf("if_true" to mapOf("type" to "minecraft:true"), "then" to dirt))))?.consume, true)
        assertNull(match(mapOf("type" to "minecraft:rule_based", "rules" to emptyList<Any>())))
        assertEquals(match(mapOf("type" to "minecraft:rule_based", "rules" to emptyList<Any>(), "fallback" to dirt))?.consume, true)
        assertNull(match(mapOf("type" to "minecraft:rule_based", "rules" to listOf(mapOf("if_true" to mapOf("type" to "minecraft:matching_blocks"), "then" to dirt)))))
        assertNull(match(mapOf("type" to "minecraft:random_block", "blocks" to emptyList<Any>())))
        assertNull(match("minecraft:missing"))
    }

    fun `transform use consumes a stackable item and leaves the block`() {
        val player = create()
        val session = player.session
        val position = BlockPosition(3, 63, 3)
        session.world[position] = stone(session)
        player.transformers(record(mapOf("id" to "minecraft:dirt"), "particle" to "scrape"))
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("stick", 2, mapOf("block_transformer" to 0))
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.SUCCESS)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 1)
        assertEquals(session.world[position], stone(session))

        player.items.inventory[EquipmentSlots.OFF_HAND] = player.stack("stick", components = mapOf("blocks_attacks" to emptyMap<String, Any>()))
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.PASS)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 1)
    }

    fun `connected copper chest half`() {
        val player = create()
        val chest = player.session.registries.block[minecraft("chest")]!!.states
        val position = BlockPosition(0, 64, 0)
        fun half(type: ChestTypes, facing: Directions) = chest.first { it.properties.values.contains(type) && it.properties.values.contains(facing) }
        assertEquals(BlockTransformerBehavior.connectedChest(position, half(ChestTypes.LEFT, Directions.NORTH)), BlockPosition(1, 64, 0))
        assertEquals(BlockTransformerBehavior.connectedChest(position, half(ChestTypes.RIGHT, Directions.NORTH)), BlockPosition(-1, 64, 0))
        assertNull(BlockTransformerBehavior.connectedChest(position, half(ChestTypes.SINGLE, Directions.NORTH)))
    }

    fun `item frame on the up face of stone`() {
        val player = create()
        val session = player.session
        val position = BlockPosition(4, 64, 4)
        session.world[position] = stone(session)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("item_frame", 2)
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.SUCCESS)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 1)

        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("painting")
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.FAIL)
    }

    fun `item frame without support`() {
        val player = create()
        val session = player.session
        val position = BlockPosition(4, 64, 4)
        session.world[position] = session.registries.block[minecraft("ladder")]?.states?.default ?: return
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("item_frame", 2)
        assertEquals(player.useOn(position, Directions.NORTH), UseHandler.Results.SUCCESS_NO_SWING)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 2)
    }

    fun `painting takes the largest placeable variant that fits`() {
        val player = create()
        val session = player.session
        for (x in 1..5) for (y in 64..67) session.world[BlockPosition(x, y, 6)] = stone(session)
        session.world[BlockPosition(2, 64, 2)] = stone(session)
        val painting = minecraft("painting_variant")
        session.registries.motif.add(0, Motif(minecraft("small"), 1, 1))
        session.registries.motif.add(1, Motif(minecraft("large"), 4, 4))
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("painting", 3)
        assertEquals(player.useOn(BlockPosition(3, 65, 6), Directions.NORTH), UseHandler.Results.SUCCESS_NO_SWING)

        session.tags = TagManager(ids = mapOf(painting to mapOf(minecraft("placeable") to intArrayOf(0, 1))))
        assertEquals(player.useOn(BlockPosition(3, 65, 6), Directions.NORTH), UseHandler.Results.SUCCESS)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 2)
        assertEquals(player.useOn(BlockPosition(2, 64, 2), Directions.NORTH), UseHandler.Results.SUCCESS)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 1)

        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("painting", 1, mapOf("painting/variant" to Codecs.IdOr<Any?>(1, null)))
        assertEquals(player.useOn(BlockPosition(2, 64, 2), Directions.NORTH), UseHandler.Results.SUCCESS_NO_SWING)
        assertEquals(player.useOn(BlockPosition(3, 65, 6), Directions.NORTH), UseHandler.Results.SUCCESS)
    }

    fun `cushion on the top face only`() {
        val player = create()
        val session = player.session
        val position = BlockPosition(3, 64, 3)
        session.world[position] = stone(session)
        if (session.registries.entityType[Cushion] == null) session.registries.entityType.add(null, EntityType(Cushion.identifier, null, 1.0f, 0.25f, factory = Cushion))
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("white_cushion", 2)
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.SUCCESS)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 2)
        assertEquals(player.useOn(position, Directions.EAST), UseHandler.Results.FAIL)
        session.world[position + Directions.UP] = stone(session)
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.FAIL)
    }

    fun `item fire immunity from damage resistant`() {
        val session = create().session
        val inFire = DamageType(minecraft("in_fire"), 0.1, "inFire", "never")
        session.registries.damageType.add(7, inFire)
        val item = ItemEntity(session, session.registries.entityType[ItemEntity]!!, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY)
        item.startInit()
        item.data[Entity.FLAGS_DATA] = 0x01
        item.data[ItemEntity.ITEM_DATA] = ItemStack(item(session, "stone"))
        assertFalse(item.isFireImmune)
        assertTrue(item.showsFire)

        item.data[ItemEntity.ITEM_DATA] = ItemStack(item(session, "stone"), components = ItemComponents(mapOf(minecraft("damage_resistant") to mapOf("types" to Codecs.IdSet(null, intArrayOf(7))))))
        assertTrue(item.isFireImmune)
        assertFalse(item.showsFire)

        item.data[ItemEntity.ITEM_DATA] = ItemStack(item(session, "stone"), components = ItemComponents(mapOf(minecraft("damage_resistant") to mapOf("types" to Codecs.IdSet("minecraft:is_fire", null)))))
        assertFalse(item.isFireImmune)
        session.tags = TagManager(mapOf(minecraft("damage_type") to TagList(mapOf(minecraft("is_fire") to Tag(setOf(inFire))))).unsafeCast())
        assertTrue(item.isFireImmune)
        session.tags = TagManager(mapOf(minecraft("damage_type") to TagList(mapOf(minecraft("is_explosion") to Tag(setOf(inFire))))).unsafeCast())
        assertFalse(item.isFireImmune)
    }

    fun `armor stand on top of a solid block stands above it`() {
        val player = create()
        val session = player.session
        val position = BlockPosition(4, 64, 4)
        session.world[position] = state(session, "end_stone")
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("armor_stand", 2)
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.SUCCESS)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 1)
    }

    fun `powder snow bucket places powder snow and leaves a bucket`() {
        val player = create()
        val session = player.session
        val sounds = ItemUseGapsIT.Sounds().also { session.world.audio = it }
        val position = BlockPosition(4, 64, 4)
        session.world[position] = stone(session)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("powder_snow_bucket")
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.SUCCESS)
        assertEquals(session.world[position + Directions.UP]?.block?.identifier, minecraft("powder_snow"))
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.item?.identifier, minecraft("bucket"))
        assertEquals(sounds.played.map { it.sound }, listOf(minecraft("item.bucket.empty_powder_snow")))
        assertEquals(session.camera.interactions.use.predictions.useItem(Hands.MAIN, player.stack("powder_snow_bucket")).kind, UseResultKind.PASS)
    }

    fun `water bucket does not replace a solid block`() {
        val player = create()
        val session = player.session
        player.forceTeleport(Vec3d(0.5, 64.2, 0.5))
        val table = state(session, "enchanting_table")
        session.world[BlockPosition(0, 65, 1)] = table
        session.world[BlockPosition(0, 65, 2)] = stone(session)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("water_bucket")
        assertEquals(session.camera.interactions.use.predictions.useItem(Hands.MAIN, player.items.inventory[EquipmentSlots.MAIN_HAND]!!).kind, UseResultKind.FAIL)
        assertEquals(session.world[BlockPosition(0, 65, 1)], table)
    }
}
