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

import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.ReportedException
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.protocol.network.network.client.ClientNetwork
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.session.Session
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.registry.PacketType
import org.libreblock.protocol.packets.s2c.S2CPacket

class PacketReceiver(
    val network: ClientNetwork,
    val session: Session,
) {
    private val listener: MutableList<C2SPacketListener> = ArrayList()
    private val queue: MutableList<QueuedS2CP<*>> = ArrayList(0)
    private val world = WorldPacketQueue()
    private val bundles = PlayPacketBundles(apply = { deliver(it.type, it.packet, async = false) }, close = { network.disconnect() })
    var paused = false
        set(value) {
            if (field == value) return
            if (!value) process() // try to keep order
            field = value
            if (!value) process() // flush again, so packets that might got queued won't get lost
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
    }

    private fun tryHandle(type: PacketType, packet: S2CPacket) {
        if (!network.connection.active) return

        try {
            handle(packet)
        } catch (exception: PacketHandleException) {
            handleError(type, exception)
        } catch (error: Throwable) {
            if (ClientCrashes.enabled && crash(type, error)) return
            handleError(type, PacketHandleException(error))
        }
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

    private fun PacketType.handleAsync(): Boolean {
        if (!threadSafe) return false
        if (lowPriority) return true
        if (DefaultThreadPool.queueSize >= (DefaultThreadPool.threadCount - 1)) return false // might backlog a bit
        return true
    }

    private fun tryHandle2(type: PacketType, packet: S2CPacket) {
        when {
            type.handleAsync() -> DefaultThreadPool += ThreadPoolRunnable(forcePool = true, priority = if (type.lowPriority) ThreadPool.Priorities.NORMAL else ThreadPool.Priorities.HIGH) { tryHandle(type, packet) }
            type.world -> world += { tryHandle(type, packet) }
            else -> handleInline(type, packet)
        }
    }

    private fun handleInline(type: PacketType, packet: S2CPacket) {
        if (type.immediate) return tryHandle(type, packet)
        if (!type.threadSafe && !type.arrival) world.drain()
        val ticker = (session as? PlaySession)?.ticker ?: return tryHandle(type, packet)
        ticker.exclusive { tryHandle(type, packet) }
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
        (session as? PlaySession)?.debugSamples?.receivedPackets?.incrementAndGet()
        if (bundles.receive(type, packet)) return
        deliver(type, packet)
    }

    private fun deliver(type: PacketType, packet: S2CPacket, async: Boolean = true) {
        val discard = notify(packet)
        if (discard) return

        if (paused) {
            queue += QueuedS2CP(type, packet)
        } else if (async) {
            tryHandle2(type, packet)
        } else {
            handleInline(type, packet)
        }
    }

    private fun process() {
        while (queue.isNotEmpty()) {
            val (type, packet) = queue.removeAt(0)
            handleInline(type, packet)
        }
    }

    operator fun plusAssign(listener: C2SPacketListener) = listen(listener)

    fun listen(listener: C2SPacketListener) {
        this.listener += listener
    }
}
