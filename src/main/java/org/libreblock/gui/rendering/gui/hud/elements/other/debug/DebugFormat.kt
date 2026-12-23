/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.hud.elements.other.debug

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.os.OSTypes
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.Mob
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.environment.AttributeKind
import org.libreblock.data.world.environment.AttributeModifier
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.data.world.environment.EnvironmentAttribute
import org.libreblock.data.world.environment.EnvironmentLayer
import org.libreblock.data.world.environment.Timeline
import org.libreblock.data.world.environment.Timelines
import org.libreblock.data.world.time.ClockManager
import org.libreblock.input.controls.DebugActions
import org.libreblock.util.nbt.Snbt
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Text of the debug entries of spec ui/debug-overlay, Behavior 4 and Constants and formulas. */
object DebugFormat {
    private const val MIB = 1048576L
    private const val TAG_ARRAY_LIMIT = 128
    private const val TAG_DEPTH_LIMIT = 64
    private val BARE_TAG_KEY = Regex("[A-Za-z0-9._+-]+")
    private val DIRECTIONS = arrayOf("south" to "Towards positive Z", "west" to "Towards negative X", "north" to "Towards negative Z", "east" to "Towards positive X")

    fun format(format: String, vararg values: Any?) = String.format(Locale.ROOT, format, *values)

    fun position(x: Double, y: Double, z: Double) = format("%.3f / %.5f / %.3f", x, y, z)

    fun block(x: Int, y: Int, z: Int) = "$x $y $z"

    fun chunk(x: Int, y: Int, z: Int): String {
        val chunkX = x shr 4
        val chunkZ = z shr 4
        return "$chunkX ${y shr 4} $chunkZ [${chunkX and 31} ${chunkZ and 31} in r.${chunkX shr 5}.${chunkZ shr 5}.mca]"
    }

    fun sectionRelative(x: Int, y: Int, z: Int) = format("%02d %02d %02d", x and 15, y and 15, z and 15)

    fun wrap(angle: Float): Float {
        val wrapped = angle % 360.0f
        return when {
            wrapped >= 180.0f -> wrapped - 360.0f
            wrapped < -180.0f -> wrapped + 360.0f
            else -> wrapped
        }
    }

    fun facing(yaw: Float, pitch: Float): String {
        val (direction, axis) = DIRECTIONS[floor(yaw / 90.0 + 0.5).toInt() and 3]
        return "$direction ($axis) (${format("%.1f", wrap(yaw))} / ${format("%.1f", wrap(pitch))})"
    }

    fun speed(x: Double, y: Double, z: Double) = format("%.3f blocks/tick", kotlin.math.sqrt(x * x + y * y + z * z))

    fun memoryUsed(used: Long, max: Long) = format("%2d%% %03d/%03dMiB", used * 100 / max, used / MIB, max / MIB)

    fun memoryAllocated(total: Long, max: Long) = format("%2d%% %03dMiB", total * 100 / max, total / MIB)

    fun allocationRate(bytesPerSecond: Long) = format("%03dMiB/s", bytesPerSecond / MIB)

    fun detailedMemory(init: Long, used: Long, committed: Long, max: Long) = format("i=%03dMiB u=%03dMiB c=%03dMiB m=%03dMiB", init / MIB, used / MIB, committed / MIB, max / MIB)

    fun soundCache(count: Int, bytes: Long) = "$count buffers, ${ceil(bytes / 1048576.0).toLong()} MiB"

    fun light(sky: Int, block: Int) = "${maxOf(sky, block)} ($sky sky, $block block)"

    /** [tickTime] is the average tick work in ms, null without current tick samples. */
    fun integratedServer(tickTime: Float?, target: Float, frozen: Boolean, stepping: Boolean) = "Integrated @ ${tickTime?.let { format("%.1f", it) } ?: "-"}/${format("%.1f", target)} ms" + runStatus(frozen, stepping)

    fun server(brand: String, frozen: Boolean, stepping: Boolean) = "\"$brand\"" + runStatus(frozen, stepping)

    private fun runStatus(frozen: Boolean, stepping: Boolean) = when {
        frozen && stepping -> " (frozen - stepping)"
        frozen -> " (frozen)"
        else -> ""
    }

    /** The display line (framebuffer pixels and graphics vendor) and the window line (screen coordinates and pixel density). */
    fun displaySizes(framebuffer: Vec2i, window: Vec2i, density: Float, vendor: String) = Pair("${framebuffer.x}x${framebuffer.y} ($vendor)", "${window.x}x${window.y} (${format("%.2f", density)}x pixel density)")

    /** Whether the window presents through DXGI, null on systems without it. */
    fun dxgi(os: OSTypes) = if (os == OSTypes.WINDOWS) "Off" else null

