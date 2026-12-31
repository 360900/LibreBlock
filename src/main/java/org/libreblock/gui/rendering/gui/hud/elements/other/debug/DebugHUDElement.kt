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

package org.libreblock.gui.rendering.gui.hud.elements.other.debug

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.blocks.flags.FluidContent
import org.libreblock.data.registries.blocks.registry.codec.BlockStateDataCodec
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.chunk.manager.ChunkManager
import org.libreblock.data.world.environment.EnvironmentTrace
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderConstants
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec.DebugSide
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.input.key.KeyDisplayNames
import org.libreblock.gui.rendering.input.key.manager.binding.BindingsManager
import org.libreblock.gui.rendering.particle.ParticleRenderer
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.channel.vanila.BrandHandler.clientBrand
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.SystemInformation
import java.lang.management.ManagementFactory
import java.lang.management.MemoryUsage

/** The debug overlay of spec ui/debug-overlay, Behavior 1 to 4. */
class DebugHUDElement(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement {
    private val session = context.requireSession()
    private val debug = context.debug
    private val allocation = AllocationRate()
    private var entries: List<ResourceLocation> = emptyList()
    private var previousLeft: List<DebugGroups> = emptyList()
    private var previousRight: List<DebugGroups> = emptyList()
    override val layoutOffset: Vec2f = Vec2f.EMPTY

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val entries = debug.enabled()
        if (entries != this.entries) {
            this.entries = entries
            previousLeft = emptyList()
            previousRight = emptyList()
        }
        if (entries.isEmpty()) return
        val canvas = canvas(guiRenderer, offset, consumer, options)

        val builder = DebugGroupBuilder()
        for (entry in entries) collect(entry, builder)
        val groups = builder.build(if (debug.overlayVisible) help() else null).filterNot { it.empty }

        val left = mutableListOf<DebugGroup>()
        val right = mutableListOf<DebugGroup>()
        var leftTop = 2
        var rightTop = 2
        if (!builder.left.empty) left += builder.left.also { leftTop += it.height + 9 }
        if (!builder.right.empty) right += builder.right.also { rightTop += it.height + 9 }
        val types = groups.map { it.type }
        for ((index, side) in HudSpec.debugPlacement(groups.map { it.height }, groups.map { it.type.preference }, previousLeft.map { types.indexOf(it) }, previousRight.map { types.indexOf(it) }, canvas.height, leftTop, rightTop)) {
            if (side == DebugSide.LEFT) left += groups[index] else right += groups[index]
        }
        previousLeft = left.map { it.type }
        previousRight = right.map { it.type }

        for ((side, column) in listOf(DebugSide.LEFT to left, DebugSide.RIGHT to right)) {
            var top = 2
            for (group in column) {
                draw(canvas, group, side, top)
                top += group.height + 9
            }
        }
    }

    private fun draw(canvas: HudCanvas, group: DebugGroup, side: DebugSide, top: Int) {
        val labels = group.facts.map { TextComponent(it.name + ":") }
        val labelWidths = group.facts.map { canvas.width(TextComponent(it.name)) }
        val widest = labelWidths.maxOrNull() ?: 0
        val title = group.type.title?.let { TextComponent(it) }
        val valueWidths = group.facts.map { canvas.width(it.value) + if (it.swatch != null) SWATCH_WIDTH + SWATCH_GAP else 0 }
        var width = HudSpec.debugGroupWidth(group.lines.map { canvas.width(it) }, title?.let { canvas.width(it) }, labelWidths, valueWidths)
        for (renderer in group.custom) width = maxOf(width, renderer.width(width))
        val height = group.height
        val x = HudSpec.debugGroupX(side, canvas.width, width)
        var y = top
        if (title != null) {
            canvas.fill(x - 1, y - 1, x + width + 1, y + 8, HudSpec.DEBUG_GROUP_TITLE)
            canvas.text(title, x + 3, y, HudCanvas.WHITE, false)
            y += 9
        }
        canvas.fill(x - 1, y - 1, x + width + 1, top + height + 1, HudSpec.DEBUG_GROUP_BODY)
        for ((index, fact) in group.facts.withIndex()) {
            canvas.text(labels[index], HudSpec.debugFactNameX(x, widest, labelWidths[index]), y, HudSpec.DEBUG_LINE_COLOR, false)
            val valueX = HudSpec.debugFactValueX(x, widest)
            canvas.text(fact.value, valueX, y, HudSpec.DEBUG_FACT_VALUE_COLOR, false)
            fact.swatch?.let {
                val swatchX = valueX + valueWidths[index] - SWATCH_WIDTH
                canvas.fill(swatchX, y, swatchX + SWATCH_WIDTH, y + SWATCH_WIDTH, it)
            }
            y += 9
        }
        if (group.facts.isNotEmpty() && group.lines.isNotEmpty()) y += 2
        for (line in group.lines) {
            if (line.message.isNotEmpty()) canvas.text(line, x, y, HudSpec.DEBUG_LINE_COLOR, false)
            y += 9
        }
        for (renderer in group.custom) {
            renderer.render(canvas, x, y)
            y += renderer.height
        }
        val accent = group.type.accent ?: return
        val (x0, y0, x1, y1) = HudSpec.debugAccent(side, canvas.width, top, height).toList()
        canvas.fill(x0, y0, x1, y1, accent or (0xFF shl 24))
    }

    private fun help(): List<String> {
        val toggles = guiRenderer.hud?.get(DebugChartsElement)?.layout?.toggles ?: HudSpec.ChartToggles()
        val binding = context.environment.profiles.controls.bindings[MODIFIER]
        val code = binding?.action?.entries?.firstOrNull { it.key != KeyActions.MODIFIER }?.value?.firstOrNull()
        val modifier = if (binding == null) KeyDisplayNames.of(context, KeyCodes.KEY_F3) else code?.let { KeyDisplayNames.of(context, it) }
        return HudSpec.debugHelpLines(
            modifier = modifier,
            toggles = toggles,
            integratedServer = singleplayer,
            localServer = singleplayer,
            lightmap = debug.isEnabled(DebugEntries.LIGHTMAP_TEXTURE),
            keys = HELP_BINDINGS.map { KeyDisplayNames.of(context, context.input.bindings.boundKey(it) ?: KeyCodes.UNKNOWN) },
            environmentAttributes = !context.reducedDebugInfo,
        )
    }

    private val singleplayer get() = SingleplayerSessions.manager(session) != null

    private fun collect(entry: ResourceLocation, builder: DebugGroupBuilder) {
        val entity: Entity? = session.camera.entity
        val physics: EntityPhysics<*>? = entity?.physics
        val positionInfo = physics?.positionInfo
        val block = positionInfo?.position
        val world = session.world
        val hud = context.environment.profiles.gui.hud
        when (entry) {
            DebugEntries.GAME_VERSION -> builder.priority(gameVersion(session))
            DebugEntries.FPS -> builder.priority(DebugFormat.fps(context.renderStats.smoothAvgFPS.toInt(), context.framerateLimit, if (context.window.swapInterval == 0) " (immediate)" else " (fifo)", context.window.refreshRate))
            DebugEntries.TPS -> {
                val samples = session.debugSamples
                val ticks = world.ticks
                builder.fact(DebugGroups.MISCELLANEOUS, "Server", if (singleplayer) DebugFormat.integratedServer(samples.tickTime(), ticks.millisPerTick, ticks.frozen, ticks.stepping) else DebugFormat.server(session.serverInfo.brand ?: "", ticks.frozen, ticks.stepping))
                builder.fact(DebugGroups.MISCELLANEOUS, "Packets", DebugFormat.packets(samples.sentAverage, samples.receivedAverage))
            }

            DebugEntries.MEMORY -> {
                val runtime = Runtime.getRuntime()
                val used = runtime.totalMemory() - runtime.freeMemory()
                builder.fact(DebugGroups.MEMORY, "Used", DebugFormat.memoryUsed(used, runtime.maxMemory()))
                builder.fact(DebugGroups.MEMORY, "Alloc rate", DebugFormat.allocationRate(allocation.bytesPerSecond))
                builder.fact(DebugGroups.MEMORY, "Allocated", DebugFormat.memoryAllocated(runtime.totalMemory(), runtime.maxMemory()))
            }

            DebugEntries.DETAILED_MEMORY -> {
                val memory = ManagementFactory.getMemoryMXBean()
                fun MemoryUsage.format() = DebugFormat.detailedMemory(init, used, committed, max)
                builder.fact(DebugGroups.MEMORY, "Heap", memory.heapMemoryUsage.format())
                builder.fact(DebugGroups.MEMORY, "Non-heap", memory.nonHeapMemoryUsage.format())
            }

            DebugEntries.SYSTEM_SPECS -> {
                val (display, window) = DebugFormat.displaySizes(context.window.framebufferSize, context.window.windowSize, context.window.systemScale.x, context.system.vendorString)
                builder.fact(DebugGroups.SYSTEM_SPECS, "Java", Runtime.version().toString())
                builder.fact(DebugGroups.SYSTEM_SPECS, "CPU", SystemInformation.LOADED_PROCESSOR_TEXT ?: "<unknown>")
                builder.fact(DebugGroups.SYSTEM_SPECS, "Display", display)
                builder.fact(DebugGroups.SYSTEM_SPECS, "Window", window)
                DebugFormat.dxgi(PlatformInfo.OS)?.let { builder.fact(DebugGroups.SYSTEM_SPECS, "DXGI", it) }
                builder.line(DebugGroups.SYSTEM_SPECS, context.system.gpuType)
                builder.line(DebugGroups.SYSTEM_SPECS, "OpenGL ${context.system.version.lineSequence().first()}")
            }

            DebugEntries.LOOKING_AT_BLOCK_STATE, DebugEntries.LOOKING_AT_BLOCK_TAGS -> {
                val target = raycast(physics ?: return).first ?: return
                if (entry == DebugEntries.LOOKING_AT_BLOCK_TAGS) {
                    tags(MinecraftTagTypes.BLOCK, target.state.block).forEach { builder.line(DebugGroups.LOOKING_AT_BLOCK, it) }
                    return
                }
                builder.fact(DebugGroups.LOOKING_AT_BLOCK, "Coordinates", target.blockPosition.coordinates())
                builder.fact(DebugGroups.LOOKING_AT_BLOCK, "Type", target.state.block.identifier.toString())
                blockProperties(builder, target.state)
            }

            DebugEntries.LOOKING_AT_FLUID_STATE, DebugEntries.LOOKING_AT_FLUID_TAGS -> {
                val hit = raycast(physics ?: return).second ?: return
                val fluid = hit.state.stateFlags?.fluid ?: FluidContent.EMPTY
                if (entry == DebugEntries.LOOKING_AT_FLUID_STATE) return DebugFluid.state(builder, hit.blockPosition, fluid)
                val tags = session.tags[MinecraftTagTypes.FLUID] ?: return
                val item = session.registries.fluid[DebugFluid.id(fluid)] ?: return
                DebugFluid.tags(builder, tags.identifiers.filter { tags.isIn(it, item) }.sortedBy { it.toString() })
            }

            DebugEntries.LOOKING_AT_ENTITY, DebugEntries.LOOKING_AT_ENTITY_TAGS -> {
                val target = (session.camera.target.target as? EntityTarget)?.entity ?: return
                if (entry == DebugEntries.LOOKING_AT_ENTITY_TAGS) {
                    tags(MinecraftTagTypes.ENTITY_TYPE, target.type).forEach { builder.line(DebugGroups.LOOKING_AT_ENTITY, it) }
                    return
                }
                val at = target.physics.position
                builder.fact(DebugGroups.LOOKING_AT_ENTITY, "Coordinates", DebugFormat.format("%.2f, %.2f, %.2f", at.x, at.y, at.z))
                builder.fact(DebugGroups.LOOKING_AT_ENTITY, "Type", target.type.identifier.toString())
            }

            DebugEntries.CHUNK_RENDER_STATS -> {
                val renderer = context.renderer[ChunkRenderer] ?: return
                val smartCulling = RenderConstants.CPU_OCCLUSION_CULLING && context.environment.profiles.rendering.performance.smartCulling
                chunkRenderStats(builder, renderer.meshes.meshes.maxOf { it.size }, renderer.loaded.sections, smartCulling, world.view.viewDistance, renderer.sections.queue.size, renderer.sections.freeWorkers)
            }

            DebugEntries.CHUNK_SECTION_STATUS -> {
                val renderer = context.renderer[ChunkRenderer] ?: return
                val center = block?.chunkPosition ?: return
                builder.custom(DebugGroups.CHUNK_RENDERING, ChunkSectionStatusRenderer(renderer, center, world.view.viewDistance))
            }

            DebugEntries.CHUNK_SOURCE_STATS -> {
                builder.fact(DebugGroups.PERFORMANCE_IMPACTORS, "Client Chunks", clientChunks(world.chunks))
                builder.fact(DebugGroups.PERFORMANCE_IMPACTORS, "Client Entities", clientEntities(world.entities.snapshot().map { it.physics.positionInfo.position }, world.chunks.tickingCount))
            }

            DebugEntries.ENTITY_RENDER_STATS -> {
                val renderer = context.renderer[EntitiesRenderer] ?: return
                builder.fact(DebugGroups.MISCELLANEOUS, "Entities", "${renderer.rendered} / ${world.entities.size}")
                builder.fact(DebugGroups.MISCELLANEOUS, "Simulation Distance", world.view.simulationDistance.toString())
            }

            DebugEntries.PARTICLE_RENDER_STATS -> builder.fact(DebugGroups.PERFORMANCE_IMPACTORS, "Particles", (context.renderer[ParticleRenderer]?.size ?: return).toString())

            DebugEntries.PLAYER_POSITION -> {
                val position = physics?.position ?: return
                block ?: return
                builder.fact(DebugGroups.POSITION, "XYZ", DebugFormat.position(position.x, position.y, position.z))
                builder.fact(DebugGroups.POSITION, "Block", DebugFormat.block(block.x, block.y, block.z))
                builder.fact(DebugGroups.POSITION, "Chunk", DebugFormat.chunk(block.x, block.y, block.z))
                builder.fact(DebugGroups.POSITION, "Facing", DebugFormat.facing(physics.rotation.yaw, physics.rotation.pitch))
                world.name?.let { builder.fact(DebugGroups.POSITION, "Dimension", it.toString()) }
            }

            DebugEntries.PLAYER_SECTION_POSITION -> block?.let { builder.fact(DebugGroups.POSITION, "Section-Relative", DebugFormat.sectionRelative(it.x, it.y, it.z)) }
            DebugEntries.PLAYER_SPEED -> entity?.knownMovement?.let { builder.fact(DebugGroups.POSITION, "Speed", DebugFormat.speed(it.x, it.y, it.z)) }
            DebugEntries.LIGHT_LEVELS -> {
                val light = world.getLight(block ?: return)
                builder.fact(DebugGroups.MISCELLANEOUS, "Light", DebugFormat.light(light.sky, light.block))
            }
            DebugEntries.LIGHTMAP_TEXTURE -> builder.custom(DebugGroups.LIGHT, LightmapPreview(context.light.map.buffer))

            DebugEntries.HEIGHTMAP -> {
                val heightmaps = positionInfo?.chunk?.heightmaps ?: return
                val block = positionInfo.position
                heightmaps.updateOverlay()
                val index = ((block.z and 15) shl 4) or (block.x and 15)
                val minY = world.dimension.minY
                for ((type, name) in HEIGHTMAPS.withIndex()) {
                    val client = heightmaps[type]?.takeIf { type in CLIENT_HEIGHTMAPS }?.get(index)
                    builder.fact(DebugGroups.HEIGHTMAP, name, client?.let { DebugFormat.heightmap(it + minY, null) } ?: "")
                }
            }

            DebugEntries.BIOME -> {
                val info = positionInfo ?: return
                if (info.position.y !in world.dimension.minY..world.dimension.maxY) return
                builder.fact(DebugGroups.POSITION, "Biome", info.biome?.identifier?.toString() ?: return)
            }

            DebugEntries.DAY_COUNT -> builder.fact(DebugGroups.MISCELLANEOUS, "Day", DebugFormat.day(DebugFormat.dayTimeline(session.registries.let { registries -> registries.timelines.takeIf { TIMELINE in registries.syncedData } }), session.clocks).toString())
            DebugEntries.SOUND_MOOD -> {
                val audio = context.rendering.audioPlayer ?: return
                val backend = audio.backend
                builder.fact(DebugGroups.MISCELLANEOUS, "Sounds", "${backend.staticCount}/${backend.staticCapacity} static + ${backend.streamingCount}/${backend.streamingCapacity} streaming")
                builder.fact(DebugGroups.MISCELLANEOUS, "Mood", DebugFormat.mood(session.player.sounds.moodiness))
            }

            DebugEntries.SOUND_CACHE -> {
                val audio = context.rendering.audioPlayer ?: return
                val (count, bytes) = audio.cacheStats()
                builder.fact(DebugGroups.MISCELLANEOUS, "Sound Cache", DebugFormat.soundCache(count, bytes))
            }

            DebugEntries.GPU_UTILIZATION -> {
                val util = context.gpuUtilization.value
                val text = TextComponent(DebugFormat.gpuUtilization(util)).let { if (util > 100.0) it.color(FALSE) else it }
                builder.fact(DebugGroups.MISCELLANEOUS, "GPU Utilization", text)
            }

            DebugEntries.POST_EFFECTS -> DebugFormat.postEffects(context.framebuffer.post.effects?.applied?.map { it.id } ?: return)?.let { builder.fact(DebugGroups.MISCELLANEOUS, "Post Effects", it) }
            DebugEntries.SIMPLE_PERFORMANCE_IMPACTORS -> {
                val rendering = context.environment.profiles.rendering
                builder.fact(DebugGroups.PERFORMANCE_IMPACTORS, "OIT", if (hud.oit) "On" else "Off")
                builder.fact(DebugGroups.PERFORMANCE_IMPACTORS, "Clouds", if (!rendering.sky.clouds.enabled) "Off" else if (rendering.sky.clouds.flat) "Fast" else "Fancy")
                builder.fact(DebugGroups.PERFORMANCE_IMPACTORS, "Biome Blend", (if (rendering.biome.blending.enabled) rendering.biome.blending.radius else 0).toString())
                builder.fact(DebugGroups.PERFORMANCE_IMPACTORS, "Filtering", DebugFormat.filtering(rendering.textures.filtering, rendering.textures.anisotropy))
                builder.fact(DebugGroups.PERFORMANCE_IMPACTORS, "Multi-draw", "Off")
            }

            DebugEntries.ENVIRONMENT_ATTRIBUTE -> {
                if (entity == null) return
                environmentAttribute(builder, world.environment.trace(debug.selectedEnvironmentAttribute ?: return), singleplayer)
            }
        }
    }

    private fun raycast(physics: EntityPhysics<*>): Pair<BlockTarget?, BlockTarget?> {
        val (block, fluid) = session.camera.target.raycastBlock(physics.entity)
        return Pair(block?.takeIf { it.distance <= RAYCAST }, fluid?.takeIf { it.distance <= RAYCAST })
    }

    private fun tags(type: ResourceLocation, value: RegistryItem): List<String> {
        val tags = session.tags[type] ?: return emptyList()
        return tags.identifiers.filter { tags.isIn(it, value) }.sortedBy { it.toString() }.map { "#$it" }
    }

    private fun BlockPosition.coordinates() = "$x, $y, $z"

    private class LightmapPreview(private val buffer: org.libreblock.gui.rendering.light.LightmapBuffer) : DebugCustomRenderer {
        override val height get() = 64
        override fun width(width: Int) = 64

        override fun render(canvas: HudCanvas, x: Int, y: Int) {
            for (sky in 0 until 16) for (block in 0 until 16) {
                val color = buffer[sky, block]
                canvas.fill(x + block * 4, y + (15 - sky) * 4, x + block * 4 + 4, y + (15 - sky) * 4 + 4, (0xFF shl 24) or color.rgb)
            }
        }
    }

    private class ChunkSectionStatusRenderer(
        private val renderer: ChunkRenderer,
        private val center: ChunkPosition,
        private val radius: Int,
    ) : DebugCustomRenderer {
        private val side = DebugFormat.chunkSectionGridSide(radius)
        override val height get() = side
        override fun width(width: Int) = side

        override fun render(canvas: HudCanvas, x: Int, y: Int) {
            val chunks = renderer.world.chunks
            val visible = visibleColumns(renderer.sections.visible)
            for (dz in -radius..radius) {
                for (dx in -radius..radius) {
                    val pos = ChunkPosition(center.x + dx, center.z + dz)
                    val cx = x + (dx + radius) * 5
                    val cy = y + (dz + radius) * 5
                    val color = chunkSectionCellColor(chunks[pos], renderer.loaded.hasColumn(pos), renderer.sections.queue.hasColumn(pos))
                    if (pos in visible) {
                        canvas.fill(cx - 1, cy - 1, cx + 4, cy + 4, HudCanvas.WHITE)
                    }
                    canvas.fill(cx, cy, cx + 3, cy + 3, color)
                }
            }
        }
    }

    override fun forceSilentApply() {
        _size = guiRenderer.scaledSize
        cacheUpToDate = false
    }

    override fun tick() {
        allocation.sample()
        val notDrawn = !context.gameLoaded || (guiRenderer.hudHidden && guiRenderer.gui.elementOrder.isEmpty())
        if (notDrawn) {
            previousLeft = emptyList()
            previousRight = emptyList()
        }
        cacheUpToDate = false
    }

    companion object : HUDBuilder<LayoutedGUIElement<DebugHUDElement>> {
        override val identifier = libreblock("debug_hud")
        val MODIFIER = libreblock("debug_modifier")
        private const val SWATCH_WIDTH = 8
        private const val SWATCH_GAP = 3
        private val HELP_BINDINGS = listOf(BindingsManager.DEBUG_CHART_PROFILER, BindingsManager.DEBUG_CHART_FPS, BindingsManager.DEBUG_CHART_NETWORK, BindingsManager.DEBUG_LIGHTMAP, BindingsManager.DEBUG_ENVIRONMENT_ATTRIBUTES, BindingsManager.DEBUG_OPTIONS)
        private const val RAYCAST = 20.0
        private val TIMELINE = minecraft("timeline")

        /** Collects the attribute identifier, evaluation layers, final value and its color swatch. */
        fun environmentAttribute(builder: DebugGroupBuilder, trace: EnvironmentTrace<*>, singleplayer: Boolean) {
            val group = DebugGroups.ENVIRONMENT_ATTRIBUTE
            val attribute = trace.attribute
            builder.fact(group, "Attribute", DebugFormat.truncateCodePoints(attribute.identifier.toString()))
            for (layer in trace.layers) {
                builder.fact(group, DebugFormat.truncateCodePoints(layer.name), DebugFormat.truncateCodePoints(DebugFormat.environmentLayer(attribute, layer)))
            }
            builder.fact(group, "Result", DebugFormat.truncateCodePoints(DebugFormat.environmentValue(attribute, trace.result)), DebugFormat.environmentSwatch(attribute, trace.result))
            if (!singleplayer && !attribute.syncable) builder.line(group, DebugFormat.truncateCodePoints("Warning: not server-synced in multiplayer"))
        }

        fun gameVersion(session: PlaySession) = DebugFormat.gameVersion(RunConfiguration.APPLICATION_NAME, session.version.name, session.clientBrand)

        fun chunkRenderStats(builder: DebugGroupBuilder, rendered: Int, total: Int, smartCulling: Boolean, viewDistance: Int, queued: Int, buffers: Int) {
            builder.fact(DebugGroups.CHUNK_RENDERING, "Chunk Sections", "$rendered / $total")
            if (!smartCulling) builder.fact(DebugGroups.CHUNK_RENDERING, "Culling", "off")
            builder.fact(DebugGroups.CHUNK_RENDERING, "View Distance", viewDistance.toString())
            builder.fact(DebugGroups.CHUNK_RENDERING, "Queued", queued.toString())
            builder.fact(DebugGroups.CHUNK_RENDERING, "Avail Buffers", buffers.toString())
        }

        fun visibleColumns(sections: List<SectionPosition>) = sections.mapTo(HashSet()) { it.chunkPosition }

        fun chunkSectionCellColor(chunk: Chunk?, compiled: Boolean, queued: Boolean): Int {
            return DebugFormat.chunkSectionCellColor(compiled, queued, chunk == null || isEmpty(chunk), chunk?.light?.enabled ?: true)
        }

        fun isEmpty(chunk: Chunk) = chunk.sections.sections.all { it == null || it.blocks.isEmpty }

        /** ui/debug-overlay 12: the storage slots holding a chunk and the slot count (other/gaps-11 statements 18 to 20). */
        fun clientChunks(chunks: ChunkManager) = "${chunks.held} loaded (${chunks.capacity} max)"

        fun clientEntities(positions: List<BlockPosition>, ticking: Int) = "${positions.size} in ${positions.distinctBy { it.sectionPosition }.size} sections ($ticking ticking chunks)"

        fun blockProperties(builder: DebugGroupBuilder, state: BlockState) {
            for ((name, value) in BlockStateDataCodec.properties(state)) {
                val text = TextComponent(value)
                when (value) {
                    "true" -> text.color(TRUE)
                    "false" -> text.color(FALSE)
                }
                builder.fact(DebugGroups.LOOKING_AT_BLOCK, name, text)
            }
        }

        private val TRUE = RGBColor(0x00FF00)
        private val FALSE = RGBColor(0xFF0000)
        private val HEIGHTMAPS = listOf("(WG) Surface", "Surface", "(WG) Ocean Floor", "Ocean Floor", "Motion", "Motion (w/o Leaves)")
        private val CLIENT_HEIGHTMAPS = setOf(1, 4, 5)

        /** Pose scale and virtual viewport of Behavior 2.3, or null when the overlay uses the standard GUI size. */
        fun viewport(framebufferWidth: Int, framebufferHeight: Int, option: Int, standard: Int, forcedUnicode: Boolean = false): Triple<Float, Int, Int>? {
            val scale = HudSpec.debugScale(framebufferWidth, framebufferHeight, option, standard, forcedUnicode).takeIf { it > 0 } ?: return null
            return Triple(scale.toFloat() / standard, framebufferWidth / scale, framebufferHeight / scale)
        }

        fun canvas(guiRenderer: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?): HudCanvas {
            val profile = guiRenderer.environment.profiles.gui
            val framebuffer = guiRenderer.context.window.size
            val (scale, width, height) = viewport(framebuffer.x, framebuffer.y, guiRenderer.environment.profiles.gui.hud.debugScale, guiRenderer.guiScale, guiRenderer.environment.profiles.gui.forceUnicodeFont) ?: return HudCanvas(guiRenderer, offset, consumer, options)
            return HudCanvas(guiRenderer, offset, consumer, options, scale, width, height)
        }

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<DebugHUDElement> {
            return LayoutedGUIElement(DebugHUDElement(guiRenderer))
        }
    }
}
