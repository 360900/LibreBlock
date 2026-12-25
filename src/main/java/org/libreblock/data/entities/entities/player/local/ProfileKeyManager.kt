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

package org.libreblock.data.entities.entities.player.local

import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.AccountAccess
import org.libreblock.data.chat.signature.ChatSignatureProperties.KEY_REFRESH
import org.libreblock.protocol.PlayerPublicKey
import org.libreblock.protocol.protocol.encryption.CryptManager
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.File
import java.time.Instant
import java.util.*
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

/** Holds the profile key pair and prepares it (spec protocol/secure-chat statements 1 to 4). */
class ProfileKeyManager(
    private val fetch: () -> Map<String, Any>?,
    private val file: File?,
    private val clock: () -> Instant = Instant::now,
    private val executor: Executor = AccountAccess.EXECUTOR,
) {
    @Volatile
    var pair: PlayerPrivateKey? = null
        private set
    private var nextRefresh: Instant = Instant.MIN
    private var latest: CompletableFuture<PlayerPrivateKey?> = CompletableFuture.completedFuture(null)

    @Synchronized
    fun prepare(): CompletableFuture<PlayerPrivateKey?> {
        nextRefresh = clock().plus(KEY_REFRESH)
        latest = latest.handle { _, _ -> }.thenApplyAsync({ load() }, executor)
        return latest
    }

    @Synchronized
    fun refreshDue(): Boolean {
        val now = clock()
        val pair = pair
        return latest.isDone && now.isAfter(nextRefresh) && (pair == null || pair.refreshAfter.isBefore(now))
    }

    private fun load(): PlayerPrivateKey? {
        try {
            val held = pair
            if (held != null && !held.refreshAfter.isBefore(clock())) return held
            pair = try {
                fetch()?.let { parse(it) }
            } catch (error: Throwable) {
                Log.log(LogMessageType.AUTHENTICATION, LogLevels.WARN) { "Failed to fetch the profile key pair: $error" }
                held
            }
            return pair
        } finally {
            file?.delete()
        }
    }

    companion object {
        private val MANAGERS = Collections.synchronizedMap(WeakHashMap<Account, ProfileKeyManager>())

        fun profileKeyFile(account: Account): File = RunConfiguration.home.resolve("profilekeys").resolve("${account.uuid}.json").toFile()

        fun of(account: Account): ProfileKeyManager = MANAGERS.getOrPut(account) { ProfileKeyManager(account::fetchKey, profileKeyFile(account)) }

        fun parse(response: Map<String, Any>): PlayerPrivateKey {
            val pair = response["keyPair"] as? Map<*, *> ?: throw IllegalArgumentException("Response has no key pair")
            val public = pair["publicKey"]?.toString()?.takeIf { it.isNotEmpty() } ?: throw IllegalArgumentException("Response has no public key")
            val signature = response["publicKeySignatureV2"]?.toString()?.let { Base64.getDecoder().decode(it) }?.takeIf { it.isNotEmpty() } ?: throw IllegalArgumentException("Response has no public key signature")
            val expiry = Instant.parse(response["expiresAt"].toString())
            val publicKey = CryptManager.getPlayerPublicKey(public)
            val private = CryptManager.getPlayerPrivateKey(pair["privateKey"].toString())
            return PlayerPrivateKey(private, PlayerPublicKey(expiry, publicKey, signature), Instant.parse(response["refreshedAfter"].toString()))
        }
    }
}
