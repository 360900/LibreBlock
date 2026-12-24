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

package org.libreblock.gui.rendering

import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import org.libreblock.client.Client
import org.libreblock.client.notifications.PeriodicNotifications
import org.libreblock.client.resourcepack.PackService
import org.libreblock.client.resourcepack.ReloadPipeline
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.language.translate.Translator
import org.libreblock.gui.rendering.RenderLoader.applyAtlases
import org.libreblock.gui.rendering.RenderLoader.reloadRegisteredTextures
import org.libreblock.gui.rendering.RenderLoader.reloadShaders
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.human.EquipmentLayers as EquipmentAssetLayers
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageErrorMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.SplashTexts
import org.libreblock.gui.rendering.particle.ParticleRenderer
import org.libreblock.gui.rendering.sky.SkyRenderer
import org.libreblock.gui.rendering.sky.clouds.CloudRenderer
import org.libreblock.gui.rendering.textures.atlas.AtlasStitcher
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.concurrent.atomic.AtomicReference

/** The ordered resource reload: every step prepares off the render thread, then applies in order on it. */
class ResourceReload internal constructor(
    private val context: RenderContext,
    private val pipeline: ReloadPipeline,
    private val steps: List<ReloadPipeline.Step>,
    private val release: () -> Unit,
) : AutoCloseable {
    fun prepare(prepared: () -> Unit = {}) = pipeline.prepare(steps, prepared)

    fun apply(run: (() -> Unit) -> Unit = { it() }) {
        pipeline.apply(steps, run)
        context.renderer[ChunkRenderer]?.sections?.requestReset()
    }

    override fun close() {
        pipeline.discard(steps)
        release()
    }

    companion object {
        /** The number of steps of every reload */
        const val LISTENERS = 22
    }
}

private class SessionLanguage(val language: Translator?, val missing: String?, val previous: Translator?)

/** The client language, then the session's; a code without translations keeps the previous language and shows one error screen */
private fun applyLanguages(client: Client?, clientLoad: ScreenText.ClientLoad, session: PlaySession?, sessionLoad: SessionLanguage?) {
    ScreenText.applyClient(clientLoad)
    if (session == null || sessionLoad == null) return
    val missing = sessionLoad.missing
    if (missing == null) {
        sessionLoad.language?.let { session.language = it }
    } else if (clientLoad.missing == null) {
        val previous = sessionLoad.previous ?: LanguageUtil.loadBuiltin(session.assets)
        client?.openScreen { LanguageErrorMenu.open(it, previous, missing) }
    }
}

fun RenderContext.prepareReload(fonts: RenderContext.PreparedFonts? = null): ResourceReload {
    val context = this
    val assets = environment.assets
    val profiles = environment.profiles
    val client = rendering.client
    val session = PackService.session?.takeIf { it.languageOrNull != null }
    val sessionCode = session?.let { it.profiles.session.language ?: it.profiles.eros.general.language }
    val previousSessionLanguage = session?.language
    val clientCode = profiles.eros.general.language
    val locale = profiles.session.language ?: clientCode.ifEmpty { LanguageUtil.FALLBACK_LANGUAGE }
    val previousClientLanguage = ScreenText.loadedLanguage()

    val textureProfile = profile.textures
    val atlasMipmaps = textureProfile.mipmaps
    val atlasFiltering = textureProfile.filtering
    val atlasAnisotropy = textureProfile.anisotropy
    val maxAtlasSide = AtlasStitcher.computeMaxAtlasSide(system.maxTextureSize, system.maxSingleAllocationBytes)

    val shaders = system.shader.toList()

    val pipeline = ReloadPipeline()
    val preparedAtlases = AtomicReference<TextureAtlasRegistry?>(null)
    val preparedFonts = AtomicReference<RenderContext.PreparedFonts?>(fonts)

    val steps = listOf(
        pipeline.step({
            val sessionLoad = if (session != null && sessionCode != null) {
                var missing: String? = null
                val language = LanguageUtil.reload(sessionCode, session.assets) { missing = it }
                SessionLanguage(language, missing, previousSessionLanguage)
            } else null
            Pair(sessionLoad, ScreenText.prepareClient(assets, clientCode, previousClientLanguage))
        }) { (sessionLoad, clientLoad) ->
            ScreenText.invalidate()
            applyLanguages(client, clientLoad, session, sessionLoad)
            if (session != null && session.world.loaded) session.player.items.creative.search.reload(session)
        },
        pipeline.step({ Unit }) { context.reloadRegisteredTextures(preparedAtlases.get()) },
        pipeline.step({ for (shader in shaders) ignoreAll { shader.native.prepare() } }) { // reloading reports the error
            context.reloadShaders()
            context.framebuffer.post.reload()
        },
        pipeline.step({ Unit }) { context.rendering.audioPlayer?.reload() },
        pipeline.step({
            TextureAtlasRegistry.build(assets, atlasMipmaps, atlasFiltering, atlasAnisotropy, maxAtlasSide).also { preparedAtlases.set(it) }
        }) { atlases ->
            context.applyAtlases(atlases)
            if (context.session != null) {
                context.textures.static.registerEarly(atlases)
                context.textures.static.uploadLate()
            }
            context.renderer[GUIRenderer]?.reloadAtlas()
        },
        pipeline.step({
            val prepared = fonts ?: if (context.font.interrupted) context.prepareFonts(assets, null) else context.prepareFonts(assets) // no key: an interrupted option change is built again
            preparedFonts.set(prepared)
            prepared
        }) { context.reloadFonts(it) },
        pipeline.step({ context.tints.grass.read(assets) }) { context.tints.grass.pixels = it },
        pipeline.step({ context.tints.foliage.read(assets) }) { context.tints.foliage.pixels = it },
        pipeline.step({ context.tints.dryFoliage.read(assets) }) {
            context.tints.dryFoliage.pixels = it
            context.session?.world?.biomes?.clearTints()
        },
        pipeline.step({ Unit }) { if (context.session != null) context.models.reload() },
        pipeline.step({ MountEquipment.prepareReload(assets) }) {
            MountEquipment.applyReload(it)
            if (context.session != null) MountEquipment.addReloaded(context.models)
            EquipmentAssetLayers.reload()
        },
        pipeline.step({ Unit }) { context.renderer[EntitiesRenderer]?.trims?.reload() },
        pipeline.step({ Unit }) { context.renderer[EntitiesRenderer]?.reload() },
        pipeline.step({ Unit }) {
            BlockEntityRenderSystem.unload(context)
            if (context.session != null) ignoreAll { BlockEntityRenderSystem.of(context) } // improved transparency compiles its shaders with the others
            context.transparency.reload()
        },
        pipeline.step({ Unit }) { context.renderer[ParticleRenderer]?.removeAll() },
        pipeline.step({ Unit }) { context.framebuffer.post.retryFailed() },
        pipeline.step({ Unit }) { context.renderer[SkyRenderer]?.reload() },
        pipeline.step({ Unit }) { context.renderer[CloudRenderer]?.reload() },
        // The GPU warning list format and entries are not specified; this step stays empty.
        pipeline.step({ Unit }) { Unit },
        pipeline.step({ PeriodicNotifications.load(assets) }) { rules ->
            client?.notifications?.reload(PeriodicNotifications.list(rules))
        },
        pipeline.step({ SplashTexts.prepare(assets, locale) }) { SplashTexts.apply(assets, locale, it) },
        // Waypoint styles invalidate themselves through the assets pack revision.
        pipeline.step({ Unit }) { Unit },
    )
    return ResourceReload(context, pipeline, steps) {
        preparedFonts.get()?.close()
    }
}
