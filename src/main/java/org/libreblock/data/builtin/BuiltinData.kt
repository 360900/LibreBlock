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

package org.libreblock.data.builtin

import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.util.InputStreamUtil.readJson
import org.libreblock.data.registries.identified.Namespaces.libreblock

/** LibreBlock's own tables of the 26.4 data, generated from the reviewed specs by `util/data`. */
object BuiltinData {

    /** The table `assets/libreblock/data/<name>.json`. */
    inline fun <reified T> read(name: String): T = IntegratedAssets.DEFAULT[libreblock("data/$name.json")].readJson()
}
