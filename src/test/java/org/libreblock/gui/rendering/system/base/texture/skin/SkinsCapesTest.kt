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

package org.libreblock.gui.rendering.system.base.texture.skin

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.assets.util.AssetsOptions
import org.libreblock.data.entities.entities.player.SkinParts
import org.libreblock.data.entities.entities.player.properties.ResolvableProfile
import org.libreblock.data.entities.entities.player.properties.textures.PlayerTexture
import org.libreblock.data.entities.entities.player.properties.textures.PlayerTextures
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ObjectComponent
import org.libreblock.gui.rendering.entities.model.human.EquipmentLayers
import org.libreblock.gui.rendering.font.renderer.code.ObjectCodePointRenderer
import org.libreblock.gui.rendering.gui.gui.screen.social.SocialEntryElement
import org.libreblock.gui.rendering.entities.model.human.PlayerModel
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerModelMeshBuilder
import org.libreblock.gui.rendering.system.base.settings.DefaultSettings
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.skin.vanilla.DefaultSkins
import java.nio.ByteBuffer
import java.util.*
import java.util.concurrent.CompletableFuture
import kotlin.io.path.div
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** Test vectors of rendering/skins-capes sections 1 to 5. */
class SkinsCapesTest {

    private class Texture(name: String) : DynamicTexture(name) {
        override val shaderId = 0
    }

    private fun skin(cape: Boolean = false, elytra: Boolean = false, secure: Boolean = true) = PlayerSkin(Texture("body"), if (cape) Texture("cape") else null, if (elytra) Texture("elytra") else null, SkinModel.WIDE, secure)

    @Test
    fun `texture hash is the sha1 of its utf16le code units`() {
        // the spec's vector states the bytes 61 00; their SHA-1 is 0a04b971..., not the 41fa7ea1... printed next to them
        val digest = PlayerTexture.digest("a")
        assertEquals("0a04b971b03da607ce6c455184037b660ca89f78", digest)
        assertNotEquals("86f7e437faa5a7fce15d1ddcb9eaeaea377667b8", digest) // UTF-8
        assertEquals(minecraft("skins/0a04b971b03da607ce6c455184037b660ca89f78"), SkinManager.SkinTextureType.SKINS.identifier(digest))
        assertEquals(minecraft("capes/$digest"), SkinManager.SkinTextureType.CAPES.identifier(digest))
        assertEquals(minecraft("elytra/$digest"), SkinManager.SkinTextureType.ELYTRA.identifier(digest))
        assertEquals(AssetsOptions.path / "skins" / "0a" / digest, PlayerTexture.path(digest))
        assertEquals(AssetsOptions.path / "skins" / "xx" / "ab", PlayerTexture.path("ab"))
    }

    @Test
    fun `default skin table`() {
        fun assertSkin(uuid: String, index: Int, texture: String, model: SkinModel) {
            assertEquals(index, DefaultSkins.index(UUID.fromString(uuid)), uuid)
            assertEquals(minecraft(texture), DefaultSkins.texture(index))
            assertEquals(model, DefaultSkins.model(index))
        }
        assertSkin("00000000-0000-0000-0000-000000000000", 0, "textures/entity/player/slim/alex.png", SkinModel.SLIM)
        assertSkin("00000000-0000-0000-0000-000000000006", 6, "textures/entity/player/slim/steve.png", SkinModel.SLIM)
        assertSkin("00000000-0000-0000-0000-000000000009", 9, "textures/entity/player/wide/alex.png", SkinModel.WIDE)
        assertSkin("00000000-0000-0000-0000-0000ffffffff", 17, "textures/entity/player/wide/zuri.png", SkinModel.WIDE)
        assertSkin("80000000-0000-0000-0000-000000000000", 16, "textures/entity/player/wide/sunny.png", SkinModel.WIDE)
        assertSkin("12345678-9abc-def0-1234-56789abcdef0", 0, "textures/entity/player/slim/alex.png", SkinModel.SLIM)
        assertSkin("00000001-0000-0000-0000-000000000003", 2, "textures/entity/player/slim/efe.png", SkinModel.SLIM)
        assertEquals(6, DefaultSkins.NO_PROFILE)
        assertEquals(minecraft("textures/entity/player/slim/steve.png"), DefaultSkins.texture(DefaultSkins.NO_PROFILE))
    }

