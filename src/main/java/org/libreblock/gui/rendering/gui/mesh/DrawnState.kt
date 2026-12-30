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

package org.libreblock.gui.rendering.gui.mesh

import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.packets.s2c.play.scoreboard.format.FixedFormat
import org.libreblock.protocol.packets.s2c.play.scoreboard.format.NumberFormat

/**
 * What an element was last drawn from, so that it is only drawn again when something of it changed.
 * Between [begin] and [changed], the values are added in the same order in every frame; adding them allocates nothing.
 */
class DrawnState {
    private var values = LongArray(16)
    private var objects = arrayOfNulls<Any?>(16)
    private var value = 0
    private var reference = 0
    private var lastValues = -1
    private var lastReferences = -1
    private var different = false

    fun begin(): DrawnState {
        value = 0
        reference = 0
        different = false
        return this
    }

    fun add(value: Long) {
        val index = this.value++
        if (index == values.size) values = values.copyOf(index * 2)
        if (values[index] == value) return
        values[index] = value
        different = true
    }

    fun add(value: Int) = add(value.toLong())
    fun add(value: Boolean) = add(if (value) 1L else 0L)
    fun add(value: Float) = add(value.toRawBits().toLong())
    fun add(value: Double) = add(value.toRawBits())

    /** Another object is another drawing: for objects that do not change themselves. */
    fun add(value: Any?) {
        val index = next()
        if (objects[index] === value) return
        objects[index] = value
        different = true
    }

    /** As [add], but an equal object draws the same. */
    fun same(value: Any?) {
        val index = next()
        if (objects[index] == value) return
        objects[index] = value
        different = true
    }

    /** As [add], also following texts inside that change themselves: key names after a key was bound anew, translations. */
    fun text(text: ChatComponent?) {
        add(text)
        val parts = (text as? BaseComponent)?.parts ?: return
        add(parts)
        for (index in parts.indices) text(parts[index])
    }

    fun format(format: NumberFormat?) {
        add(format)
        text((format as? FixedFormat)?.text)
    }

    private fun next(): Int {
        val index = reference++
        if (index == objects.size) objects = objects.copyOf(index * 2)
        return index
    }

    /** Lets the objects go; the next drawing is another one. */
    fun clear() {
        objects.fill(null)
        lastValues = -1
        lastReferences = -1
    }

    /** Whether anything added since [begin] differs from the time before. */
    fun changed(): Boolean {
        if (value != lastValues || reference != lastReferences) different = true
        for (index in reference until lastReferences) objects[index] = null
        lastValues = value
        lastReferences = reference
        return different
    }
}
