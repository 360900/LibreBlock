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

package org.libreblock.gui.rendering.profiling

import de.bixilon.kutil.profiler.stack.StackedSegment
import org.libreblock.client.crash.CrashReport
import java.util.Locale

/** A profiler path with its summed duration in ns and call count. */
class ProfileNode(val name: String) {
    var duration = 0L
    var count = 0L
    val children: MutableMap<String, ProfileNode> = LinkedHashMap()

    fun child(name: String) = children.getOrPut(name) { ProfileNode(name) }

    fun add(segment: StackedSegment) {
        duration += segment.duration.inWholeNanoseconds
        count++
        for (child in segment.children) child(child.name).add(child)
    }

    companion object {
        const val ROOT = "root"

        fun of(segment: StackedSegment) = ProfileNode(ROOT).apply { add(segment) }
    }
}

/** The profile dump of spec other/gaps-9 statements 37 to 39; [counters] maps a counter name to its values by path from `root`. */
class ProfileDump(
    private val root: ProfileNode,
    private val frames: Int,
    private val nanos: Long,
    private val version: String,
    private val counters: Map<String, Map<List<String>, Long>> = emptyMap(),
) {
    private class Row(val name: String, val first: Double, val second: Double, val count: Long, val node: ProfileNode?)

    private fun prefix(depth: Int) = String.format(Locale.ROOT, "[%02d] ", depth) + "|   ".repeat(depth)

    private fun rows(node: ProfileNode): List<Row> {
        val children = node.children.values.sumOf { it.duration }
        val base = maxOf(children, node.duration)
        val global = maxOf(root.duration, base)
        val rows = node.children.values.mapTo(ArrayList()) { Row(it.name, it.duration * 100.0 / base, it.duration * 100.0 / global, it.count, it) }
        if (base.toFloat() > children.toFloat()) {
            val rest = (base.toFloat() - children.toFloat()).toDouble()
            rows += Row(UNSPECIFIED, rest * 100.0 / base, rest * 100.0 / global, node.count, null)
        }
        return rows.sortedWith(compareByDescending<Row> { it.first }.thenByDescending { it.name })
    }

    private fun tree(builder: StringBuilder, node: ProfileNode, path: List<String>, depth: Int) {
        val prefix = prefix(depth)
        for ((name, values) in counters) values[path]?.let { builder.append(prefix).append('#').append(name).append(' ').append(it).append('/').append(it / frames).append('\n') }
        val rows = rows(node)
        if (rows.size < 2) return
        for (row in rows) {
            builder.append(prefix).append(row.name).append('(').append(row.count).append('/').append(String.format(Locale.ROOT, "%.0f", row.count.toFloat() / frames.toFloat()))
            builder.append(") - ").append(String.format(Locale.ROOT, "%.2f", row.first)).append("%/").append(String.format(Locale.ROOT, "%.2f", row.second)).append("%\n")
            if (row.node != null) tree(builder, row.node, path + row.name, depth + 1)
        }
    }

    private fun counter(builder: StringBuilder, values: Map<List<String>, Long>, path: List<String>, depth: Int) {
        val self = values[path] ?: 0L
        val total = values.entries.filter { it.key.size >= path.size && it.key.subList(0, path.size) == path }.sumOf { it.value }
        builder.append(prefix(depth)).append(path.last()).append(" total:").append(self).append('/').append(total).append(" average: ").append(self / frames).append('/').append(total / frames).append('\n')
        val children = values.keys.filter { it.size > path.size && it.subList(0, path.size) == path }.map { it.subList(0, path.size + 1) }.distinct()
        val totals = children.associateWith { child -> values.entries.filter { it.key.size >= child.size && it.key.subList(0, child.size) == child }.sumOf { it.value } }
        for (child in children.sortedByDescending { totals[it] }) counter(builder, values, child, depth + 1)
    }

    fun text(comment: String = CrashReport.comment(System.nanoTime(), COMMENTS)): String {
        val builder = StringBuilder()
        builder.append("---- ").append(CrashReport.PRODUCT).append(" Profiler Results ----\n")
        builder.append("// ").append(comment).append("\n\n")
        builder.append("Version: ").append(version).append('\n')
        builder.append("Time span: ").append(nanos / 1_000_000).append(" ms\n")
        builder.append("Tick span: ").append(frames).append(" ticks\n")
        builder.append("// This is approximately ").append(String.format(Locale.ROOT, "%.2f", frames.toFloat() / (nanos / 1.0E9).toFloat())).append(" ticks per second. It should be 20 ticks per second\n\n")
        builder.append("--- BEGIN PROFILE DUMP ---\n\n")
        tree(builder, root, listOf(ProfileNode.ROOT), 0)
        builder.append("--- END PROFILE DUMP ---\n\n")
        if (counters.isNotEmpty()) {
            builder.append("--- BEGIN COUNTER DUMP ---\n\n")
            for (name in counters.keys.sorted()) {
                builder.append("-- Counter: ").append(name).append(" --\n")
                counter(builder, counters[name]!!, listOf(ProfileNode.ROOT), 0)
                builder.append("\n\n")
            }
            builder.append("--- END COUNTER DUMP ---\n\n")
        }
        return builder.toString()
    }

    companion object {
        const val UNSPECIFIED = "unspecified"

        /** Project comments for profile dumps (statement 37.1). */
        val COMMENTS = listOf(
            "Every frame counts.",
            "Measured twice, rendered once.",
            "Where did the milliseconds go?",
            "The pie chart, but in words.",
            "Slow is smooth, smooth is fast.",
            "Ten seconds of honesty.",
            "Hot paths ahead.",
            "This is fine. Probably.",
            "Faster than a speeding minecart.",
            "A snapshot of a busy little loop.",
            "Counting cycles so you don't have to.",
            "Now with fewer lag spikes.",
            "The frame budget, itemised.",
            "Look for the tall bars.",
            "Optimisation starts here.",
        )
    }
}
