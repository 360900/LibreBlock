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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.camera.target.TargetHandler
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.blocks.placement.BlockPlacement
import org.libreblock.data.registries.blocks.types.properties.InteractBlockHandler
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.data.registries.item.behavior.UseResultKind
import org.libreblock.data.registries.item.handler.ItemInteractEntityAtHandler
import org.libreblock.data.registries.item.handler.item.ItemUseHandler
import org.libreblock.data.registries.item.items.block.PlaceableItem
import org.libreblock.data.predicates.AdventurePredicates
import org.libreblock.data.world.audio.EntityFollowingSound
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreenSpec
import org.libreblock.input.interaction.InteractionComponents
import org.libreblock.input.interaction.InteractionManager
import org.libreblock.input.interaction.InteractionResults
import org.libreblock.input.interaction.InteractionUtil.canInteract
import org.libreblock.input.interaction.InteractionUtil.enabled
import org.libreblock.input.interaction.breaking.BreakHandler
import org.libreblock.modding.event.events.OpenBlockEditorEvent
import org.libreblock.protocol.packets.c2s.play.block.BlockInteractC2SP
import org.libreblock.protocol.packets.c2s.play.entity.interact.EntityInteractPositionC2SP
import org.libreblock.protocol.packets.c2s.play.item.UseItemC2SP
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import java.util.Random

internal val InteractionResults.result: UseHandler.Results
    get() = when (this) {
        InteractionResults.SUCCESS -> UseHandler.Results.SUCCESS
        InteractionResults.IGNORED -> UseHandler.Results.PASS
        else -> UseHandler.Results.FAIL
    }

