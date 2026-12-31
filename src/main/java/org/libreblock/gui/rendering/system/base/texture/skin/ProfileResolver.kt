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

package org.libreblock.gui.rendering.system.base.texture.skin

import de.bixilon.kutil.concurrent.pool.io.DefaultIOPool
import de.bixilon.kutil.uuid.UUIDUtil.toUUID
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.client.ClientOptions
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.AccountCapabilities
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.entities.entities.player.properties.ResolvableProfile
import org.libreblock.data.entities.entities.player.properties.textures.PlayerTextures
import org.libreblock.data.entities.entities.player.tab.TabList
import java.net.HttpURLConnection
import java.net.URI
import java.util.*
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration.Companion.minutes

/**
 * Dynamic profile lookups by name and by id of spec other/gaps-6 statements 14 to 18.
 * Without a [store] (no signed-in online account) the repository and session steps are skipped: only the player list is asked.
 * A repository that gives no reply stores nothing and gives no result.
 */
class ProfileResolver(
    private val store: NameStore?,
    private val repository: (String) -> Pair<UUID, String>? = ::findByName,
    private val service: (UUID) -> PlayerProperties? = ::fetch,
    clock: () -> Long = System::nanoTime,
    private val pool: (() -> Unit) -> Unit = { DefaultIOPool += it },
) {
    data class Resolved(val id: UUID, val textures: PlayerTextures?)

    private val byId = ExpiringCache<UUID, CompletableFuture<Resolved?>>(TTL, SIZE, clock)
    private val byName = ExpiringCache<String, CompletableFuture<Resolved?>>(TTL, SIZE, clock)

    private fun <T> submit(task: () -> T?): CompletableFuture<T?> = CompletableFuture<T?>().apply { pool { complete(runCatching(task).getOrNull()) } }

    /** Statement 14 for a name, statement 17 for an id; null without a result (statement 18). */
    fun resolve(profile: ResolvableProfile, players: TabList?): CompletableFuture<Resolved?> {
        profile.uuid?.let { id ->
            players?.listed { uuid[id]?.let { id to it.properties } }?.let { return it }
            return byId(id)
        }
        val name = profile.name ?: return CompletableFuture.completedFuture(null)
        players?.listed { uuid.entries.firstOrNull { it.value.name.equals(name, ignoreCase = true) }?.let { it.key to it.value.properties } }?.let { return it }
        return byName(name)
    }

    /** The player [find] gives, looked for while no packet changes the list; the account services are only asked without the lock. */
    private fun TabList.listed(find: TabList.() -> Pair<UUID, PlayerProperties?>?): CompletableFuture<Resolved?>? {
        val (id, properties) = exclusive { find() } ?: return null
        return CompletableFuture.completedFuture(Resolved(id, properties?.textures))
    }

    fun byId(id: UUID): CompletableFuture<Resolved?> {
        if (store == null) return CompletableFuture.completedFuture(null)
        return byId.getOrPut(id) { submit { service(id)?.let { Resolved(id, it.textures) } } }
    }

    fun byName(name: String): CompletableFuture<Resolved?> {
        if (store == null || !ResolvableProfile.validName(name)) return CompletableFuture.completedFuture(null)
        return byName.getOrPut(name) { submit { idOf(name) }.thenCompose { id -> id?.let { byId(it) } ?: CompletableFuture.completedFuture(null) } }
    }

    /** Statement 15: an id for every reply of the repository; throws when it gives none. */
    fun idOf(name: String): UUID {
        val store = store ?: throw IllegalStateException("No account service")
        val key = name.lowercase(Locale.ROOT)
        store[key]?.let { return it.id }
        val (id, found) = repository(key) ?: Pair(ResolvableProfile.offline(key), key)
        store.put(key, id, found)
        return id
    }

    companion object {
        val TTL = 10.minutes
        const val SIZE = 256
        const val REPOSITORY = "https://api.mojang.com/users/profiles/minecraft/"

        /** Whether [account] may use the account services: a signed-in online account outside offline developer mode. */
        fun online(account: Account) = !ClientOptions.offlineDeveloperMode && AccountCapabilities.ENCRYPTION in account.capabilities

        /** The account services' profile for [name], null when there is none; throws without a reply. */
        fun findByName(name: String): Pair<UUID, String>? {
            val connection = URI(REPOSITORY + name).toURL().openConnection() as HttpURLConnection
            try {
                when (connection.responseCode) {
                    HttpURLConnection.HTTP_OK -> Unit
                    HttpURLConnection.HTTP_NO_CONTENT, HttpURLConnection.HTTP_NOT_FOUND -> return null
                    else -> throw IllegalStateException("No reply: ${connection.responseCode}")
                }
                val data = connection.inputStream.readJsonObject()
                return Pair((data["id"] as String).toUUID(), data["name"] as String)
            } finally {
                connection.disconnect()
            }
        }

        fun fetch(id: UUID): PlayerProperties? = PlayerProperties.fetch(id)
    }
}
