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

package org.libreblock.gui.rendering.chunk.entities.renderer.banner

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.entities.block.banner.BannerBlockEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModelRegistry
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.models.loader.SkeletalLoader
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalTransform
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.system.base.settings.DefaultSettings
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.texture.TextureRenderData
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.PositionOnlyMeshStruct
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Entity solid and the banner pattern are default lit, their back faces lit by the normal; per-face lit entities light back faces by the reversed normal (rendering/shaders-core). */
@Suppress("UNCHECKED_CAST")
@Test(groups = ["rendering"])
class BannerLightingTest {
    private val context: RenderContext = EntityRendererTestUtil.createContext()
    private val session = context.requireSession()

    private fun model(): BakedSkeletalModel {
        val mesh = Mesh(DummyVertexBuffer(context.system as DummyRenderSystem, PositionOnlyMeshStruct)).apply { load() }
        return BakedSkeletalModel(mesh, BakedSkeletalTransform(0, Vec3f.EMPTY, emptyMap()), 1, emptyMap())
    }

    private fun Any.load(field: String) {
        val pass = BannerBlockEntityRenderer::class.java.getDeclaredField(field).apply { isAccessible = true }.get(this)
        (pass.javaClass.getDeclaredField("instance").apply { isAccessible = true }.get(pass) as SkeletalInstance).load()
    }

    fun `banner pattern is default lit beside a per-face lit entity`() {
        context::thread.forceSet(Thread.currentThread())
        val baked = SkeletalLoader::class.java.getDeclaredField("baked").apply { isAccessible = true }.get(context.models.skeletal) as MutableMap<ResourceLocation, BakedSkeletalModel>
        for (name in listOf(BlockEntityModelRegistry.bannerBody(false), BlockEntityModelRegistry.bannerFlagBase(false), BlockEntityModelRegistry.bannerFlag(false, "base"), BlockEntityModelRegistry.bannerFlag(false, "minecraft:creeper"))) baked[name] = model()
        val banner = BannerBlockEntity(session, BlockPosition(0, 0, 25), session.registries.block[minecraft("white_banner")]!!.states.default)
        banner.patterns += BannerBlockEntity.Layer("minecraft:creeper", DyeColors.RED)
        val renderer = BannerBlockEntityRenderer(banner, context)
        for (field in listOf("body", "flag", "baseLayer")) renderer.load(field)
        val entity = model().createInstance(context).apply { load() }

        val shader = context.skeletal.lightmapShader
        val native = shader.native as DummyNativeShader
        entity.draw(LightLevel.MAX, ChatColors.WHITE.rgb())
        assertEquals(shader.perFaceLight, true)

        val layers = BannerBlockEntityRenderer::class.java.getDeclaredMethod("layers").apply { isAccessible = true }.invoke(renderer) as List<*>
        assertEquals(layers.size, 1)
        for (layer in layers) {
            val pass = layer!!.javaClass.getDeclaredField("pass").apply { isAccessible = true }.get(layer)
            (pass.javaClass.getDeclaredField("instance").apply { isAccessible = true }.get(pass) as SkeletalInstance).load()
        }
        val settings = ArrayList<RenderSettings>()
        val cutouts = ArrayList<Float>()
        val system = context.system as DummyRenderSystem
        system.onDraw = { settings += system.settings; cutouts += shader.cutout }
        renderer.draw()
        val pattern = DefaultSettings.TRANSLUCENT.copy(depthMask = false)
        assertEquals(settings.map { it.blending }, listOf(false, false, true, true))
        assertEquals(settings.map { it.faceCulling }, listOf(true, true, true, true))
        assertEquals(cutouts, listOf(0.0f, 0.0f, 0.0f, 0.0f))
        assertEquals(settings.takeLast(2), listOf(pattern, pattern))
        assertEquals(native.booleans["uPerFaceLight"], false)
        assertEquals(shader.perFaceLight, false)

        entity.draw(LightLevel.MAX, ChatColors.WHITE.rgb())
        assertEquals(native.booleans["uPerFaceLight"], true)
        assertEquals(shader.perFaceLight, true)
    }

