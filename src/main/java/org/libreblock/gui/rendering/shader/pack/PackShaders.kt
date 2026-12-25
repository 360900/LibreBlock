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

package org.libreblock.gui.rendering.shader.pack

import de.bixilon.kutil.stream.InputStreamUtil.readAsString
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.assets.session.packRevision
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.shader.pack.text.PackText
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.pack.OpenGlPackShaderBackend
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/**
 * The shaders of the selected resource packs. A family is only compiled while a pack supplies one of the files it is made of, includes too; the client draws with its own shaders otherwise.
 * A reload compiles every variant and uses them once all of them are fine.
 */
class PackShaders(
    private val context: RenderContext,
    private val backend: PackShaderBackend? = (context.system as? OpenGlRenderSystem)?.let { OpenGlPackShaderBackend(it) },
    private val families: List<PackShaderFamily> = listOf(PackText.FAMILY),
) {
    private var revision: Any? = null
    private var sources: Map<PackShaderFamily, List<PackProgramSource>> = emptyMap()
    private val programs = HashMap<PackShaderVariant, PackProgram>()
    private val tried = HashSet<PackShaderVariant>()

    /** The sources of the families that packs change, of one set of assets */
    class Prepared(val revision: Any, val sources: Map<PackShaderFamily, List<PackProgramSource>>, val error: PackShaderException?)

    /** Reads the shaders of [assets], on any thread */
    fun prepare(assets: AssetsManager): Prepared {
        val sources = LinkedHashMap<PackShaderFamily, List<PackProgramSource>>()
        val errors = ArrayList<PackShaderException>()
        for (family in families) {
            var supplied = false
            val files = HashMap<ResourceLocation, PackShaderSource.File?>()
            fun read(file: ResourceLocation) = files.getOrPut(file) { read(assets, file)?.also { if (it.pack) supplied = true } }
            val failed = ArrayList<PackShaderException>()
            val programs = family.variants.mapNotNull { variant -> failed.collect { source(family, variant, ::read) } }
            if (!supplied) continue
            sources[family] = programs
            errors += failed
        }
        return Prepared(assets.packRevision, sources, errors.combined())
    }

    private fun source(family: PackShaderFamily, variant: PackShaderVariant, read: (ResourceLocation) -> PackShaderSource.File?) = PackProgramSource.of(family, variant, backend?.defines ?: emptyMap(), read)

    private inline fun <T> MutableList<PackShaderException>.collect(action: () -> T): T? = try {
        action()
    } catch (error: PackShaderException) {
        this += error
        null
    }

    private fun List<PackShaderException>.combined() = if (size <= 1) firstOrNull() else PackShaderException(joinToString("\n") { it.message!! })

    /** The file of a pack, or the client's own one: those of the game are not used */
    private fun read(assets: AssetsManager, file: ResourceLocation): PackShaderSource.File? {
        if ((assets as? SessionAssetsManager)?.packs?.supplies(file) != true) return builtin(file)
        return PackShaderSource.File(assets.getOrNull(file)?.readAsString() ?: return null, true)
    }

    private fun builtin(file: ResourceLocation) = IntegratedAssets.DEFAULT.getOrNull(file)?.let { PackShaderSource.File(it.readAsString(), false) }

    private fun Prepared.compiled(): List<PackProgramSource> {
        val transparent = context.transparency.enabled
        return sources.values.flatten().filter { transparent || it.variant.stage == 0 }
    }

    /** Has the driver compile [prepared] for [finish] */
    fun start(prepared: Prepared) {
        if (prepared.error != null) return
        val backend = backend ?: return
        for (source in prepared.compiled()) backend.start(source)
    }

    /** Uses [prepared] from now on; the client's own shaders draw after an error in them, which is thrown */
    fun finish(prepared: Prepared) {
        val backend = backend ?: return
        revision = prepared.revision
        val compiled = HashMap<PackShaderVariant, PackProgram>()
        try {
            prepared.error?.let { throw it }
            val errors = ArrayList<PackShaderException>()
            for (source in prepared.compiled()) compiled[source.variant] = errors.collect { backend.compile(source) } ?: continue
            errors.combined()?.let { throw it }
        } catch (error: Throwable) {
            for (program in compiled.values) program.delete()
            replace(emptyMap(), emptyMap())
            throw error
        }
        replace(compiled, prepared.sources)
        if (sources.isNotEmpty()) Log.log(LogMessageType.RENDERING, LogLevels.INFO) { "Drawing with the shaders of resource packs: ${sources.keys.joinToString { it.name }}" }
    }

    private fun replace(programs: Map<PackShaderVariant, PackProgram>, sources: Map<PackShaderFamily, List<PackProgramSource>>) {
        for (program in this.programs.values) program.delete()
        this.programs.clear()
        this.programs += programs
        this.sources = sources
        tried.clear()
        val active = PackText.FAMILY in sources
        if (active == (context.packText != null)) return
        context.packText = if (active) PackText(context, backend!!, this.programs::get) else null
        context.fontRevision++ // text is built for one of both ways to draw it
    }

    /** Before each frame: takes the packs of a join or of the start, which no reload prepared, and the variants of the improved transparency pass once it is on */
    fun frame() {
        val assets = context.environmentOrNull?.assets ?: return
        if (assets.packRevision !== revision && !context.overlayActive && context.reloadDone) {
            try {
                finish(prepare(assets))
            } catch (error: PackShaderException) {
                error.packs = (assets as? SessionAssetsManager)?.packs?.packs?.map { it.id }
                context.queue += { context.reloadFailed(error) }
            }
        }
        if (sources.isNotEmpty() && context.transparency.enabled) transparency()
        context.packText?.frame()
    }

    /** Compiles the variants of the improved transparency pass. A pack that fails here stays: the client's own files draw what its files can not. */
    fun transparency() {
        for (source in sources.values.flatten()) {
            if (source.variant.stage == 0 || !tried.add(source.variant)) continue
            if (source.variant in programs) continue
            programs[source.variant] = try {
                backend!!.compile(source)
            } catch (error: PackShaderException) {
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "${error.message}\nUsing the client's own shader for it" }
                backend!!.compile(source(source.family, source.variant, ::builtin))
            }
        }
    }
}
