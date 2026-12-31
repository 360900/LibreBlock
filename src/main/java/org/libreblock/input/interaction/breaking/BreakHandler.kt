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

package org.libreblock.input.interaction.breaking

import org.libreblock.data.tutorial.Tutorial
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.predicates.AdventurePredicates
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.mining.MiningEffect
import org.libreblock.data.registries.effects.other.OtherEffect
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.world.breaking.BlockBreakingProgress
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionComponents
import org.libreblock.input.interaction.InteractionManager
import org.libreblock.modding.event.events.BlockBreakAnimationEvent
import org.libreblock.protocol.network.session.play.tick.SessionTicker
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import kotlin.math.pow

/** Block breaking (combat/interaction, Breaking blocks). */
class BreakHandler(
    val interactions: InteractionManager,
) {
    private val session = interactions.session
    private val player get() = session.player

    var destroying = false
        private set
    var position = BlockPosition(-1, -1, -1)
        private set
    var face: Directions? = null
        private set
    private var item: ItemStack? = null
    var progress = 0.0f
        private set
    var delay = 0

    private val mainHand get() = player.items.inventory[EquipmentSlots.MAIN_HAND]

    /** Statement 38. */
    fun progress(state: BlockState): Float {
        val time = state.block.base.destroyTime
        if (time == -1.0f) return 0.0f
        val stack = mainHand
        val (tool, correct) = InteractionComponents.tool(session, stack, state)
        var speed = tool
        if (speed > 1.0f) speed += player.attributes[MinecraftAttributes.MINING_EFFICIENCY].toFloat()
        val haste = player.effects[MiningEffect.Haste]
        val conduit = player.effects[OtherEffect.ConduitPower]
        if (haste != null || conduit != null) speed *= 1.0f + (maxOf(haste?.amplifier ?: 0, conduit?.amplifier ?: 0) + 1) * 0.2f
        player.effects[MiningEffect.MiningFatigue]?.let { speed *= 0.3.pow(it.amplifier + 1).toFloat() }
        speed *= player.attributes[MinecraftAttributes.BLOCK_BREAK_SPEED].toFloat()
        if (player.physics().eyeInWater) speed *= player.attributes[MinecraftAttributes.SUBMERGED_MINING_SPEED].toFloat()
        if (!player.physics.onGround) speed /= 5.0f
        val divisor = if (!state.block.base.toolRequired || correct) 30 else 100
        return speed / time / divisor
    }

    /** Adventure break permission gate. */
    fun restricted(position: BlockPosition, state: BlockState = AdventurePredicates.stateAt(session, position)): Boolean {
        if (player.isLocalSpectator) return true
        if (player.localGamemode != Gamemodes.ADVENTURE || player.abilities.mayBuild) return false
        val stack = mainHand ?: return true
        val observation = AdventurePredicates.Observation(session, position, state)
        return !AdventurePredicates.test(observation, stack, InteractionComponents.CAN_BREAK)
    }

    private fun same(position: BlockPosition): Boolean {
        if (position != this.position) return false
        return AdventurePredicates.sameStack(mainHand, item)
    }

    /** After the answer to a teleport that waits, and all in their order: a late cancel would end the next digging. */
    private fun send(action: PlayerActionC2SP.Actions, position: BlockPosition, face: Directions?, sequence: Int) {
        val packet = PlayerActionC2SP(action, position, face ?: Directions.DOWN, sequence)
        @Suppress("USELESS_CAST")
        (session.ticker as SessionTicker?)?.teleports?.follow { packet } ?: session.connection.send(packet)
    }

    /** Statement 40. */
    fun start(position: BlockPosition, face: Directions): Boolean {
        val observed = AdventurePredicates.stateAt(session, position)
        if (restricted(position, observed)) return false
        if (!session.world.border.isInside(position)) return false
        if (player.abilities.instantBreak) {
            Tutorial.instance.breaking(observed.block, 1.0f)
            session.predictions.predict { destroy(position); send(PlayerActionC2SP.Actions.START_DIGGING, position, face, it) }
            delay = DELAY
            return true
        }
        if (destroying && same(position)) return true
        Tutorial.instance.breaking(observed.block, 0.0f)
        if (destroying) send(PlayerActionC2SP.Actions.CANCELLED_DIGGING, this.position, face, 0)
        session.predictions.predict {
            if (!isAir(observed) && progress == 0.0f) interactions.use.reactions.attack(position, observed)
            if (!isAir(observed) && progress(observed) >= 1.0f) {
                destroy(position)
            } else {
                destroying = true
                this.position = position
                this.face = face
                this.item = mainHand
                this.progress = 0.0f
                display(null)
                if (!isAir(observed)) LevelEventHandler.handle(session, 2020, position, face.ordinal, false)
            }
            send(PlayerActionC2SP.Actions.START_DIGGING, position, face, it)
        }
        return true
    }

    /** Statement 41. */
    fun continueBreaking(position: BlockPosition, face: Directions): Boolean {
        interactions.hotbar.sync()
        if (delay > 0) {
            delay--
            return true
        }
        if (player.abilities.instantBreak && session.world.border.isInside(position)) {
            delay = DELAY
            Tutorial.instance.breaking(session.world[position]?.block, 1.0f)
            session.predictions.predict { destroy(position); send(PlayerActionC2SP.Actions.START_DIGGING, position, face, it) }
            return true
        }
        if (!same(position)) return start(position, face)
        val state = AdventurePredicates.stateAt(session, position)
        if (isAir(state)) {
            destroying = false
            return false
        }
        progress += progress(state)
        Tutorial.instance.breaking(state.block, progress.coerceIn(0.0f, 1.0f))
        if (progress >= 1.0f) {
            destroying = false
            session.predictions.predict { destroy(position); send(PlayerActionC2SP.Actions.FINISHED_DIGGING, position, face, it) }
            this.face = null
            progress = 0.0f
            delay = DELAY
        } else if (face != this.face) {
            this.face = face
            send(PlayerActionC2SP.Actions.CHANGE_FACE, position, face, 0)
        }
        display(position)
        return true
    }

    /** Statement 44. */
    fun stop() {
        if (!destroying) return
        Tutorial.instance.breaking(session.world[position]?.block, -1.0f)
        send(PlayerActionC2SP.Actions.CANCELLED_DIGGING, position, Directions.DOWN, 0)
        destroying = false
        progress = 0.0f
        display(null)
        player.resetAttackStrength()
    }

    /** Block break animation progress, kept per entity. */
    private fun display(position: BlockPosition?) {
        val stage = if (position != null) BlockBreakingProgress.stage(progress) else -1
        session.world.breaking.update(player.id, position ?: this.position, stage, session.world.time.age)
        session.events.fire(BlockBreakAnimationEvent(session, player.id, position ?: this.position, if (stage < 0) null else stage / 9.0f))
    }

    /** The breaking record is created on login (block/client-prediction, Block breaking). */
    fun reset() {
        destroying = false
        position = BlockPosition(-1, -1, -1)
        face = null
        item = null
        progress = 0.0f
        delay = 0
    }

    /** Destruction permission, reactions and completion. */
    fun destroy(position: BlockPosition): Boolean {
        val state: BlockState = AdventurePredicates.stateAt(session, position)
        if (restricted(position, state)) return false
        val stack = mainHand
        if (stack?.item?.identifier == DEBUG_STICK || (player.abilities.instantBreak && !InteractionComponents.canDestroyInCreative(stack))) return false
        if (state.block.identifier in GAME_MASTER && !(player.abilities.instantBreak && player.permissionLevel >= 2)) return false
        if (isAir(state)) return false
        DestroyReactions.destroy(session, position, state, stack)
        return true
    }

    companion object {
        const val DELAY = 5
        private val DEBUG_STICK = minecraft("debug_stick")
        val GAME_MASTER = setOf("command_block", "chain_command_block", "repeating_command_block", "structure_block", "jigsaw", "test_block", "test_instance_block").map { minecraft(it) }.toSet()

        fun isAir(state: BlockState?) = state.isAir()
    }
}
