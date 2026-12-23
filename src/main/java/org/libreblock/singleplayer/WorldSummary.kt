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

package org.libreblock.singleplayer

import java.nio.file.Path
import java.util.Locale

/** A world list entry; [fresh] marks a store world whose save the server has not written yet, [stopping] one whose server is still being stopped. */
data class WorldSummary(
    val world: SingleplayerWorld?,
    val folder: String,
    val directory: Path,
    val save: Path,
    val kind: Kind = Kind.NORMAL,
    val locked: Boolean = false,
    val levelName: String = "",
    val lastPlayed: Long = -1,
    val storageVersion: Int = STORAGE_CURRENT,
    val dataVersion: Int = -1,
    val versionName: String = "",
    val versionId: Int = 0,
    val series: String = SERIES,
    val gameType: Int = 0,
    val hardcore: Boolean = false,
    val allowCommands: Boolean = false,
    val experimental: Boolean = false,
    val dataPacks: List<String> = listOf("vanilla"),
    val fresh: Boolean = false,
    val stopping: Boolean = false,
) {
    enum class Kind { NORMAL, BROKEN, LINK }
    enum class State { LOCKED, CONVERT, INCOMPATIBLE, NORMAL }
    enum class BackupStatus(val suffix: String?) { NONE(null), FILE_FIXING("file_fixing_required"), SNAPSHOT("snapshot"), DOWNGRADE("downgrade") }

    /** One part of the info line: a translation key with its arguments, which may be parts themselves, an ARGB colour or null for the line's colour, and italics. */
    data class InfoPart(val key: String, val args: List<Any?> = emptyList(), val color: Int? = null, val italic: Boolean = false, val literal: Boolean = false)

    val displayName get() = if (fresh) world?.name ?: folder else if (kind != Kind.NORMAL) folder else levelName.ifEmpty { folder }
    val compatible get() = series == SERIES
    val needsUpgrade get() = kind == Kind.NORMAL && needsUpgrade(dataVersion)
    val icon: Path get() = save.resolve(ICON)

    val backupStatus: BackupStatus
        get() = when {
            needsUpgrade(versionId) -> BackupStatus.FILE_FIXING
            DEVELOPMENT && versionId < DATA_VERSION -> BackupStatus.SNAPSHOT
            versionId > DATA_VERSION -> BackupStatus.DOWNGRADE
            else -> BackupStatus.NONE
        }

    val state: State
        get() = when {
            locked -> State.LOCKED
            storageVersion == STORAGE_CONVERT -> State.CONVERT
            !compatible -> State.INCOMPATIBLE
            else -> State.NORMAL
        }

    val primaryAction get() = !stopping && (kind != Kind.NORMAL || state == State.NORMAL)
    val editable get() = kind == Kind.NORMAL && state == State.NORMAL && !needsUpgrade

    /** Statement 24. */
    fun info(): List<InfoPart> {
        when (kind) {
            Kind.BROKEN -> return listOf(InfoPart("recover_world.warning", color = ERROR))
            Kind.LINK -> return listOf(InfoPart("symlink_warning.title", color = ERROR))
            Kind.NORMAL -> Unit
        }
        when (state) {
            State.LOCKED -> return listOf(InfoPart("selectWorld.locked", color = RED))
            State.CONVERT -> return listOf(InfoPart("selectWorld.conversion", color = RED))
            State.INCOMPATIBLE -> return listOf(InfoPart("selectWorld.incompatible.info", listOf(versionName.ifEmpty { InfoPart(VERSION_UNKNOWN) }), RED))
            State.NORMAL -> Unit
        }
        val parts = ArrayList<InfoPart>()
        fun separator() = parts.add(InfoPart(", ", literal = true))
        parts += if (hardcore) InfoPart("gameMode.hardcore", color = ERROR) else InfoPart("gameMode." + GAME_TYPES[gameType.takeIf { it in GAME_TYPES.indices } ?: 0])
        if (allowCommands) separator().also { parts += InfoPart("selectWorld.commands") }
        if (experimental) separator().also { parts += InfoPart("selectWorld.experimental", color = YELLOW) }
        separator()
        parts += InfoPart("selectWorld.version")
        parts += InfoPart(" ", literal = true)
        val status = backupStatus
        val italic = status == BackupStatus.FILE_FIXING || status == BackupStatus.SNAPSHOT
        val color = if (status == BackupStatus.DOWNGRADE) RED else null
        parts += if (versionName.isEmpty()) InfoPart(VERSION_UNKNOWN, color = color, italic = italic) else InfoPart(versionName, color = color, italic = italic, literal = true)
        return parts
    }

    /** Statement 22: locale-independent lowercase containment in the display name or the folder. */
    fun matches(search: String): Boolean {
        if (search.isEmpty()) return true
        val text = search.lowercase(Locale.ROOT)
        return displayName.lowercase(Locale.ROOT).contains(text) || folder.lowercase(Locale.ROOT).contains(text)
    }

    companion object {
        const val STORAGE_CURRENT = 19133
        const val STORAGE_CONVERT = 19132
        const val DATA_VERSION = 5136
        const val VERSION_NAME = "26.4"
        const val VERSION_UNKNOWN = "selectWorld.versionUnknown"
        const val SERIES = "main"
        const val DEVELOPMENT = false
        const val UPGRADE_VERSION = 4899
        const val UPGRADE_FLOOR = 4772
        const val ICON = "icon.png"
        const val RED = 0xFFFF5555.toInt()
        const val YELLOW = 0xFFFFFF55.toInt()
        const val ERROR = 0xFFFF0000.toInt()
        val GAME_TYPES = listOf("survival", "creative", "adventure", "spectator")
        val FEATURES = setOf("minecraft:vanilla", "minecraft:trade_rebalance", "minecraft:redstone_experiments", "minecraft:minecart_improvements")

        /** Statement 9. */
        fun needsUpgrade(version: Int) = (if (version < UPGRADE_FLOOR) 0 else version) < UPGRADE_VERSION

        /** Statement 7: last played descending, then folder ascending by UTF-16 units. */
        val ORDER: Comparator<WorldSummary> = compareByDescending<WorldSummary> { it.lastPlayed }.thenBy { it.folder }

        /** Statement 4: whether any known feature other than vanilla is enabled. */
        fun experimental(features: List<*>?): Boolean = features.orEmpty().any {
            val id = (it as? String)?.let(::feature) ?: return@any false
            id in FEATURES && id != "minecraft:vanilla"
        }

        private fun feature(text: String): String? {
            val colon = text.indexOf(':')
            val namespace = if (colon < 0) "minecraft" else text.substring(0, colon)
            val path = if (colon < 0) text else text.substring(colon + 1)
            if (namespace.isEmpty() && colon >= 0) return "minecraft:$path".takeIf { valid(path, true) }
            if (!valid(namespace, false) || !valid(path, true)) return null
            return "$namespace:$path"
        }

        private fun valid(text: String, path: Boolean) = text.isNotEmpty() && text.all { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '-' || it == '.' || (path && it == '/') }
    }
}