    private fun image(height: Int, filler: (x: Int, y: Int) -> Int = { _, _ -> 0 }): RGBA8Buffer {
        val image = RGBA8Buffer(Vec2i(64, height))
        for (y in 0 until height) for (x in 0 until 64) {
            val rgba = filler(x, y)
            image.setRGBA(x, y, rgba ushr 24, (rgba ushr 16) and 0xFF, (rgba ushr 8) and 0xFF, rgba and 0xFF)
        }
        return image
    }

    @Test
    fun `legacy limbs are mirrored into the bottom half`() {
        val pixels = mapOf(Pair(4, 16) to 0x11223380, Pair(7, 16) to 0x44556640, Pair(44, 16) to 0x778899FF, Pair(48, 20) to 0xAABBCC10.toInt())
        val skin = SkinImage.process(image(32) { x, y -> pixels[Pair(x, y)] ?: 0 })
        assertEquals(Vec2i(64, 64), skin.size)
        assertEquals(0x112233FF, skin[23, 48].rgba)
        assertEquals(0x445566FF, skin[20, 48].rgba)
        assertEquals(0x778899FF, skin[39, 48].rgba)
        assertEquals(0xAABBCCFF.toInt(), skin[35, 52].rgba)
        assertEquals(0x000000FF, skin[16, 48].rgba) // unused corner turned opaque black
        assertEquals(0x00000000, skin[0, 48].rgba) // left pants stay transparent
    }

    @Test
    fun `legacy hat is stripped when fully opaque`() {
        val skin = SkinImage.process(image(32) { x, y -> if (x >= 32 && y < 32) 0x0A141E80 else 0 })
        for (y in 0 until 32) for (x in 32 until 64) {
            assertEquals(if (y < 16) 0x0A141E00 else 0x0A141EFF, skin[x, y].rgba, "($x, $y)")
        }
    }

    @Test
    fun `legacy hat is kept when one pixel is translucent`() {
        val skin = SkinImage.process(image(32) { x, y -> if (x == 32 && y == 0) 0x0102037F else if (x >= 32) 0x010203FF else 0 })
        assertEquals(127, skin.getA(32, 0))
        assertEquals(255, skin.getA(33, 0))
        assertEquals(255, skin.getA(63, 15))
    }

    @Test
    fun `native skin alpha regions`() {
        val skin = SkinImage.process(image(64) { x, y -> if ((x == 0 && y == 0) || (x == 32 && y == 0) || (x == 16 && y == 48) || (x == 48 && y == 48)) 0x10203000 else 0x102030FF })
        assertEquals(255, skin.getA(0, 0))
        assertEquals(255, skin.getA(16, 48))
        assertEquals(0, skin.getA(32, 0))
        assertEquals(0, skin.getA(48, 48))
    }

    @Test
    fun `invalid skin sizes are discarded`() {
        assertThrows<IllegalSkinError> { SkinImage.process(RGBA8Buffer(Vec2i(128, 128))) }
        assertThrows<IllegalSkinError> { SkinImage.process(RGBA8Buffer(Vec2i(32, 32))) }
    }

    @Test
    fun `legacy model metadata`() {
        assertEquals(SkinModel.SLIM, SkinModel.legacy("slim"))
        for (model in listOf("default", "SLIM", "classic", null)) assertEquals(SkinModel.WIDE, SkinModel.legacy(model))
    }

