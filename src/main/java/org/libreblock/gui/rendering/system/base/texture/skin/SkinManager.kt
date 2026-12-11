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

package org.libreblock.gui.rendering.system.base.texture.skin

import de.bixilon.kutil.concurrent.pool.io.DefaultIOPool
import org.libreblock.assets.AssetsManager
import org.libreblock.data.accounts.Account
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.entities.entities.player.properties.ResolvableProfile
import org.libreblock.data.entities.entities.player.properties.textures.PlayerTexture
import org.libreblock.data.entities.entities.player.properties.textures.PlayerTextures
import org.libreblock.data.entities.entities.player.tab.TabList
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureListener
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.skin.vanilla.DefaultSkinProvider
import org.libreblock.gui.rendering.textures.TextureUtil.isBlack
import org.libreblock.gui.rendering.textures.TextureUtil.readTexture
import java.io.ByteArrayInputStream
import java.util.*
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class SkinManager(private val textures: TextureManager) {
    lateinit var default: DefaultSkinProvider
        private set
    private var local: UUID? = null
    private val profiles = ExpiringCache<Pair<UUID, Any?>, CompletableFuture<PlayerSkin?>>(15.seconds)
    private val rendered = ExpiringCache<ResolvableProfile, CompletableFuture<PlayerSkin?>>(5.minutes)
    private val resolved = ExpiringCache<UUID, CompletableFuture<PlayerProperties?>>(10.minutes, 256)
    private val loaded = SkinTextureType.entries.associateWith { HashMap<String, CompletableFuture<DynamicTexture>>() }

    fun initialize(account: Account, assets: AssetsManager) {
        default = DefaultSkinProvider(this.textures.dynamic, assets)
        default.initialize()
        local = account.uuid
    }

    /** Signed textures are required for every profile except the local user's own. */
    fun requireSecure(uuid: UUID) = uuid != local

    fun lookup(uuid: UUID, textures: PlayerTextures?, async: Boolean = true): CompletableFuture<PlayerSkin?> {
        if (DEFAULT_OVERRIDE) return CompletableFuture.completedFuture(default[uuid])
        return profiles.getOrPut(Pair(uuid, textures?.packed ?: textures)) { resolve(uuid, textures, async) }
    }

    fun lookup(player: PlayerEntity, async: Boolean = true): SkinLookup {
        val uuid = player.uuid ?: return SkinLookup(default[null], CompletableFuture.completedFuture(null), true)
        return SkinLookup(default[uuid], lookup(uuid, player.additional.properties?.textures, async), requireSecure(uuid))
    }

    fun getSkin(player: PlayerEntity, properties: PlayerProperties? = null, async: Boolean = true): PlayerSkin? {
        val uuid = player.uuid ?: return default[null]
        return SkinLookup(default[uuid], lookup(uuid, (properties ?: player.additional.properties)?.textures, async), requireSecure(uuid)).get()
    }

    fun getSkin(uuid: UUID?, properties: PlayerProperties?, async: Boolean = true): PlayerSkin? {
        if (uuid == null) return default[null]
        return SkinLookup(default[uuid], lookup(uuid, properties?.textures, async), requireSecure(uuid)).get()
    }

    private fun resolve(uuid: UUID, textures: PlayerTextures?, async: Boolean): CompletableFuture<PlayerSkin?> {
        val fallback = default[uuid]
        val body = textures?.skin?.let { load(SkinTextureType.SKINS, it, async) }
        val cape = textures?.cape?.let { load(SkinTextureType.CAPES, it, async) }
        val elytra = textures?.elytra?.let { load(SkinTextureType.ELYTRA, it, async) }
        return CompletableFuture.allOf(*listOfNotNull(body, cape, elytra).toTypedArray()).handle { _, error ->
            if (error != null) return@handle null
            val texture = body?.join() ?: fallback?.texture ?: return@handle null
            PlayerSkin(texture, cape?.join(), elytra?.join(), textures?.skin?.metadata?.model ?: fallback!!.model, textures?.secure == true)
        }
    }

    private fun load(type: SkinTextureType, texture: PlayerTexture, async: Boolean): CompletableFuture<DynamicTexture> {
        val loaded = this.loaded[type]!!
        synchronized(loaded) {
            return loaded.getOrPut(texture.hashString) {
                textures.dynamic.push(type.identifier(texture.digest), async) { if (type.legacy) texture.read().readSkin() else ByteArrayInputStream(texture.read()).readTexture() }.loaded()
            }
        }
    }

    private fun ByteArray.readSkin(): TextureBuffer = SkinImage.process(ByteArrayInputStream(this).readTexture())

    /** The skin of a resolvable profile (mannequins, heads), unsigned textures accepted, with its patch applied; null when a texture fails to load. */
    fun lookup(profile: ResolvableProfile, players: TabList?): CompletableFuture<PlayerSkin?> = rendered.getOrPut(profile) {
        val partial = CompletableFuture.completedFuture(Pair(profile.id, profile.textures))
        val resolution = if (profile.dynamic) resolve(profile, players).thenApply { it ?: partial.join() } else partial
        resolution.thenCompose { (uuid, textures) -> lookup(uuid, textures).thenApply { it?.patch(profile.patch) } }
    }

    /** The default skin of a resolvable profile before resolution completes. */
    fun getDefault(profile: ResolvableProfile): PlayerSkin? = default[profile.id]?.patch(profile.patch)

    private fun resolve(profile: ResolvableProfile, players: TabList?): CompletableFuture<Pair<UUID, PlayerTextures?>?> {
        if (players != null) {
            val entry = if (profile.uuid != null) players.uuid[profile.uuid]?.let { Pair(profile.uuid, it) } else players.uuid.entries.firstOrNull { it.value.name.equals(profile.name, ignoreCase = true) }?.toPair()
            if (entry != null) return CompletableFuture.completedFuture(Pair(entry.first, entry.second.properties?.textures))
        }
        val uuid = profile.uuid ?: return CompletableFuture.completedFuture(null)
        return resolved.getOrPut(uuid) {
            CompletableFuture<PlayerProperties?>().apply { DefaultIOPool += { complete(runCatching { PlayerProperties.fetch(uuid) }.getOrNull()) } }
        }.thenApply { properties -> properties?.let { Pair(uuid, it.textures) } }
    }

    private fun PlayerSkin.patch(patch: ResolvableProfile.SkinPatch): PlayerSkin {
        if (patch.empty) return this
        return PlayerSkin(
            texture = patch.body?.let { resource(it) } ?: texture,
            cape = patch.cape?.let { resource(it) } ?: cape,
            elytra = patch.elytra?.let { resource(it) } ?: elytra,
            model = patch.model ?: model,
            secure = false,
        )
    }

    private fun resource(id: ResourceLocation): DynamicTexture {
        val path = ResolvableProfile.SkinPatch.texture(id)
        return textures.dynamic.push(path) { default.assets[path].readTexture() }
    }

    private fun DynamicTexture.loaded(): CompletableFuture<DynamicTexture> {
        val future = CompletableFuture<DynamicTexture>()
        val listener = DynamicTextureListener {
            when (it.state) {
                DynamicTextureState.LOADED -> future.complete(it)
                DynamicTextureState.ERROR -> future.completeExceptionally(IllegalStateException("Can not load $it"))
                else -> return@DynamicTextureListener false
            }
            true
        }
        addListener(listener)
        if (listener.onDynamicTextureChange(this)) removeListener(listener)
        return future
    }

    enum class SkinTextureType(val prefix: String, val legacy: Boolean) {
        SKINS("skins", true),
        CAPES("capes", false),
        ELYTRA("elytra", false),
        ;

        fun identifier(digest: String) = minecraft("$prefix/$digest")
    }

    companion object {
        /** Debug flag: every profile uses its default skin without unpacking or downloading. */
        var DEFAULT_OVERRIDE = false

        fun PlayerSkin.isReallyWide(): Boolean {
            val data = this.texture.data?.buffer ?: return true

            return data.isReallyWide()
        }

        private fun TextureBuffer.isReallyWide(): Boolean {
            // check if pixel at arm (wide, not slim) is black. If not, its a wide skin
            if (!this[50, 16].isBlack()) return true // left arm slim
            if (!this[42, 48].isBlack()) return true // right arm slim

            // check 2 pixels of left arm slim, if they are black, the skin is either true black or broken
            if (this[52, 20].isBlack()) return true // left arm wide
            if (this[53, 31].isBlack()) return true // left arm wide

            if (this[44, 52].isBlack()) return true // right arm wide
            if (this[45, 63].isBlack()) return true // right arm wide

            return false
        }
    }
}
