/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.test

import org.xbill.DNS.EDNSOption
import org.xbill.DNS.Lookup
import org.xbill.DNS.Message
import org.xbill.DNS.Resolver
import org.xbill.DNS.TSIG
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.net.spi.InetAddressResolver
import java.net.spi.InetAddressResolverProvider
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import java.util.stream.Stream

/** Name lookups fail at once, except within [download]: a test that waits for the network hangs with it. */
object OfflineNetwork {
    private val downloads = AtomicInteger()
    val offline get() = downloads.get() == 0

    /** For the game data every test shares, before the first test runs. */
    fun <T> download(action: () -> T): T {
        downloads.incrementAndGet()
        try {
            return action()
        } finally {
            downloads.decrementAndGet()
        }
    }

    /** The client queries SRV records without Java's resolver. */
    fun install() = Lookup.setDefaultResolver(OfflineResolver)

    private object OfflineResolver : Resolver {
        override fun setPort(port: Int) = Unit
        override fun setTCP(flag: Boolean) = Unit
        override fun setIgnoreTruncation(flag: Boolean) = Unit
        override fun setEDNS(version: Int, payloadSize: Int, flags: Int, options: List<EDNSOption>?) = Unit
        override fun setTSIGKey(key: TSIG?) = Unit
        override fun setTimeout(timeout: Duration) = Unit
        override fun send(query: Message): Message = throw IOException("Tests run offline: ${query.question}")
        override fun sendAsync(query: Message, executor: Executor): CompletionStage<Message> = CompletableFuture.failedFuture(IOException("Tests run offline: ${query.question}"))
    }
}

class OfflineResolverProvider : InetAddressResolverProvider() {
    override fun name() = "offline"

    override fun get(configuration: Configuration): InetAddressResolver {
        val builtin = configuration.builtinResolver()
        return object : InetAddressResolver {
            override fun lookupByName(host: String, policy: InetAddressResolver.LookupPolicy): Stream<InetAddress> {
                if (host == LOCALHOST) return Stream.of(InetAddress.getByAddress(host, byteArrayOf(127, 0, 0, 1)))
                if (OfflineNetwork.offline) throw UnknownHostException("Tests run offline: $host")
                return builtin.lookupByName(host, policy)
            }

            override fun lookupByAddress(address: ByteArray): String {
                if (InetAddress.getByAddress(address).isLoopbackAddress) return LOCALHOST
                throw UnknownHostException("Tests run offline: ${address.joinToString(".")}")
            }
        }
    }

    private companion object {
        const val LOCALHOST = "localhost"
    }
}
