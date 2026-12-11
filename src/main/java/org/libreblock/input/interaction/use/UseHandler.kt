/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.input.interaction.use

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.camera.target.TargetHandler
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.vehicle.CommandBlockMinecart
import org.libreblock.data.registries.blocks.types.properties.InteractBlockHandler
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.handler.ItemInteractBlockHandler
import org.libreblock.data.registries.item.handler.ItemInteractEntityAtHandler
import org.libreblock.data.registries.item.handler.item.ItemUseHandler
import org.libreblock.data.registries.item.items.block.PlaceableItem
import org.libreblock.data.registries.item.handler.item.LongItemUseHandler
import org.libreblock.data.registries.item.handler.item.LongUseResults
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.registries.particle.data.ItemParticleData
import org.libreblock.data.world.audio.EntityFollowingSound
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreenSpec
import org.libreblock.input.interaction.InteractionComponents
import org.libreblock.input.interaction.InteractionManager
import org.libreblock.input.interaction.InteractionMath
import org.libreblock.input.interaction.InteractionResults
import org.libreblock.input.interaction.InteractionUtil.canInteract
import org.libreblock.input.interaction.breaking.BreakHandler
import org.libreblock.modding.event.events.OpenBlockEditorEvent
import org.libreblock.physics.ItemUsing
import org.libreblock.protocol.packets.c2s.play.block.BlockInteractC2SP
import org.libreblock.protocol.packets.c2s.play.entity.interact.EntityInteractPositionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.libreblock.protocol.packets.c2s.play.item.UseItemC2SP
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.util.math.SineTable
import java.util.Random

