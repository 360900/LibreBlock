/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.font.loader

import de.bixilon.kutil.concurrent.worker.unconditional.UnconditionalWorker
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.ReferenceFontType
import org.libreblock.gui.rendering.font.types.bitmap.BitmapFontType
import org.libreblock.gui.rendering.font.types.factory.FontCodecException
import org.libreblock.gui.rendering.font.types.factory.FontTypeFactory
import org.libreblock.gui.rendering.font.types.factory.FontTypes
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.font.types.font.FontOptions
import org.libreblock.gui.rendering.font.types.font.FontProvider
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.HexFormat
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap

object FontLoader {
    const val DIRECTORY = "font"
    val DEFAULT = minecraft("default")
    private val LETTERS = listOf(DEFAULT, minecraft("include/default"))
    private val GAME_SHEET = minecraft("textures/font/ascii.png")

    /** The game's advances, which replace all of our space provider while a pack's letters are drawn */
    private const val GAME_ADVANCES = "libreblock:game_advances"
    private val TYPE = Regex("[a-z_]+")

    class Entry(
        val factory: FontTypeFactory<*>,
        val data: JsonObject,
        val filter: Map<FontOptions, Boolean>,
    )

    fun parseFilter(filter: Any?): Map<FontOptions, Boolean> {
        if (filter == null) return emptyMap()
        if (filter !is Map<*, *>) throw FontCodecException("Invalid filter: $filter")
        return filter.entries.associate { (key, value) ->
            val option = (key as? String)?.let { FontOptions[it] } ?: throw FontCodecException("Unknown font option: $key")
            if (value !is Boolean) throw FontCodecException("Invalid state of $key: $value")
            option to value
        }
    }

    /** The providers of one font definition file; throws on invalid json or definitions */
    fun parse(json: ByteArray): List<Entry> {
        val root = (try {
            Jackson.STRICT.readValue(json, Any::class.java)
        } catch (error: Exception) {
            throw FontCodecException("Invalid json: ${error.message}")
        }) as? Map<*, *> ?: throw FontCodecException("Not an object")
        val providers = root["providers"] as? List<*> ?: throw FontCodecException("providers missing")
        return providers.map {
            @Suppress("UNCHECKED_CAST")
            val data = it as? JsonObject ?: throw FontCodecException("Invalid provider: $it")
            val type = data["type"] as? String ?: throw FontCodecException("type missing")
            val factory = (if (TYPE.matches(type)) FontTypes[minecraft(type)] else null) ?: throw FontCodecException("Unknown provider type: $type")
            factory.validate(data)
            Entry(factory, data, parseFilter(data["filter"]))
        }
    }

    /** Whether the copy of [file] that is read comes from a pack the user added */
    private fun supplied(layers: List<AssetsManager>, file: ResourceLocation): Boolean {
        for (layer in layers) {
            if (file in layer) return !layer.builtin
            if (layer.blocksLower(file)) return false
        }
        return false
    }

    /** Every readable copy of the definition [path] and whether it is one of the built-in copies, the highest pack first */
    private fun copies(layers: List<AssetsManager>, path: ResourceLocation, failed: (Exception) -> Unit): List<Pair<ByteArray, Boolean>> {
        val copies = ArrayList<Pair<ByteArray, Boolean>>()
        for (layer in layers) {
            try {
                for (stream in layer.getAllOrNull(path) ?: emptyList()) {
                    try {
                        copies += stream.use { it.readAllBytes() } to layer.builtin
                    } catch (error: Exception) {
                        failed(error)
                    }
                }
            } catch (error: Exception) {
                failed(error)
            }
            if (layer.blocksLower(path)) break
        }
        return copies
    }

    /**
     * The providers of every font in all packs, the highest pack first; skipped files leave an empty font.
     * Most texture packs only ship a sheet that the game's definition names, while the built-in definition above it has the same letters in sheets of other names:
     * the game's provider of such a sheet goes before the built-in ones, unless a pack cuts the sheet itself with its own copy of the definition.
     */
    fun definitions(assets: AssetsManager): Map<ResourceLocation, List<Entry>> = assets.useLayers { layers ->
        val fonts: MutableMap<ResourceLocation, List<Entry>> = LinkedHashMap()
        var letters = false // default text draws the letters of a pack's copy of the game's sheet
        for (path in assets.list(DIRECTORY)) {
            if (!path.path.endsWith(".json")) continue
            val id = ResourceLocation(path.namespace, path.path.removePrefix("$DIRECTORY/").removeSuffix(".json"))
            fun skip(data: ByteArray?, error: Exception) {
                if (skipped(id, data, error)) Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Skipping a copy of font $id: $error" }
            }

            val entries = ArrayList<Entry>()
            val cut = HashSet<ResourceLocation>()
            var front = -1
            for ((data, builtin) in copies(layers, path) { skip(null, it) }) {
                val providers = try {
                    parse(data)
                } catch (error: Exception) {
                    skip(data, error)
                    continue
                }
                if (!builtin) {
                    providers.flatMapTo(cut) { it.factory.files(it.data) }
                    entries += providers
                    if (front < 0 && id in LETTERS && providers.hasGameSheet()) letters = true
                    continue
                }
                if (front < 0) {
                    front = entries.size
                    entries += providers
                    continue
                }
                val (sheets, others) = providers.partition { entry -> entry.factory === BitmapFontType && entry.factory.files(entry.data).all { it !in cut && supplied(layers, it) } }
                entries.addAll(front, sheets)
                front += sheets.size
                if (id in LETTERS && sheets.hasGameSheet()) letters = true
                entries += others
            }
            fonts[id] = entries
        }
        return@useLayers if (letters) fonts.mapValues { (_, entries) -> entries.map(::gameAdvances) } else fonts
    }

