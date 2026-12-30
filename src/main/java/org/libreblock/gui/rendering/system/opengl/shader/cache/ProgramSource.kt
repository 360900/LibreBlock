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

package org.libreblock.gui.rendering.system.opengl.shader.cache

import java.security.MessageDigest

/** The final code of each stage of a program, keyed by its hash: any change of a shader file, an include or a define is another key. Only [stored] ones are kept on disk. */
class ProgramSource(val stages: List<Stage>, val stored: Boolean = true) {
    val key: String by lazy { hash(stages.joinToString("\u0000") { "${it.type}\u0000${it.code}" }) }

    data class Stage(val type: Int, val code: String)

    override fun equals(other: Any?) = other is ProgramSource && other.stages == stages
    override fun hashCode() = stages.hashCode()

    companion object {
        fun hash(text: String): String = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