    fun packets(sent: Float, received: Float) = format("%.0f tx, %.0f rx", sent, received)

    /** Exponential moving average of Constants and formulas, updated every 20 ticks. */
    fun average(count: Int, previous: Float) = 0.25f * count + 0.75f * previous

    /** [application] is the application name followed by its version, [launched] the game version the session runs. */
    fun gameVersion(application: String, launched: String, brand: String) = "$application ($launched/$brand)"

    fun fps(fps: Int, limit: Int, presentMode: String, refresh: Int) = "$fps fps T: ${if (limit == 260) "inf" else limit}$presentMode @${refresh}Hz"

    fun gpuUtilization(utilization: Double) = if (utilization > 100.0) "100%" else "${utilization.roundToInt()}%"

    fun heightmap(client: Int, server: Int?) = if (server != null && server != client) "$client (client), $server (server)" else "$client"

    /** Effective regional difficulty and special multiplier ([difficulty] is the difficulty id, 0 for peaceful). */
    fun localDifficulty(difficulty: Int, time: Long, inhabited: Long, moon: Float): Pair<Float, Float> {
        if (difficulty == 0) return Pair(0.0f, 0.0f)
        val global = ((time - 72000.0f) / 1440000.0f).coerceIn(0.0f, 1.0f) * 0.25f
        var local = (inhabited / 3600000.0f).coerceIn(0.0f, 1.0f) * (if (difficulty == 3) 1.0f else 0.75f) + (moon * 0.25f).coerceIn(0.0f, global)
        if (difficulty == 1) local *= 0.5f
        val effective = difficulty * (0.75f + global + local)
        val special = when {
            effective < 2.0f -> 0.0f
            effective > 4.0f -> 1.0f
            else -> (effective - 2.0f) / 2.0f
        }
        return Pair(effective, special)
    }

    fun localDifficulty(values: Pair<Float, Float>) = format("%.2f // %.2f", values.first, values.second)

    fun copyLocation(dimension: String, x: Double, y: Double, z: Double, yaw: Float, pitch: Float) = DebugActions.copyLocation(dimension, x, y, z, yaw, pitch)

    /** Float colour channel to 8 bit (Behavior 8). */
    fun channel(value: Float) = floor(value * 255.0f).toInt()

    /** Arrow tip wing length of Behavior 8. */
    fun arrowTip(length: Float) = (length * 0.1f).coerceIn(0.1f, 1.0f)

    /** The day timeline of the [synced] timeline registry, or the shipped one when no timeline registry was synced. */
    fun dayTimeline(synced: Map<ResourceLocation, Timeline>?) = if (synced == null) Timelines.DAY else synced[Timelines.DAY.identifier]

    /** Elapsed periods of the day [timeline] on its clock, 0 without a period. */
    fun day(timeline: Timeline?, clocks: ClockManager): Int {
        val period = timeline?.period ?: return 0
        return (clocks[timeline.clock].total / period).toInt()
    }

    fun postEffects(ids: List<Any>) = ids.takeIf { it.isNotEmpty() }?.joinToString(", ")

    fun mood(moodiness: Float) = format("%.2f%%", moodiness * 100.0f)

    fun filtering(mode: String, maxAnisotropy: Int = 1) = if (maxAnisotropy > 1) "$mode ${maxAnisotropy}x" else mode

    fun filtering(mode: TextureFiltering, anisotropy: Int) = when (mode) {
        TextureFiltering.NONE -> filtering("None")
        TextureFiltering.RGSS -> filtering("RGSS")
        TextureFiltering.ANISOTROPIC -> filtering("Anisotropic", 1 shl anisotropy)
    }

    /** Truncates [text] at [limit] Unicode code points, appending `...` when exceeded (Behavior 4.32). */
    fun truncateCodePoints(text: String, limit: Int = 100): String {
        val count = text.codePointCount(0, text.length)
        if (count <= limit) return text
        val end = text.offsetByCodePoints(0, limit)
        return text.substring(0, end) + "..."
    }

    fun environmentColor(color: EnvColor, alpha: Boolean = false): String =
        if (alpha) format("#%08X", color.argb().toLong() and 0xFFFFFFFFL) else format("#%06X", color.rgb() and 0xFFFFFF)

    fun environmentValue(attribute: EnvironmentAttribute<*>, value: Any?): String = when (value) {
        is EnvColor -> environmentColor(value, (attribute.kind as? AttributeKind.ColorKind)?.alpha == true)
        is Float -> if (value == value.toLong().toFloat()) value.toLong().toString() else value.toString()
        null -> "null"
        else -> value.toString()
    }

