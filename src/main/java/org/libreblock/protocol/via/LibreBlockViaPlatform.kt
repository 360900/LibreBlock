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

package org.libreblock.protocol.via

import com.viaversion.viaversion.api.Via
import com.viaversion.viaversion.api.connection.UserConnection
import com.viaversion.viaversion.api.platform.ViaInjector
import com.viaversion.viaversion.api.platform.ViaPlatformLoader
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import com.viaversion.viaversion.api.protocol.version.VersionProvider
import com.viaversion.viaversion.configuration.AbstractViaConfig
import com.viaversion.viaversion.libs.gson.JsonObject
import com.viaversion.viaversion.platform.UserConnectionViaVersionPlatform
import com.viaversion.viaversion.protocols.v26_3to26_4.provider.LegacyKeyExchangeProvider
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.login.EncryptionS2CP
import org.libreblock.protocol.protocol.encryption.ProtocolCrypto
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.File
import java.util.*
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger
import javax.crypto.Cipher

/** ViaVersion's view of this client: every connection is our own outgoing one, the settings are ViaVersion's defaults except for the biome borders, and nothing is written to disk. */
class LibreBlockViaPlatform : UserConnectionViaVersionPlatform(File(RunConfiguration.home.toFile(), "viaversion")) {

    override fun createLogger(name: String): Logger = Logger.getLogger(name).apply {
        useParentHandlers = false
        handlers.forEach { removeHandler(it) }
        addHandler(LogForwarder)
    }

    override fun createConfig(): AbstractViaConfig = object : AbstractViaConfig(Defaults(dataFolder), logger) {
        override fun save(location: File, config: Map<String, Any>) = Unit
        override fun isCheckForUpdates() = false
        override fun emulate26_3BiomeZoom() = true // older clients scattered the borders of the biomes themselves
    }

    /** A settings file that is never read, and has no folder to create: ViaVersion runs on its bundled defaults. */
    private class Defaults(folder: File) : File(folder, "viaversion.yml") {
        override fun exists() = false
        override fun getParentFile(): File? = null
    }

    override fun getPlatformName() = "LibreBlock"

    override fun getPlatformVersion(): String = javaClass.`package`?.implementationVersion ?: "dev"

    private object LogForwarder : Handler() {
        override fun publish(record: LogRecord) {
            val level = if (record.level.intValue() >= Level.WARNING.intValue()) LogLevels.WARN else LogLevels.VERBOSE
            Log.log(LogMessageType.NETWORK, level) { record.thrown?.let { "[ViaVersion] ${record.message}: $it" } ?: "[ViaVersion] ${record.message}" }
        }

        override fun flush() = Unit
        override fun close() = Unit
    }
}

object LibreBlockViaInjector : ViaInjector {
    override fun inject() = Unit
    override fun uninject() = Unit
    override fun getServerProtocolVersion(): ProtocolVersion = serverProtocolVersions.first()
    override fun getServerProtocolVersions(): SortedSet<ProtocolVersion> = TreeSet(ProtocolVersion.getProtocols().filter { it.isKnown })
    override fun getEncoderName() = ViaEncoder.NAME
    override fun getDecoderName() = ViaDecoder.NAME
    override fun getDump() = JsonObject()
}

object LibreBlockViaLoader : ViaPlatformLoader {

    override fun load() {
        val providers = Via.getManager().providers
        providers.use(VersionProvider::class.java, VersionProvider { it.get(ViaTranslation.Target::class.java)?.version ?: throw IllegalStateException("No target version for $it") })
        providers.use(LegacyKeyExchangeProvider::class.java, KeyExchange)
    }

    override fun unload() = Unit

    /** An online mode server older than 26.4 asks for the old key exchange (protocol/login-flow): join the session service with its hash, answer, then encrypt with the shared secret. */
    private object KeyExchange : LegacyKeyExchangeProvider {

        override fun handleKeyExchange(connection: UserConnection, exchange: LegacyKeyExchangeProvider.LegacyKeyExchange) {
            val client = connection.get(ViaTranslation.Target::class.java)?.client ?: throw IllegalStateException("No client for the key exchange")
            val session = client.session as PlaySession
            check(!client.loginKeyReceived) { "Duplicate login key" }
            client.loginKeyReceived = true
            session.connectStatus = "connect.authorizing"
            if (exchange.shouldAuthenticate()) {
                if (!EncryptionS2CP.join(session) { EncryptionS2CP.checkAccount(session); session.account.join(exchange.serverHash()) }) return
            }
            session.connectStatus = "connect.encrypting"
            exchange.sendResponse()
            client.loginKeySent = true
            val secret = exchange.secretKey()
            client.setupEncryption(ProtocolCrypto.createStreamCipher(Cipher.ENCRYPT_MODE, secret), ProtocolCrypto.createStreamCipher(Cipher.DECRYPT_MODE, secret))
        }
    }
}