    private fun List<Entry>.hasGameSheet() = any { it.factory === BitmapFontType && GAME_SHEET in it.factory.files(it.data) }

    /** Our blanks fit our narrower letters: next to the game's only those of the game's definition stay, every other blank is an ordinary code point. */
    private fun gameAdvances(entry: Entry): Entry {
        val game = entry.data[GAME_ADVANCES] as? Map<*, *> ?: return entry
        return Entry(entry.factory, entry.data + ("advances" to game), entry.filter)
    }

    /** A digest of everything a font load reads from [assets]: every definition copy, the files its providers name and whether a pack of the user supplies them; equal keys build equal fonts */
    fun key(assets: AssetsManager): String = assets.useLayers { layers ->
        val digest = MessageDigest.getInstance("SHA-256")
        fun add(path: ResourceLocation, data: ByteArray?, builtin: Boolean) {
            digest.update(path.toString().toByteArray())
            digest.update(ByteBuffer.allocate(5).putInt(data?.size ?: -1).put(if (builtin) 1 else 0).array())
            data?.let { digest.update(it) }
        }
        for (path in assets.list(DIRECTORY).sortedBy { it.toString() }) {
            if (!path.path.endsWith(".json")) continue
            for ((data, builtin) in copies(layers, path) {}) {
                add(path, data, builtin)
                val entries = try { parse(data) } catch (_: Exception) { continue }
                for (entry in entries) {
                    val files = try { entry.factory.files(entry.data) } catch (_: Exception) { continue }
                    for (file in files) {
                        val bytes = try { assets.getOrNull(file)?.use { it.readAllBytes() } } catch (_: Exception) { null }
                        add(file, bytes, !supplied(layers, file))
                    }
                }
            }
        }
        return@useLayers HexFormat.of().formatHex(digest.digest())
    }

    private val skipped: MutableSet<Triple<ResourceLocation, Int?, String>> = ConcurrentHashMap.newKeySet()

    /** Whether this skipped copy of [id] is new: fonts reload with every pack and session change, and the same file warns once */
    fun skipped(id: ResourceLocation, data: ByteArray?, error: Exception) = skipped.add(Triple(id, data?.contentHashCode(), error.toString()))

    private class Failed : Exception(null, null, false, false)

    /** What [entry] is built from: fonts of a pack often name the same sheets, which would take their memory once for each font */
    private fun source(entry: Entry) = Pair(entry.factory, entry.data - "filter")

    /** Builds every font, equal providers once, and selects the glyphs of [options] once; a glyph that fails to load fails the whole load */
    fun resolveFonts(definitions: Map<ResourceLocation, List<Entry>>, latch: AbstractLatch?, options: Set<FontOptions>, missing: CodePointRenderer, build: (Entry) -> FontType): Map<ResourceLocation, Font> {
        val equal = definitions.values.flatten().filter { it.factory !== ReferenceFontType }.groupBy(::source).values
        val built: MutableMap<Entry, Result<FontType>> = IdentityHashMap()
        val worker = UnconditionalWorker { Log.log(LogMessageType.ASSETS, LogLevels.WARN) { it } }
        for (entries in equal) {
            worker += { val result = runCatching { build(entries.first()) }; synchronized(built) { for (entry in entries) built[entry] = result } }
        }
        worker.work(latch)

        val resolved: MutableMap<ResourceLocation, Font?> = HashMap()
        val visiting: MutableSet<ResourceLocation> = HashSet()

        fun resolve(id: ResourceLocation): Font? {
            if (id in resolved) return resolved[id]
            val entries = definitions[id] ?: return null
            if (!visiting.add(id)) return null
            val font = try {
                val providers = entries.flatMap { entry ->
                    if (entry.factory === ReferenceFontType) {
                        val target = ReferenceFontType.target(entry.data)
                        resolve(target)?.providers?.map { it.reference(entry.filter) } ?: throw Failed().also { Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Font $id references the missing or failed font $target" } }
                    } else {
                        listOf(FontProvider(built[entry]!!.getOrElse { Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not load a provider of font $id: $it" }; throw Failed() }, entry.filter))
                    }
                }
                try {
                    Font.load(providers)
                    Font(providers, missing, options, Font.select(providers, options))
                } catch (error: Exception) {
                    throw IllegalStateException("Can not load a glyph of font $id", error)
                }
            } catch (_: Failed) {
                null
            }
            visiting -= id
            resolved[id] = font
            return font
        }

        val fonts: MutableMap<ResourceLocation, Font> = HashMap()
        for (id in definitions.keys) fonts[id] = resolve(id) ?: continue
        return fonts
    }
}
