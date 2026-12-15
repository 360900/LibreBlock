package org.libreblock.data.container.creative

import org.libreblock.data.text.KeybindContents
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeMenu
import org.testng.annotations.Test
import java.lang.management.ManagementFactory
import com.sun.management.ThreadMXBean
import java.util.concurrent.atomic.AtomicInteger

class SearchCostProbe {
    @Test
    fun measure() {
        val session = CreativeTestUtil.session()
        val creative = session.player.items.creative
        val caller = Thread.currentThread()
        val bean = ManagementFactory.getThreadMXBean() as ThreadMXBean
        val resolver = KeybindContents.resolver
        val keys = AtomicInteger()
        val translations = AtomicInteger()
        val language = SearchLanguage { if (caller === Thread.currentThread()) translations.incrementAndGet() }
        session.language = language
        KeybindContents.resolver = { keys.incrementAndGet(); null }
        fun sample(label: String, action: () -> Unit) {
            val bytes = mutableListOf<Long>()
            val nanos = mutableListOf<Long>()
            repeat(12) {
                val start = bean.currentThreadAllocatedBytes
                val time = bean.currentThreadCpuTime
                action()
                nanos += bean.currentThreadCpuTime - time
                bytes += bean.currentThreadAllocatedBytes - start
                creative.search.search("stone")
            }
            println("$label median CPU ${nanos.sorted()[6]} ns bytes ${bytes.sorted()[6]}, total resolver=$keys caller translations=$translations")
        }
        val previous = CreativeInventory.selected
        try {
            CreativeInventory.selected = CreativeTabs.SEARCH
            creative.update(false)
            creative.search.search("stone")
            sample("opening") {
                session.registries.putSynced(org.libreblock.data.registries.identified.Namespaces.minecraft("painting_variant"), emptyList())
                CreativeMenu(session, session.player.items.inventory)
            }
            sample("reload") { session.language = language }
            val menu = CreativeMenu(session, session.player.items.inventory)
            menu.search("stone")
            sample("100 idle ticks") { repeat(100) { menu.update(false) } }
        } finally {
            KeybindContents.resolver = resolver
            CreativeInventory.selected = previous
        }
    }
}
