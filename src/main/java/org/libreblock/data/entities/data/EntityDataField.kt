/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.entities.data

import java.util.concurrent.atomic.AtomicInteger

class EntityDataField(vararg val names: String) {
    /** The place of this field in tables over all fields. */
    val id = IDS.getAndIncrement()

    override fun toString() = names.contentToString()

    companion object {
        private val IDS = AtomicInteger()

        /** One more than the highest [id] so far. */
        val count get() = IDS.get()
    }
}
