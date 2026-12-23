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

package org.libreblock.gui.rendering.debug

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec3.i.Vec3i
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.blocks.shapes.collision.context.CollisionContext
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.blocks.types.fluid.FluidHolder
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.fluid.Fluid
import org.libreblock.data.registries.fluid.FluidStates.fluidContent
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.environment.AttributeKind
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.data.world.environment.Environment
import org.libreblock.data.world.environment.EnvironmentAttribute
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.chunk.markers.GameTestHighlightRenderer
import org.libreblock.gui.rendering.chunk.markers.GizmoLogic
import org.libreblock.gui.rendering.chunk.sections.SectionGraph
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugFormat
import org.libreblock.gui.rendering.models.util.CuboidUtil
import org.libreblock.gui.rendering.renderer.MeshSwapper
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.shader.generic.LineShader
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadConsumer.Companion.iterate
import org.libreblock.gui.rendering.util.mesh.integrated.LineMeshBuilder
import org.libreblock.gui.rendering.util.mesh.integrated.ScreenLineMeshBuilder
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil.blockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.util.Cleanup
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

/** Built-in F3 world visualizers; Game Test block highlights are drawn by GameTestHighlightRenderer. */
class WorldDebugRenderer @JvmOverloads constructor(
    val session: PlaySession,
    override val context: RenderContext,
    private val sectionExecutor: Executor = SECTION_EXECUTOR,
) : WorldRenderer, AsyncRenderer, MeshSwapper<GizmoMesh> {
    override val layers = LayerSettings()
    override var mesh: GizmoMesh? = null
    override var nextMesh: GizmoMesh? = null
    override var unload = false
    private val lineShader = context.system.shader.create(libreblock("generic/line"), ::LineShader)
    private var lines: Mesh? = null
    private var nextLines: Mesh? = null
    private var lastBuild = 0L
    private var lastKey: Any? = null
    private var sectionViews = SectionViews(false, false, false)
    private var sectionLevel: Pair<ResourceLocation?, DimensionProperties>? = null
    private var sectionKey: SectionKey? = null
    private var sectionTick = Long.MIN_VALUE
    private var sectionBuild: SectionBuild? = null
    private var sectionLines: Mesh? = null
    private var sectionOrigin = BlockPosition.EMPTY

    private data class SectionViews(val paths: Boolean, val visibility: Boolean, val octree: Boolean) {
        val active get() = paths || visibility || octree
    }

    private data class SectionKey(
        val views: SectionViews,
        val graph: SectionGraph?,
        val pathVersion: Int?,
        val visible: List<SectionPosition>?,
        val octreeCount: Int?,
    )

    private class SectionBuild(val key: SectionKey, val origin: BlockPosition) {
        val result = CompletableFuture<Result<Mesh?>>()
        var obsolete = false
    }
    private val skyLightSections = SkyLightSections()

    /** A label at the camera relative [position] of the offset its boxes were built with. */
    private class Label(val position: Vec3f, val text: String, val color: RGBColor)

    /** Built with [nextMesh] and handed over with it, so the boxes and their labels always come from the same build. */
    private var nextLabels: List<Label> = emptyList()
    private var labels: List<Label> = emptyList()
    private val texts = LabelTexts(context)

    private val textShader get() = context.shaders.billboardTextShader

    override fun postInit(latch: AbstractLatch) {
        // loads the shared text shader before the first frame
        context.shaders.billboardTextShader
        lineShader.load()
    }

    override fun registerLayers() {
        layers.register(LineLayer, lineShader, this::drawLines, skip = { lines == null && sectionLines == null })
        layers.register(DebugLayer, context.shaders.genericColorShader, this::draw, skip = { mesh == null })
        layers.register(LabelLayer, null, this::drawLabels, skip = { labels.isEmpty() })
    }

    override fun prePrepareDraw() {
        val debug = context.debug
        sectionViews = SectionViews(
            debug.isEnabled(DebugEntries.CHUNK_SECTION_PATHS),
            debug.isEnabled(DebugEntries.CHUNK_SECTION_VISIBILITY),
            debug.isEnabled(DebugEntries.CHUNK_SECTION_OCTREE),
        )
        val level = if (sectionViews.active) session.world.name to session.world.dimension else null
        if (level != sectionLevel) clearSectionLines()
        sectionLevel = level
    }

    override fun postFrameDraw() {
        // Terrain extraction and graph updates have both finished. Copy only the data the worker needs.
        val views = sectionViews
        if (!views.active || sectionBuild != null) return
        // Use the client tick so the views can still be changed while the level is paused or frozen.
        val tick = session.debugSubscriber.tick
        if (tick == sectionTick && views == sectionKey?.views) return
        val sections = context.renderer[ChunkRenderer]?.sections ?: return
        val graph = sections.graph ?: return
        val key = SectionKey(
            views,
            graph = graph.takeIf { views.paths || views.octree },
            pathVersion = if (views.paths) graph.version else null,
            visible = sections.visible.takeIf { views.visibility },
            octreeCount = if (views.octree) graph.tree.count else null,
        )
        if (key == sectionKey) return
        val paths = if (views.paths) SectionDebugGeometry.paths(graph) else emptyList()
        val boxes = if (views.octree) SectionDebugGeometry.boxes(graph.tree) else emptyList()
        // The terrain renderer replaces the visible list rather than modifying a published list.
        val visible = key.visible.orEmpty()
        val origin = context.camera.offset.offset
        val build = SectionBuild(key, origin)
        sectionTick = tick
        sectionBuild = build
        val result = build.result
        sectionExecutor.execute {
            if (result.isCancelled) return@execute
            val baked = runCatching { buildSectionLines(paths, visible, boxes, origin) }
            if (!result.complete(baked)) baked.getOrNull()?.drop()
        }
    }

    private fun clearSectionLines() {
        sectionLines?.dispose()
        sectionLines = null
        sectionKey = null
        sectionBuild?.obsolete = true
    }

    private fun buildSectionLines(
        paths: List<SectionDebugGeometry.PathNode>,
        visible: List<SectionPosition>,
        boxes: List<SectionDebugGeometry.OctreeBox>,
        origin: BlockPosition,
    ): Mesh? {
        // Three marker lines and at most six entry edges per graph node, twelve lines per box.
        val quads = paths.size * 9 + (visible.size + boxes.size) * 12
        if (quads == 0) return null
        val builder = ScreenLineMeshBuilder(context, if (PrimitiveTypes.QUAD in context.system.primitives) quads else quads * 2)
        val emit = { from: Vec3f, to: Vec3f, color: Int -> builder.addLine(from, to, 1.0f, argb(color)) }
        try {
            if (paths.isNotEmpty()) SectionDebugGeometry.graphLines(paths, origin, emit)
            SectionDebugGeometry.visibleLines(visible, origin, emit)
            SectionDebugGeometry.octreeLines(boxes, origin, emit)
            return builder.bake()
        } catch (error: Throwable) {
            Cleanup(error).apply { step { builder.drop() } }.finish()
            throw error
        }
    }

    override fun prepareDrawAsync() {
        val debug = context.debug
        val water = debug.isEnabled(VISUALIZE_WATER_LEVELS)
        val heightmap = debug.isEnabled(VISUALIZE_HEIGHTMAP)
        val collision = debug.isEnabled(VISUALIZE_COLLISION_BOXES)
        val supporting = debug.isEnabled(VISUALIZE_ENTITY_SUPPORTING_BLOCKS)
        val solid = debug.isEnabled(VISUALIZE_SOLID_FACES)
        val skyLight = debug.isEnabled(VISUALIZE_SKY_LIGHT_SECTIONS)
        val blockLevels = debug.isEnabled(VISUALIZE_BLOCK_LIGHT_LEVELS)
        val skyLevels = debug.isEnabled(VISUALIZE_SKY_LIGHT_LEVELS)
        val showAttribute = debug.isEnabled(DebugEntries.VISUALIZE_ENVIRONMENT_ATTRIBUTE)
        val visualizedAttribute = if (showAttribute) debug.selectedEnvironmentAttribute else null
        val other = water || heightmap || collision || supporting || solid || blockLevels || skyLevels || visualizedAttribute != null
        val world = session.world
        val now = System.nanoTime()
        val skyChanged = skyLightSections.update(if (skyLight) debug.enabled() else null, world.light, now) {
            session.player.physics.positionInfo.position.sectionPosition
        }
        if (!other && !skyLight) {
            unload = true
            nextMesh = null
            nextLines = null
            nextLabels = emptyList()
            lastKey = null
            return
        }
        val offset = context.camera.offset.offset
        // A rebase or another visualizer selection rebuilds at once, so no frame draws boxes or labels of the old ones.
        val key = listOf(water, heightmap, collision, supporting, solid, skyLight, blockLevels, skyLevels, visualizedAttribute, offset)
        if (!skyChanged && key == lastKey && (!other || now - lastBuild < 100_000_000L)) return
        lastBuild = now
        lastKey = key

        val fills = LineMeshBuilder(context)
        val builder = GizmoMesh.Builder(fills)
        val lines = ScreenLineMeshBuilder(context)
        val cameraBlock = session.camera.entity.physics.positionInfo.position
        val labels = ArrayList<Label>()

        if (water) {
            val center = session.player.physics.positionInfo.position
            val tags = session.tags[MinecraftTagTypes.FLUID]
            val waterFluid = session.registries.fluid[WaterFluid]
            for (dy in -10..10) for (dz in -10..10) for (dx in -10..10) {
                val pos = BlockPosition(center.x + dx, center.y + dy, center.z + dz)
                val state = world[pos] ?: continue
                val fluid = fluid(state, waterFluid) ?: continue
                if (!isWater(fluid, waterFluid, tags?.isIn(WATER_TAG, fluid))) continue
                val height = fluid.cellHeight(state, world[BlockPosition(pos.x, pos.y + 1, pos.z)]).toDouble()
                builder.add(argb(WATER_COLOR)) { drawFilledAABB(waterLevelBox(pos.x, pos.y, pos.z, height), offset, it) }
                labels += Label(Vec3f(waterLevelLabel(pos.x, pos.y, pos.z, height) - offset), state.fluidContent.level.toString(), RGBColor(WATER_LABEL_COLOR and 0xFFFFFF))
            }
        }

        if (heightmap) {
            val center = cameraBlock.chunkPosition
            val minY = world.dimension.minY
            for (dz in -2..2) for (dx in -2..2) {
                val chunk = world.chunks[ChunkPosition(center.x + dx, center.z + dz)] ?: continue
                for (type in HEIGHTMAP_COLORS.indices) {
                    val map = chunk.heightmaps[type] ?: continue
                    val color = argb(HEIGHTMAP_COLORS[type])
                    val baseX = chunk.position.x * 16
                    val baseZ = chunk.position.z * 16
                    for (z in 0 until 16) for (x in 0 until 16) {
                        val h = map[(z shl 4) or x] + minY
                        builder.add(color) { drawFilledAABB(heightmapBox(baseX + x, h, baseZ + z, type), offset, it) }
                    }
                }
            }
        }

        if (collision) {
            for (dy in -6..6) for (dz in -6..6) for (dx in -6..6) {
                val pos = BlockPosition(cameraBlock.x + dx, cameraBlock.y + dy, cameraBlock.z + dz)
                val shape = collisionShape(world[pos] ?: continue, pos, session) ?: continue
                lines.addShape(shape + pos, offset, argb(0xFFFFFFFF.toInt()))
            }
        }

        if (supporting) {
            for ((pos, shape, color) in supportShapes(world, session.player)) {
                lines.addShape(shape + pos, offset, argb(color))
            }
        }

        if (solid) {
            val color = argb(0x60FF0000)
            for (dy in -6..6) for (dz in -6..6) for (dx in -6..6) {
                val pos = BlockPosition(cameraBlock.x + dx, cameraBlock.y + dy, cameraBlock.z + dz)
                val faces = solidFaces(world[pos] ?: continue).ifEmpty { continue }
                val box = AABB(Vec3d(pos.x - 0.002, pos.y - 0.002, pos.z - 0.002), Vec3d(pos.x + 1.002, pos.y + 1.002, pos.z + 1.002))
                builder.add(color) { drawFilledAABB(box, offset, it, faces) }
            }
        }

        val skySurfaces = skyLightSections.surfaces
        val skyLineWidth = SkyLightSections.LINE_WIDTH / GizmoLogic.STROKE_WIDTH
        for (surface in skySurfaces) {
            for ((start, end) in surface.edges) lines.addLine(relative(start, offset), relative(end, offset), skyLineWidth, surface.lineColor)
        }
        for (surface in skySurfaces) {
            builder.add(surface.faceColor) { color ->
                for ((minimum, direction) in surface.faces) {
                    val from = relative(minimum, offset)
                    val to = from + Vec3f(SkyLightSections.SECTION_SIZE.toFloat())
                    drawFilledFace(direction, from, to, color)
                }
            }
        }

        if (blockLevels || skyLevels) for ((pos, light) in lightLevels(world, cameraBlock)) {
            if (skyLevels) labels += lightLabel(pos, 0.75, light.sky, offset)
            if (blockLevels) labels += lightLabel(pos, 0.25, light.block, offset)
        }

        if (visualizedAttribute != null) attributeVisualizer(builder, lines, offset, visualizedAttribute)

        unload = true
        nextMesh = if (fills.data.isEmpty) fills.drop().let { null } else builder.bake()
        nextLines = if (lines.data.isEmpty) lines.drop().let { null } else lines.bake()
        nextLabels = labels
    }

    /** Sky levels stay above block levels, so both can be read at once. */
    private fun lightLabel(position: BlockPosition, y: Double, level: Int, offset: BlockPosition) =
        Label(Vec3f(Vec3d(position.x + 0.5, position.y + y, position.z + 0.5) - offset), level.toString(), lightColor(level))

    /** Spatial volumes of the selected attribute around the camera and outlines where neighbouring values change. */
    private fun attributeVisualizer(builder: GizmoMesh.Builder<LineMeshBuilder>, lines: ScreenLineMeshBuilder, offset: BlockPosition, attribute: EnvironmentAttribute<*>) {
        if (!attribute.spatial || !attribute.positional) return
        val center = context.camera.view.view.eyePosition.blockPosition
        val input = session.world.environment.input()
        val cells = HashMap<Pair<Int, Int>, Any>()
        val starts = intArrayOf(-3, -1, 1)
        for (dz in starts) for (dx in starts) {
            val x = center.x + dx
            val z = center.z + dz
            val value = Environment.evaluate(attribute, input, Vec3d(x + 1.0, center.y + 0.5, z + 1.0))
            val color = environmentColor(attribute, value) ?: continue
            cells[x to z] = value
            val box = AABB(Vec3d(x.toDouble(), center.y.toDouble(), z.toDouble()), Vec3d(x + 2.0, center.y + 1.0, z + 2.0))
            builder.add(argb(color)) { drawFilledAABB(box, offset, it) }
        }
        for ((cell, value) in cells) {
            val (x, z) = cell
            val transition = listOf(x - 2 to z, x + 2 to z, x to z - 2, x to z + 2).any { neighbor -> cells[neighbor]?.let { it != value } == true }
            if (!transition) continue
            val from = Vec3f((x - offset.x).toFloat(), (center.y - offset.y).toFloat(), (z - offset.z).toFloat())
            val to = Vec3f((x + 2 - offset.x).toFloat(), (center.y + 1 - offset.y).toFloat(), (z + 2 - offset.z).toFloat())
            lines.addBox(from, to, 1.0f, argb(0xFFFFFFFF.toInt()))
        }
    }

    override fun postPrepareDraw() {
        uploadSectionLines()
        val cleared = unload
        super<MeshSwapper>.postPrepareDraw()
        if (cleared) {
            labels = nextLabels
            nextLabels = emptyList()
            lines?.unload()
            lines = nextLines?.apply { load() }
            nextLines = null
        }
        texts.prepare(labels.map { it.text })
    }

    private fun uploadSectionLines() {
        val build = sectionBuild ?: return
        if (!build.result.isDone) return
        sectionBuild = null
        val result = build.result.join()
        if (build.obsolete || build.key.views != sectionViews) {
            result.getOrNull()?.drop()
            return
        }
        val replacement = result.getOrThrow()?.apply { load() }
        val previous = sectionLines
        sectionLines = replacement
        sectionOrigin = build.origin
        sectionKey = build.key
        previous?.dispose()
    }

    private fun ScreenLineMeshBuilder.addShape(shape: Shape, offset: BlockPosition, color: RGBAColor) {
        when (shape) {
            is AABB -> addBox(Vec3f(shape.min - offset), Vec3f(shape.max - offset), 1.0f, color)
            is AABBList -> for (aabb in shape) addShape(aabb, offset, color)
        }
    }

    private fun LineMeshBuilder.drawFilledAABB(aabb: AABB, offset: BlockPosition, color: RGBAColor, faces: List<Directions> = Directions.VALUES.asList()) {
        val from = Vec3f(aabb.min - offset)
        val to = Vec3f(aabb.max - offset)
        for (direction in faces) drawFilledFace(direction, from, to, color)
    }

    private fun relative(position: Vec3i, offset: BlockPosition) = Vec3f(position.x - offset.x, position.y - offset.y, position.z - offset.z)

    private fun LineMeshBuilder.drawFilledFace(direction: Directions, from: Vec3f, to: Vec3f, color: RGBAColor) {
        val positions = CuboidUtil.positions(direction, from, to)
        iterate { addVertex(positions, it * Vec3f.LENGTH, color) }
        addIndexQuad()
    }

    private fun draw() {
        val mesh = mesh ?: return
        context.shaders.genericColorShader.useLayered(context)
        mesh.drawSolid()
        mesh.drawTranslucent()
    }

    private fun drawLines() {
        lineShader.useGizmo(context, GizmoLogic.STROKE_WIDTH)
        sectionLines?.let { mesh ->
            val offset = context.camera.offset.offset
            if (sectionOrigin == offset) {
                mesh.draw()
            } else {
                // The retained mesh still uses its own origin after a camera rebase.
                val delta = Vec3f(sectionOrigin.x - offset.x, sectionOrigin.y - offset.y, sectionOrigin.z - offset.z)
                val view = lineShader.viewMatrix
                val camera = lineShader.cameraPosition
                lineShader.viewMatrix = MMat4f(view).apply { translateAssign(delta) }.unsafe
                lineShader.cameraPosition = camera - delta
                try {
                    mesh.draw()
                } finally {
                    lineShader.viewMatrix = view
                    lineShader.cameraPosition = camera
                }
            }
        }
        lines?.draw()
    }

    private fun drawLabels() {
        val shader = textShader
        shader.use()
        shader.fogged = 1
        val rotation = context.camera.view.view.rotation
        for (label in labels) {
            val text = texts[label.text] ?: continue
            shader.tint = label.color
            shader.matrix = GameTestHighlightRenderer.textMatrix(label.position, rotation, text.width)
            text.mesh.draw()
        }
    }

    override fun unload() {
        super<MeshSwapper>.unload()
        clearSectionLines()
        sectionLevel = null
        sectionBuild?.result?.let { result ->
            result.thenAccept { it.getOrNull()?.drop() }
            result.cancel(false)
        }
        sectionBuild = null
        lines?.dispose()
        lines = null
        nextLines?.dispose()
        nextLines = null
        texts.unload()
        labels = emptyList()
        nextLabels = emptyList()
        lastKey = null
    }

    /** Blended, fogged and depth tested labels after the boxes: right after them with classic transparency, after the composite with improved transparency. */
    private object LabelLayer : RenderLayer {
        override val settings = BillboardTextFeature.settings(false).copy(faceCulling = false, depthMask = false)
        override val priority get() = GizmoMesh.PRIORITY + 1
        override val oitPhase get() = RenderLayer.OitPhase.SEE_THROUGH
    }

    private object LineLayer : RenderLayer {
        override val settings = RenderSettings(faceCulling = false)
        override val priority get() = 1480
    }

    private object DebugLayer : RenderLayer {
        override val settings = RenderSettings(
            blending = true,
            faceCulling = false,
            depthMask = false,
            sourceRGB = BlendingFunctions.SOURCE_ALPHA,
            destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
            sourceAlpha = BlendingFunctions.ONE,
            destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
        )
        override val priority get() = GizmoMesh.PRIORITY
        override val transparency get() = LayerTransparency.TRANSLUCENT
    }

    companion object : RendererBuilder<WorldDebugRenderer> {
        private val SECTION_EXECUTOR = Executor { task ->
            DefaultThreadPool += ThreadPoolRunnable(forcePool = true, priority = ThreadPool.Priorities.LOW) { task.run() }
        }
        private val VISUALIZE_WATER_LEVELS = minecraft("visualize_water_levels")
        private val VISUALIZE_HEIGHTMAP = minecraft("visualize_heightmap")
        private val VISUALIZE_COLLISION_BOXES = minecraft("visualize_collision_boxes")
        private val VISUALIZE_ENTITY_SUPPORTING_BLOCKS = minecraft("visualize_entity_supporting_blocks")
        private val VISUALIZE_SOLID_FACES = minecraft("visualize_solid_faces")
        private val VISUALIZE_SKY_LIGHT_SECTIONS = minecraft("visualize_sky_light_sections")
        private val VISUALIZE_BLOCK_LIGHT_LEVELS = minecraft("visualize_block_light_levels")
        private val VISUALIZE_SKY_LIGHT_LEVELS = minecraft("visualize_sky_light_levels")
        private val WATER_TAG = minecraft("water")

        const val WATER_COLOR = 0x2600FF00
        const val WATER_LABEL_COLOR = 0xFF000000.toInt()
        const val LIGHT_RADIUS = 10
        const val HEIGHTMAP_STEP = 0.09375

        val HEIGHTMAP_COLORS = intArrayOf(
            0xFFFFFF00.toInt(),
            0xFF00B200.toInt(),
            0xFFFF00FF.toInt(),
            0xFF00007F.toInt(),
            0xFF004C4C.toInt(),
            0xFF007F7F.toInt(),
        )

        fun waterLevelBox(x: Int, y: Int, z: Int, fluidHeight: Double) =
            AABB(Vec3d(x + 0.01, y + 0.01, z + 0.01), Vec3d(x + 0.99, y + fluidHeight, z + 0.99))

        private fun waterLevelLabel(x: Int, y: Int, z: Int, fluidHeight: Double) = Vec3d(x + 0.5, y + fluidHeight, z + 0.5)

        /** Whether the water levels show [fluid]: whether the server's fluid tags put it in the water tag ([tagged]), only [water] itself without fluid tags. */
        fun isWater(fluid: Fluid, water: Fluid?, tagged: Boolean?): Boolean = tagged ?: (water?.matches(fluid) == true)

        /** The light around [center], without the opaque blocks that would hide their label. */
        fun lightLevels(world: World, center: BlockPosition): List<Pair<BlockPosition, LightLevel>> {
            val levels = ArrayList<Pair<BlockPosition, LightLevel>>()
            for (dy in -LIGHT_RADIUS..LIGHT_RADIUS) for (dz in -LIGHT_RADIUS..LIGHT_RADIUS) for (dx in -LIGHT_RADIUS..LIGHT_RADIUS) {
                if (dx * dx + dy * dy + dz * dz > LIGHT_RADIUS * LIGHT_RADIUS) continue
                val pos = BlockPosition(center.x + dx, center.y + dy, center.z + dz)
                if (world.chunks[pos.chunkPosition] == null) continue
                if (world[pos]?.let { BlockStateFlags.FULL_OPAQUE in it.flags } == true) continue
                levels += pos to world.getLight(pos)
            }
            return levels
        }

        /** Red for dark through yellow to green for full light. */
        fun lightColor(level: Int) = RGBColor(DebugFormat.hsvToArgb(level / (LightLevel.MAX_LEVEL * 3.0f), 1.0f, 1.0f) and 0xFFFFFF)

        fun heightmapBox(x: Int, height: Int, z: Int, ordinal: Int): AABB {
            val y = height + ordinal * HEIGHTMAP_STEP
            return AABB(Vec3d(x + 0.25, y, z + 0.25), Vec3d(x + 0.75, y + HEIGHTMAP_STEP, z + 0.75))
        }

        fun collisionShape(state: BlockState, position: BlockPosition, session: PlaySession, context: CollisionContext? = null): Shape? {
            (state.block as? FluidBlock)?.let { return it.getCollisionShape(session.world, context, position, state) }
            if (BlockStateFlags.FULL_COLLISION in state.flags) return Shape.FULL
            if (BlockStateFlags.COLLISIONS !in state.flags) return null
            val block = state.block as? CollidableBlock ?: return null
            return block.getCollisionShape(session, context, position, state, session.world.getBlockEntityOrNull(position))
        }

        /** The fluid of [state]: its own, or [water] for a waterlogged block. */
        fun fluid(state: BlockState, water: Fluid?): Fluid? = (state.block as? FluidHolder)?.fluid ?: water?.takeIf { it.matches(state) }

        fun supportShape(world: World, entity: Entity): Pair<BlockPosition, Shape>? {
            val pos = entity.physics.supportingBlock ?: return null
            val shape = collisionShape(world[pos] ?: return null, pos, world.session, EntityCollisionContext.of(entity)) ?: return null
            return pos to shape
        }

        /** The supporting block shapes of all entities, red for [player] and green for the others. */
        fun supportShapes(world: World, player: Entity) = world.entities.snapshot().mapNotNull { entity ->
            supportShape(world, entity)?.let { (pos, shape) -> Triple(pos, shape, if (entity === player) 0xFFFF0000.toInt() else 0xFF00FF00.toInt()) }
        }

        fun solidFaces(state: BlockState) = Directions.VALUES.filter { state.stateFlags?.isFaceSturdy(it) ?: (BlockStateFlags.FULL_COLLISION in state.flags) }

        fun intersectionColor(id: Int): Int = when (id) {
            0 -> 0x6000FF00
            1 -> 0x600000FF
            else -> 0x60333333
        }

        /** Translucent visualization color of an attribute value: color channels, normalized float hue, or booleans. */
        fun environmentColor(attribute: EnvironmentAttribute<*>, value: Any): Int? {
            val alpha = 0x60 shl 24
            return when (value) {
                is EnvColor -> alpha or (value.rgb() and 0xFFFFFF)
                is Float -> {
                    val kind = attribute.kind as? AttributeKind.FloatKind
                    val fraction = if (kind != null && kind.min.isFinite() && kind.max.isFinite() && kind.max > kind.min) {
                        ((value - kind.min) / (kind.max - kind.min)).coerceIn(0.0f, 1.0f)
                    } else {
                        ((value % 1.0f) + 1.0f) % 1.0f
                    }
                    alpha or (DebugFormat.hsvToArgb((1.0f - fraction) * 0.66f, 0.75f, 1.0f) and 0xFFFFFF)
                }
                is Boolean -> if (value) 0x6000FF00 else 0x60FF0000
                else -> null
            }
        }

        private fun argb(color: Int) = RGBAColor(color ushr 16 and 0xFF, color ushr 8 and 0xFF, color and 0xFF, color ushr 24 and 0xFF)

        override fun build(context: RenderContext): WorldDebugRenderer {
            return WorldDebugRenderer(context.requireSession(), context)
        }
    }
}
