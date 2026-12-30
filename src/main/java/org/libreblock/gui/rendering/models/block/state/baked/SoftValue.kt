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

package org.libreblock.gui.rendering.models.block.state.baked

import java.lang.ref.SoftReference
import java.util.Collections
import java.util.WeakHashMap

/** Made when it is first needed, and again once the memory was needed for something else. */
class SoftValue<T : Any>(private val create: () -> T) {
    @Volatile
    private var reference: SoftReference<T>? = null

    fun get(): T = reference?.get() ?: synchronized(this) { reference?.get() ?: create().also { hold(it) } }

    private fun hold(value: T) = synchronized(held) { // together, so that no release comes between
        reference = SoftReference(value)
        held += this
    }

    companion object {
        /** Weak: a value goes with its owner, such as the models before a reload */
        private val held: MutableSet<SoftValue<*>> = Collections.newSetFromMap(WeakHashMap())

        /** Lets every value go, as a collection does only once nothing else is left */
        fun release() = synchronized(held) {
            for (value in held) value.reference?.clear()
            held.clear()
        }
    }
}