/** The use key, item use over time and cooldowns (combat/interaction, Use key and Using an item over time). */
class UseHandler(
    val interactions: InteractionManager,
) {
    val session = interactions.session
    private val player = session.player
    private val inventory get() = player.items.inventory
    var delay = 0
        private set

    enum class Results { SUCCESS, SUCCESS_NO_SWING, PASS, FAIL }

    private val InteractionResults.result
        get() = when (this) {
            InteractionResults.SUCCESS -> Results.SUCCESS
            InteractionResults.IGNORED -> Results.PASS
            else -> Results.FAIL
        }

    private val Results.success get() = this == Results.SUCCESS || this == Results.SUCCESS_NO_SWING

    fun init() {
        player.data.observe<Any>(LivingEntity.LIVING_FLAGS_DATA) {
            val flags = (it as? Number)?.toInt() ?: 0
            val using = player.using
            if (flags and 0x01 != 0 && using == null) startUsing(if (flags and 0x02 != 0) Hands.OFF else Hands.MAIN, inventory[if (flags and 0x02 != 0) Hands.OFF else Hands.MAIN])
            if (flags and 0x01 == 0 && using != null) stopUsing()
        }
    }

    fun tickDelay() {
        if (delay > 0) delay--
    }

    /** Statement 52. */
    fun start() {
        if (interactions.breaking.destroying) return
        delay = REPEAT_DELAY
        if (!player.canInteract()) return
        val target = interactions.camera.target.result
        for (hand in Hands.VALUES) {
            val stack = inventory[hand]
            when (target) {
                is EntityTarget -> {
                    val position = target.entity.physics.position
                    if (!session.world.border.isInside(TargetHandler.block(position))) return
                    val range = player.attributes[MinecraftAttributes.ENTITY_INTERACTION_RANGE]
                    val aabb = target.entity.physics.aabb
                    if (aabb != null && distance2(interactions.camera.target.eye(player), aabb) < range * range) {
                        val result = interact(target, hand, stack)
                        if (result.success) {
                            if (result == Results.SUCCESS) interactions.swing(hand, InteractionComponents.INTERACT_ANIMATION, stack)
                            return
                        }
                    }
                }

                is BlockTarget -> {
                    val result = useOn(target, hand)
                    if (result.success) {
                        if (result == Results.SUCCESS) {
                            if (stack != null && (player.gamemode == Gamemodes.CREATIVE || inventory[hand]?.count != stack.count)) player.hands.resetHeight(hand)
                            interactions.swing(hand, InteractionComponents.INTERACT_ANIMATION, stack)
                        }
                        return
                    }
                    if (result == Results.FAIL) return
                }
            }
            if (stack != null) {
                val result = useItem(hand)
                if (result.success) {
                    if (result == Results.SUCCESS) {
                        player.hands.resetHeight(hand)
                        interactions.swing(hand, InteractionComponents.INTERACT_ANIMATION, stack)
                    }
                    return
                }
            }
        }
    }

    /** Statement 53. */
    fun interact(target: EntityTarget, hand: Hands, stack: ItemStack?): Results {
        interactions.hotbar.sync()
        val id = target.entity.id ?: return Results.PASS
        session.connection.send(EntityInteractPositionC2SP(id, target.position - target.entity.physics.position, hand, player.isSneaking))
        if (player.gamemode == Gamemodes.SPECTATOR) return Results.PASS
        if (target.entity is CommandBlockMinecart && canUseGameMasterBlocks()) {
            session.events.fire(OpenBlockEditorEvent(session, null, target.entity))
            return Results.SUCCESS
        }
        if (stack in player.items.cooldown) return Results.PASS
        val item = stack?.item
        if (stack != null && target.entity is LivingEntity && item is ItemInteractEntityAtHandler) {
            return item.interactEntityAt(session, target, hand, stack).result
        }
        return Results.PASS
    }

    /** Statement 54. */
    fun useOn(target: BlockTarget, hand: Hands): Results {
        interactions.hotbar.sync()
        if (!session.world.border.isInside(target.blockPosition)) return Results.FAIL
        var result = Results.PASS
        session.predictions.predict {
            result = useOnLocal(target, hand)
            session.connection.send(BlockInteractC2SP(target.blockPosition, target.direction, target.cursor, inventory[hand], hand, target.inside, it, target.worldBorder))
        }
        return result
    }

    /** Statement 55. */
    private fun useOnLocal(target: BlockTarget, hand: Hands): Results {
        if (player.gamemode == Gamemodes.SPECTATOR) return Results.SUCCESS_NO_SWING
        val stack = inventory[hand]
        val block = target.state.block
        if (!(player.isSneaking && (inventory[Hands.MAIN] != null || inventory[Hands.OFF] != null))) {
            if (block.identifier in BreakHandler.GAME_MASTER) {
                if (canUseGameMasterBlocks() && session.world.getBlockEntity(target.blockPosition) != null) {
                    session.events.fire(OpenBlockEditorEvent(session, target.blockPosition))
                    return Results.SUCCESS
                }
            } else if (block is InteractBlockHandler) {
                val result = block.interact(session, target, hand, stack).result
                if (result.success) return result
            }
        }
        if (stack == null || stack in player.items.cooldown) return Results.PASS
        if (player.gamemode == Gamemodes.ADVENTURE && !InteractionComponents.predicate(session, stack, InteractionComponents.CAN_PLACE_ON, target.state)) return Results.PASS
        val item = stack.item as? ItemInteractBlockHandler ?: return Results.PASS
        var result = item.interactBlock(player, target, hand, stack).result
        if (result.success) player.items.cooldown.apply(stack)
        if (!result.success && item is PlaceableItem && InteractionComponents.has(stack, InteractionComponents.CONSUMABLE)) result = useLocal(hand, stack)
        if (player.abilities.instantBreak) {
            val current = inventory[hand]
            if (current != null && current.item == stack.item && current.count != stack.count) inventory[hand] = current.with(count = stack.count)
        }
        return result
    }

    /** Statement 56. */
    fun useItem(hand: Hands): Results {
        if (player.gamemode == Gamemodes.SPECTATOR) return Results.PASS
        interactions.hotbar.sync()
        var result = Results.PASS
        session.predictions.predict {
            val stack = inventory[hand]
            if (stack != null && stack !in player.items.cooldown) result = useLocal(hand, stack)
            val rotation = player.physics.rotation
            session.connection.send(UseItemC2SP(hand, it, rotation.yaw, rotation.pitch))
        }
        return result
    }

    /** Statement 57. */
    private fun useLocal(hand: Hands, stack: ItemStack): Results {
        val item = stack.item
        if (item is ItemUseHandler) return item.useItem(player, hand, stack).result
        if (item is LongItemUseHandler) {
            if (item.startUse(player, hand, stack) != LongUseResults.START) return Results.PASS
        } else if (!InteractionComponents.has(stack, InteractionComponents.CONSUMABLE) && !InteractionComponents.has(stack, InteractionComponents.BLOCKS_ATTACKS) && !InteractionComponents.has(stack, InteractionComponents.KINETIC_WEAPON)) {
            return Results.PASS
        }
        if (duration(stack) == 0) {
            player.items.cooldown.apply(stack)
            return Results.SUCCESS
        }
        startUsing(hand, stack)
        if (InteractionComponents.has(stack, InteractionComponents.KINETIC_WEAPON)) InteractionComponents.map(stack, InteractionComponents.KINETIC_WEAPON)?.get("sound")?.let { playSound(it, player.physics.position) }
        return Results.SUCCESS_NO_SWING
    }

    /** Statement 64. */
    fun duration(stack: ItemStack): Int {
        InteractionComponents.map(stack, InteractionComponents.CONSUMABLE)?.let { return ((it["consume_seconds"] as Float) * 20.0f).toInt() }
        if (InteractionComponents.has(stack, InteractionComponents.BLOCKS_ATTACKS) || InteractionComponents.has(stack, InteractionComponents.KINETIC_WEAPON)) return LONG
        DURATIONS[stack.item.identifier]?.let { return it }
        return (stack.item as? LongItemUseHandler)?.maxUseTime ?: 0
    }

    /** Statement 58. */
    fun startUsing(hand: Hands, stack: ItemStack?) {
        if (stack == null || player.using != null) return
        player.using = ItemUsing(hand, stack, duration(stack))
    }

    fun stopUsing() {
        player.using = null
    }

    /** Statement 59. */
    fun checkRelease() {
        val using = player.using ?: return
        if (interactions.useDown) return
        interactions.hotbar.sync()
        session.connection.send(PlayerActionC2SP(PlayerActionC2SP.Actions.RELEASE_ITEM, sequence = 0))
        release(using)
        stopUsing()
    }

    private fun release(using: ItemUsing) {
        val current = inventory[using.hand] ?: return
        if (current.item != using.stack.item) return
        (current.item as? LongItemUseHandler)?.finishUse(player, using.hand, current, using.tick)
    }

    /** Statement 60. */
    fun cancel() {
        if (player.using == null) return
        stopUsing()
        session.connection.send(PlayerActionC2SP(PlayerActionC2SP.Actions.CANCEL_ITEM_USE, sequence = 0))
    }

    /** Statement 62, run in the player tick. */
    fun tickUsing() {
        val using = player.using ?: return
        val current = inventory[using.hand]
        if (current == null || current.item != using.stack.item) return stopUsing()
        InteractionComponents.map(current, InteractionComponents.CONSUMABLE)?.let { consumeTick(current, it, using.remaining) }
        (current.item as? LongItemUseHandler)?.continueUse(player, using.hand, current, using.tick)
        using.remaining--
        using.tick++
    }

    /** Statement 63. */
    private fun consumeTick(stack: ItemStack, consumable: Map<String, Any?>, remaining: Int) {
        if (consumeEffect(((consumable["consume_seconds"] as Float) * 20.0f).toInt(), remaining)) effects(stack, consumable, 5)
    }

    private fun effects(stack: ItemStack, consumable: Map<String, Any?>, particles: Int) {
        val random = player.random
        if (consumable["has_consume_particles"] == true) {
            val rotation = player.physics.rotation
            val eye = interactions.camera.target.eye(player)
            val type = session.registries.particleType[ITEM_PARTICLE]
            val data = type?.let { ItemParticleData(ItemStackTemplate(session.registries.item.getId(stack.item), 1, stack.components), stack, it) }
            for (i in 0 until particles) {
                val velocity = rotate(MVec3d((random.nextFloat() - 0.5) * 0.1, random.nextFloat() * 0.1 + 0.1, 0.0), rotation.pitch, rotation.yaw)
                velocity.y += 0.05
                val y = -random.nextFloat() * 0.6 - 0.3
                val offset = rotate(MVec3d((random.nextFloat() - 0.5) * 0.3, y, 0.6), rotation.pitch, rotation.yaw)
                if (type != null && data != null) LevelEventHandler.insert(session, type, eye + offset.unsafe, velocity, data)
            }
        }
        val drink = consumable["animation"] == 2
        val sound = (consumable["sound"] ?: return) as Codecs.IdOr<*>
        if (drink) {
            playSound(sound, player.physics.position, 0.5f, 0.9f + 0.1f * random.nextFloat())
        } else {
            val volume = if (random.nextBoolean()) 0.5f else 1.0f
            playSound(sound, player.physics.position, volume, 1.0f + 0.2f * (random.nextFloat() - random.nextFloat()))
        }
    }

    private fun rotate(vector: MVec3d, pitch: Float, yaw: Float): MVec3d {
        val a = (-pitch * InteractionMath.RADIANS).toDouble()
        val ac = SineTable.cos(a)
        val asin = SineTable.sin(a)
        val y = vector.y * ac + vector.z * asin
        val z = vector.z * ac - vector.y * asin
        vector.y = y
        vector.z = z
        val b = (-yaw * InteractionMath.RADIANS).toDouble()
        val bc = SineTable.cos(b)
        val bs = SineTable.sin(b)
        val x = vector.x * bc + vector.z * bs
        vector.z = vector.z * bc - vector.x * bs
        vector.x = x
        return vector
    }

    /** Statement 61: entity event 9. */
    fun complete() {
        val using = player.using ?: return
        val current = inventory[using.hand]
        if (current != using.stack) {
            release(using)
            stopUsing()
            return
        }
        InteractionComponents.map(current, InteractionComponents.CONSUMABLE)?.let {
            effects(current, it, 16)
            if (!player.abilities.instantBreak) inventory[using.hand] = current.with(count = current.count - 1)
        }
        player.items.cooldown.apply(current)
        stopUsing()
    }

    /** Statement 61: entity event 2; the hit sound follows the entity (entity/combat-visuals 30). */
    fun kineticHit(entity: LivingEntity) {
        val time = session.world.time.age
        if (time - entity.lastKineticHit <= 10) return
        entity.lastKineticHit = time
        val hand = entity.usingHand ?: return
        val stack = entity.equipment[if (hand == Hands.MAIN) EquipmentSlots.MAIN_HAND else EquipmentSlots.OFF_HAND] ?: return
        val sound = EntityEffects.soundId(session, InteractionComponents.map(stack, InteractionComponents.KINETIC_WEAPON)?.get("hit_sound")) ?: return
        session.world.audio?.play(EntityFollowingSound(sound, entity.soundSource, 1.0f, 1.0f, entity, Random(session.world.random.nextLong())))
    }

    fun playSound(sound: Any, position: Vec3d, volume: Float = 1.0f, pitch: Float = 1.0f) {
        val id = sound as? Codecs.IdOr<*> ?: return
        val name: ResourceLocation = if (id.id >= 0) session.registries.soundEvent[id.id] ?: return else ResourceLocation.of(((id.value as Map<*, *>)["sound_name"] ?: return).toString())
        session.world.audio?.play(name, position, volume, pitch)
    }

    private fun canUseGameMasterBlocks() = EditScreenSpec.gameMasterAllowed(player.abilities.infiniteMaterials, player.permissionLevel)

    private fun distance2(point: Vec3d, aabb: org.libreblock.data.registries.shapes.aabb.AABB): Double {
        val x = point.x.coerceIn(aabb.min.x, aabb.max.x)
        val y = point.y.coerceIn(aabb.min.y, aabb.max.y)
        val z = point.z.coerceIn(aabb.min.z, aabb.max.z)
        return TargetHandler.distance2(point, Vec3d(x, y, z))
    }

    companion object {
        const val REPEAT_DELAY = 4
        const val LONG = 72000
        private val ITEM_PARTICLE = minecraft("item")

        fun consumeEffect(total: Int, remaining: Int) = total - remaining > (total * 0.21875f).toInt() && remaining % 4 == 0
        private val DURATIONS = mapOf("bow" to LONG, "crossbow" to LONG, "trident" to LONG, "spyglass" to 1200, "brush" to 200, "bundle" to 200, "ender_eye" to 0).mapKeys { minecraft(it.key) }
    }
}
