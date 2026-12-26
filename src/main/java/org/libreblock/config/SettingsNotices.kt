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

package org.libreblock.config

import java.nio.file.AccessDeniedException
import java.nio.file.FileSystemException
import java.nio.file.Path

/** Problems with settings files that the player should see; they wait until a screen can show them. */
object SettingsNotices {
    /** The texts `<key>.title` and `<key>.message`, whose placeholder is [detail]. */
    data class Notice(val key: String, val detail: String)

    private val waiting = ArrayList<Notice>()
    private val known = HashSet<Notice>()
    private var show: ((Notice) -> Unit)? = null

    /** The files whose last save failed, with their place and what the player was told. */
    private val unsaved = HashMap<Path, Pair<Path?, Notice>>()

    operator fun plusAssign(notice: Notice) {
        val show = synchronized(this) {
            if (!known.add(notice) && notice.key != NOT_SAVED && notice.key != DENIED) return // a list read again finds the same file
            show ?: run { if (notice !in waiting) waiting += notice; return }
        }
        show(notice)
    }

    /** [file] was saved, or not because of [error]: that is told once until it works again, also when other files of the same [place] have the same problem. */
    fun saved(file: Path, error: Throwable?, place: Path? = file.parent) {
        val notice = error?.let(::notSaved)
        synchronized(this) {
            if (notice == null) {
                unsaved.remove(file)
                return
            }
            val told = (place to notice) in unsaved.values
            unsaved[file] = place to notice
            if (told) return
        }
        this += notice!!
    }

    /** Hands waiting and later notices to [show]; null lets later ones wait again. */
    fun attach(show: ((Notice) -> Unit)?) {
        val notices = synchronized(this) {
            this.show = show
            if (show == null) return
            waiting.toList().also { waiting.clear() }
        }
        notices.forEach(show ?: return)
    }

    const val BROKEN = "settings.broken"
    const val NEWER = "settings.newer"
    const val OLDER = "settings.older"
    const val DROPPED = "settings.dropped"
    const val PARTIAL = "settings.partial"
    const val UNREADABLE = "settings.unreadable"
    const val UNMOVED = "settings.unmoved"
    const val REPLACED = "settings.replaced"
    const val PACK = "settings.pack"
    const val NOT_SAVED = "settings.not_saved"
    const val DENIED = "settings.denied"

    /** A save failed with [error]: a missing permission has its own text, of anything else the text of the system follows the translated one. */
    fun notSaved(error: Throwable): Notice {
        if (error is AccessDeniedException) return Notice(DENIED, fileName(error.file))
        return Notice(NOT_SAVED, (if (error is FileSystemException) error.reason else error.message) ?: error.javaClass.simpleName)
    }

    /** The name of the file, not of the temporary one written first. */
    private fun fileName(path: String?) = path?.let { KeptFiles.target(Path.of(it)).fileName?.toString() } ?: ""
}
