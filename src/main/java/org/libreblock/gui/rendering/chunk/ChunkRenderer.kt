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

package org.libreblock.gui.rendering.chunk

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import de.bixilon.kutil.profiler.stack.StackedProfiler.Companion.invoke
import org.libreblock.config.options.OptionsSpec
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.entities.block.BlockEntityRenderGate
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.light.engine.LongSet
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.data.world.view.ViewDistanceChangeEvent
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BatchedBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.GlobalBlockEntities
import org.libreblock.gui.rendering.chunk.entities.renderer.sign.SignTextRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.spawner.SpawnerDisplayRenderer
import org.libreblock.gui.rendering.chunk.fade.ChunkFade
import org.libreblock.gui.rendering.chunk.mesh.ChunkMesh
import org.libreblock.gui.rendering.chunk.mesh.cache.ChunkCacheManager
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import org.libreblock.gui.rendering.shader.pack.world.PackTerrain
import org.libreblock.gui.rendering.chunk.mesher.ChunkMesher
import org.libreblock.gui.rendering.chunk.queue.loading.MeshLoadingQueue
import org.libreblock.gui.rendering.chunk.queue.loading.MeshUnloadingQueue
import org.libreblock.gui.rendering.chunk.sections.SectionMeshManager
import org.libreblock.gui.rendering.chunk.shader.ChunkShader
import org.libreblock.gui.rendering.chunk.shader.TerrainShader
import org.libreblock.gui.rendering.chunk.shader.TerrainUniforms
import org.libreblock.gui.rendering.chunk.sorting.TranslucentSorting
import org.libreblock.gui.rendering.chunk.util.ChunkRendererChangeListener
import org.libreblock.gui.rendering.chunk.visible.VisibleMeshes
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.visibility.VisibilityManager
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.libreblock.gui.rendering.system.base.layer.OpaqueLayer
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.layer.TranslucentLayer
import org.libreblock.gui.rendering.system.base.settings.DefaultSettings
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.load.ClientLoadTracker
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.util.delegate.RenderingDelegate.observeRendering
import kotlin.math.floor