    @Test
    fun `unsigned textures are unpacked insecure`() {
        val json = """{"textures":{"SKIN":{"url":"https://textures.minecraft.net/texture/abc","metadata":{"model":"slim"}},"CAPE":{"url":"https://textures.minecraft.net/texture/def"}}}"""
        val encoded = Base64.getEncoder().encodeToString(json.toByteArray())
        val textures = PlayerTextures.of(encoded, null)
        assertFalse(textures.secure)
        assertEquals(SkinModel.SLIM, textures.skin!!.metadata.model)
        assertEquals("def", textures.cape!!.hashString)
        assertNull(textures.elytra)
    }

    @Test
    fun `skin customization bitmask`() {
        assertEquals(listOf(0x01, 0x02, 0x04, 0x08, 0x10, 0x20, 0x40), SkinParts.VALUES.map { it.bitmask })
        val shown = SkinParts.VALUES.filter { 0x41 and it.bitmask == it.bitmask }
        assertEquals(listOf(SkinParts.CAPE, SkinParts.HAT), shown)
    }

    @Test
    fun `render mask of the customization bits`() {
        val base = PlayerModelMeshBuilder.BASE_BIT
        val ears = PlayerModelMeshBuilder.EARS_BIT
        assertEquals(0x41 or base, PlayerModel.mask(0x41, spectator = false, invisible = false, cape = true, layers = emptySet(), ears = false)) // cape and hat only
        assertEquals(0x40 or base, PlayerModel.mask(0x41, spectator = false, invisible = false, cape = false, layers = emptySet(), ears = false))
        assertEquals(0x40 or base, PlayerModel.mask(0x41, spectator = false, invisible = false, cape = true, layers = setOf(EquipmentLayers.WINGS), ears = false))
        assertEquals(0x41 or base, PlayerModel.mask(0x41, spectator = false, invisible = false, cape = true, layers = setOf(EquipmentLayers.HUMANOID), ears = false))
        assertEquals(0x00 or base, PlayerModel.mask(0x01, spectator = false, invisible = true, cape = true, layers = emptySet(), ears = true))
        assertEquals(base or ears, PlayerModel.mask(0x00, spectator = false, invisible = false, cape = false, layers = emptySet(), ears = true)) // independent of the bitmask
        assertEquals(0x40, PlayerModel.mask(0x7F, spectator = true, invisible = false, cape = true, layers = emptySet(), ears = true)) // head and hat only
    }

    @Test
    fun `wings layer texture priority`() {
        val capeOnly = skin(cape = true)
        assertSame(capeOnly.cape, capeOnly.wingsTexture(cape = true)) // mask 0x41
        assertNull(capeOnly.wingsTexture(cape = false)) // mask 0x00: equipment texture
        val both = skin(cape = true, elytra = true)
        assertSame(both.elytra, both.wingsTexture(cape = false)) // mask 0x00
    }

    @Test
    fun `live lookups fall back to the default skin`() {
        val default = skin()
        val signed = skin(secure = true)
        val unsigned = skin(secure = false)
        assertSame(default, SkinLookup(default, CompletableFuture(), true).get())
        assertSame(default, SkinLookup(default, CompletableFuture.completedFuture(null), true).get())
        assertSame(default, SkinLookup(default, CompletableFuture.completedFuture(unsigned), true).get())
        assertSame(unsigned, SkinLookup(default, CompletableFuture.completedFuture(unsigned), false).get())
        assertSame(signed, SkinLookup(default, CompletableFuture.completedFuture(signed), true).get())
        val pending = CompletableFuture<PlayerSkin?>()
        val lookup = SkinLookup(default, pending, true)
        pending.complete(signed)
        assertSame(signed, lookup.get())
    }

    @Test
    fun `expire after access cache`() {
        var time = 0L
        val cache = ExpiringCache<String, Int>(15.seconds, clock = { time })
        assertEquals(1, cache.getOrPut("a") { 1 })
        time = 14.seconds.inWholeNanoseconds
        assertEquals(1, cache.getOrPut("a") { 2 }) // access renews
        time += 14.seconds.inWholeNanoseconds
        assertEquals(1, cache["a"])
        time += 15.seconds.inWholeNanoseconds
        assertNull(cache["a"])
        val bounded = ExpiringCache<Int, Int>(10.seconds, 2, clock = { 0L })
        bounded.getOrPut(1) { 1 }; bounded.getOrPut(2) { 2 }; bounded.getOrPut(3) { 3 }
        assertEquals(2, bounded.size)
        assertNull(bounded[1])
    }

