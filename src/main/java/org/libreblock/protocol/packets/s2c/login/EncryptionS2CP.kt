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
package org.libreblock.protocol.packets.s2c.login

import de.bixilon.kutil.base64.Base64Util.toBase64
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.AccountCapabilities
import org.libreblock.data.accounts.AccountStates
import org.libreblock.data.accounts.SessionExpiredException
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.modding.event.events.KickEvent
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.login.EncryptionC2SP
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.encryption.CryptManager
import org.libreblock.protocol.protocol.encryption.LoginKeyExchange
import org.libreblock.util.account.AccountUtil
import org.libreblock.util.account.microsoft.minecraft.MinecraftAPIException
import org.libreblock.util.http.exceptions.AuthenticationException
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.math.BigInteger
import java.security.PublicKey
import javax.crypto.Cipher

class EncryptionS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    private val modern = buffer.session.version.protocolId >= MODERN_PROTOCOL

    val salt: Long
    val serverId: String
    val publicKey: ByteArray
    val serverKey: PublicKey?
    val nonce: ByteArray
    val authenticate: Boolean

    init {
        if (modern) {
            salt = buffer.readLong()
            serverId = buffer.readString().also { require(it.length <= 20) { "Server name too long" } }
            publicKey = buffer.readKey()
            serverKey = CryptManager.decodeX25519PublicKey(publicKey)
            nonce = ByteArray(0)
            authenticate = buffer.readBoolean()
        } else {
            salt = 0
            serverId = buffer.readString()
            publicKey = buffer.readByteArray()
            serverKey = null
            nonce = buffer.readByteArray()
            authenticate = buffer.readBoolean()
        }
    }

    override fun handle(session: PlaySession) {
        val client = client(session)
        check(!client.loginKeyReceived) { "Duplicate login key" }
        client.loginKeyReceived = true
        session.connectStatus = "connect.authorizing"

        if (modern) {
            val exchange = LoginKeyExchange.create(
                clientName = session.account.username,
                protocolId = session.version.protocolId,
                salt = salt,
                serverName = serverId,
                serverKey = serverKey!!,
                authenticationRequested = authenticate,
            )
            client.pendingLoginExchange = exchange
            if (!authenticate) {
                session.connectStatus = "connect.encrypting"
                session.connection.send(EncryptionC2SP(exchange.clientKey.encoded, signature = exchange.integrityDigest()))
                client.loginKeyPending = true
                return
            }
            DefaultThreadPool += ThreadPoolRunnable(forcePool = true) {
                val error = attempt { checkAccount(session); joinSession(session.account, exchange.authenticationDigest()) }
                client.execute {
                    if (!joined(session, error) || client.pendingLoginExchange !== exchange) return@execute
                    session.connectStatus = "connect.encrypting"
                    client.loginKeySent = true
                    session.connection.send(EncryptionC2SP(exchange.clientKey.encoded, signature = exchange.integrityDigest()))
                }
            }
            return
        }

        val secretKey = CryptManager.createNewSharedKey()
        val decodedKey = CryptManager.decodePublicKey(publicKey)
        val serverHash = BigInteger(CryptManager.getServerHash(serverId, decodedKey, secretKey)).toString(16)
        if (authenticate && !join(session) { checkAccount(session); joinSession(session.account, serverHash) }) return

        val encryptCipher = CryptManager.createNetCipherInstance(Cipher.ENCRYPT_MODE, secretKey)
        val decryptCipher = CryptManager.createNetCipherInstance(Cipher.DECRYPT_MODE, secretKey)

        val encryptedSecretKey = CryptManager.encryptData(decodedKey, secretKey.encoded)
        session.connectStatus = "connect.encrypting"
        session.connection.send(EncryptionC2SP(encryptedSecretKey, CryptManager.encryptData(decodedKey, nonce)))

        session.connection.unsafeCast<NetworkConnection>().client!!.setupEncryption(encryptCipher, decryptCipher)
    }

    private fun client(session: PlaySession) = session.connection.unsafeCast<NetworkConnection>().client!!

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Encryption (serverId=$serverId, publicKey=${publicKey.toBase64()}, nonce=${nonce.toBase64()}, authenticate=$authenticate)" }
    }

    companion object {
        const val MODERN_PROTOCOL = 778

        fun checkAccount(session: PlaySession) {
            if (AccountCapabilities.ENCRYPTION in session.account.capabilities || session.profiles.account.ignoreNotEncryptedAccount) return
            throw AuthenticationException(401, "Account does not support encryption, but the server requested it!\nMaybe you try to join with an offline account on an online server?")
        }

        /** Joins with the account's cached token; a refused token marks the account expired and fails with [SessionExpiredException], a later successful join clears that. */
        fun joinSession(account: Account, serverId: String) {
            try {
                account.join(serverId)
            } catch (error: Exception) {
                if (AccountUtil.loginFailureKey(error) != AccountUtil.INVALID_SESSION) throw error
                account.state = AccountStates.EXPIRED
                throw SessionExpiredException(error)
            }
            if (account.state == AccountStates.EXPIRED) account.state = AccountStates.WORKING
        }

        /** Joins the session service on the calling thread, see [joined]. */
        fun join(session: PlaySession, join: () -> Unit): Boolean = joined(session, attempt(join))

        private fun attempt(join: () -> Unit): Exception? {
            try {
                join()
            } catch (error: Exception) {
                return error
            }
            return null
        }

        /** The outcome of a session join, on the network thread: a LAN server goes on after an auth failure, any other auth failure disconnects (an expired sign-in asks to sign in again), other failures leave login waiting. */
        private fun joined(session: PlaySession, error: Exception?): Boolean {
            if (error == null) return true
            if (error !is MinecraftAPIException && error !is AuthenticationException && error !is SessionExpiredException) {
                Log.log(LogMessageType.AUTHENTICATION, LogLevels.WARN) { "Could not join the session service, leaving login waiting: $error" }
                return false
            }
            if (session.server?.isLan == true) {
                Log.log(LogMessageType.AUTHENTICATION, LogLevels.WARN) { "Could not authenticate with the session service, going on with the LAN world: $error" }
                return true
            }
            session.events.fire(KickEvent(session, IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("disconnect.loginFailedInfo"), authFailure(error)), sessionExpired = error is SessionExpiredException))
            session.terminate()
            return false
        }

        private fun authFailure(error: Exception): Any {
            if (error is SessionExpiredException) {
                // LibreBlock adds a line pointing at the disconnected screen's Sign in again button to the invalid session text.
                return IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("disconnect.loginFailedInfo.signInAgain"), IntegratedLanguage.LANGUAGE.forceTranslate(minecraft(AccountUtil.INVALID_SESSION)))
            }
            AccountUtil.loginFailureKey(error)?.let { return IntegratedLanguage.LANGUAGE.forceTranslate(minecraft(it)) }
            return when (error) {
                is MinecraftAPIException -> error.error?.errorMessage ?: error.error?.error ?: error.message ?: error.toString()
                else -> error.message ?: error.toString()
            }
        }
    }
}

private fun PlayInByteBuffer.readKey(): ByteArray {
    val length = readVarInt()
    require(length in 0..384) { "Login key too long: $length" }
    return readByteArray(length)
}
