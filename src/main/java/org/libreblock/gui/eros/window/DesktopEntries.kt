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

package org.libreblock.gui.eros.window

import java.io.File

/** The desktop entries of a Linux system: the default program for a type of file is one, which may have outlived its program. */
class DesktopEntries(private val variables: Map<String, String>) {
    private val folders: List<File>
        get() {
            val own = variables["XDG_DATA_HOME"].takeIf { !it.isNullOrEmpty() } ?: "${variables["HOME"].orEmpty()}/.local/share"
            val shared = variables["XDG_DATA_DIRS"].takeIf { !it.isNullOrEmpty() } ?: "/usr/local/share:/usr/share"
            return (listOf(own) + shared.split(':')).filter { it.startsWith('/') }.map { File(it, "applications") }
        }

    fun program(name: String): File? {
        if (name.startsWith('/')) return File(name).takeIf { it.isFile && it.canExecute() }
        return variables["PATH"].orEmpty().split(File.pathSeparator).filter { it.isNotEmpty() }.map { File(it, name) }.find { it.isFile && it.canExecute() }
    }

    /** `kde-files.desktop` may also be `kde/files.desktop` */
    private fun find(id: String): File? {
        for (folder in folders) {
            var name = id
            while (true) {
                File(folder, name).takeIf { it.isFile }?.let { return it }
                if ('-' !in name) break
                name = name.replaceFirst('-', '/')
            }
        }
        return null
    }

    /** Whether the program of the entry [id] is still there. */
    fun works(id: String): Boolean {
        val values = HashMap<String, String>()
        var group = ""
        for (line in find(id)?.readLines() ?: return false) {
            if (line.startsWith('[')) group = line.trim()
            if (group == "[Desktop Entry]" && '=' in line) values[line.substringBefore('=').trim()] = line.substringAfter('=').trim()
        }
        val command = values["TryExec"] ?: values["Exec"] ?: return values["DBusActivatable"] == "true"
        return program(if (command.startsWith('"')) command.drop(1).substringBefore('"') else command.substringBefore(' ')) != null
    }
}
