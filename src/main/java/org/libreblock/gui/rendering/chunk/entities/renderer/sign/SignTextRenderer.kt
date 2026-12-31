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
package org.libreblock.gui.rendering.chunk.entities.renderer.sign

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.collections.primitive.floats.HeapFloatList
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.EmptyComponent
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.renderer.MeshBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshBuilder
import org.libreblock.gui.rendering.font.WorldCharConsumer
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.ObjectCodePointRenderer
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextOffset
import org.libreblock.gui.rendering.font.renderer.element.TextRenderInfo
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.shader.pack.PackFrame
import org.libreblock.gui.rendering.shader.pack.text.PackTextCorners
import org.libreblock.gui.rendering.shader.pack.text.PackTextQuads
import org.libreblock.gui.rendering.sky.SkyRenderer
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.util.mesh.Mesh
import kotlin.math.ceil

private data class SignTextPlacement(val hanging: Boolean, val wall: Boolean, val angle: Float, val back: Boolean)

private class SignTextMeshKey(
    private val lines: List<ChatComponent>,
    private val dye: DyeColors,
    private val glowing: Boolean,
    private val outline: Boolean,
    private val outlineVisible: Boolean,
    private val light: Int,
    private val alignment: HorizontalAlignments,
    private val placement: SignTextPlacement,
    private val fontRevision: Int,
    private val pack: Boolean,
    private val gaps: Int,
) {
    private val hash: Int = run {
        var h = lines.hashCode()
        h = 31 * h + dye.ordinal
        h = 31 * h + glowing.hashCode()
        h = 31 * h + outline.hashCode()
        h = 31 * h + outlineVisible.hashCode()
        h = 31 * h + light
        h = 31 * h + alignment.hashCode()
        h = 31 * h + placement.hashCode()
        h = 31 * h + fontRevision
        h = 31 * h + pack.hashCode()
        h = 31 * h + gaps
        h
    }

    override fun hashCode() = hash

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SignTextMeshKey) return false
        return gaps == other.gaps && outline == other.outline && outlineVisible == other.outlineVisible && light == other.light &&
            fontRevision == other.fontRevision && pack == other.pack && dye == other.dye && glowing == other.glowing &&
            alignment == other.alignment && placement == other.placement && lines == other.lines
    }
}

/** Shared sign text meshes; each renderer holds a lease and the last release disposes the GPU buffer. */
class SignTextMeshCache {
    internal class Entry(val key: Any, val mesh: SignTextRenderer.LineMesh) {
        internal var refs = 1
        internal var alive = true
    }

    class Lease internal constructor(private val cache: SignTextMeshCache, private val entry: Entry) {
        val mesh get() = entry.mesh
        private var closed = false

        fun close() {
            if (closed) return
            closed = true
            cache.release(entry)
        }
    }

    private val entries = HashMap<Any, Entry>()
    private var disposed = false

    fun acquire(key: Any, build: () -> SignTextRenderer.LineMesh?): Lease? {
        check(!disposed) { "Sign text mesh cache is disposed" }
        val existing = entries[key]
        if (existing != null) {
            existing.refs++
            return Lease(this, existing)
        }
        val mesh = build() ?: return null
        mesh.load()
        val entry = Entry(key, mesh)
        entries[key] = entry
        return Lease(this, entry)
    }

    private fun release(entry: Entry) {
        if (!entry.alive) return
        if (--entry.refs <= 0) {
            entry.alive = false
            entries.remove(entry.key)
            entry.mesh.dispose()
        }
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        for (entry in entries.values) {
            entry.alive = false
            entry.mesh.dispose()
        }
        entries.clear()
    }

    val size: Int get() = entries.size
}

/** Front and back text of signs and hanging signs. */
class SignTextRenderer(entity: SignBlockEntity, context: RenderContext) : MeshBlockEntityRenderer<SignBlockEntity>(entity, context) {
    private val path = entity.state.block.identifier.path
    private val hanging = "hanging" in path
    private val wall = "wall" in path
    private class SignSide(val lines: List<ChatComponent>, val dye: DyeColors, val glowing: Boolean) {
        val present: Int
        private val obfuscated: Int
        private val objects: List<Pair<Int, ObjectComponent.ObjectSprite>>?

