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

import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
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
import org.libreblock.gui.rendering.system.base.texture.loader.file.PNGTextureLoader
import org.libreblock.gui.rendering.system.base.texture.skin.vanilla.DefaultSkinProvider
import org.libreblock.gui.rendering.textures.TextureUtil.isBlack
import org.libreblock.gui.rendering.textures.TextureUtil.readTexture
import org.libreblock.terminal.RunConfiguration
import kotlin.io.path.div
import java.io.ByteArrayInputStream
import java.util.*
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class SkinManager(private val textures: TextureManager, clock: () -> Long = System::nanoTime) {
    lateinit var default: DefaultSkinProvider
        private set
    private var local: UUID? = null
    private val profiles = ExpiringCache<Pair<UUID, Any?>, CompletableFuture<PlayerSkin?>>(15.seconds, clock = clock)
    private val rendered = ExpiringCache<ResolvableProfile, CompletableFuture<PlayerSkin?>>(5.minutes, clock = clock)
    private var resolver = ProfileResolver(null)

    /** By texture hash. Unlike the game, which keeps every skin for the session, one nobody asked for in 5 minutes is let go: servers show any number of players, a texture array has a limit; what is still drawn holds its texture. */
    private val loaded = SkinTextureType.entries.associateWith { ExpiringCache<String, CompletableFuture<DynamicTexture>>(5.minutes, clock = clock) }

    fun initialize(account: Account) {
        default = DefaultSkinProvider(this.textures.dynamic)
        default.initialize()
        local = account.uuid
        resolver = ProfileResolver(if (ProfileResolver.online(account)) NameStore((RunConfiguration.home / NameStore.FILE).toFile()) else null)
    }

    /** Signed textures are required for every profile except the local user's own. */
    fun requireSecure(uuid: UUID) = uuid != local

    fun lookup(uuid: UUID, textures: PlayerTextures?, async: Boolean = true): CompletableFuture<PlayerSkin?> {
        if (DEFAULT_OVERRIDE) return CompletableFuture.completedFuture(default[uuid])
        return profiles.getOrPut(Pair(uuid, textures?.packed?.let { Pair(it, textures.signature) } ?: textures)) { resolve(uuid, textures, async) }
    }

    fun lookup(player: PlayerEntity, async: Boolean = true): SkinLookup {
        val uuid = player.uuid ?: return SkinLookup(default[null], CompletableFuture.completedFuture(null), true)
        return SkinLookup(default[uuid], lookup(uuid, player.skinProperties?.textures, async), requireSecure(uuid))
    }

    fun getSkin(player: PlayerEntity, properties: PlayerProperties? = null, async: Boolean = true): PlayerSkin? {
        val uuid = player.uuid ?: return default[null]
        return SkinLookup(default[uuid], lookup(uuid, (properties ?: player.skinProperties)?.textures, async), requireSecure(uuid)).get()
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

    private fun load(type: SkinTextureType, texture: PlayerTexture, async: Boolean): CompletableFuture<DynamicTexture> = loaded[type]!!.getOrPut(texture.hashString) {
        textures.dynamic.pushSingle(type.identifier(texture.digest), async) { texture.read().let { if (type.legacy) it.readSkin() else it.readImage() } }.loaded()
    }

    private fun ByteArray.readImage(): TextureBuffer {
        require(SkinImage.validPng(this)) { "Invalid PNG header" }
        return ByteArrayInputStream(this).readTexture()
    }

    private fun ByteArray.readSkin(): TextureBuffer = SkinImage.process(readImage())

    /** The skin of a resolvable profile (mannequins, heads), unsigned textures accepted, with its patch applied; null when a texture fails to load. */
    fun lookup(profile: ResolvableProfile, players: TabList?): CompletableFuture<PlayerSkin?> = rendered.getOrPut(profile) {
        resolveProfile(profile, players)
    }

    private fun resolveProfile(profile: ResolvableProfile, players: TabList?): CompletableFuture<PlayerSkin?> {
        if (!profile.dynamic) {
            if (DEFAULT_OVERRIDE) return CompletableFuture.completedFuture(getDefault(profile))
            return CompletableFuture.supplyAsync({ profile.textures }, EXECUTOR)
                .thenCompose { lookup(profile.id, it) }
                .thenApply { it?.patch(profile.patch) }
        }
        return resolver.resolve(profile, players).thenCompose { resolved ->
            val (uuid, textures) = resolved?.let { Pair(it.id, it.textures) } ?: Pair(profile.id, profile.textures)
            lookup(uuid, textures).thenApply { it?.patch(profile.patch) }
        }
    }

    /** The default skin of a resolvable profile before resolution completes. */
    fun getDefault(profile: ResolvableProfile): PlayerSkin? = default[profile.id]?.patch(profile.patch)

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
        return textures.dynamic.pushStandalone(path, PNGTextureLoader(path))
    }

    private fun DynamicTexture.loaded(): CompletableFuture<DynamicTexture> {
        val future = Loading(this)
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

    /** Holds [texture] until it is loaded or failed: the texture array has only weak references, and one that is collected would never complete this. */
    private class Loading(@Volatile private var texture: DynamicTexture?) : CompletableFuture<DynamicTexture>() {
        init {
            whenComplete { _, _ -> texture = null }
        }
    }

    enum class SkinTextureType(val prefix: String, val legacy: Boolean) {
        SKINS("skins", true),
        CAPES("capes", false),
        ELYTRA("elytra", false),
        ;

        fun identifier(digest: String) = minecraft("$prefix/$digest")
    }

    companion object {
        private val EXECUTOR = Executor { task -> DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { task.run() } }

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
