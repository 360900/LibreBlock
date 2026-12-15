/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package org.libreblock.data.container.creative

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.language.lang.GameLanguage
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.language.manager.Language
import org.libreblock.data.language.manager.LanguageManager
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemTooltipGenerator.TooltipContext
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.Registry
import org.libreblock.data.text.KeybindContents
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.codec.Codecs

/** The stacks of one tab build and the detached lookups used to index them (ui/creative-inventory 32, 37). */
internal class CreativeSearchInputs(val entries: List<ItemStack>) {
    private class Snapshot(val revision: Int, val registries: Registries, val keys: Set<String>)

    @Volatile
    private var snapshot: Snapshot? = null

    fun capture(session: PlaySession): TooltipContext {
        val language = language(session.language)
        val rate = session.world.ticks.rate
        val tags = session.tags
        // A language reload can reuse the tab's tables, but not its key display names or world rate.
        val inputs = snapshot?.takeIf { it.revision == session.registries.revision }
            ?: snapshot(session.registries).also { snapshot = it }
        // The resolver itself closes over the renderer's *current* session and keyboard layout.
        val translator = KeybindContents.Snapshot(language, inputs.keys.associateWith(KeybindContents.resolver))
        return TooltipContext(translator, inputs.registries, tags, creative = true, hasPlayer = false, tickRate = rate)
    }

    /** Language data maps and fallback managers can change in place before the next assignment. */
    private fun language(source: Translator): Translator = when (source) {
        is Language -> Language(source.translators.map(::language).toTypedArray())
        is LanguageManager -> LanguageManager(source.translators.mapValues { (_, value) -> language(value) }.toMutableMap())
        is GameLanguage -> GameLanguage(HashMap(source.data), source.rightToLeft, source.preReload)
        is LanguageFile -> source.snapshot()
        else -> source
    }

    private fun snapshot(source: Registries): Snapshot {
        val revision = source.revision
        val registries = lookups(source)
        val keys = HashSet<String>()
        val items = java.util.IdentityHashMap<Any, Unit>()
        for (stack in entries) {
            for (value in stack.components.added.values) collectKeys(value, keys)
            if (items.put(stack.item, Unit) == null) {
                for (value in stack.item.defaults.values) collectKeys(value, keys)
            }
        }
        for (registry in registries.syncedData.values) {
            for (entry in registry.values) {
                if (entry !is Map<*, *>) continue
                collectKeys(entry["title"], keys)
                collectKeys(entry["author"], keys)
                collectKeys(entry["description"], keys)
            }
        }
        return Snapshot(revision, registries, keys)
    }

    private fun collectKeys(value: Any?, keys: MutableSet<String>) {
        when (value) {
            is Map<*, *> -> {
                (value["keybind"] as? String)?.let { keys += it }
                for (child in value.values) collectKeys(child, keys)
            }
            is List<*> -> for (child in value) collectKeys(child, keys)
            is Codecs.IdOr<*> -> collectKeys(value.value, keys)
        }
    }

    /**
     * Only the tables used by ItemTooltipGenerator. Configuration replaces decoded maps with putSynced
     * but clears and repopulates numeric registries in place. Both sides of a holder lookup must agree.
     */
    private fun lookups(source: Registries): Registries {
        val copy = Registries(version = source.version)
        copy.motif.parent = source.motif.snapshot()
        copy.enchantment.parent = source.enchantment.snapshot()
        copy.jukeboxSong.parent = source.jukeboxSong.snapshot()
        copy.bannerPattern.parent = source.bannerPattern.snapshot()
        for (id in GENERIC) {
            val registry = source.syncedRegistry(id) as? Registry<*> ?: continue
            copy.registries[id] = registry.snapshot()
        }
        for (id in DESCRIPTIONS) source.syncedData[id]?.let { entries ->
            copy.syncedData[id] = entries.mapValues { (_, value) -> copyValue(value) }
        }
        copy.potion.parent = source.potion.snapshot()
        copy.statusEffect.parent = source.statusEffect.snapshot()
        copy.dataComponentType.parent = source.dataComponentType.snapshot()
        copy.attribute.parent = source.attribute.snapshot()
        copy.item.parent = source.item.snapshot()
        copy.block.parent = source.block.snapshot()
        copy.entityType.parent = source.entityType.snapshot()
        copy.blockEntityType.parent = source.blockEntityType.snapshot()
        copy.soundEvent.parent = source.soundEvent.snapshot()
        return copy
    }

    private fun copyValue(value: Any?): Any? = when (value) {
        is Map<*, *> -> LinkedHashMap<Any?, Any?>(value.size).also { copy -> for ((key, child) in value) copy[key] = copyValue(child) }
        is List<*> -> value.map(::copyValue)
        is Array<*> -> value.map(::copyValue)
        is IntArray -> value.copyOf()
        is ByteArray -> value.copyOf()
        is LongArray -> value.copyOf()
        is Codecs.IdOr<*> -> value
        else -> value
    }

    companion object {
        private val GENERIC = listOf("instrument", "trim_material", "trim_pattern").map { minecraft(it) }
        private val DESCRIPTIONS = GENERIC + listOf("painting_variant", "enchantment", "banner_pattern", "jukebox_song").map { minecraft(it) }
    }
}