        init {
            var present = 0
            var obfuscated = 0
            var objects: MutableList<Pair<Int, ObjectComponent.ObjectSprite>>? = null
            for ((number, line) in lines.withIndex()) {
                if (line === EmptyComponent) continue
                val bit = 1 shl number
                present = present or bit
                for (piece in TextLayout.pieces(line)) {
                    if (FormattingCodes.OBFUSCATED in piece.formatting) obfuscated = obfuscated or bit
                    if (piece is ObjectComponent) {
                        val sprites = objects ?: ArrayList<Pair<Int, ObjectComponent.ObjectSprite>>().also { objects = it }
                        sprites += bit to piece.sprite
                    }
                }
            }
            this.present = present
            this.obfuscated = obfuscated
            this.objects = objects
        }

        val needsOutlineTest get() = present != 0 && glowing && dye != DyeColors.BLACK

        fun changing(font: FontManager): Int {
            val objects = objects ?: return obfuscated
            var mask = obfuscated
            for ((bit, sprite) in objects) {
                if (mask and bit == 0 && (font.getObject(sprite) as? ObjectCodePointRenderer)?.pending == true) mask = mask or bit
            }
            return mask
        }
    }

    private class StillKeys(val changing: Int, val outline: SignTextMeshKey?, val fill: SignTextMeshKey?)

    private class SideMeshes {
        val outline = MeshSlot()
        val fill = MeshSlot()
        var keys: StillKeys? = null

        fun clear() {
            outline.clear()
            fill.clear()
            keys = null
        }
    }

    internal class LineSpan(val line: Int, val first: Int, val count: Int, val pack: PackTextQuads?)

    /** One GPU buffer, with separate draw ranges where another mesh draws intervening lines. */
    class LineMesh internal constructor(buffer: VertexBuffer, spans: List<LineSpan>, light: Int) : Mesh(buffer) {
        internal val draws = spans.map { LineDraw(this, it, light) }
    }

    internal class LineDraw(val mesh: LineMesh, val span: LineSpan, val light: Int) {
        fun draw() = mesh.buffer.draw(span.first, span.count)
    }

    private var frontSide: SignSide? = null
    private var backSide: SignSide? = null
    private val frontMeshes = SideMeshes()
    private val backMeshes = SideMeshes()
    private val outlines = ArrayList<LineDraw>(2)
    private val texts = ArrayList<LineDraw>(2)
    private var transient: ArrayList<LineMesh>? = null
    private var signatureFront: SignSide? = null
    private var signatureBack: SignSide? = null
    private var signatureOutline = false
    private var signatureLight: Byte = 0
    private var signatureState: Any? = null
    private var signatureFont = -1
    private var signatureAlignment: Any? = null
    private var signaturePack = false
    private var frontPlacement = SignTextPlacement(false, false, 0.0f, false)
    private var backPlacement = SignTextPlacement(false, false, 0.0f, true)

    override fun draw(system: BlockEntityRenderSystem) {
        val filtering = context.requireSession().account.textFiltering
        val front = side(entity.front, filtering, frontSide)
        val back = side(entity.back, filtering, backSide)
        frontSide = front
        backSide = back
        val alignment = alignment
        val state = entity.state
        val fontRevision = context.fontRevision
        val pack = context.packText != null
        val outline = (front.needsOutlineTest || back.needsOutlineTest) && outlineVisible(system)
        if (front !== signatureFront || back !== signatureBack || outline != signatureOutline || light.raw != signatureLight ||
            state !== signatureState || fontRevision != signatureFont || alignment != signatureAlignment || pack != signaturePack) {
            signatureFront = front
            signatureBack = back
            signatureOutline = outline
            signatureLight = light.raw
            signatureState = state
            signatureFont = fontRevision
            signatureAlignment = alignment
            signaturePack = pack
            val angle = angle()
            frontPlacement = SignTextPlacement(hanging, wall, angle, false)
            backPlacement = SignTextPlacement(hanging, wall, angle, true)
            frontMeshes.keys = null
            backMeshes.keys = null
        }
        try {
            val cache = system.signText
            collect(front, frontMeshes, frontPlacement, outline, alignment, fontRevision, pack, cache)
            collect(back, backMeshes, backPlacement, outline, alignment, fontRevision, pack, cache)
            if (texts.isEmpty()) return
            context.renderer[SkyRenderer]?.prepareSolidText()
            val origin = system.camera(entity.position)
            try {
                if (outlines.isNotEmpty()) {
                    context.system.set(OUTLINE)
                    draw(outlines, system, origin)
                }
                context.system.set(TEXT)
                draw(texts, system, origin)
            } finally {
                context.system.reset()
            }
        } finally {
            outlines.clear()
            texts.clear()
            transient?.let { meshes ->
                for (mesh in meshes) mesh.dispose()
                meshes.clear()
            }
        }
    }

