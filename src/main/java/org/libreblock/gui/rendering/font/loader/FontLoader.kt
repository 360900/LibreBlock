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

    /** The providers of every font in all packs, the highest pack first; skipped files leave an empty font */
    fun definitions(assets: AssetsManager): Map<ResourceLocation, List<Entry>> {
        val fonts: MutableMap<ResourceLocation, MutableList<Entry>> = LinkedHashMap()
        for (path in assets.list(DIRECTORY)) {
            if (!path.path.endsWith(".json")) continue
            val id = ResourceLocation(path.namespace, path.path.removePrefix("$DIRECTORY/").removeSuffix(".json"))
            val entries = fonts.getOrPut(id) { ArrayList() }
            val streams = (try {
                assets.getAllOrNull(path)
            } catch (error: Exception) {
                if (skipped(id, null, error)) Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Skipping a copy of font $id: $error" }
                null
            }) ?: continue
            for (stream in streams) {
                var data: ByteArray? = null
                try {
                    data = stream.use { it.readAllBytes() }
                    entries += parse(data)
                } catch (error: Exception) {
                    if (skipped(id, data, error)) Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Skipping a copy of font $id: $error" }
                }
            }
        }
        return fonts
    }

    /** A digest of everything a font load reads from [assets]: every definition copy and the files its providers name; equal keys build equal fonts */
    fun key(assets: AssetsManager): String {
        val digest = MessageDigest.getInstance("SHA-256")
        fun add(path: ResourceLocation, data: ByteArray?) {
            digest.update(path.toString().toByteArray())
            digest.update(ByteBuffer.allocate(4).putInt(data?.size ?: -1).array())
            data?.let { digest.update(it) }
        }
        for (path in assets.list(DIRECTORY).sortedBy { it.toString() }) {
            if (!path.path.endsWith(".json")) continue
            val streams = (try { assets.getAllOrNull(path) } catch (_: Exception) { null }) ?: continue
            for (stream in streams) {
                val data = try { stream.use { it.readAllBytes() } } catch (_: Exception) { continue }
                add(path, data)
                val entries = try { parse(data) } catch (_: Exception) { continue }
                for (entry in entries) {
                    val files = try { entry.factory.files(entry.data) } catch (_: Exception) { continue }
                    for (file in files) {
                        val bytes = try { assets.getOrNull(file)?.use { it.readAllBytes() } } catch (_: Exception) { null }
                        add(file, bytes)
                    }
                }
            }
        }
        return HexFormat.of().formatHex(digest.digest())
    }

    private val skipped: MutableSet<Triple<ResourceLocation, Int?, String>> = ConcurrentHashMap.newKeySet()

    /** Whether this skipped copy of [id] is new: fonts reload with every pack and session change, and the same file warns once */
    fun skipped(id: ResourceLocation, data: ByteArray?, error: Exception) = skipped.add(Triple(id, data?.contentHashCode(), error.toString()))

    private class Failed : Exception(null, null, false, false)

    /** Builds every font and selects the glyphs of [options] once, so a broken glyph of an active, unshadowed provider rejects its font and its references */
    fun resolveFonts(definitions: Map<ResourceLocation, List<Entry>>, latch: AbstractLatch?, options: Set<FontOptions>, missing: CodePointRenderer, build: (Entry) -> FontType): Map<ResourceLocation, Font> {
        val built: MutableMap<Entry, Result<FontType>> = IdentityHashMap()
        val worker = UnconditionalWorker { Log.log(LogMessageType.ASSETS, LogLevels.WARN) { it } }
        for (entries in definitions.values) {
            for (entry in entries) {
                if (entry.factory === ReferenceFontType) continue
                worker += { val result = runCatching { build(entry) }; synchronized(built) { built[entry] = result } }
            }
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
                val selection = try {
                    Font.select(providers, options) { _, _, error -> throw error }
                } catch (error: Exception) {
                    Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not load font $id: $error" }
                    throw Failed()
                }
                Font(providers, missing, options, selection)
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
