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
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.human.EquipmentLayers as EquipmentAssetLayers
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageErrorMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.SplashTexts
import org.libreblock.gui.rendering.particle.ParticleDefinitions
import org.libreblock.gui.rendering.particle.ParticleRenderer
import org.libreblock.gui.rendering.reload.ReloadFrames
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.sky.SkyRenderer
import org.libreblock.gui.rendering.sky.clouds.CloudRenderer
import org.libreblock.gui.rendering.textures.atlas.AtlasStitcher
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.textures.atlas.TextureMemory
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.atomic.AtomicReference

/** The ordered resource reload: every step prepares off the render thread, then applies in order, on it or through [frames] in between its frames. */
class ResourceReload internal constructor(
    private val context: RenderContext,
    private val pipeline: ReloadPipeline,
    private val steps: List<ReloadPipeline.Step>,
    private val frames: ReloadFrames,
    private val release: () -> Unit,
) : AutoCloseable {
    fun prepare(prepared: () -> Unit = {}) = pipeline.prepare(steps, prepared)

    fun apply(run: (() -> Unit) -> Unit = { it() }) {
        try {
            frames.gl("start") { if (frames.spread) context.applyingReload = true }
            pipeline.apply(steps, run)
            frames.gl("finish") { finish() }
            frames.flush()
        } catch (error: Throwable) {
            context.queue += { context.applyingReload = false } // a recovery reload follows
            throw error
        }
        Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Applied the resource reload; ${frames.summary()}" }
    }

    /** From this frame on everything is drawn with the new resources */
    private fun finish() {
        context.renderer[ChunkRenderer]?.sections?.requestReset()
        context.applyingReload = false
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

/** What a reload gives up once the new textures do not fit beside it: the texels the GPU has as well, and what was loaded ahead for a join with the packs before */
internal fun RenderContext.releaseTextures() {
    textures.atlases?.release()
    rendering.client?.preload?.release()
}

fun RenderContext.prepareReload(fonts: RenderContext.PreparedFonts? = null, frames: ReloadFrames = ReloadFrames()): ResourceReload {
    val context = this
    val static = textures.static
    // the session can be detached between two frames, but not within one: what is left of the reload is for the menus then
    val (attached, models) = frames.now("start") { Pair(context.session, context.models.Reload()) }
    val inSession = { attached != null && models.active }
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
            frames.gl("languages") {
                ScreenText.invalidate()
                applyLanguages(client, clientLoad, session, sessionLoad)
            }
            frames.work("creative search") { if (session != null && session.world.loaded) session.player.items.creative.search.reload(session) }
        },
        pipeline.step({ Unit }) {
            val atlases = preparedAtlases.get() ?: context.textures.atlases
            val rebuild = static.prepareRebuild(textureProfile.mipmaps, atlases, frames = frames)
            rebuild?.let { static.reserve(it, frames) }
            val dynamic = frames.work("dynamic texture load") { context.textures.dynamic.prepareReload() }
            var uploads = emptyList<() -> Unit>()
            frames.gl("texture placement") {
                // first, so that whatever loads from now on takes the same sprites
                if (attached == null || inSession()) preparedAtlases.get()?.let { context.applyAtlases(it) }
                rebuild?.let { uploads = static.apply(it, context.renderer[GUIRenderer]?.overlayTextures() ?: emptySet()) }
            }
            frames.flush()
            frames.gl("texture upload", uploads)
            frames.gl("dynamic textures") { context.textures.dynamic.reload(dynamic) }
            frames.gl("dynamic textures") { context.textures.maps.reload(); context.fontRevision++ }
        },
        pipeline.step({
            for (shader in shaders) ignoreAll { shader.native.prepare() } // reloading reports the error
            context.packShaders.prepare(assets)
        }) { packShaders ->
            var loaded = emptyList<Shader>()
            frames.gl("shaders") {
                context.system.shader.cancel()
                loaded = context.system.shader.toList()
            }
            frames.flush()
            // the session's are unloaded with it
            for (shader in loaded) if (!shader.separate) frames.gl("shader start") { if (shader in context.system.shader) context.system.shader.recompile(shader.native) }
            frames.gl("shader start") { context.packShaders.start(packShaders) }
            frames.await("shader wait") { !context.system.shader.compiling }
            frames.gl("shaders") { context.packShaders.finish(packShaders) }
            for (shader in loaded) if (!shader.separate) frames.gl("shaders") { if (shader in context.system.shader) shader.reload() }
            frames.gl("shaders") {
                context.transparency.reload()
                context.framebuffer.post.reload()
            }
            if (inSession()) {
                frames.gl("shader start") { ignoreAll { context.framebuffer.post.start() } }
                frames.await("shader wait") { !context.system.shader.compiling }
                for (step in context.framebuffer.post.steps()) frames.gl("post effects") { if (inSession()) ignoreAll { step() } } // the first use reports the error
            }
        },
        pipeline.step({ Unit }) { frames.work("audio") { context.rendering.audioPlayer?.reload() } },
        pipeline.step({
            TextureAtlasRegistry.build(assets, atlasMipmaps, atlasFiltering, atlasAnisotropy, maxAtlasSide, TextureMemory(release = context::releaseTextures)).also { preparedAtlases.set(it) }
        }) { atlases ->
            if (inSession()) {
                static.registerEarly(atlases)
                static.placeLate(frames)
            }
            context.renderer[GUIRenderer]?.reloadAtlas(frames) { attached == null || inSession() }
        },
        pipeline.step({
            val prepared = fonts ?: if (context.font.interrupted) context.prepareFonts(assets, null) else context.prepareFonts(assets) // no key: an interrupted option change is built again
            preparedFonts.set(prepared)
            prepared
        }) { frames.gl("fonts") { context.reloadFonts(it) } },
        pipeline.step({ context.tints.grass.read(assets) }) { frames.gl("tints") { context.tints.grass.pixels = it } },
        pipeline.step({ context.tints.foliage.read(assets) }) { frames.gl("tints") { context.tints.foliage.pixels = it } },
        pipeline.step({ context.tints.dryFoliage.read(assets) }) {
            frames.gl("tints") {
                context.tints.dryFoliage.pixels = it
                context.session?.world?.biomes?.clearTints()
            }
        },
        pipeline.step({ Unit }) { if (inSession()) context.models.reload(frames, models) },
        pipeline.step({ MountEquipment.prepareReload(assets) }) {
            frames.work("equipment") { MountEquipment.applyReload(it) }
            if (inSession()) MountEquipment.addReloaded(context.models, frames, models)
            frames.gl("equipment") { EquipmentAssetLayers.reload() }
        },
        pipeline.step({ Unit }) { frames.gl("renderers") { context.renderer[EntitiesRenderer]?.trims?.reload() } },
        pipeline.step({ Unit }) { frames.gl("renderers") { context.renderer[EntitiesRenderer]?.reload() } },
        pipeline.step({ Unit }) {
            val created = frames.now("renderers") {
                BlockEntityRenderSystem.unload(context)
                context.transparency.reload()
                if (inSession()) ignoreAll { BlockEntityRenderSystem.of(context) }
                context.system.shader.takeUnloaded()
            }
            frames.work("shader code") { for (shader in created) ignoreAll { shader.prepare() } } // loading reports the error
            for (shader in created) frames.gl("shader start") { if (inSession()) context.system.shader.compile(shader) }
            frames.await("shader wait") { !context.system.shader.compiling }
            frames.gl("renderers") { if (inSession()) ignoreAll { BlockEntityRenderSystem.of(context).load() } }
            frames.await("shader wait") { !inSession() || context.transparency.prepare() }
        },
        pipeline.step({ ParticleDefinitions.read(assets) }) { read ->
            frames.gl("renderers") {
                val renderer = context.renderer[ParticleRenderer]
                renderer?.removeAll()
                context.particles.apply(read)
                context.textures.atlases?.get(TextureAtlasType.PARTICLES)?.let { ParticleDefinitions.warnMissing(read, it.sprites.keys) }
                if (inSession()) renderer?.updateSprites()
            }
            if (inSession()) static.placeLate(frames)
        },
        pipeline.step({ Unit }) { frames.gl("renderers") { context.framebuffer.post.retryFailed() } },
        pipeline.step({ Unit }) { frames.gl("renderers") { context.renderer[SkyRenderer]?.reload() } },
        pipeline.step({ Unit }) { frames.gl("renderers") { context.renderer[CloudRenderer]?.reload() } },
        // The GPU warning list format and entries are not specified; this step stays empty.
        pipeline.step({ Unit }) { Unit },
        pipeline.step({ PeriodicNotifications.load(assets) }) { rules ->
            frames.gl("texts") { client?.notifications?.reload(PeriodicNotifications.list(rules)) }
        },
        pipeline.step({ SplashTexts.prepare(assets, locale) }) { frames.gl("texts") { SplashTexts.apply(assets, locale, it) } },
        // Waypoint styles invalidate themselves through the assets pack revision.
        pipeline.step({ Unit }) { Unit },
    )
    return ResourceReload(context, pipeline, steps, frames) {
        preparedFonts.get()?.close()
    }
}