    private fun collect(side: SignSide, meshes: SideMeshes, placement: SignTextPlacement, outlineVisible: Boolean, alignment: HorizontalAlignments, fontRevision: Int, pack: Boolean, cache: SignTextMeshCache) {
        if (side.present == 0) return meshes.clear()
        val changing = side.changing(context.font)
        val still = side.present xor changing
        val hasOutline = side.glowing && (side.dye == DyeColors.BLACK || outlineVisible)
        val keys = meshes.keys?.takeIf { it.changing == changing } ?: run {
            val lines = if (changing == 0) side.lines else List(LINES) { if (still and (1 shl it) != 0) side.lines[it] else EmptyComponent }
            val light = if (side.glowing) LightLevel.MAX.index else light.index
            fun key(outline: Boolean) = SignTextMeshKey(lines, side.dye, side.glowing, outline, outlineVisible, light, alignment, placement, fontRevision, pack, changing)
            StillKeys(changing, if (still != 0 && hasOutline) key(true) else null, if (still != 0) key(false) else null).also { meshes.keys = it }
        }
        val stillOutline = meshes.outline.mesh(cache, keys.outline) { buildSide(side, placement, true, outlineVisible, alignment, still, changing) }
        val stillFill = meshes.fill.mesh(cache, keys.fill) { buildSide(side, placement, false, outlineVisible, alignment, still, changing) }
        val movingOutline = if (changing != 0 && hasOutline) moving(buildSide(side, placement, true, outlineVisible, alignment, changing, still)) else null
        val movingFill = if (changing != 0) moving(buildSide(side, placement, false, outlineVisible, alignment, changing, still)) else null
        append(outlines, stillOutline, movingOutline)
        append(texts, stillFill, movingFill)
    }

    private fun moving(mesh: LineMesh?): LineMesh? {
        if (mesh == null) return null
        val meshes = transient ?: ArrayList<LineMesh>(4).also { transient = it }
        meshes += mesh
        mesh.load()
        return mesh
    }

    /** Keep the source line order even if glyphs on different lines overlap. */
    private fun append(draws: MutableList<LineDraw>, still: LineMesh?, moving: LineMesh?) {
        if (moving == null) {
            if (still != null) for (draw in still.draws) draws += draw
            return
        }
        if (still == null) {
            for (draw in moving.draws) draws += draw
            return
        }
        var index = 0
        for (draw in moving.draws) {
            while (index < still.draws.size && still.draws[index].span.line < draw.span.line) draws += still.draws[index++]
            draws += draw
        }
        while (index < still.draws.size) draws += still.draws[index++]
    }

    /** Keeps one lease, or remembers that the current text drew no quads. */
    private class MeshSlot {
        private var cache: SignTextMeshCache? = null
        private var key: SignTextMeshKey? = null
        private var lease: SignTextMeshCache.Lease? = null

        /** Inline: only a new mesh needs the object for [build]. */
        inline fun mesh(cache: SignTextMeshCache, key: SignTextMeshKey?, crossinline build: () -> LineMesh?): LineMesh? {
            if (this.cache === cache && this.key == key) return lease?.mesh
            clear()
            if (key == null) return null
            lease = cache.acquire(key) { build() }
            this.key = key
            this.cache = cache
            return lease?.mesh
        }

        fun clear() {
            lease?.close()
            lease = null
            cache = null
            key = null
        }
    }

    override fun unload() {
        frontMeshes.clear()
        backMeshes.clear()
        super.unload()
    }

    private fun outlineVisible(system: BlockEntityRenderSystem): Boolean {
        val camera = context.requireSession().camera.entity.renderInfo.position
        val dx = camera.x - (entity.position.x + 0.5)
        val dy = camera.y - (entity.position.y + 0.5)
        val dz = camera.z - (entity.position.z + 0.5)
        return BlockEntityRenderLogic.signOutlineVisible(dx * dx + dy * dy + dz * dz) || system.scoping
    }

