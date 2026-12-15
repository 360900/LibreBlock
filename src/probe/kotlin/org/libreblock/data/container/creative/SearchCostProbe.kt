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

package org.libreblock.data.container.creative

import com.sun.management.ThreadMXBean
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.KeybindContents
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeMenu
import java.lang.management.ManagementFactory
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.exitProcess

/** Diagnostic probe for creative search cost; not a test. Run explicitly with `./gradlew searchCostProbe`. */
object SearchCostProbe {
    private const val SAMPLES = 12
    private const val MEDIAN = SAMPLES / 2
    private const val IDLE_TICKS = 100

    private class ProbeLanguage(private val delegate: Translator, private val visit: (String?) -> Unit) : Translator {
        override fun template(key: ResourceLocation?): String? {
            visit(key?.path)
            return delegate.template(key)
        }

        override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?) =
            delegate.translate(key, parent, restricted, *data).also { visit(key?.path) }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        measure()
        exitProcess(0)
    }

    fun measure() {
        val session = CreativeTestUtil.session()
        val creative = session.player.items.creative
        val caller = Thread.currentThread()
        val bean = ManagementFactory.getThreadMXBean() as ThreadMXBean
        val keys = AtomicInteger()
        val translations = AtomicInteger()
        val language = ProbeLanguage(CreativeTestUtil.language) { if (caller === Thread.currentThread()) translations.incrementAndGet() }
        val resolver = KeybindContents.resolver
        val previous = CreativeInventory.selected
        try {
            session.language = language
            KeybindContents.resolver = { keys.incrementAndGet(); null }
            fun sample(label: String, action: () -> Unit) {
                val bytes = LongArray(SAMPLES)
                val nanos = LongArray(SAMPLES)
                repeat(SAMPLES) { index ->
                    val startBytes = bean.currentThreadAllocatedBytes
                    val startTime = bean.currentThreadCpuTime
                    action()
                    nanos[index] = bean.currentThreadCpuTime - startTime
                    bytes[index] = bean.currentThreadAllocatedBytes - startBytes
                    creative.search.search("stone")
                }
                val sortedNanos = nanos.sorted()
                val sortedBytes = bytes.sorted()
                println("$label median CPU ${sortedNanos[MEDIAN]} ns bytes ${sortedBytes[MEDIAN]}, total resolver=$keys caller translations=$translations")
            }
            CreativeInventory.selected = CreativeTabs.SEARCH
            creative.update(false)
            creative.search.search("stone")
            sample("opening") {
                session.registries.putSynced(minecraft("painting_variant"), emptyList())
                CreativeMenu(session, session.player.items.inventory)
            }
            sample("reload") { session.language = language }
            val menu = CreativeMenu(session, session.player.items.inventory)
            menu.search("stone")
            sample("$IDLE_TICKS idle ticks") { repeat(IDLE_TICKS) { menu.update(false) } }
        } finally {
            KeybindContents.resolver = resolver
            CreativeInventory.selected = previous
        }
    }
}
