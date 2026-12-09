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
package org.libreblock.protocol.packets.s2c.login

import de.bixilon.kutil.base64.Base64Util.toBase64
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.accounts.AccountCapabilities
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.login.EncryptionC2SP
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.encryption.CryptManager
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.math.BigInteger
import javax.crypto.Cipher

class EncryptionS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val serverId: String = buffer.readString()
    val publicKey: ByteArray = buffer.readByteArray()
    val nonce: ByteArray = buffer.readByteArray()
    val authenticate = buffer.readBoolean()

    override fun handle(session: PlaySession) {
        if (authenticate && AccountCapabilities.ENCRYPTION !in session.account.capabilities && !session.profiles.account.ignoreNotEncryptedAccount) {
            throw IllegalAccessError("Account does not support encryption, but the server requested it!\nMaybe you try to join with an offline account on an online server?")
        }

        val secretKey = CryptManager.createNewSharedKey()
        val publicKey = CryptManager.decodePublicKey(publicKey)
        val serverHash = BigInteger(CryptManager.getServerHash(serverId, publicKey, secretKey)).toString(16)
        if (authenticate) session.account.join(serverHash)

        val encryptCipher = CryptManager.createNetCipherInstance(Cipher.ENCRYPT_MODE, secretKey)
        val decryptCipher = CryptManager.createNetCipherInstance(Cipher.DECRYPT_MODE, secretKey)

        val encryptedSecretKey = CryptManager.encryptData(publicKey, secretKey.encoded)
        session.connection.send(EncryptionC2SP(encryptedSecretKey, CryptManager.encryptData(publicKey, nonce)))

        session.connection.unsafeCast<NetworkConnection>().client!!.setupEncryption(encryptCipher, decryptCipher)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Encryption (serverId=$serverId, publicKey=${publicKey.toBase64()}, nonce=${nonce.toBase64()}, authenticate=$authenticate)" }
    }
}