    @Test
    fun `an expired entry goes without an access`() {
        var time = 0L
        val cache = ExpiringCache<String, Int>(15.seconds, clock = { time })
        cache.getOrPut("a") { 1 }
        time += 14.seconds.inWholeNanoseconds
        cache.getOrPut("b") { 2 }
        ExpiringCache.expireAll()
        assertEquals(2, cache.size)
        time += 1.seconds.inWholeNanoseconds
        ExpiringCache.expireAll()
        assertEquals(1, cache.size)
        assertEquals(2, cache["b"])
    }

    /** The first entry that was made is not always the first to expire. */
    @Test
    fun `entries expire in the order of their last access`() {
        var time = 0L
        val cache = ExpiringCache<String, Int>(15.seconds, clock = { time })
        for ((index, key) in listOf("a", "b", "c", "d").withIndex()) cache.getOrPut(key) { index }
        time = 10.seconds.inWholeNanoseconds
        cache["a"]
        cache.getOrPut("c") { 9 }
        time = 15.seconds.inWholeNanoseconds
        cache.expire()
        assertEquals(2, cache.size) // b and d
        time = 24.seconds.inWholeNanoseconds
        assertEquals(0, cache["a"])
        time = 25.seconds.inWholeNanoseconds
        assertNull(cache["c"])
        assertEquals(1, cache.size)
    }

    @Test
    fun `resolvable profile ids and patches`() {
        val partial = ResolvableProfile.of(mapOf("profile_kind" to 0, "username" to null, "uuid" to null, "properties" to emptyList<Any>(), "body" to minecraft("entity/player/wide/steve"), "model" to true))
        assertEquals(ResolvableProfile.NIL, partial.id)
        assertFalse(partial.dynamic)
        assertEquals(minecraft("textures/entity/player/wide/steve.png"), ResolvableProfile.SkinPatch.texture(partial.patch.body!!))
        assertEquals(SkinModel.SLIM, partial.patch.model)
        val named = ResolvableProfile.of(mapOf("profile_kind" to 0, "username" to "Notch", "uuid" to null, "properties" to emptyList<Any>()))
        assertTrue(named.dynamic)
        assertTrue(named.patch.empty)
        assertEquals(UUID.nameUUIDFromBytes("OfflinePlayer:Notch".toByteArray()), named.id)
        val full = ResolvableProfile.of(mapOf("profile_kind" to 1, "profile" to mapOf("uuid" to UUID(1L, 2L), "username" to "a", "properties" to emptyList<Any>())))
        assertFalse(full.dynamic)
        assertEquals(UUID(1L, 2L), full.id)
    }