    fun environmentModifier(attribute: EnvironmentAttribute<*>, modifier: AttributeModifier): String {
        fun arg(value: Any?) = environmentValue(attribute, value)
        return when (modifier) {
            is AttributeModifier.Override -> "override ${arg(modifier.value)}"
            is AttributeModifier.Multiply -> "multiply ${arg(modifier.argument)}"
            is AttributeModifier.Add -> "add ${arg(modifier.argument)}"
            is AttributeModifier.Subtract -> "subtract ${arg(modifier.argument)}"
            is AttributeModifier.Maximum -> "maximum ${modifier.argument}"
            is AttributeModifier.Minimum -> "minimum ${modifier.argument}"
            is AttributeModifier.BlendToGray -> "blend_to_gray ${modifier.brightness} / ${modifier.factor}"
            is AttributeModifier.AlphaBlend -> "alpha_blend ${arg(modifier.source)}"
            is AttributeModifier.FloatAlphaBlend -> "alpha_blend ${modifier.argument} / ${modifier.alpha}"
            is AttributeModifier.Or -> "or ${modifier.argument}"
            is AttributeModifier.And -> "and ${modifier.argument}"
            is AttributeModifier.Nand -> "nand ${modifier.argument}"
            is AttributeModifier.Nor -> "nor ${modifier.argument}"
            is AttributeModifier.Xor -> "xor ${modifier.argument}"
            is AttributeModifier.Xnor -> "xnor ${modifier.argument}"
            is AttributeModifier.Append -> "append ${modifier.argument}"
        }
    }

    /** Formats a layer's contributing modifiers and result. */
    fun environmentLayer(attribute: EnvironmentAttribute<*>, layer: EnvironmentLayer): String {
        val value = environmentValue(attribute, layer.value)
        val description = when {
            layer.sources != null -> layer.sources.joinToString(" + ") { (modifier, weight) -> "${environmentModifier(attribute, modifier)} * ${format("%.3f", weight)}" }
            layer.modifier != null -> environmentModifier(attribute, layer.modifier)
            else -> layer.detail ?: ""
        }
        return if (description.isEmpty()) value else "$description -> $value"
    }

    /** Inline swatch ARGB for an RGB/ARGB attribute value, null for other kinds. */
    fun environmentSwatch(attribute: EnvironmentAttribute<*>, value: Any?): Int? {
        val kind = attribute.kind as? AttributeKind.ColorKind ?: return null
        val color = value as? EnvColor ?: return null
        return if (kind.alpha) color.argb() else (0xFF shl 24) or color.rgb()
    }

    /** Side length in pixels of the `minecraft:chunk_section_status` grid (Behavior 4.15). */
    fun chunkSectionGridSide(radius: Int) = (2 * radius + 1) * 5 - 2

    /** Cell fill ARGB for `minecraft:chunk_section_status` (Behavior 4.15). */
    fun chunkSectionCellColor(compiled: Boolean, queued: Boolean, missingOrEmpty: Boolean, lightingEnabled: Boolean): Int = when {
        compiled -> 0xFF00FF00.toInt()
        queued -> 0xFFFFFF00.toInt()
        missingOrEmpty -> 0xFFFF0000.toInt()
        !lightingEnabled -> 0xFFFFCCCC.toInt()
        else -> 0xFF000000.toInt()
    }

    /** Formats `/setblock` for F3+I (Behavior 6.5). */
    fun setblockCommand(x: Int, y: Int, z: Int, id: String, properties: Map<String, String> = emptyMap(), nbt: String? = null): String {
        val props = if (properties.isEmpty()) "" else properties.entries.joinToString(",", "[", "]") { "${it.key}=${it.value}" }
        val tag = nbt?.takeIf { it.isNotEmpty() } ?: ""
        return "/setblock $x $y $z $id$props$tag"
    }

    /** The client block entity data F3+I copies without a server query, left out without [permission]. */
    fun clientBlockNbt(entity: BlockEntity?, permission: Boolean): String? = entity?.takeIf { permission }?.toNbt()?.let { tagText(it) }

    /** The tag text F3+I appends: SNBT keeping the NBT types (1b, 2s, 3L, 1.5f); a flag becomes a byte and an absent value is left out. */
    fun tagText(nbt: Map<*, *>): String = Snbt.write(snbtValue(nbt))

    /** The tag text F3+I appends to an entity: spaced, in the map's own order, long arrays and deep values cut. */
    fun entityTagText(nbt: Map<*, *>): String = StringBuilder().also { entityTag(it, snbtValue(nbt)!!, 0) }.toString()