class ChunkRenderer(
    val session: PlaySession,
    override val context: RenderContext,
) : WorldRenderer, AsyncRenderer, ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    override val layers = LayerSettings()
    private val profile = context.environment.profiles.block
    private val shader = context.system.shader.create(libreblock("chunk")) { ChunkShader(it) }
    private val solidShader = context.system.shader.create(libreblock("terrain")) { TerrainShader.Multi(it) }
    private val cutoutShader = context.system.shader.create(libreblock("terrain")) { TerrainShader.Multi(it) }
    private val translucentShader = context.system.shader.create(libreblock("terrain")) { TerrainShader.Multi(it) }
    private val textShader = context.system.shader.create(libreblock("terrain")) { TerrainShader.Multi(it, false) }
    private val solidSingle = singleTexture(ChunkMeshTypes.OPAQUE)
    private val cutoutSingle = singleTexture(ChunkMeshTypes.CUTOUT)
    private val uniforms = TerrainUniforms(context.system)
    val world = session.world

    val loadingQueue = MeshLoadingQueue(this)
    val unloadingQueue = MeshUnloadingQueue(this)

    val sections = SectionMeshManager(this)
    val mesher = ChunkMesher(this)
    val loaded = LoadedMeshes(this)
    val cache = ChunkCacheManager(this)
    val global = GlobalBlockEntities(this)

    var meshes = VisibleMeshes()
        private set


    var limitChunkTransferTime = true
    @Volatile private var minimized = false
    private var loading: ClientLoadTracker? = null
    private var sortCamera: BlockPosition? = null
    private var sortIndex = 0
    private val signText = ArrayList<SignTextRenderer>()
    private var blockTags = session.tags[MinecraftTagTypes.BLOCK]
    private var fluidTags = session.tags[MinecraftTagTypes.FLUID]

    private fun singleTexture(type: ChunkMeshTypes): TerrainShader.Single? {
        if (!context.system.softwareRasterizer) return null
        return context.system.shader.create(libreblock("terrain")) { TerrainShader.Single(it) }.apply { native.defines += layerDefines(type) }
    }

    private fun registerMeshLayer(layer: RenderLayer, shader: TerrainShader.Multi, type: ChunkMeshTypes, single: TerrainShader.Single? = null) {
        shader.native.defines += layerDefines(type)
        layers.register(layer, shader.takeIf { single == null }, { drawMeshes(shader, type, single) }, skip = { meshes.meshes[type.ordinal].isEmpty() })
    }

    /** Draws the meshes of [type]; translucent terrain draws once per stage of the improved transparency pass while it is active (rendering/terrain rules 85 and 86) */
    private fun drawMeshes(shader: TerrainShader, type: ChunkMeshTypes, single: TerrainShader.Single?) {
        val meshes = meshes
        val time = System.currentTimeMillis()
        val fade = profile.rendering.chunkFade
        val units = context.textures.static.arrayIndices()
        val textures = context.environment.profiles.rendering.textures
        val anisotropy = anisotropy(textures.filtering, textures.anisotropy, context.system.maxAnisotropy)
        if (type == ChunkMeshTypes.TRANSLUCENT) sections.uploadSorted()
        meshes.lock.locked {
            var visible: List<ChunkMesh> = meshes.meshes[type.ordinal]
            if (visible.any { it.packed }) { // both kinds of meshes are there for a moment after the packs changed
                val (packed, own) = visible.partition { it.packed }
                visible = if (drawPacked(type, packed, time, fade, anisotropy)) own else visible.filter { it.unpack() }
                if (visible.isEmpty()) return@locked
            }
            if (shader.sampling) context.system.terrainSampler(units, anisotropy)
            uniforms.sections(type, visible, context.camera.offset.offset, time, fade)
            fun bind(program: TerrainShader) {
                program.use()
                if (program.sampling) program.rgss = textures.filtering == TextureFiltering.RGSS
                context.transparency.fog(program.native)
                if (type == ChunkMeshTypes.TRANSLUCENT) context.transparency.waterMask.apply(program.native)
                uniforms.terrain(program, context.camera.matrix.viewProjectionMatrix)
            }
            if (single == null) {
                bind(shader)
                uniforms.draw(type, visible) { shader.sectionBase = it }
            } else {
                var active: TerrainShader? = null
                uniforms.draw(type, visible, textureUnit = { unit ->
                    val next = if (unit < 0) shader else single
                    if (next !== active) bind(next)
                    active = next
                    if (next === single) single.textureUnit = unit
                }) { active!!.sectionBase = it }
            }
        }
        if (shader.sampling) context.system.terrainSampler(units, null)
    }

    /** Draws [meshes] with the shaders of a resource pack; false if the client's own shader has to, as there are none any more or they can not */
    private fun drawPacked(type: ChunkMeshTypes, meshes: List<ChunkMesh>, time: Long, fade: Float, anisotropy: Float): Boolean {
        val pack = context.packTerrain ?: return false
        context.system.terrainSampler(PackTerrain.UNITS, anisotropy)
        val drawn = try {
            pack.draw(type, meshes, time, fade)
        } finally {
            context.system.terrainSampler(PackTerrain.UNITS, null)
        }
        if (!drawn) context.queue += { context.packShaders.dropTerrain(pack) }
        return drawn
    }

    /** Visibility of the section of [position], see [ChunkFade] */
    fun getSectionVisibility(position: BlockPosition): Float {
        val start = loaded.fadeStart(position.sectionPosition) ?: return 1.0f
        return ChunkFade.visibility(System.currentTimeMillis() - start, profile.rendering.chunkFade)
    }

    /** Whether the section of [position] is compiled and faded in enough to enter the world; a minimised window builds no meshes, there it counts once its first mesh could be built. */
    fun isReady(position: BlockPosition): Boolean {
        val section = position.sectionPosition
        val compiled = sections.hasMesh(section) || (minimized && world.chunks[section.chunkPosition] != null && sections.neighboursReady(section))
        return VisibilityManager.sectionGate(false, compiled, getSectionVisibility(position))
    }

    private fun registerTranslucent(priority: Int, draws: (BlockEntityRenderSystem) -> List<() -> Unit>) {
        layers.register(TranslucentBlockEntitiesLayer(priority), null, { context.blockEntitySystem?.let { for (draw in draws(it)) draw() } }, skip = { context.blockEntitySystem?.let { draws(it).isNotEmpty() } != true })
    }

    override fun registerLayers() {
        registerMeshLayer(OpaqueLayer, solidShader, ChunkMeshTypes.OPAQUE, solidSingle)
        registerMeshLayer(CutoutLayer, cutoutShader, ChunkMeshTypes.CUTOUT, cutoutSingle)
        registerMeshLayer(TranslucentLayer, translucentShader, ChunkMeshTypes.TRANSLUCENT)
        registerMeshLayer(TextLayer, textShader, ChunkMeshTypes.TEXT)
        layers.register(BlockEntitiesLayer, shader, this::drawBlockEntities, skip = { meshes.entities.isEmpty() && global.isEmpty })
        registerTranslucent(TranslucentLayer.priority - 9, BlockEntityRenderSystem::models)
        registerTranslucent(TranslucentLayer.priority - 7, BlockEntityRenderSystem::glows)
        registerTranslucent(TranslucentLayer.priority - 4, BlockEntityRenderSystem::movingBlocks)
    }

    override fun postInit(latch: AbstractLatch) {
        shader.load()
        for (shader in arrayOf(solidShader, cutoutShader, translucentShader, textShader)) shader.load()
        solidSingle?.load()
        cutoutSingle?.load()

        ChunkRendererChangeListener.register(this)
        context.renderer[EntitiesRenderer]?.let { it.lateSubmitters += this::submitSpawnerEntities }

        context.window::iconified.observeRendering(this, instant = true, context = context) {
            if (unloadingQueue.closed || minimized == it) return@observeRendering
            minimized = it
            if (!minimized) return@observeRendering

            // Cancel builds before releasing the meshes so workers cannot put them back.
            sections.resetMeshes()
            unloadRetired()
        }

        profile.rendering::antiMoirePattern.observe(this) { sections.requestReset() }
        profile.rendering::cutoutLeaves.observe(this) { world.biomes.clearTints(); sections.requestReset() }

        val profile = context.environment.profiles.rendering
        profile.light::ambientOcclusion.observe(this) { world.biomes.clearTints(); sections.requestReset() }
        profile.biome.blending::radius.observe(this) { world.biomes.clearTints(); sections.requestReset() }
        profile.biome.blending::enabled.observe(this) { world.biomes.clearTints(); sections.requestReset() }
        profile.biome.blending::algorithm.observe(this) { world.biomes.clearTints(); sections.requestReset() }
        profile.sky.clouds::range.observe(this) { world.biomes.clearTints(); sections.requestReset() }
        context.environment.profiles.gui.hud::oit.observe(this) { world.biomes.clearTints(); sections.requestReset() }
        context.events.listen<ViewDistanceChangeEvent> { world.biomes.clearTints() }
        profile.performance::limitChunkTransferTime.observe(this) { this.limitChunkTransferTime = it }
    }

    /** Drops every mesh and pending upload. */
    fun clearMeshes() {
        loadingQueue.clear()
        loaded.clear()
        cache.clear()
    }

    /** Drops every mesh outside of frames. */
    fun unloadMeshes() {
        clearMeshes()
        context.queue += { unloadRetired() }
    }

    /** Render thread: takes the meshes that left the grid out of the visible list, then unloads them. Once the renderer unloaded, its queue flushes them and the camera may be gone with the session. */
    private fun unloadRetired() {
        if (unloadingQueue.closed) return
        val retired = unloadingQueue.retire()
        if (sections.changed || retired) collectMeshes()
        context.profiler("unloading") { unloadingQueue.work() }
    }

    /** Drops the meshes of the [columns] that left the mesh grid, the sections for which [dropped] holds. */
    fun discard(columns: LongSet, dropped: (SectionPosition) -> Boolean) {
        loadingQueue.removeIf(dropped)
        columns.forEach { loaded -= ChunkPosition(it) }
    }

    /** Marks the sections of block entities marked by [World.invalidate], so a created or changed entity gets drawn. */
    fun invalidateMarked() {
        val marked = world.invalidated
        if (marked.isEmpty()) return
        val positions = synchronized(marked) { marked.toList().also { marked.clear() } }
        for (position in positions) sections.mark(position.sectionPosition, false)
    }

    /** Re-meshes every section once the synced block or fluid tags changed, as face culling and fluid meshing read them. */
    fun checkTags() {
        val tags = session.tags
        val block = tags[MinecraftTagTypes.BLOCK]
        val fluid = tags[MinecraftTagTypes.FLUID]
        if (block === blockTags && fluid === fluidTags) return
        blockTags = block
        fluidTags = fluid
        sections.requestReset()
    }

    override fun prepareDrawAsync() {
        loading = if (context.withoutWorld) null else session.load.tracker?.frame()
        checkTags()
        invalidateMarked()
        sections.extract(selectMeshes = !minimized)
    }

    /** Takes over the visible list of this frame's camera, queues its resorts and starts workers, so they can finish before the translucent layer draws. */
    override fun postPrepareDraw() {
        if (sections.changed) collectMeshes()
        context.blockEntitySystem?.beginFrame()
        context.profiler("sorting") { resortTranslucent() }
        sections.work()
    }

    override fun postFrameDraw() {
        context.profiler("compiling") { sections.compile() }
        context.profiler("loading") { sections.uploadSorted(); loadingQueue.work() }
        context.profiler("graph") { sections.update() }
        global.update()
        sections.work()
        unloadRetired()
        loading?.let { if (isReady(sections.cameraBlock)) it.compiled() }
    }

    private fun collectMeshes() {
        sections.changed = false
        val next = VisibleMeshes(meshes)
        for (position in sections.visible) next.add(loaded[position] ?: continue)
        next.finish()
        meshes = next
    }

    /** Translucent sections are resorted only without improved transparency (rendering/terrain rule 80) */
    private fun resortTranslucent() {
        if (context.transparency.active) {
            sortCamera = null
            return
        }
        val position = context.camera.matrix.position
        val offset = context.camera.offset.offset
        val block = BlockPosition((floor(position.x).toInt() + offset.x).clampX(), (floor(position.y).toInt() + offset.y).clampY(), (floor(position.z).toInt() + offset.z).clampZ())
        val section = block.sectionPosition
        val moved = block != sortCamera
        sortCamera = block

        val meshes = meshes
        meshes.lock.locked {
            val list = meshes.meshes[ChunkMeshTypes.TRANSLUCENT.ordinal]
            if (list.isEmpty()) return
            if (moved) {
                for (mesh in list) {
                    if (TranslucentSorting.isNearby(section, mesh.section)) resort(mesh, section, position)
                }
            }
            val visible = sections.visible.size
            for (i in 0 until minOf(TranslucentSorting.budget(visible), list.size)) {
                if (sortIndex >= list.size) sortIndex = 0
                val mesh = list[sortIndex++]
                val pointOfView = TranslucentSorting.pointOfView(section, mesh.section)
                if (pointOfView != mesh.pointOfView || (moved && TranslucentSorting.isAxisAligned(pointOfView))) resort(mesh, section, position)
            }
        }
    }

    private fun resort(mesh: ChunkMesh, camera: SectionPosition, position: Vec3f) {
        val pointOfView = TranslucentSorting.pointOfView(camera, mesh.section)
        if (pointOfView == mesh.pointOfView && !TranslucentSorting.isAxisAligned(pointOfView)) return
        val offset = context.camera.offset.offset
        if (sections.resort(mesh, position.x - ((mesh.section.x shl 4) - offset.x), position.y - ((mesh.section.y shl 4) - offset.y), position.z - ((mesh.section.z shl 4) - offset.z))) mesh.pointOfView = pointOfView
    }


    /** The block entity layer; spinning spawner entities go to the entity pass instead, see [submitSpawnerEntities]. */
    private fun drawBlockEntities() {
        context.transparency.fog(shader.native)
        val camera = context.camera.view.view.eyePosition
        val distance = world.view.viewDistance
        drawVisible(camera, distance, false)
        global.draw(camera, distance)
    }

    /** Submits the spinning entities of visible spawners after the world entities and before the entity pass sorts. */
    private fun submitSpawnerEntities() = drawVisible(context.camera.view.view.eyePosition, world.view.viewDistance, true)

    private fun drawVisible(camera: Vec3d, distance: Int, spawners: Boolean) {
        val meshes = meshes
        meshes.lock.locked {
            val batch = if (spawners || meshes.entities.size < 2) null else context.skeletalOrNull?.blockEntityBatch
            batch?.begin()
            try {
                try {
                    for (renderer in meshes.entities) {
                        if ((renderer is SpawnerDisplayRenderer) != spawners || !draws(renderer, camera, distance)) continue
                        if (batch != null && renderer !is BatchedBlockEntityRenderer) {
                            if (renderer is SignTextRenderer) {
                                signText += renderer
                                continue
                            }
                            batch.flush()
                            drawSignText()
                        }
                        renderer.draw()
                    }
                } finally {
                    batch?.end()
                }
                drawSignText()
            } finally {
                signText.clear()
            }
        }
    }

    /** Text blends over the depth-written models, without breaking up the runs of skeletal draws. */
    private fun drawSignText() {
        for (sign in signText) sign.draw()
        signText.clear()
    }

    private fun draws(renderer: BlockEntityRenderer, camera: Vec3d, distance: Int) = BlockEntityRenderGate.passes(renderer.entity, camera, distance) && getSectionVisibility(renderer.entity.position) >= ChunkFade.ENTITY_VISIBILITY

    /** rendering/block-breaking-outline: the section bound renderer drawing the block entity at [position] this frame, if any. */
    fun drawnBlockEntity(position: BlockPosition): BlockEntityRenderer? {
        val camera = context.camera.view.view.eyePosition
        val distance = world.view.viewDistance
        val meshes = meshes
        return meshes.lock.locked { meshes.entities.firstOrNull { it.entity.position == position && it !is SpawnerDisplayRenderer && draws(it, camera, distance) } }
    }

    /** Render thread: a forgotten column keeps its terrain meshes but stops drawing its block entities. */
    fun forgetBlockEntities(column: ChunkPosition) {
        loaded.forEach(column) { it.forgetEntities() }
        val meshes = meshes
        meshes.lock.locked { meshes.entities.removeIf { it.entity.position.chunkPosition == column } }
    }

    override fun unload() {
        sections.close()
        loadingQueue.close()
        loaded.clear()
        cache.close()
        global.close()
        meshes = VisibleMeshes()
        unloadingQueue.close()
        uniforms.unload()
        context.transparency.unload()
    }

    private object CutoutLayer : RenderLayer {
        override val settings get() = DefaultSettings.OPAQUE
        override val priority: Int get() = 1
    }

    private object TextLayer : RenderLayer {
        override val settings = DefaultSettings.TRANSLUCENT.copy(polygonOffset = true, polygonOffsetFactor = 1.0f, polygonOffsetUnit = 10.0f)
        override val priority: Int get() = 1500
    }

    private object BlockEntitiesLayer : RenderLayer {
        override val settings = RenderSettings() // TODO: blending?
        override val priority: Int get() = 500
    }

    /** Translucent block entity draws: models after the entity shadows and before the name tags, beam glows after the translucent entity models, moving blocks after the shape outlines. */
    private class TranslucentBlockEntitiesLayer(override val priority: Int) : RenderLayer {
        override val settings = DefaultSettings.TRANSLUCENT
        override val transparency get() = LayerTransparency.TRANSLUCENT
    }

    companion object : RendererBuilder<ChunkRenderer> {
        const val CUTOUT_THRESHOLD = 0.5f
        const val TRANSLUCENT_THRESHOLD = 0.1f

        /** The terrain sampler's anisotropy (rendering/terrain rule 28): 2^[bit] capped at the device's [max] with Anisotropic filtering, else 1. */
        fun anisotropy(filtering: TextureFiltering, bit: Int, max: Float) = if (filtering == TextureFiltering.ANISOTROPIC) OptionsSpec.effectiveAnisotropy(bit, max) else 1.0f

        /** Solid and cutout draw without blending (rendering/terrain rule 33): the sky never shows through surviving mipmapped cutout texels. */
        fun layerDefines(type: ChunkMeshTypes): Map<String, String> = when (type) {
            ChunkMeshTypes.OPAQUE -> mapOf("DISABLE_ALPHA_DISCARD" to "", "OPAQUE_LAYER" to "", "TERRAIN_SAMPLING" to "")
            ChunkMeshTypes.CUTOUT -> mapOf("DISABLE_ALPHA_DISCARD" to "", "ALPHA_CUTOFF" to "${CUTOUT_THRESHOLD}f", "OPAQUE_LAYER" to "", "TERRAIN_SAMPLING" to "")
            ChunkMeshTypes.TRANSLUCENT -> mapOf("DISABLE_ALPHA_DISCARD" to "", "ALPHA_CUTOFF" to "${TRANSLUCENT_THRESHOLD}f", "TERRAIN_SAMPLING" to "", "WATER_MASK" to "")
            ChunkMeshTypes.TEXT -> mapOf("DISABLE_MIPMAPS" to "", "ALPHA_CUTOUT" to "0.1f")
        }

        override fun build(context: RenderContext) = ChunkRenderer(context.requireSession(), context)
    }
}