    /** Builds only the selected lines. Gaps are lines drawn from the other mesh. */
    private fun buildSide(side: SignSide, placement: SignTextPlacement, outline: Boolean, outlineVisible: Boolean, alignment: HorizontalAlignments, selected: Int, gaps: Int): LineMesh? {
        val colors = BlockEntityRenderLogic.signText(side.dye, side.glowing, outlineVisible)
        val color = if (outline) colors.outline ?: return null else colors.color
        val light = if (colors.fullBright) LightLevel.MAX.index else this.light.index
        val transform = transform(placement)
        val estimate = 16 * selected.countOneBits()
        val builder = ChunkMeshBuilder(context, estimate)
        val pack = if (context.packText == null) null else HeapFloatList(estimate * 4 * PackTextQuads.FLOATS)
        val tint = argb(color)
        val starts = ArrayList<Triple<Int, Int, Int>>(2)
        var open = false
        for (number in 0 until LINES) {
            val bit = 1 shl number
            if (gaps and bit != 0) open = false
            if (selected and bit == 0) continue
            val line = side.lines[number]
            val info = TextRenderInfo(Vec2f.MAX)
            ChatComponentRenderer.render(TextOffset(), context.font, PROPERTIES, info, null, null, line)
            val lineWidth = ceil(info.size.x).toInt()
            if (lineWidth <= 0) continue
            val x = BlockEntityRenderLogic.signLineX(lineWidth, alignment, maxWidth).toFloat()
            val y = BlockEntityRenderLogic.signLineY(number, hanging)
            val matrix = matrix(transform, x, y)
            val consumer = WorldCharConsumer(builder, matrix, light, pack)
            val first = builder._index?.size ?: 0
            val firstQuad = (pack?.size ?: 0) / (4 * PackTextQuads.FLOATS)
            if (outline) {
                for (offset in OUTLINE_OFFSETS) {
                    line(consumer, PROPERTIES.copy(forcedColor = tint, outline = offset), line)
                }
            } else {
                line(consumer, PROPERTIES.copy(fallbackColor = tint), line)
            }
            if (!open && first < (builder._index?.size ?: 0)) {
                starts += Triple(number, first, firstQuad)
                open = true
            }
        }
        if (starts.isEmpty()) {
            builder.drop()
            return null
        }
        val quads = pack?.let { PackTextQuads.Builder(context, PackTextCorners.CLOCKWISE_GLYPH, PackTextCorners.CLOCKWISE_RECTANGLE).build(it.toArray()) }
        val spans = starts.mapIndexed { index, (line, first, firstQuad) ->
            val next = starts.getOrNull(index + 1)
            val end = next?.second ?: builder.index.size
            val part = if (quads == null || starts.size == 1) quads else {
                val endQuad = next?.third ?: quads.data.size / (4 * PackTextQuads.FLOATS)
                val runs = quads.runs.mapNotNull { run ->
                    val from = maxOf(firstQuad, run.first)
                    val until = minOf(endQuad, run.first + run.quads)
                    if (until > from) PackTextQuads.Run(run.page, from, until - from) else null
                }
                PackTextQuads(quads.data, runs)
            }
            LineSpan(line, first, end - first, part)
        }
        return LineMesh(builder.bake().buffer, spans, PackFrame.light(LightLevel(light.toByte())))
    }

    private fun draw(lines: List<LineDraw>, system: BlockEntityRenderSystem, origin: Vec3f) {
        val text = context.packText ?: return drawNative(lines, system, origin)
        val matrix = MMat4f().apply { translateAssign(origin) }.unsafe
        for ((light, group) in lines.groupBy { it.light }) {
            val quads = group.mapNotNull { it.span.pack }
            if (quads.size != group.size || !text.draw(quads, null, matrix, light, false)) drawNative(group, system, origin)
        }
    }

    private fun drawNative(lines: List<LineDraw>, system: BlockEntityRenderSystem, origin: Vec3f) {
        system.text.use()
        system.text.origin = origin
        for (line in lines) line.draw()
    }

