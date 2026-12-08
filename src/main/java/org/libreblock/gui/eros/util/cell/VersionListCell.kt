/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.eros.util.cell

import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.i18n
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.Versions

class VersionListCell : LabeledListCell<Version>({
    if (it == Versions.AUTOMATIC) {
        IntegratedLanguage.LANGUAGE.forceTranslate(AUTOMATIC)
    } else {
        "${it.name} (${it.type.name.lowercase()})"
    }
}) {

    companion object {
        val AUTOMATIC = i18n("modify_server.forced_version.automatic")
    }
}