/** The use key, item use over time and cooldowns (combat/interaction, Use key and Using an item over time). */
class UseHandler(
    val interactions: InteractionManager,
) {
    val session = interactions.session
    private val player get() = session.player
    private val inventory get() = player.items.inventory
    val predictions = ItemUsePredictions(this)
    val reactions = BlockReactions(session)
    val containers = ContainerReactions(this)
    private val entities = EntityInteractions(this)
    var delay = 0
        private set

    enum class Results { SUCCESS, SUCCESS_NO_SWING, PASS, FAIL }

    private val Results.success get() = this == Results.SUCCESS || this == Results.SUCCESS_NO_SWING

    fun init() {
        observePlayer()
        session.onPlayerChanged { observePlayer() }
    }

    private fun observePlayer() {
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
            if (!session.enabled(stack)) return
            when (target) {
                is EntityTarget -> {
                    val position = target.entity.physics.position
                    if (!session.world.border.isInside(TargetHandler.block(position))) return
                    val range = player.attributes[MinecraftAttributes.ENTITY_INTERACTION_RANGE]
                    val aabb = target.entity.physics.aabb
                    if (aabb != null && !target.entity.removed && distance2(interactions.camera.target.eye(player), aabb) < range * range) {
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
                        val after = inventory[hand]
                        if (result == Results.SUCCESS && stack != null && after != null && after.item == stack.item && (player.abilities.infiniteMaterials || after.count != stack.count)) player.hands.resetHeight(hand)
                        if (result == Results.SUCCESS) interactions.swing(hand, InteractionComponents.INTERACT_ANIMATION, stack)
                        return
                    }
                    if (result == Results.FAIL) return
                }
            }
            if (inventory[hand] != null) {
                val result = useItem(hand)
                if (result.success) {
                    player.hands.resetHeight(hand)
                    if (result == Results.SUCCESS) interactions.swing(hand, InteractionComponents.INTERACT_ANIMATION, stack)
                    return
                }
            }
        }
    }

    /** Statement 53 with entity/interaction-results Part 1 and statement 9. */
    fun interact(target: EntityTarget, hand: Hands, stack: ItemStack?): Results {
        interactions.hotbar.sync()
        val id = target.entity.id ?: return Results.PASS
        session.connection.send(EntityInteractPositionC2SP(id, target.position - target.entity.physics.position, hand, player.isSneaking))
        if (player.gamemode == Gamemodes.SPECTATOR || stack in player.items.cooldown) return Results.PASS
        val own = entities.interact(target.entity, hand, stack)
        if (own.success) {
            val current = inventory[hand]
            if (stack != null && player.abilities.infiniteMaterials && (current == null || current.item == stack.item && current.count < stack.count)) inventory[hand] = stack
            return own
        }
        val held = inventory[hand]
        val item = held?.item
        if (held == null || target.entity !is LivingEntity) return Results.PASS
        if (item is ItemInteractEntityAtHandler) item.interactEntityAt(session, target, hand, held).result.let { if (it.success) return it }
        return if (predictions.interact(target.entity, held)) Results.SUCCESS else Results.PASS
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
        val observed = AdventurePredicates.observation(session, target.blockPosition)
        val block = observed.state.block
        val reactTarget = copy(target, observed.state)
        if (!(player.isSneaking && (inventory[Hands.MAIN] != null || inventory[Hands.OFF] != null))) {
            if (!BlockPlacement.featureEnabled(block, session.features)) return Results.FAIL
            if (block.identifier in BreakHandler.GAME_MASTER) {
                if (canUseGameMasterBlocks() && session.world.getBlockEntity(target.blockPosition) != null) {
                    session.events.fire(OpenBlockEditorEvent(session, target.blockPosition))
                    return Results.SUCCESS
                }
            } else {
                val reaction = reactions.use(reactTarget, hand, stack)
                val container = if (reaction != null) null else containers.item(reactTarget, hand, stack)?.let { if (it == ContainerReactions.Reaction.FALLBACK && hand == Hands.MAIN) containers.empty(reactTarget) else it }
                when {
                    reaction != null -> if (reaction.success) return reaction
                    container == ContainerReactions.Reaction.SUCCESS -> return Results.SUCCESS
                    container == ContainerReactions.Reaction.SERVER_SUCCESS || container == ContainerReactions.Reaction.CONSUME -> return Results.SUCCESS_NO_SWING
                    container == null -> {
                        predictions.react(reactTarget, hand, stack)?.let { return it }
                        if (block is InteractBlockHandler) {
                            val result = block.interact(session, reactTarget, hand, stack).result
                            if (result.success) return result
                        }
                    }
                }
            }
        }
        if (stack == null || stack in player.items.cooldown) return Results.PASS
        val current = if (!player.abilities.mayBuild) AdventurePredicates.observation(session, target.blockPosition) else null
        if (current != null && !AdventurePredicates.test(current, stack, InteractionComponents.CAN_PLACE_ON)) return Results.PASS
        val actionTarget = copy(target, current?.state ?: AdventurePredicates.stateAt(session, target.blockPosition))
        var result = predictions.useOn(actionTarget, hand, stack)
        if (!result.success && stack.item is PlaceableItem && InteractionComponents.has(stack, InteractionComponents.CONSUMABLE)) result = useLocal(hand, stack, false)
        if (result.success) {
            remainder(hand, stack)
            player.items.cooldown.apply(stack)
        }
        if (player.abilities.infiniteMaterials) {
            val after = inventory[hand]
            if (after == null) inventory[hand] = stack else if (after.item == stack.item && after.count != stack.count) inventory[hand] = after.with(count = stack.count)
        }
        return result
    }

    private fun copy(target: BlockTarget, state: org.libreblock.data.registries.blocks.state.BlockState) =
        BlockTarget(target.position, target.distance, target.direction, state, target.entity, target.blockPosition, target.inside, target.worldBorder)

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

    /** Statement 57, with the item predictions of item/client-behavior (statements 10, 12 and 14 to 29a). */
    private fun useLocal(hand: Hands, stack: ItemStack, postUse: Boolean = true): Results {
        val outcome = predictions.useItem(hand, stack)
        val handler = stack.item as? ItemUseHandler
        val result = if (outcome.kind == UseResultKind.PASS && handler != null) handler.useItem(player, hand, stack).result else when (outcome.kind) {
            UseResultKind.PASS -> Results.PASS
            UseResultKind.FAIL -> Results.FAIL
            UseResultKind.SUCCESS -> Results.SUCCESS
            UseResultKind.CONSUME, UseResultKind.SERVER_SUCCESS -> Results.SUCCESS_NO_SWING
        }
        if (postUse && result.success && player.using == null && duration(stack) <= 0) {
            remainder(hand, stack)
            player.items.cooldown.apply(stack)
        }
        return result
    }

    /** `minecraft:use_remainder` of the pre-use [stack] once its count shrank; an [extra] remainder of a stack that did not run out is inserted locally. */
    internal fun remainder(hand: Hands, stack: ItemStack, extra: Boolean = false) {
        if (player.abilities.infiniteMaterials) return
        val template = InteractionComponents[stack, InteractionComponents.USE_REMAINDER] as ItemStackTemplate? ?: return
        val current = inventory[hand]
        if (stack.count <= 0 || (current != null && (!extra || current.item != stack.item || current.count >= stack.count))) return
        val remainder = ItemStackUtil.of(session.registries.item[template.item] ?: return, template.count, session, template.components) ?: return
        if (current == null) inventory[hand] = remainder else inventory.add(remainder)
    }

    /** Statement 64; item/client-behavior statement 13. */
    fun duration(stack: ItemStack) = PerItemPredictions.useDuration(stack, session.registries)

    /** Statement 58. */
    fun startUsing(hand: Hands, stack: ItemStack?) {
        if (stack == null) return
        player.itemUse.start(hand, stack, duration(stack))
    }

    fun stopUsing() {
        player.using = null
    }

    /** Statement 59; item/client-behavior statement 6. */
    fun checkRelease() {
        if (player.using == null || interactions.useDown) return
        predictions.release()
    }

    /** Statement 60; item/client-behavior statement 7. */
    fun cancel() = predictions.cancel()

    /** Statement 62, run in the player tick; item/client-behavior statement 5. */
    fun tickUsing() = predictions.tick()

    /** Statement 61: entity event 9; item/client-behavior statement 8. */
    fun complete() = predictions.complete()

    /** Statement 61: entity event 2; the hit sound follows the entity (entity/combat-visuals 30). */
    fun kineticHit(entity: LivingEntity) {
        val time = session.world.time.age
        if (!PerItemPredictions.shouldPlayKineticHitFeedback(time, entity.lastKineticHit)) return
        entity.lastKineticHit = time
        val hand = entity.usingHand ?: return
        val stack = entity.equipment[if (hand == Hands.MAIN) EquipmentSlots.MAIN_HAND else EquipmentSlots.OFF_HAND] ?: return
        val sound = EntityEffects.soundId(session, InteractionComponents.map(stack, InteractionComponents.KINETIC_WEAPON)?.get("hit_sound")) ?: return
        val seed = session.world.random.nextLong()
        session.world.audio?.play(EntityFollowingSound(sound, entity.soundSource, 1.0f, 1.0f, entity, Random(seed)))
    }

    /** A local-player sound at [position] in the player's sound category (item/client-behavior statement 1). */
    fun playSound(sound: Any, position: Vec3d, volume: Float = 1.0f, pitch: Float = 1.0f) {
        val id = sound as? Codecs.IdOr<*> ?: return
        val name: ResourceLocation = if (id.id >= 0) session.registries.soundEvent[id.id] ?: return else ResourceLocation.of(((id.value as Map<*, *>)["sound_name"] ?: return).toString())
        session.world.audio?.play(name, position, volume, pitch, player.soundSource)
    }

    internal fun canUseGameMasterBlocks() = EditScreenSpec.gameMasterAllowed(player.abilities.infiniteMaterials, player.permissionLevel)

    private fun distance2(point: Vec3d, aabb: org.libreblock.data.registries.shapes.aabb.AABB): Double {
        val x = point.x.coerceIn(aabb.min.x, aabb.max.x)
        val y = point.y.coerceIn(aabb.min.y, aabb.max.y)
        val z = point.z.coerceIn(aabb.min.z, aabb.max.z)
        return TargetHandler.distance2(point, Vec3d(x, y, z))
    }

    companion object {
        const val REPEAT_DELAY = 4
        const val LONG = 72000

        fun consumeEffect(total: Int, remaining: Int) = total - remaining > (total * 0.21875f).toInt() && remaining % 4 == 0
    }
}
