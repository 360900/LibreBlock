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
import de.bixilon.kutil.collections.CollectionUtil.synchronizedListOf
import de.bixilon.kutil.concurrent.Reference
import de.bixilon.kutil.math.simple.DoubleMath.rounded10
import de.bixilon.kutil.math.simple.FloatMath.rounded10
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.string.StringUtil.truncate
import de.bixilon.kutil.unit.Bytes.Companion.bytes
import de.bixilon.kutil.unit.UnitFormatter.format
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.elements.spacer.LineSpacerElement
import org.libreblock.gui.rendering.gui.elements.text.AutoTextElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.particle.ParticleRenderer
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil.blockPosition
import org.libreblock.properties.LibreBlockProperties
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.tick.Ticks.Companion.ticks
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.Initializable
import org.libreblock.util.KUtil.format
import org.libreblock.util.SystemInformation
import kotlin.math.ceil

class DebugHUDElement(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement, Initializable {
    private val session = context.requireSession()
    private var left = DebugColumn()
    private var right = DebugColumn()
    private var previous: List<HudSpec.DebugSide?> = emptyList()
    private var textProperties: TextRenderProperties? = null
    private var helpText: List<String> = emptyList()
    private var helpLines: List<Element> = emptyList()
    override val layoutOffset: Vec2f = Vec2f.EMPTY

    override fun postInit() {
        left = initLeft()
        right = initRight()
        context.input.bindings.register(TOGGLE, KeyBinding(KeyActions.RELEASE to setOf(KeyCodes.KEY_F3))) {
            val pressed = context.input.getLastPressed(KeyCodes.KEY_F3) ?: return@register
            if (KeyCodes.entries.any { it != KeyCodes.KEY_F3 && context.input.getLastPressed(it)?.let { time -> time > pressed } == true }) return@register
            guiRenderer.hud?.get(DebugHUDElement)?.let { it.enabled = !it.enabled }
        }
    }

    private inner class DebugColumn {
        val sections: MutableList<MutableList<Element>> = mutableListOf(mutableListOf())
        var world: DebugWorldInfo? = null

        operator fun plusAssign(element: Element) {
            when (element) {
                is LineSpacerElement -> sections += mutableListOf<Element>()
                is DebugWorldInfo -> world = element.also { sections.last() += it }
                else -> sections.last() += element.apply { parent = this@DebugHUDElement }
            }
        }

        fun groups() = sections.map { section -> section.flatMap { if (it is DebugWorldInfo) it.lines.toList() else listOf(it) } }.filter { it.isNotEmpty() }

        fun tick() = sections.forEach { section -> section.forEach { it.tick() } }
    }

    private fun initLeft(): DebugColumn {
        val layout = DebugColumn()
        layout += TextElement(guiRenderer, TextComponent(RunConfiguration.APPLICATION_NAME, ChatColors.RED))
        layout += AutoTextElement(guiRenderer) { "FPS §d${context.renderStats.smoothAvgFPS.rounded10}§r, t=§d${context.renderStats.avgDrawTime.avg.format().replace('µ', 'u')}" } // rendering of µ eventually broken
        context.renderer[ChunkRenderer]?.apply {
            layout += AutoTextElement(guiRenderer) { "C v=${visibility.meshes.sizeString}, l=${loaded.size.format()}, cq=${culledQueue.size.format()}, m=${meshingQueue.size.format()}, mqt=${meshingQueue.tasks.size.format()}/${meshingQueue.tasks.max.format()}, lq=${loadingQueue.size.format()}/${loadingQueue.max.format()}, w=${session.world.chunks.chunks.size.format()} u=§a+${loadingQueue.updates.format()}|§c-${unloadingQueue.updates.format()}" }
        }

        layout += context.renderer[EntitiesRenderer]?.let {
            AutoTextElement(guiRenderer) { BaseComponent("E v=", it.drawer.size, ", t=", it.renderers.size, ", w=", session.world.entities.size) }
        } ?: AutoTextElement(guiRenderer) { "E w=${session.world.entities.size.format()}" }

        context.renderer[ParticleRenderer]?.apply {
            layout += AutoTextElement(guiRenderer) { "P t=${size.format()}" }
        }

        val audioProfile = context.environment.profiles.audio

        layout += AutoTextElement(guiRenderer) {
            BaseComponent().apply {
                this += "S "
                if (context.environment.profiles.audio.skipLoading || !audioProfile.enabled) {
                    this += "§cdisabled"
                } else {
                    val audioPlayer = context.rendering.audioPlayer

                    val sources = audioPlayer?.sourcesCount ?: 0

                    this += sources - (audioPlayer?.availableSources ?: 0)
                    this += " / "
                    this += sources
                }
            }
        }

        layout += LineSpacerElement(guiRenderer)

        layout += TextElement(guiRenderer, BaseComponent("Account ", context.requireSession().account.username))
        layout += TextElement(guiRenderer, BaseComponent("Address ", session.connection.identifier))
        layout += TextElement(guiRenderer, BaseComponent("Network version ", session.version))
        layout += TextElement(guiRenderer, BaseComponent("Server brand ", session.serverInfo.brand)).apply { session.serverInfo::brand.observe(this@DebugHUDElement) { this.text = BaseComponent("Server brand ", it.truncate(50)) } }

        layout += LineSpacerElement(guiRenderer)


        session.camera.entity.physics.apply {
            // ToDo: Only update when the position changes
            layout += AutoTextElement(guiRenderer) { with(position) { "XYZ ${x.format()} / ${y.format()} / ${z.format()}" } }
            layout += AutoTextElement(guiRenderer) { with(positionInfo.position) { "Block ${x.format()} ${y.format()} ${z.format()}" } }
            layout += AutoTextElement(guiRenderer) { with(positionInfo) { "Chunk ${position.inSectionPosition.format()} in (${chunkPosition.x.format()} ${position.sectionHeight.format()} ${chunkPosition.z.format()})" } }
            layout += AutoTextElement(guiRenderer) {
                val text = BaseComponent("Facing ")

                Directions.byDirection(rotation.front).apply {
                    text += TextComponent(name.lowercase()).color(ChatColors.YELLOW)
                    text += " "
                    text += vector
                }

                rotation.apply {
                    text += " yaw=§d${yaw.rounded10}§r, pitch=§d${pitch.rounded10}"
                }

                text
            }
        }

        layout += LineSpacerElement(guiRenderer)

        val chunk = session.player.physics.positionInfo.chunk

        if (chunk == null) {
            layout += DebugWorldInfo(guiRenderer)
        }

        layout += LineSpacerElement(guiRenderer)

        layout += TextElement(guiRenderer, BaseComponent("Gamemode ", session.player.gamemode)).apply {
            session.player.additional::gamemode.observe(this) { text = BaseComponent("Gamemode ", it) }
        }

        layout += TextElement(guiRenderer, BaseComponent("Difficulty ", session.world.difficulty?.difficulty, ", locked=", session.world.difficulty?.locked)).apply {
            session.world::difficulty.observe(this) { text = BaseComponent("Difficulty ", it?.difficulty, ", locked=", it?.locked) }
        }

        layout += TextElement(guiRenderer, "Time TBA").apply {
            session.world::time.observe(this, instant = true) {
                text = BaseComponent(
                    "Time ", it.time, " (", it.phase, ")", ", cycling=", it.cycling, "\n",
                    "Date ", "day=", it.day, " (", it.moonPhase, ")"
                )
            }
        }
        layout += TextElement(guiRenderer, "Weather TBA").apply {
            session.world::weather.observe(this, instant = true) {
                text = BaseComponent("Weather r=", it.rain, ", t=", it.thunder)
            }
        }

        layout += AutoTextElement(guiRenderer) { "Fun effect: " + context.framebuffer.world.`fun`.effect?.identifier.format() }

        return layout
    }

    private fun initRight(): DebugColumn {
        val layout = DebugColumn()
        layout += TextElement(guiRenderer, "Java ${Runtime.version()} ${System.getProperty("sun.arch.data.model")}bit", properties = RIGHT)
        layout += TextElement(guiRenderer, "OS ${SystemInformation.OS_TEXT}", properties = RIGHT)

        layout += LineSpacerElement(guiRenderer)

        layout += AutoTextElement(guiRenderer, properties = RIGHT) { "Allocation rate ${AllocationRate.allocationRate}/s" }

        SystemInformation.RUNTIME.apply {
            layout += AutoTextElement(guiRenderer, properties = RIGHT) {
                val total = maxMemory().bytes
                val used = totalMemory().bytes - freeMemory().bytes
                "Memory ${(used.bytes * 100.0 / total.bytes).rounded10}% $used / $total"
            }
            layout += AutoTextElement(guiRenderer, properties = RIGHT) {
                val total = maxMemory().bytes
                val allocated = totalMemory().bytes
                "Allocated ${(allocated.bytes * 100.0 / total.bytes).rounded10}% $allocated / $total"
            }
        }

        layout += LineSpacerElement(guiRenderer)

        layout += TextElement(guiRenderer, "CPU ${SystemInformation.PROCESSOR_TEXT}", properties = RIGHT)
        layout += TextElement(guiRenderer, "Memory ${SystemInformation.SYSTEM_MEMORY}", properties = RIGHT)


        layout += LineSpacerElement(guiRenderer)

        layout += TextElement(guiRenderer, "Display <?>", properties = RIGHT).apply {
            context.window::size.observe(this, true) {
                text = "Display ${it.x.format()}x${it.y.format()}"
            }
        }

        context.system.apply {
            layout += TextElement(guiRenderer, "GPU $gpuType", properties = RIGHT)
            layout += TextElement(guiRenderer, "Version $version", properties = RIGHT)
        }

        LibreBlockProperties.git?.let {
            layout += LineSpacerElement(guiRenderer)

            LibreBlockPropertiesLoader.apply {
                layout += TextElement(guiRenderer, "Git ${it.commitShort}/${it.branch}", properties = RIGHT)
            }
        }

        layout += LineSpacerElement(guiRenderer)

        layout += TextElement(guiRenderer, "${context.events.size.format()}x listeners", properties = RIGHT)

        layout += LineSpacerElement(guiRenderer)

        layout += AutoTextElement(guiRenderer, 20.ticks, properties = RIGHT) { "Dynamic textures ${context.textures.dynamic.size.format()}/${context.textures.dynamic.capacity.format()}" }

        layout += LineSpacerElement(guiRenderer)

        context.requireSession().camera.target.apply {
            layout += AutoTextElement(guiRenderer, properties = RIGHT) {
                // ToDo: Tags
                target ?: "No target"
            }
        }
        return layout
    }

    private class DebugWorldInfo(guiRenderer: GUIRenderer) : Element(guiRenderer) {
        val lines: MutableList<Element> = synchronizedListOf()
        private val chunk = Reference<Chunk?>(null)
        private var lastChunk = Reference<Chunk?>(null)
        private val entity = guiRenderer.context.requireSession().player

        // TODO: Cleanup this class

        init {
            showWait()
        }

        private fun showWait() {
            lines.clear()
            lines += TextElement(guiRenderer, "Waiting for chunk...")
        }

        private fun updateInformation() {
            entity.physics.positionInfo.apply {
                this@DebugWorldInfo.chunk.value = chunk

                // TODO: also try getting chunk prototype
                if ((chunk == null && lastChunk.value == null) || (chunk != null && lastChunk.value != null)) {
                    // No update, elements will update themselves
                    return
                }
                if (chunk == null) {
                    lastChunk.value = null
                    showWait()
                    return
                }
                lines.clear()

                lines += AutoTextElement(guiRenderer) { BaseComponent("Sky properties ", entity.session.world.dimension.effects) }
                lines += AutoTextElement(guiRenderer) { BaseComponent("Biome ", entity.physics.positionInfo.biome) }
                lines += AutoTextElement(guiRenderer) { with(entity.session.world.getLight(entity.renderInfo.eyePosition.blockPosition)) { BaseComponent("Light block=", this.block, ", sky=", this.sky) } }
                lines += AutoTextElement(guiRenderer) { BaseComponent("Fully loaded: ", chunk.neighbours.complete) }

                lastChunk.value = chunk
            }
        }

        override fun tick() {
            // ToDo: Make event driven
            updateInformation()
            lines.toList().forEach { it.tick() }
        }

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) = Unit
        override fun forceSilentApply() = Unit
    }

    /** Groups and columns of spec ui/hud statements 74 to 77; each section of the existing content is an untitled group. */
    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val framebuffer = guiRenderer.scaledSize * guiRenderer.guiScale.toFloat()
        val debugScale = HudSpec.debugScale(framebuffer.x.toInt(), framebuffer.y.toInt(), context.environment.profiles.gui.hud.debugScale, guiRenderer.guiScale)
        val canvas = if (debugScale > 0) {
            HudCanvas(guiRenderer, offset, consumer, options, debugScale.toFloat() / guiRenderer.guiScale, (framebuffer.x / debugScale).toInt(), (framebuffer.y / debugScale).toInt())
        } else {
            HudCanvas(guiRenderer, offset, consumer, options)
        }
        val properties = textProperties?.takeIf { it.scale == canvas.scale } ?: TextRenderProperties(charSpacing = CharSpacing.VERTICAL, shadow = false, scale = canvas.scale, fallbackColor = HudCanvas.argb(HudSpec.DEBUG_LINE_COLOR)).also { textProperties = it }

        val groups = left.groups().map { Group(null, it, HudSpec.DebugSide.LEFT) } + right.groups().map { Group(null, it, HudSpec.DebugSide.RIGHT) } + help()
        for (group in groups) for (line in group.lines) if (line is TextElement && line.properties !== properties) {
            line.background = null
            line.properties = properties
        }
        val widths = groups.map { group -> HudSpec.debugGroupWidth(group.lines.map { (it.size.x / canvas.scale).toInt() }, group.title?.let { canvas.width(it) }, emptyList(), emptyList()) }
        val counts = groups.map { group -> group.lines.map { maxOf(1, ceil(it.size.y / canvas.scale / 9.0f).toInt()) } }
        val heights = groups.mapIndexed { index, group -> HudSpec.debugGroupHeight(counts[index].sum(), 0, group.title != null) }
        val sides = HudSpec.debugColumns(heights, groups.map { it.preference }, previous, canvas.height)
        previous = sides

        var leftTop = 2
        var rightTop = 2
        for ((index, group) in groups.withIndex()) {
            val side = sides[index] ?: continue
            val width = widths[index]
            val x = HudSpec.debugGroupX(side, canvas.width, width)
            val top = if (side == HudSpec.DebugSide.LEFT) leftTop else rightTop
            var y = top
            group.title?.let {
                canvas.fill(x - 1, y - 1, x + width + 1, y + 8, HudSpec.DEBUG_GROUP_TITLE)
                canvas.text(it, x + 3, y, HudCanvas.WHITE, false)
                y += 9
            }
            canvas.fill(x - 1, y - 1, x + width + 1, top + heights[index] + 1, HudSpec.DEBUG_GROUP_BODY)
            for ((line, count) in group.lines.zip(counts[index])) {
                canvas.element(line, x.toFloat(), y.toFloat())
                y += 9 * count
            }
            if (side == HudSpec.DebugSide.LEFT) leftTop += heights[index] + 9 else rightTop += heights[index] + 9
        }
    }

    private fun help(): List<Group> {
        val toggles = guiRenderer.hud?.get(DebugChartsElement)?.layout?.toggles ?: return emptyList()
        val text = HudSpec.debugHelpLines("F3", toggles, false, false, false)
        if (text != helpText) {
            helpText = text
            helpLines = text.map { TextElement(guiRenderer, it, background = null) }
        }
        return listOf(Group(HELP, helpLines, null))
    }

    private data class Group(val title: ChatComponent?, val lines: List<Element>, val preference: HudSpec.DebugSide?)

    override fun forceSilentApply() {
        _size = guiRenderer.scaledSize
        cacheUpToDate = false
    }

    override fun onChildChange(child: Element) {
        cacheUpToDate = false
    }

    override fun tick() {
        left.tick()
        right.tick()
        cacheUpToDate = false
    }

    companion object : HUDBuilder<LayoutedGUIElement<DebugHUDElement>> {
        override val identifier = libreblock("debug_hud")
        private val TOGGLE = libreblock("toggle_debug_hud")
        private val RIGHT = TextRenderProperties(HorizontalAlignments.RIGHT)
        private val HELP = TextComponent("Help")

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<DebugHUDElement> {
            return LayoutedGUIElement(DebugHUDElement(guiRenderer)).apply { enabled = false }
        }
    }
}
