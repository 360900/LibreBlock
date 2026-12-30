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

package org.libreblock.data.entities.event

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.client.Client
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityEffects.localSound
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.Sniffer
import org.libreblock.data.entities.entities.monster.Guardian
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.world.audio.GuardianAttackSound
import org.libreblock.data.world.audio.SnifferDiggingSound
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.WorldOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.WorldOptionsSpec
import org.libreblock.gui.rendering.particle.types.TrackingEmitter
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** Entity event packet dispatch (entity/combat-visuals 28, entity/client-entities 52). */
object EntityEventHandler {
    const val GUARDIAN_ATTACK = 21
    const val REDUCED_DEBUG_INFO = 22
    const val FULL_DEBUG_INFO = 23
    const val TOTEM = 35
    const val SNIFFER_DIGGING = 63
    val PERMISSION_EVENTS = 24..28
    private val TOTEM_SOUND = minecraft("item.totem.use")
    private val TOTEM_PARTICLE = minecraft("totem_of_undying")
    private val TOTEM_OF_UNDYING = minecraft("totem_of_undying")
    private const val DEATH_PROTECTION = "minecraft:death_protection"

    fun handle(session: PlaySession, entity: Entity, eventId: Int) {
        if (entity === session.player) {
            when (eventId) {
                9 -> session.camera.interactions.use.complete()
                in PERMISSION_EVENTS -> return permission(session, eventId - PERMISSION_EVENTS.first)
            }
        }
        if (eventId == 2 && entity is LivingEntity) session.camera.interactions.use.kineticHit(entity)
        when (eventId) {
            GUARDIAN_ATTACK -> {
                val guardian = entity as? Guardian ?: throw PacketHandleException(ClassCastException("Entity event 21 for ${entity.type.identifier}"))
                session.world.audio?.play(GuardianAttackSound(guardian))
                return
            }

            REDUCED_DEBUG_INFO, FULL_DEBUG_INFO -> if (entity is LocalPlayerEntity) {
                entity.reducedDebugInfo = eventId == REDUCED_DEBUG_INFO
                return
            }

            SNIFFER_DIGGING -> {
                val sniffer = entity as? Sniffer ?: throw PacketHandleException(ClassCastException("Entity event 63 for ${entity.type.identifier}"))
                session.world.audio?.play(SnifferDiggingSound(sniffer))
                return
            }

            TOTEM -> return totem(session, entity)
        }
        if (entity.handleEvent(eventId)) return
        val event = EntityEvents.get(session.version, entity, eventId)
        if (event == null) {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Unknown entity event (entity=${entity.type.identifier}, id=$eventId)" }
            return
        }
        event.unsafeCast<EntityEvent<Entity>>().handle(entity)
    }

    /** Events 24 to 28; a crossing of the gamemaster level notifies the open screen (ui/world-options-remote statement 13). */
    private fun permission(session: PlaySession, level: Int) {
        val before = WorldOptionsSpec.gameMaster(session.player.permissionLevel)
        session.player.permissionLevel = level
        val after = WorldOptionsSpec.gameMaster(level)
        if (before != after) Client.active?.openScreen { WorldOptionsScreen.gameMasterChanged(it, after) }
    }

    /** Event 35: totem emitter, sound and the local item activation (entity/combat-visuals 28, entity/client-entities 51). */
    private fun totem(session: PlaySession, entity: Entity) {
        session.world.particle?.add(TrackingEmitter(session, entity, TOTEM_PARTICLE, TrackingEmitter.TOTEM_LIFETIME))
        if (!entity.isSilent) entity.localSound(TOTEM_SOUND, entity.physics.position, 1.0f, 1.0f)
        if (entity !is LocalPlayerEntity) return
        entity.totemActivation.activate(deathProtection(session, entity) ?: return, entity.random)
    }

    private fun deathProtection(session: PlaySession, player: LocalPlayerEntity): ItemStack? {
        for (hand in arrayOf(Hands.MAIN, Hands.OFF)) {
            val stack = player.equipment[hand.slot]
            if (stack != null && ItemData.has(stack, DEATH_PROTECTION)) return stack
        }
        return ItemStackUtil.of(session.registries.item[TOTEM_OF_UNDYING] ?: return null)
    }
}
