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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.LibreBlockSIT
import org.libreblock.data.chat.ChatTextPositions
import org.libreblock.data.chat.type.DefaultMessageTypes
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.language.manager.Language
import org.libreblock.data.registries.chat.ChatMessageType
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.registries.chat.TypeProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.VanillaRegistries
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.types.dummy.DummyFontType
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.versions.Versions
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.SharedStateGuard
import org.libreblock.util.json.Jackson

object CreativeTestUtil {
    val VERSION by lazy { LibreBlockSIT.setup(); Versions["26.4"]!! }
    val VANILLA = setOf(minecraft("vanilla"))
    val vanilla: Registries by lazy { LibreBlockSIT.setup(); VanillaRegistries.load(VERSION, SimpleLatch(0)).also(SharedStateGuard::keep) }

    val BANNER_PATTERNS = listOf("base", "square_bottom_left", "stripe_bottom", "stripe_center", "stripe_middle", "rhombus", "circle", "half_horizontal", "border")
    val ENCHANTMENTS = listOf("sharpness" to 5, "mending" to 1)

    /** The bundled fallback language with the 26.4 en_us strings the spec quotes on top. */
    val language: Language by lazy {
        val json: JsonObject = Jackson.MAPPER.readValue(CreativeTestUtil::class.java.getResourceAsStream("/assets_defaults/minecraft/lang/en_us.json")!!, Map::class.java).unsafeCast()
        val spec = mapOf(
            "inventory.hotbarInfo" to "Save hotbar with %1\$s + %2\$s",
            "inventory.hotbarSaved" to "Item hotbar saved (restore with %1\$s + %2\$s)",
            "itemGroup.redstone" to "Redstone Blocks",
        )
        Language(arrayOf(LanguageFile("en_us", "minecraft", spec.toMutableMap()), LanguageFile("en_us", "minecraft", LanguageUtil.loadJsonLanguage(json))))
    }

    fun element(vararg entries: Pair<String, Any>): JsonObject = mapOf(*entries)

    fun Registries.sync(registry: String, vararg entries: Pair<String, JsonObject?>) {
        synced[minecraft(registry)] = entries.map { (name, element) -> minecraft(name) to element }
    }

    /** A child of the 26.4 registries with the synchronized registries the creative tabs read. */
    fun registries(): Registries = Registries(version = VERSION).apply {
        parent = vanilla
        fill()
    }

    private fun Registries.fill() {
        sync("banner_pattern", *BANNER_PATTERNS.map { it to null }.toTypedArray())
        updateNbt(VERSION, mapOf("minecraft:enchantment" to ENCHANTMENTS.mapIndexed { id, (name, max) -> mapOf("name" to "minecraft:$name", "id" to id, "element" to element("max_level" to max)) }))
        sync("painting_variant", "kebab" to element("width" to 1, "height" to 1), "wide" to element("width" to 2, "height" to 1), "earth" to element("width" to 2, "height" to 2))
        sync("instrument", "ponder_goat_horn" to null, "sing_goat_horn" to null)
    }

    fun tags(items: Map<ResourceLocation, Set<Item>> = emptyMap()) = TagManager(
        mapOf(MinecraftTagTypes.ITEM to TagList(items.mapValues { Tag(it.value) })).unsafeCast(),
        mapOf(
            minecraft("painting_variant") to mapOf(minecraft("placeable") to intArrayOf(0, 1)),
            minecraft("instrument") to mapOf(minecraft("goat_horns") to intArrayOf(1, 0)),
        ),
    )

    fun parameters(
        hasPermissions: Boolean = false,
        registries: Registries = registries(),
        tags: TagManager = tags(),
        protocol: Int = ProtocolDefinition.PROTOCOL_VERSION,
        features: Set<ResourceLocation> = VANILLA,
    ) = CreativeParameters(features, hasPermissions, registries, tags, protocol)

    fun contents(hasPermissions: Boolean = false, registries: Registries = registries()) = CreativeContents(parameters(hasPermissions, registries))

    fun session(): PlaySession {
        val session = createSession()
        session.registries.parent = vanilla
        session.registries.fill()
        session.registries.messageType.add(2, ChatMessageType(DefaultMessageTypes.GAME, TypeProperties("%s", listOf(ChatParameter.CONTENT), emptyMap()), null, ChatTextPositions.HOTBAR))
        session.features = VANILLA
        session.tags = tags()
        session.languageView.language = language
        session.player.abilities = Abilities(infiniteMaterials = true)
        session.player.permissionLevel = 2
        return session
    }

    fun Registries.stack(id: String) = ItemStack(item[minecraft(id)]!!)

    val ItemStack.id get() = item.identifier.path
}

/** A dummy GUI on [CreativeTabs.SEARCH], restoring the selected tab after the test. */
fun PlaySession.withGui(test: GUIRenderer.() -> Unit) {
    val previous = CreativeInventory.selected
    val context = Rendering(RenderEnvironment.from(this)).context
    context.session = this
    context.window.size = Vec2i(427, 240)
    context.textures.loadDefaultTextures()
    context.font = FontManager(DummyFontType)
    context.input.init()
    val renderer = GUIRenderer(context)
    try {
        CreativeInventory.selected = CreativeTabs.SEARCH
        renderer.test()
    } finally {
        renderer.unload()
        context.system.destroy()
        context.window.destroy()
        CreativeInventory.selected = previous
    }
}