    private fun entityTag(out: StringBuilder, value: Any, depth: Int) {
        fun <T> array(type: Char, values: List<T>, suffix: String) {
            out.append('[').append(type).append(';')
            values.take(TAG_ARRAY_LIMIT).forEachIndexed { index, element ->
                out.append(' ').append(element).append(suffix)
                if (index < values.lastIndex) out.append(',')
            }
            if (values.size > TAG_ARRAY_LIMIT) out.append("<...>")
            out.append(']')
        }

        fun <T> container(open: Char, close: Char, values: Collection<T>, write: (T) -> Unit) {
            out.append(open)
            if (depth >= TAG_DEPTH_LIMIT && values.isNotEmpty()) {
                out.append("<...>")
            } else values.forEachIndexed { index, element ->
                if (index > 0) out.append(", ")
                write(element)
            }
            out.append(close)
        }
        when (value) {
            is Map<*, *> -> container('{', '}', value.entries) { (key, child) ->
                val name = key.toString()
                if (BARE_TAG_KEY.matches(name)) out.append(name) else Snbt.writeString(out, name)
                out.append(": ")
                entityTag(out, child!!, depth + 1)
            }
            is Collection<*> -> container('[', ']', value) { entityTag(out, it!!, depth + 1) }
            is ByteArray -> array('B', value.asList(), "b")
            is IntArray -> array('I', value.asList(), "")
            is LongArray -> array('L', value.asList(), "L")
            is Byte -> out.append(value).append('b')
            is Short -> out.append(value).append('s')
            is Long -> out.append(value).append('L')
            is Float -> out.append(value).append('f')
            is Double -> out.append(value).append('d')
            is Number -> out.append(value)
            else -> Snbt.writeString(out, value.toString())
        }
    }

    /** The client's own copy of an entity: the keys whose values it knows. */
    fun clientEntityNbt(entity: Entity): Map<String, Any?> = linkedMapOf<String, Any?>().apply {
        entity.customName?.let { this["CustomName"] = it.toNbt() }
        if (entity.data.getBoolean(Entity.CUSTOM_NAME_VISIBLE_DATA, false)) this["CustomNameVisible"] = true
        if (entity.isSilent) this["Silent"] = true
        if (!entity.hasGravity) this["NoGravity"] = true
        if (entity is LivingEntity) this["Health"] = entity.health.toFloat()
        if (entity is Mob && !entity.hasAi) this["NoAI"] = true
        if (entity is ItemFrame) this["Fixed"] = false
    }

    private fun snbtValue(value: Any?): Any? = when (value) {
        null -> null
        is Boolean -> if (value) 1.toByte() else 0.toByte()
        is Map<*, *> -> LinkedHashMap<String, Any>().apply { for ((key, child) in value) snbtValue(child)?.let { put(key.toString(), it) } }
        is Collection<*> -> value.mapNotNull { snbtValue(it) }
        is Number, is CharSequence, is ByteArray, is IntArray, is LongArray -> value
        else -> value.toString()
    }

    /** Formats `/summon` for F3+I (Behavior 6.5). */
    fun summonCommand(id: String, x: Double, y: Double, z: Double, nbt: String? = null): String {
        val base = format("/summon %s %.2f %.2f %.2f", id, x, y, z)
        return if (nbt.isNullOrEmpty()) base else "$base $nbt"
    }

    /** Removes `UUID` and `Pos` tags from copied entity NBT (Behavior 6.5). */
    fun stripEntityNbt(nbt: Map<String, Any?>): Map<String, Any?> = nbt.filterKeys { it != "UUID" && it != "Pos" }

    /** Rolling 3-frame GPU utilization tracker. */
    class GpuUtilization {
        private val samples = LongArray(3)
        private var cursor = 0
        private var cpuNanos = 0L
        var value = 0.0
            private set

        fun startFrame(active: Boolean) {
            if (!active) value = 0.0
        }

        fun sample(gpuNanos: Long) {
            samples[cursor] = gpuNanos
            cursor = (cursor + 1) % samples.size
        }

        fun endFrame(renderCpuNanos: Long, ranQuery: Boolean) {
            if (ranQuery) cpuNanos = renderCpuNanos
            val mean = samples.sum() / samples.size
            value = mean * 100.0 / cpuNanos
        }

        fun reset() {
            samples.fill(0L)
            cursor = 0
            cpuNanos = 0L
            value = 0.0
        }
    }

    fun hsvToArgb(hue: Float, saturation: Float, value: Float): Int {
        val h = ((hue % 1.0f) + 1.0f) % 1.0f * 6.0f
        val sector = h.toInt()
        val f = h - sector
        val p = value * (1.0f - saturation)
        val q = value * (1.0f - f * saturation)
        val t = value * (1.0f - (1.0f - f) * saturation)
        val (r, g, b) = when (sector % 6) {
            0 -> Triple(value, t, p)
            1 -> Triple(q, value, p)
            2 -> Triple(p, value, t)
            3 -> Triple(p, q, value)
            4 -> Triple(t, p, value)
            else -> Triple(value, p, q)
        }
        return (0xFF shl 24) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
    }
}