    private fun png(depth: Int, color: Int, width: Int = 64, height: Int = 64) = ByteBuffer.allocate(33).apply {
        put(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        putInt(13).putInt(0x49484452).putInt(width).putInt(height).put(depth.toByte()).put(color.toByte())
    }.array()

    @Test
    fun `downloaded textures need a valid png header`() {
        assertTrue(SkinImage.validPng(png(8, 6)))
        assertTrue(SkinImage.validPng(png(16, 2)))
        assertFalse(SkinImage.validPng(png(8, 6).copyOf(32)))
        assertFalse(SkinImage.validPng(png(8, 6).also { it[1] = 0 }))
        assertFalse(SkinImage.validPng(png(8, 6).also { it[11] = 14 }))
        assertFalse(SkinImage.validPng(png(3, 6)))
        assertFalse(SkinImage.validPng(png(8, 5)))
        assertTrue(SkinImage.validPng(png(8, 6, 20000, 20000)))
        assertFalse(SkinImage.validPng(png(16, 6, 20000, 20000)))
    }

    @Test
    fun `social face draws the head and then the hat`() {
        assertEquals(listOf(Vec2f(8.0f / 64, 8.0f / 64) to Vec2f(16.0f / 64, 16.0f / 64), Vec2f(40.0f / 64, 8.0f / 64) to Vec2f(48.0f / 64, 16.0f / 64)), SocialEntryElement.LAYERS)
    }

    @Test
    fun `player text sprites resolve their profile with the skin patch`() {
        val named = ObjectComponent.PlayerSprite("Steve", null, null, null, true).profile()
        assertTrue(named.dynamic)
        assertEquals(ResolvableProfile.offline("Steve"), named.id)
        val patched = ObjectComponent.PlayerSprite(null, UUID(1L, 2L), minecraft("entity/test"), true, false, properties = listOf(mapOf("name" to "textures", "value" to "e30="))).profile()
        assertFalse(patched.dynamic)
        assertEquals(ResolvableProfile.SkinPatch(minecraft("entity/test"), model = SkinModel.SLIM), patched.patch)
        assertEquals(UUID(1L, 2L), patched.id)
        assertEquals(ResolvableProfile.NIL, ObjectComponent.PlayerSprite(null, null, null, null, true).profile().id)
    }

    @Test
    fun `player text sprite glyphs stay pending while the lookup or a layer texture loads`() {
        val loaded = Texture("loaded").apply { state = DynamicTextureState.LOADED }
        val waiting = Texture("waiting")
        fun layer(texture: DynamicTexture) = ObjectCodePointRenderer.Layer(texture, Vec2f(0.0f, 0.0f), Vec2f(1.0f, 1.0f))
        assertTrue(ObjectCodePointRenderer(listOf(layer(loaded)), true).pending)
        assertTrue(ObjectCodePointRenderer(emptyList(), true).pending)
        assertTrue(ObjectCodePointRenderer(listOf(layer(loaded), layer(waiting)), false).pending)
        assertFalse(ObjectCodePointRenderer(listOf(layer(loaded), layer(loaded)), false).pending)
    }

    private fun source(name: String) = SkinsCapesTest::class.java.getResourceAsStream("/assets/libreblock/rendering/shader/entities/player/$name")!!.use { it.readAllBytes().decodeToString() }

    @Test
    fun `the cape and player-textured wings take no hurt overlay`() {
        assertTrue("finHurtOverlay = (skinPart == 1u || skinPart == 11u) ? 0u : 1u;" in source("player.vsh"))
        assertTrue("if (finHurtOverlay != 0u) foutColor.rgb = mix(uOverlay.rgb, foutColor.rgb, uOverlay.a);" in source("player.fsh"))
    }

    @Test
    fun `skin overlays keep their alpha from 0 point 1 on`() {
        val body = source("player.fsh")
        assertTrue("if (finAlphaCutout != 0u && texel.a < 0.1f) discard;" in body)
        assertTrue("if (finAllowTransparency == 0u) texel.a = 1.0f;" in body)
        val arm = source("arm/arm.fsh")
        assertTrue("if (foutColor.a < 0.1f) discard;" in arm)
        assertFalse(Regex("""\}\s*foutColor\.a = 1\.0f;""").containsMatchIn(arm))
    }

    @Test
    fun `player-textured wings are cut out and solid`() {
        val vertex = source("player.vsh")
        assertTrue("finAllowTransparency = (skinPart >= 2u && skinPart <= 7u) ? 1u : 0u;" in vertex)
        assertTrue("finAlphaCutout = (finAllowTransparency != 0u || skinPart == 11u) ? 1u : 0u;" in vertex)
    }

    @Test
    fun `player skins blend by their alpha without culling`() {
        assertEquals(DefaultSettings.TRANSLUCENT.copy(faceCulling = false), PlayerModel.BODY)
    }
}
