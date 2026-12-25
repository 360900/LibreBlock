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

package org.libreblock.modding.loader.phase.mods

import org.libreblock.modding.loader.mod.ModMain
import org.libreblock.modding.loader.phase.LoadOrder

/** What a mod offers to others. */
class LibraryPart {
    fun text() = "library part"
}

class UserPart {
    fun text() = "user part"
}

object LibraryMain : ModMain() {
    override fun init() {
        LoadOrder.log += "init library"
    }
}

object UserMain : ModMain() {
    override fun init() {
        LoadOrder.log += "user has the ${LibraryPart().text()}"
    }
}

object CircleMain : ModMain() {
    override fun init() {
        LoadOrder.log += "library has the ${UserPart().text()}"
    }
}
