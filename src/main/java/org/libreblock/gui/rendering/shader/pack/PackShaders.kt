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
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.shader.pack.check.SpirvCompiler
import org.libreblock.gui.rendering.shader.pack.model.PackModels
import org.libreblock.gui.rendering.shader.pack.text.PackText
import org.libreblock.gui.rendering.shader.pack.world.PackEffects
import org.libreblock.gui.rendering.shader.pack.world.PackLines
import org.libreblock.gui.rendering.shader.pack.world.PackParticles
import org.libreblock.gui.rendering.shader.pack.world.PackSky
import org.libreblock.gui.rendering.shader.pack.world.PackTerrain
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.pack.OpenGlPackShaderBackend
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/**
 * The shaders of the selected resource packs. A pair is only compiled while a pack supplies one of the files it is made of, includes too; the client draws with its own shaders otherwise.
 * A reload checks every variant the options need and uses them once all of them are fine; the others are compiled at their first use.
 */
class PackShaders(
    private val context: RenderContext,
    private val backend: PackShaderBackend? = (context.system as? OpenGlRenderSystem)?.let { OpenGlPackShaderBackend(it) },
) {
    private var revision: Any? = null
    private var files = PackShaderFiles()
    private var sources: Map<PackShaderFamily, List<PackProgramSource>> = emptyMap()
    private var variants: Map<PackShaderVariant, PackProgramSource> = emptyMap()
    private var unreadable: Map<PackShaderVariant, PackShaderException> = emptyMap()
    private val programs = HashMap<PackShaderVariant, PackProgram>()

    /** The client's own files for the variants that no pack changes or that failed; null if they fail too */
    private val builtins = HashMap<PackShaderVariant, PackProgram?>()

    private val frame = backend?.let { PackFrame(context, it) }

    /** Whether the terrain of these packs could not be drawn */
    private var dropped = false

    private fun options() = context.environment.profiles.rendering.let { PackShaderOptions(context.transparency.enabled, it.fog.improved, !it.sky.clouds.flat) }

    /** Whether a selected pack has any shader file, also one that is not used */
    val supplied get() = files.supplied

    /** The shader files of [assets] as the last reload read them */
    fun files(assets: AssetsManager) = files.takeIf { it.revision === assets.packRevision } ?: PackShaderFiles.read(assets)

    /** Reads and checks the shaders of [assets], on any thread */
    fun prepare(assets: AssetsManager, options: PackShaderOptions = options()): PackShaderSet {
        if (backend == null) return PackShaderSet(PackShaderFiles(assets.packRevision), emptyMap(), options)
        val files = PackShaderFiles.read(assets)
        val none = PackShaderSet(files, emptyMap(), options)
        if (!files.supplied) return none
        SpirvCompiler.missing?.let { missing ->
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Shaders of resource packs are not used, there is no shader compiler on this system: $missing" }
            return none
        }
        return PackShaderSet.read(files, PackShaderFamilies.DRAWN, options, backend.defines, files)
    }

    /** One line for each pipeline of [errors], whose causes are logged */
    private fun failure(errors: List<PackShaderException>): PackShaderException {
        errors.forEach(::log)
        return PackShaderException("Failed to load required shader programs:" + errors.mapNotNull { it.pipeline }.joinToString("") { "\n - $it" })
    }

    private fun log(error: PackShaderException) = repeat(if (error.missing) 2 else 1) { Log.log(LogMessageType.RENDERING, LogLevels.WARN) { error.message!! } }

    private fun PackShaderSet.compiled() = sources.values.flatten().filter { it.variant.required(options) }

    /** Has the driver compile [prepared] for [finish] */
    fun start(prepared: PackShaderSet) {
        if (prepared.errors.isNotEmpty()) return
        val backend = backend ?: return
        for (source in prepared.compiled()) backend.start(source)
    }

    /** Uses [prepared] from now on; after an error in it, which is thrown, what was used before stays */
    fun finish(prepared: PackShaderSet) {
        val backend = backend ?: return
        revision = prepared.files.revision
        if (prepared.errors.isNotEmpty()) throw failure(prepared.errors)
        val compiled = HashMap<PackShaderVariant, PackProgram>()
        try {
            val errors = ArrayList<PackShaderException>()
            for (source in prepared.compiled()) repeat(source.variant.pipelines) {
                if (source.variant in compiled) return@repeat // works for targets with and without depth
                try {
                    compiled[source.variant] = backend.compile(source)
                } catch (error: PackShaderException) {
                    errors += error
                }
            }
            if (errors.isNotEmpty()) throw failure(errors)
        } catch (error: Throwable) {
            for (program in compiled.values) program.delete()
            release()
            throw error
        }
        files = prepared.files
        replace(compiled, prepared.sources, prepared.unreadable)
        if (context.sessionOrPreparing == null) leave() // they work, but only a world draws with them
        if (sources.isNotEmpty()) Log.log(LogMessageType.RENDERING, LogLevels.INFO) { "Drawing with the shaders of resource packs: ${sources.keys.joinToString { it.name }}" }
    }

    /** Deletes the [programs] that are not for menus too, or all */
    private fun delete(programs: MutableMap<PackShaderVariant, out PackProgram?>, all: Boolean = true) {
        programs.entries.removeIf { (variant, program) -> (all || variant !in PackText.MENU).also { if (it) program?.delete() } }
    }

    private fun release() {
        backend?.release()
        frame?.released()
    }

    private fun replace(programs: Map<PackShaderVariant, PackProgram>, sources: Map<PackShaderFamily, List<PackProgramSource>>, unreadable: Map<PackShaderVariant, PackShaderException>) {
        val used = this.sources.isNotEmpty()
        delete(this.programs)
        delete(builtins)
        this.programs += programs
        this.sources = sources
        this.unreadable = unreadable
        this.variants = sources.values.flatten().associateBy { it.variant }
        val backend = backend ?: return
        if (used) release()
        frame!!.light = null
        val models = MODELS.any { it in sources }
        val changed = models != (context.packModels != null)
        if (changed) context.packModels = if (models) PackModels(context, backend, frame) { program(it, own = true) } else null
        context.packSky = if (PackSky.FAMILIES.any { it in sources }) PackSky(backend, frame, ::program) else null
        context.packParticles = if (PackShaderFamilies.PARTICLES in sources) PackParticles(context, backend, frame, ::program) else null
        context.packEffects = if (PackEffects.FAMILIES.any { it in sources }) PackEffects(backend, frame, ::program) else null
        context.packLines = if (PackShaderFamilies.LINES in sources) PackLines(backend, frame, ::program) else null
        dropped = false
        terrain(replaced = true)
        val text = PackText.FAMILY in sources
        if (text == (context.packText != null)) return
        context.packText = if (text) PackText(context, backend, frame, ::program) else null
        context.fontRevision++ // text is built for one of both ways to draw it
    }

    /** The wireframe view shows the terrain of the client's own shaders */
    private fun terrain(replaced: Boolean = false) {
        val pack = PackShaderFamilies.TERRAIN in sources && !dropped && context.framebuffer.world.polygonMode != PolygonModes.LINE
        val changed = pack != (context.packTerrain != null)
        if (!changed && !replaced) return
        context.packTerrain = if (pack) PackTerrain(context, backend!!, frame!!, ::program) else null
        if (changed) context.renderer[ChunkRenderer]?.sections?.requestReset() // meshes are built for one of both ways to draw them
    }

    /** [terrain] could not draw, not even with the client's own files for it: its meshes are built again for the client's own shader */
    fun dropTerrain(terrain: PackTerrain) {
        if (context.packTerrain !== terrain) return
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not draw terrain with the shaders of resource packs" }
        dropped = true
        terrain()
    }

    /** Before each frame: takes the packs of a join or of the start, which no reload prepared */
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
        if (sources.isEmpty()) return
        terrain()
        frame?.next()
    }

    /** The world is left: deletes what only a world draws with */
    fun leave() {
        frame?.light = null
        if (sources.isEmpty()) return
        delete(programs, all = false)
        delete(builtins, all = false)
        release()
    }

    /** The programs a world needs and that were deleted with the last one */
    private fun left() = variants.values.filter { it.variant !in programs && it.variant.required(options()) }

    /** For a join: has the driver compile what [steps] uses, which log what fails and use the client's own files for it */
    fun starts(): List<() -> Unit> = left().map { source ->
        {
            try {
                backend!!.start(source)
            } catch (_: PackShaderException) {
            }
        }
    }

    /** For a join: makes the programs of the last world again, so that the first frames do not wait for them */
    fun steps(): List<() -> Unit> = left().map { source -> { if (variants[source.variant] === source) program(source.variant) } }

    fun unload() {
        replace(emptyMap(), emptyMap(), emptyMap())
        revision = null
        files = PackShaderFiles()
    }

    /** The client's own files for [variant] */
    private fun builtin(family: PackShaderFamily, variant: PackShaderVariant): PackProgram? {
        if (variant in builtins) return builtins[variant]
        val program = try {
            backend!!.compile(PackProgramSource.of(family, variant, backend.defines, ::builtin))
        } catch (error: PackShaderException) {
            log(error)
            null
        }
        builtins[variant] = program
        return program
    }

    /**
     * The program of [variant], compiled now if the reload did not need it. A pack that fails here stays: the client's own files draw what its files can not, which are tried again at every use.
     * Null if no pack changes it, unless that shall be the client's [own] one too, and if there is none that works.
     */
    fun program(variant: PackShaderVariant, own: Boolean): PackProgram? {
        programs[variant]?.let { return it }
        val backend = backend ?: return null
        val family = sources.keys.firstOrNull { variant in it.variants }
        if (family == null) return if (own) builtin(PackShaderFamilies.DRAWN.first { variant in it.variants }, variant) else null
        try {
            val source = variants[variant] ?: throw unreadable[variant] ?: PackProgramSource.failure(variant, "its files can not be read")
            return backend.compile(source).also { programs[variant] = it }
        } catch (error: PackShaderException) {
            log(error)
            return builtin(family, variant)
        }
    }

    fun program(variant: PackShaderVariant) = program(variant, own = false)

    companion object {
        /** The pairs that are drawn together, as their passes need the same depth */
        val MODELS = setOf(PackShaderFamilies.ENTITIES, PackShaderFamilies.ITEMS, PackShaderFamilies.GLINT)

        fun builtin(file: ResourceLocation) = IntegratedAssets.DEFAULT.getOrNull(file)?.let { PackShaderSource.File(it.readAsString(), false) }
    }
}
