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

package org.libreblock.data.world.audio

import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.registries.identified.ResourceLocation

/** The Music Toast option: where the now-playing panel shows (ui/screens statements 23 and 72). */
enum class MusicToasts(val option: String, val translation: String) {
    NEVER("never", "never"),
    PAUSE("pause", "pauseMenu"),
    PAUSE_AND_TOAST("pause_and_toast", "pauseMenuAndToast"),
    ;

    val pauseMenu get() = this != NEVER
    val toast get() = this == PAUSE_AND_TOAST

    companion object : ValuesEnum<MusicToasts> {
        override val VALUES = values()
        override val NAME_MAP = EnumUtil.getEnumValues(VALUES)

        fun of(option: String) = VALUES.find { it.option == option } ?: NEVER

        /** The translation key of a playing variant's ogg resource, `ns:sounds/p.ogg` (sound/music-jukebox rule 13). */
        fun key(file: ResourceLocation) = MusicManager.toastKey(ResourceLocation(file.namespace, file.path.removePrefix("sounds/").removeSuffix(".ogg")))
    }
}
