/*
 * OpenBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.openblock.local

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.openblock.data.abilities.Gamemodes
import org.openblock.data.chat.message.SimpleChatMessage
import org.openblock.data.chat.type.DefaultMessageTypes
import org.openblock.data.entities.entities.player.additional.AdditionalDataUpdate
import org.openblock.data.entities.entities.player.local.Abilities
import org.openblock.data.registries.dimension.DimensionProperties
import org.openblock.data.registries.identified.ResourceLocation
import org.openblock.data.text.BaseComponent
import org.openblock.data.text.ChatComponent
import org.openblock.local.generator.ChunkGenerator
import org.openblock.local.storage.WorldStorage
import org.openblock.modding.event.events.TabListEntryChangeEvent
import org.openblock.modding.event.events.chat.ChatMessageEvent
import org.openblock.modding.event.events.chat.ChatMessageSendEvent
import org.openblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.openblock.protocol.ServerConnection
import org.openblock.protocol.network.session.Session
import org.openblock.protocol.network.session.play.PlaySession
import org.openblock.protocol.network.session.play.PlaySessionStates
import org.openblock.protocol.packets.c2s.C2SPacket
import org.openblock.protocol.packets.c2s.play.entity.move.PositionC2SP
import org.openblock.protocol.packets.c2s.play.entity.move.PositionRotationC2SP
import org.openblock.util.logging.Log
import org.openblock.util.logging.LogLevels
import org.openblock.util.logging.LogMessageType

class LocalConnection(
    val generator: (PlaySession) -> ChunkGenerator,
    val storage: (PlaySession) -> WorldStorage,
) : ServerConnection {
    override val identifier = "<local>"
    override var active by observed(false)
    private var detached = false
    private lateinit var session: PlaySession
    lateinit var chunks: LocalChunkManager

    fun sendMessage(message: Any, type: ResourceLocation = DefaultMessageTypes.CHAT) {
        val type = session.registries.messageType[type]!!
        session.events.fire(ChatMessageEvent(session, SimpleChatMessage(ChatComponent.of(message), type)))
    }


    override fun connect(session: Session) {
        if (session !is PlaySession) throw IllegalStateException("Not a play session?")
        Log.log(LogMessageType.NETWORK, LogLevels.INFO) { "Establishing local connection" }
        active = true
        this.session = session
        this.chunks = LocalChunkManager(session, storage.invoke(session), generator.invoke(session))


        session.util.resetWorld()
        session.util.prepareSpawn()


        session.world.dimension = DimensionProperties()
        session.player.additional.gamemode = Gamemodes.CREATIVE


        session.world.entities.clear(session, local = true)
        session.world.entities.add(1, null, session.player)

        session.player.abilities = Abilities(flying = true, allowFly = true)

        session.state = PlaySessionStates.SPAWNING

        val additional = session.player.additional

        session.tabList.uuid[session.player.uuid] = additional
        session.tabList.name[session.player.additional.name] = additional

        session.events.fire(TabListEntryChangeEvent(session, mapOf(session.player.uuid to AdditionalDataUpdate())))


        Log.log(LogMessageType.NETWORK, LogLevels.INFO) { "Loading local world" }
        chunks.storage.load(session.world)
        DefaultThreadPool += { chunks.update() }
        Log.log(LogMessageType.NETWORK, LogLevels.INFO) { "Loaded local world!" }

        session.player.physics.forceTeleport(Vec3d(0.5, 20.0, 0.5)) // TODO: teleport on ground (after world is loaded)


        session.events.listen<ChatMessageSendEvent> { sendMessage(BaseComponent(session.player.name, "> ", it.message.replace('&', '§'))) }

        session.state = PlaySessionStates.PLAYING

        sendMessage("§e${session.player.name} §ejoined the game!")
    }

    override fun disconnect() {
        active = false
    }

    override fun detach() {
        detached = true
    }

    override fun send(packet: C2SPacket) {
        if (detached) return
        packet.log(true)
        when (packet) {
            is PositionRotationC2SP -> chunks.update()
            is PositionC2SP -> chunks.update()
        }
    }
}