    fun `banner pattern culls back faces`() {
        context::thread.forceSet(Thread.currentThread())
        val baked = SkeletalLoader::class.java.getDeclaredField("baked").apply { isAccessible = true }.get(context.models.skeletal) as MutableMap<ResourceLocation, BakedSkeletalModel>
        for (name in listOf(BlockEntityModelRegistry.bannerBody(false), BlockEntityModelRegistry.bannerFlagBase(false), BlockEntityModelRegistry.bannerFlag(false, "base"), BlockEntityModelRegistry.bannerFlag(false, "minecraft:creeper"))) baked[name] = model()
        val banner = BannerBlockEntity(session, BlockPosition(0, 0, 25), session.registries.block[minecraft("white_banner")]!!.states.default)
        banner.patterns += BannerBlockEntity.Layer("minecraft:creeper", DyeColors.RED)
        val renderer = BannerBlockEntityRenderer(banner, context)
        for (field in listOf("body", "flag", "baseLayer")) renderer.load(field)
        val layers = BannerBlockEntityRenderer::class.java.getDeclaredMethod("layers").apply { isAccessible = true }.invoke(renderer) as List<*>
        assertEquals(layers.size, 1)
        for (layer in layers) {
            val pass = layer!!.javaClass.getDeclaredField("pass").apply { isAccessible = true }.get(layer)
            (pass.javaClass.getDeclaredField("instance").apply { isAccessible = true }.get(pass) as SkeletalInstance).load()
        }
        val settings = ArrayList<RenderSettings>()
        val system = context.system as DummyRenderSystem
        system.onDraw = { settings += system.settings }
        renderer.draw()
        assertEquals(settings.map { it.faceCulling }, listOf(true, true, true, true))
    }

    fun `placed banner draws its missing pattern in order and dyed red`() {
        context::thread.forceSet(Thread.currentThread())
        val baked = SkeletalLoader::class.java.getDeclaredField("baked").apply { isAccessible = true }.get(context.models.skeletal) as MutableMap<ResourceLocation, BakedSkeletalModel>
        for (name in listOf(BlockEntityModelRegistry.bannerBody(false), BlockEntityModelRegistry.bannerFlagBase(false), BlockEntityModelRegistry.bannerFlag(false, "base"))) baked[name] = model()
        val textures = context.textures.static
        val atlas = TextureAtlasType.BANNER_PATTERNS
        textures.sprite(atlas, minecraft("entity/banner/base")).apply { load(context); renderData = DummyTextureRenderData }
        val missing = textures.sprite(atlas, MissingTexture.ID).apply {
            load(context)
            renderData = object : TextureRenderData by DummyTextureRenderData {
                override val shaderTextureId = 7
            }
        }
        val banner = BannerBlockEntity(session, BlockPosition(0, 0, 25), session.registries.block[minecraft("white_banner")]!!.states.default)
        val renderer = BannerBlockEntityRenderer(banner, context)
        for (field in listOf("body", "flag", "baseLayer")) renderer.load(field)
        banner.patterns += BannerBlockEntity.Layer("pack:absent", DyeColors.RED)
        val shader = context.skeletal.lightmapShader
        val passes = ArrayList<Pair<Int, Int>>()
        val scales = ArrayList<Vec2f>()
        val system = context.system as DummyRenderSystem
        system.onDraw = {
            if (system.settings.blending) {
                passes += (shader.tint.rgb to shader.texture)
                scales += shader.textureScale
            }
        }
        try {
            renderer.draw()
            assertEquals(passes, listOf((-393218 and 0xFFFFFF) to -1, (-5231066 and 0xFFFFFF) to missing.shaderId))
            assertEquals(scales, listOf(Vec2f(1.0f, 1.0f), Vec2f(1.0f, 1.0f)))

            missing.renderData = object : TextureRenderData by DummyTextureRenderData {
                override val shaderTextureId = 7
                override fun transformUV(uv: Vec2f) = Vec2f(uv.x * 0.5f, uv.y * 0.25f)
            }
            renderer.draw()
            assertEquals(scales.last(), Vec2f(0.5f, 0.25f), "the cached missing pattern override follows a texture reload")
        } finally {
            system.onDraw = null
        }
    }
}
