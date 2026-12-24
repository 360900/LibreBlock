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

package org.libreblock.config.profile.manager

import org.libreblock.config.KeptFiles
import org.libreblock.config.SettingsNotices
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.nio.file.DirectoryIteratorException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/**
 * Moves `<namespace>/<profile>/<type>.json` to `<namespace>/<type>/<profile>.json`, for the profile types in [identifiers] only: the root may hold other folders of the client.
 *
 * A file whose folder and name are both types looks the same in both layouts. Those are all set aside in [OLD] before the first is placed, so that a move that was interrupted never turns one back.
 * The marker of the old layout waits in [OLD] until they are: an older client that starts in between finds none, and would move everything the wrong way with one.
 * After that a file in place is a new one, and [OLD] stays until nothing is left to move.
 */
class ProfileLayoutMigration(
    private val root: Path,
    identifiers: Collection<ResourceLocation>,
    private val pause: () -> Unit = { Thread.sleep(50L) },
    private val change: (from: Path, to: Path?) -> Unit = { from, to -> if (to == null) Files.delete(from) else Files.move(from, to) },
) {
    private val types = identifiers.groupBy({ it.namespace }, { it.path }).mapValues { (_, types) -> types.toSet() }
    private val old = root.resolve(OLD)
    private val marker = old.resolve(MARKER)

    /** The marker could not be brought to [old]: nothing may move. */
    private var blocked = false

    /** Something is left for the next start. */
    private var unfinished = false

    /** Another program may hold a file for a moment; the start waits for all of them together no longer than this many pauses. */
    private var pauses = 20

    /** Files that must be neither loaded nor written: those that could not be moved but look like the new layout, and the free ones of [places]. */
    private val open = LinkedHashSet<Path>()

    /** Where [unmoved] files belong. */
    private val places = LinkedHashSet<Path>()

    /** Settings that could not be moved. */
    private val unmoved = LinkedHashSet<Path>()

    /** Old settings, where they are now, for which newer ones are in use. */
    private val replaced = LinkedHashSet<Path>()

    /** Returns the files that must be neither loaded nor written before the next start, which tries again. */
    fun migrate(): Set<Path> {
        val first = root.resolve(MARKER)
        if (!Files.isRegularFile(first) && !Files.isDirectory(old)) return emptySet()
        if (Files.isRegularFile(first)) blocked = !attempt(first, marker.takeIf(Files::notExists))

        val aside = !blocked && (Files.notExists(marker) || setAside() && attempt(marker, null))
        if (blocked) setAside() // only names what has to wait
        for ((namespace, types) in types) {
            placeAside(namespace, types, aside)
            placeProfiles(namespace, types)
        }
        places.filterNotTo(open, ::taken) // only now: another old file may have been there before
        if (!unfinished) removeEmpty(old)
        notice(SettingsNotices.UNMOVED, unmoved)
        notice(SettingsNotices.REPLACED, replaced)
        return open
    }

    /** Sets aside what may belong to either layout. Returns whether all of it is. */
    private fun setAside(): Boolean {
        var complete = true
        for ((namespace, types) in types) for (folder in types) for (name in types) {
            val file = file(namespace, folder, name)
            val target = file(namespace, name, folder)
            if (folder == name || !Files.isRegularFile(file) || same(file, target)) continue
            val aside = old.resolve(namespace).resolve(folder).resolve("$name$SUFFIX")
            if (Files.exists(aside) || attempt(file, aside)) continue // one that is there again is a new file
            complete = false
            open.add(file)
            wait(file, target)
        }
        return complete
    }

    /** Brings what was set aside to its place, or only keeps that place free if it is too early for that. */
    private fun placeAside(namespace: String, types: Set<String>, ready: Boolean) {
        val folder = old.resolve(namespace)
        for (profile in types) {
            for (type in types) {
                val file = folder.resolve(profile).resolve("$type$SUFFIX")
                if (!Files.isRegularFile(file)) continue
                val target = file(namespace, type, profile)
                if (ready) place(file, target) else wait(file, target)
            }
            removeEmpty(folder.resolve(profile))
        }
        removeEmpty(folder)
    }

    /** Moves the files whose folder is no type: only the old layout has those. */
    private fun placeProfiles(namespace: String, types: Set<String>) {
        val profiles = list(root.resolve(namespace)) ?: return types.forEach { wait(root.resolve(namespace), file(namespace, it, StorageProfileManager.DEFAULT_NAME)) }
        for (profile in profiles) {
            val name = profile.fileName.toString()
            if (name in types || !Files.isDirectory(profile)) continue
            val files = list(profile)
            if (files == null) {
                types.forEach { wait(profile, file(namespace, it, name)) }
                continue
            }
            for (file in files) {
                val type = file.fileName.toString().removeSuffix(SUFFIX)
                if (type in types && file.fileName.toString() == "$type$SUFFIX" && Files.isRegularFile(file)) place(file, file(namespace, type, name))
            }
            removeEmpty(profile)
        }
    }

    /** Moves [from] to [to], or next to it under another name if newer settings are there. */
    private fun place(from: Path, to: Path) {
        if (same(from, to)) return
        if (!taken(to)) {
            if (!attempt(from, to)) wait(from, to)
            return
        }
        val kept = generateSequence(0) { it + 1 }.map { to.resolveSibling("${to.fileName}$KEPT${if (it == 0) "" else ".$it"}") }.first { !Files.exists(it, LinkOption.NOFOLLOW_LINKS) }
        val moved = attempt(from, kept)
        if (!moved) unfinished = true
        replaced.add(if (moved) kept else from)
    }

    /** [from] stays for the next start, and nothing may take its place [to] until then. */
    private fun wait(from: Path, to: Path) {
        unfinished = true
        unmoved.add(from)
        places.add(to)
    }

    /** Whether [file] has settings, also ones whose save was cut off. */
    private fun taken(file: Path) = try {
        Files.exists(KeptFiles.readable(file), LinkOption.NOFOLLOW_LINKS)
    } catch (_: IOException) {
        true
    }

    /** One file under two names, where upper and lower case are the same. */
    private fun same(a: Path, b: Path) = try {
        Files.isSameFile(a, b)
    } catch (_: IOException) {
        false
    }

    /** Moves [from] to [to], or deletes it without one. */
    private fun attempt(from: Path, to: Path?): Boolean {
        if (blocked) return false
        while (true) {
            try {
                to?.parent?.let(Files::createDirectories)
                change(from, to)
                return true
            } catch (error: IOException) {
                if (Files.notExists(from, LinkOption.NOFOLLOW_LINKS)) return true // another client was faster
                if (pauses-- <= 0) {
                    Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "Can not move $from to $to, trying again with the next start: $error" }
                    return false
                }
            }
            pause()
        }
    }

    private fun removeEmpty(folder: Path) {
        if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) return
        try {
            Files.newDirectoryStream(folder).use { if (it.iterator().hasNext()) return }
            change(folder, null)
        } catch (error: IOException) { // harmless, and gone with the next start if it was only held
            Log.log(LogMessageType.PROFILES, LogLevels.VERBOSE) { "Can not delete $folder: $error" }
        } catch (error: DirectoryIteratorException) {
            Log.log(LogMessageType.PROFILES, LogLevels.VERBOSE) { "Can not read $folder: ${error.cause}" }
        }
    }

    /** null if [folder] can not be read; empty if there is none. */
    private fun list(folder: Path): List<Path>? {
        if (!Files.isDirectory(folder)) return emptyList()
        try {
            return Files.newDirectoryStream(folder).use { it.sorted() }
        } catch (error: IOException) {
            Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "Can not read $folder: $error" }
        } catch (error: DirectoryIteratorException) {
            Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "Can not read $folder: ${error.cause}" }
        }
        return null
    }

    private fun file(namespace: String, type: String, profile: String) = root.resolve(namespace).resolve(type).resolve("$profile$SUFFIX")

    /** One message for all [files]: there may be dozens. */
    private fun notice(key: String, files: Set<Path>) {
        if (files.isEmpty()) return
        val names = files.map { root.relativize(it).toString() }
        Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "$key: ${names.joinToString()}" }
        SettingsNotices += SettingsNotices.Notice(key, names.take(NAMED).joinToString() + if (names.size > NAMED) ", …" else "")
    }

    companion object {
        const val MARKER = "selected_profiles.json"
        const val OLD = ".old_layout"
        private const val KEPT = ".old"
        private const val SUFFIX = StorageProfileManager.FILE_SUFFIX
        private const val NAMED = 3
    }
}
