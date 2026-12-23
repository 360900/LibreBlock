/*
 * LibreBlock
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

package org.libreblock.protocol.network.network.client.netty.packet.receiver

import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.ReportedException
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.protocol.network.network.client.ClientNetwork
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.session.Session
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.TransferStates
import org.libreblock.protocol.packets.registry.PacketType
import org.libreblock.protocol.packets.s2c.S2CPacket
import org.libreblock.protocol.packets.s2c.common.StoreCookieS2CP
import org.libreblock.protocol.packets.s2c.common.TransferS2CP
import org.libreblock.protocol.protocol.ProtocolStates

class PacketReceiver(
    val network: ClientNetwork,
    val session: Session,
) {
    private val listener: MutableList<C2SPacketListener> = ArrayList()
    private val queue: ArrayDeque<List<QueuedS2CP<*>>> = ArrayDeque(0)
    private val world = WorldPacketQueue()
    private val bundles = PlayPacketBundles(apply = ::deliverBundle, close = ::reject)

    /** Holds received packets back. They are handled in order on the receiving thread once resumed, behind anything already arriving there. */
    @Volatile
    var paused = false
        set(value) {
            synchronized(queue) {
                if (field == value) return
                field = value
            }
            if (!value) network.serial(::process)
        }


    private fun handle(packet: S2CPacket) {
        val profile = if (session is PlaySession) session.profiles.other else OtherProfileManager.selected
        val reduced = profile.log.reducedProtocolLog
        packet.log(reduced)
        packet.handle(session)
    }

    private fun handleError(type: PacketType, error: Throwable) {
        if (type.extra != null) {
            type.extra.onError(error, session)
        }
        network.handleError(error)
        // After the error is recorded, so whoever ends the session sees it.
        (session as? PlaySession)?.cancelTransfer()
    }

    /** After a transfer handed off nothing more runs; after the connection closed only the packets of a transfer still waiting do. */
    private fun eligible(packet: S2CPacket): Boolean {
        val transfer = (session as? PlaySession)?.transfer
        if (transfer == TransferStates.HANDED_OFF) return false
        if (network.connection.active) return true
        return transfer == TransferStates.PENDING && (packet is StoreCookieS2CP || packet is TransferS2CP)
    }

    /** Whether [packet] left no handling error. */
    private fun tryHandle(type: PacketType, packet: S2CPacket): Boolean {
        if (!eligible(packet)) return true

        try {
            handle(packet)
            return true
        } catch (exception: PacketHandleException) {
            handleError(type, exception)
        } catch (error: Throwable) {
            if (ClientCrashes.enabled && crash(type, error)) return false
            handleError(type, PacketHandleException(error))
        }
        return false
    }

    /** Statements 1.8.2 and 1.8.3 of spec other/gaps-9: an out-of-memory report or a fatal error crashes the client instead of disconnecting. */
    private fun crash(type: PacketType, error: Throwable): Boolean {
        if (error is ReportedException && error.report.error is OutOfMemoryError) {
            ClientCrashes.packet(error.report, type.name, network.connection.state, session as? PlaySession)
            ClientCrashes.store(error.report)
            return true
        }
        return (session as? PlaySession)?.closed != true && ClientCrashes.forward(error)
    }

    private fun tryHandle2(type: PacketType, packet: S2CPacket) {
        if (type.world) world += { tryHandle(type, packet) } else handleInline(type, packet)
    }

    /**
     * In play the packets wait for their turn behind the world packets off the receiving thread, so a running frame never holds up reading: later packets handled on arrival still run at once.
     * A barrier, and any packet outside play, waits on the receiving thread instead, since later packets decode in the state it leaves.
     */
    private fun handleInline(type: PacketType, packet: S2CPacket) {
        if (type.immediate) {
            tryHandle(type, packet)
            return
        }
        val ticker = (session as? PlaySession)?.ticker
        if (ticker != null && !type.barrier && network.connection.state == ProtocolStates.PLAY) {
            world += { ticker.exclusive { tryHandle(type, packet) } }
            return
        }
        world.drain()
        if (ticker == null) {
            tryHandle(type, packet)
            return
        }
        ticker.exclusive { tryHandle(type, packet) }
    }

    private fun handleInline(unit: List<QueuedS2CP<*>>) {
        unit.singleOrNull()?.let { return handleInline(it.type, it.packet) }
        val (immediate, packets) = unit.partition { it.type.immediate }
        for ((type, packet) in immediate) tryHandle(type, packet)
        if (packets.isNotEmpty()) handleBundle(packets)
    }

    /** Runs [packets] in order between the ticks of two frames; an error skips the rest. */
    private fun handleBundle(packets: List<QueuedS2CP<*>>) {
        val play = session as? PlaySession ?: return packets.forEach { handleInline(it.type, it.packet) }
        val run = { play.ticker.exclusive { play.world.entities.bundle { packets.all { tryHandle(it.type, it.packet) } } } }
        if (network.connection.state == ProtocolStates.PLAY && packets.none { it.type.barrier }) {
            world += { run() }
            return
        }
        world.drain()
        run()
    }

    private fun notify(packet: S2CPacket): Boolean {
        if (listener.isEmpty()) return false
        for (listener in listener) {
            val discard = ignoreAll { listener.onReceive(packet) } ?: continue
            if (discard) return true
        }
        return false
    }

    fun onReceive(type: PacketType, packet: S2CPacket) {
        if (network.detached) return
        if (!network.connection.active) return
        if ((session as? PlaySession)?.handedOff == true) return
        (session as? PlaySession)?.debugSamples?.receivedPackets?.incrementAndGet()
        if (bundles.receive(type, packet)) return
        deliver(type, packet)
    }

    /** A bundle the protocol does not allow closes the connection; a transfer waiting behind it never runs. */
    private fun reject() {
        (session as? PlaySession)?.cancelTransfer()
        network.disconnect()
    }

    /** Whether [packet] goes on to its handler. */
    private fun accept(packet: S2CPacket): Boolean {
        if (notify(packet)) return false
        // Marked on arrival, before it waits for its turn, so a server hanging up meanwhile cannot drop it.
        if (packet is TransferS2CP) (session as? PlaySession)?.markTransfer()
        return true
    }

    /** Holds [unit] back while packets are paused. */
    private fun hold(unit: List<QueuedS2CP<*>>) = synchronized(queue) {
        if (!paused && queue.isEmpty()) return@synchronized false
        queue += unit
        true
    }

    private fun deliver(type: PacketType, packet: S2CPacket) {
        if (!accept(packet) || hold(listOf(QueuedS2CP(type, packet)))) return
        tryHandle2(type, packet)
    }

    private fun deliverBundle(packets: List<QueuedS2CP<S2CPacket>>) {
        val unit = packets.filter { accept(it.packet) }
        if (unit.isEmpty() || hold(unit)) return
        handleInline(unit)
    }

    private fun process() {
        while (true) {
            handleInline(synchronized(queue) { if (paused) null else queue.removeFirstOrNull() } ?: return)
        }
    }

    operator fun plusAssign(listener: C2SPacketListener) = listen(listener)

    fun listen(listener: C2SPacketListener) {
        this.listener += listener
    }
}