    private val maxWidth get() = if (hanging) 60 else 90
    private val alignment get() = context.environment.profiles.block.rendering.entities.sign.fontAlignment

    private val firstPiece = { line: ChatComponent -> firstPiece(line, maxWidth, context.font) ?: EmptyComponent }

    private fun side(text: SignBlockEntity.SignTextProperties, filtering: Boolean, cached: SignSide?): SignSide {
        val lines = text.drawn(filtering, firstPiece)
        if (cached != null && cached.lines === lines && cached.dye == text.dye && cached.glowing == text.glowing) return cached
        return SignSide(lines, text.dye, text.glowing)
    }

    private fun angle(): Float {
        val state = entity.state
        val rotation = state.getOrNull(BlockProperties.ROTATION)
        return if (rotation == null || wall) BlockEntityRenderLogic.chestFacingY(state.getFacing()) else 22.5f * rotation
    }

    /** The sign's local transform; the camera-relative block translation is the per-draw origin uniform. */
    private fun transform(placement: SignTextPlacement): Mat4f = MMat4f().apply {
        val angle = rad(-placement.angle)
        if (placement.hanging) {
            translateAssign(Vec3f(0.5f, 0.9375f, 0.5f))
            rotateYAssign(angle)
            translateAssign(Vec3f(0.0f, -0.3125f, 0.0f))
            if (placement.back) rotateYAssign(rad(180.0f))
            translateAssign(Vec3f(0.0f, -0.32f, 0.073f))
            scaleAssign(Vec3f(0.0140625f, -0.0140625f, 0.0140625f))
        } else {
            translateAssign(Vec3f(0.5f, 0.5f, 0.5f))
            rotateYAssign(angle)
            if (placement.wall) translateAssign(Vec3f(0.0f, -0.3125f, -0.4375f))
            if (placement.back) rotateYAssign(rad(180.0f))
            translateAssign(Vec3f(0.0f, 0.33333334f, 0.046666667f))
            scaleAssign(Vec3f(0.010416667f, -0.010416667f, 0.010416667f))
        }
    }.unsafe

    private fun matrix(transform: Mat4f, x: Float, y: Float) = MMat4f(transform).apply {
        translateAssign(Vec3f(x, y, 0.0f))
        scaleAssign(Vec3f(ChatComponentRenderer.TEXT_BLOCK_RESOLUTION.toFloat(), -ChatComponentRenderer.TEXT_BLOCK_RESOLUTION.toFloat(), 1.0f))
        translateAssign(Vec3f(0.0f, 0.0f, -1.0f))
    }.unsafe

    private fun line(consumer: WorldCharConsumer, properties: TextRenderProperties, text: ChatComponent) {
        ChatComponentRenderer.render3d(context, properties, Vec2f.MAX, consumer, text, null)
    }

    companion object {
        /** The outline pass of glowing text, then the polygon offset text pass: translucent blend with back faces culled. */
        val OUTLINE = RenderSettings(blending = true, sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)
        val TEXT = OUTLINE.copy(polygonOffset = true, polygonOffsetFactor = 1.0f, polygonOffsetUnit = 10.0f)

        /** The glyphs start at the line's Y and fit the 9 and 10 pixel line heights. */
        val PROPERTIES = TextRenderProperties(charSpacing = CharSpacing.VERTICAL, shadow = false, allowNewLine = false)
        private const val LINES = SignBlockEntity.LINES
        private val OUTLINE_OFFSETS = listOf(Vec2f(-1, -1), Vec2f(-1, 0), Vec2f(-1, 1), Vec2f(0, -1), Vec2f(0, 1), Vec2f(1, -1), Vec2f(1, 0), Vec2f(1, 1))

        /** The drawn part of a sign line: the first piece of the line split at the sign's maximum [width], null when it splits to nothing */
        fun firstPiece(line: ChatComponent, width: Int, fonts: FontManager): ChatComponent? = TextLayout.split(line, width.toFloat(), fonts).firstOrNull()?.text

        private fun rad(degrees: Float) = Math.toRadians(degrees.toDouble()).toFloat()
        private fun argb(argb: Int) = RGBAColor((argb ushr 16) and 0xFF, (argb ushr 8) and 0xFF, argb and 0xFF, (argb ushr 24) and 0xFF)
    }
}
