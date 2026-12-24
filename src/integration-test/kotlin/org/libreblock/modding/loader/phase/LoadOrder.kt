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

package org.libreblock.modding.loader.phase

import org.libreblock.modding.loader.mod.ModMain
import java.util.Collections

/** Mods that note when they are loaded. */
object LoadOrder {
    val log: MutableList<String> = Collections.synchronizedList(mutableListOf())

    abstract class Noted : ModMain() {
        private val name = javaClass.simpleName.lowercase()

        override fun init() {
            log += "init $name"
        }

        override fun postInit() {
            log += "postInit $name"
        }
    }

    object First : Noted()
    object Second : Noted()
    object Third : Noted()
    object Failing : Noted() {
        override fun init() {
            super.init()
            throw IllegalStateException("refused")
        }
    }
}
