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

package org.libreblock.gui.rendering.camera.arm

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.SkinParts.Companion.pack
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext.FirstPersonState
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.view.person.CameraPlacement
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.entities.model.human.PlayerModel
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerModelMeshBuilder
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerRenderer.Companion.SKIN
import org.libreblock.gui.rendering.chunk.entities.model.EndCubePass
import org.libreblock.gui.rendering.chunk.entities.model.SkeletalModelBuilder
import org.libreblock.gui.rendering.chunk.entities.renderer.end.EndCubeRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityLight
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.retexture
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerMeshes
import org.libreblock.gui.rendering.glint.GlintVertexConsumer.Companion.glint
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.light.CardinalLights
import org.libreblock.gui.rendering.map.FirstPersonMapLayout
import org.libreblock.gui.rendering.models.item.DisplayContext
import org.libreblock.gui.rendering.models.item.ItemModels
import org.libreblock.gui.rendering.models.item.ItemRenderUtil.getModel
import org.libreblock.gui.rendering.models.item.ItemStackDrawer
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.gui.rendering.renderer.renderer.Renderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.shader.pack.model.PackModels
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.util.mesh.Mesh

/** First-person hands and held items of spec rendering/camera, rules 40 to 62; every pose is on world axes around the eye, which is the fog position of other/gaps-5 Part 3. */
class ArmRenderer(override val context: RenderContext) : Renderer, Drawable {
    override val framebuffer get() = context.framebuffer.world
    val shader = context.system.shader.create(libreblock("entities/player/arm")) { ArmShader(it) }
    private val itemShader = FirstPersonItemShader(context.system.shader.create(vertex = libreblock("entities/player/held_item.vsh"), fragment = libreblock("entities/features/block.fsh")))
    private val meshes = arrayOfNulls<Mesh>(2)
    private val meshKeys = arrayOfNulls<Any>(2)
    private val endCubes = arrayOfNulls<List<EndCubePass>>(2)

    override fun init(latch: AbstractLatch) {
        registerModels()
    }

    override fun postInit(latch: AbstractLatch) {
        shader.load()
        itemShader.load()
    }

    private fun registerModels() {
        val skeletal = context.models.skeletal
        val override = mapOf(SKIN to context.textures.debugTexture) // disable textures, they all dynamic

        val wide = SkeletalModelBuilder.build(PlayerMeshes.WIDE.retexture(SKIN))
        val slim = SkeletalModelBuilder.build(PlayerMeshes.SLIM.retexture(SKIN))
        skeletal.register(LEFT_ARM_WIDE, wide, override) { ArmMeshBuilder(context, Arms.LEFT) }
        skeletal.register(RIGHT_ARM_WIDE, wide, override) { ArmMeshBuilder(context, Arms.RIGHT) }

        skeletal.register(LEFT_ARM_SLIM, slim, override) { ArmMeshBuilder(context, Arms.LEFT) }
        skeletal.register(RIGHT_ARM_SLIM, slim, override) { ArmMeshBuilder(context, Arms.RIGHT) }
    }

    private fun getModel(arm: Arms, model: SkinModel): BakedSkeletalModel? {
        val name = when {
            arm == Arms.LEFT && model == SkinModel.WIDE -> LEFT_ARM_WIDE
            arm == Arms.RIGHT && model == SkinModel.WIDE -> RIGHT_ARM_WIDE
            arm == Arms.LEFT && model == SkinModel.SLIM -> LEFT_ARM_SLIM
            arm == Arms.RIGHT && model == SkinModel.SLIM -> RIGHT_ARM_SLIM
            else -> Broken()
        }

        return context.models.skeletal[name]
    }

    private fun shouldDraw(state: FirstPersonState?, player: LocalPlayerEntity) = shouldDraw(state, context.panoramic, context.camera.view.view is FirstPersonView, context.renderer[GUIRenderer]?.hudHidden != true, context.requireSession().camera.entity, player)

    override fun draw() {
        val session = context.session ?: return
        val player = session.player
        val state = context.firstPerson
        FirstPersonMapLayout.extractHandMaps(session.world.maps, player.hands.shown[Hands.MAIN.ordinal], player.hands.shown[Hands.OFF.ordinal])
        if (!shouldDraw(state, player)) {
            unloadMeshes()
            return
        }

        val firstPerson = state!!
        val partial = firstPerson.partial
        val main = player.items.inventory[Hands.MAIN]
        val off = player.items.inventory[Hands.OFF]
        val using = player.using
        if (using != null && context.camera.view.view.renderOverlays && player.items.inventory[using.hand]?.item?.identifier == UseAnimations.SPYGLASS_ITEM) return unloadMeshes()

        context.framebuffer.post.drawHand {
            val size = Vec2f(context.window.size)
            val view = HandFog.rotation(context.camera.matrix.viewMatrix)
            val projection = context.camera.matrix.perspective(context.camera.matrix.handFov, size) * view
            val hands = player.hands
            // rendering/camera rules 11 and 41: the pose of every hand turns by the view rotation at the partial tick.
            val viewRotation = viewRotation(player, partial)
            val pose = MMat4f(HandFog.pose(view, context.camera.matrix.shaking.hand)).apply {
                rotateXAssign(hands.swayPitch(viewRotation.pitch, partial).rad)
                rotateYAssign(hands.swayYaw(viewRotation.yaw, partial).rad)
            }
            val light = firstPerson.light

            val draw = UseAnimations.hands(main, off, using?.hand)
            for (hand in Hands.entries) {
                if (hand !in draw) {
                    unloadMesh(hand)
                    continue
                }
                drawHand(player, hand, MMat4f(pose), projection, partial, light)
            }
        }
    }

    private fun drawHand(player: LocalPlayerEntity, hand: Hands, matrix: MMat4f, projection: Mat4f, partial: Float, light: LightLevel) {
        val arm = hand.getArm(player.mainArm)
        val s = if (arm == Arms.RIGHT) 1.0f else -1.0f
        val stack = player.hands.shown[hand.ordinal]
        val active = player.swing.active
        val swinging = (active?.hand ?: Hands.MAIN) == hand
        val a = if (swinging) player.swing.value(partial) else 0.0f
        val type = if (active != null && active.hand == hand) active.type else null
        val v = swapScale(stack) * (1.0f - player.hands.height(hand, partial))

        if (stack == null) {
            unloadMesh(hand)
            if (hand != Hands.MAIN || player.isInvisible) return
            HandTransforms.arm(matrix, s, type, a, v)
            drawArm(player, arm, matrix, projection, light)
            return
        }
        if (FirstPersonMapLayout.hasMapId(stack)) {
            unloadMesh(hand)
            val packedLight = EntityLight.pack(light)
            if (hand == Hands.MAIN && player.hands.shown[Hands.OFF.ordinal] == null) {
                val base = twoHandedMapBase(
                    player,
                    matrix.unsafe,
                    partial,
                    v,
                    a,
                    active?.hand,
                    mapSwingType(active?.type),
                )
                if (!player.isInvisible) {
                    drawArm(player, Arms.RIGHT, MMat4f().apply { set(FirstPersonMapLayout.twoHandedHoldingArmMatrix(base.matrix, 1.0f)) }, projection, light)
                    drawArm(player, Arms.LEFT, MMat4f().apply { set(FirstPersonMapLayout.twoHandedHoldingArmMatrix(base.matrix, -1.0f)) }, projection, light)
                }
                drawMap(FirstPersonMapLayout.twoHandedMapMatrix(base, a), projection, stack, packedLight)
            } else {
                val swingOnHand = active?.hand == hand
                val swingType = mapSwingType(type)
                if (!player.isInvisible) {
                    val armMatrix = FirstPersonMapLayout.oneHandedArmMatrix(matrix.unsafe, s, v, a, swingOnHand, swingType)
                    drawArm(player, arm, MMat4f().apply { set(armMatrix) }, projection, light)
                }
                val mapMatrix = FirstPersonMapLayout.oneHandedMapMatrix(matrix.unsafe, s, v, a, swingOnHand, swingType)
                drawMap(mapMatrix, projection, stack, packedLight)
            }
            return
        }
        pose(player, hand, stack, matrix, s, type, a, v, partial)
        drawItem(player, hand, arm, stack, matrix, projection, light)
    }

    private fun mapSwingType(type: SwingTypes?) = when (type) {
        SwingTypes.WHACK -> FirstPersonMapLayout.SwingType.WHACK
        SwingTypes.STAB -> FirstPersonMapLayout.SwingType.STAB
        else -> FirstPersonMapLayout.SwingType.NONE
    }

    private fun drawMap(matrix: Mat4f, projection: Mat4f, stack: ItemStack, packedLight: Int) {
        val session = context.session ?: return
        val mapId = stack.components.mapId ?: return
        val record = session.world.maps[mapId]
        context.mapDrawer?.draw(
            matrix = matrix,
            viewProjection = projection,
            packedLight = packedLight,
            mapId = mapId,
            record = record,
            frameOnly = false,
            handBackground = true,
        )
    }

    /** Rules 54 to 62. */
    private fun pose(player: LocalPlayerEntity, hand: Hands, stack: ItemStack, matrix: MMat4f, s: Float, type: SwingTypes?, a: Float, v: Float, partial: Float) {
        val using = player.using?.takeIf { it.hand == hand }
        val (animation, duration) = UseAnimations.of(stack, player.session.registries)
        val remaining = using?.remaining ?: 0
        val time = duration - (remaining - partial + 1.0f)
        if (HandTransforms.spinPose(stack.item.identifier == UseAnimations.CROSSBOW_ITEM, using != null && remaining > 0, player.isRiptideAttacking)) return HandTransforms.spinAttack(matrix, s, v)
        if (stack.item.identifier == UseAnimations.CROSSBOW_ITEM) {
            val charged = UseAnimations.isChargedCrossbow(stack)
            HandTransforms.itemArm(matrix, s, v)
            if (using != null && remaining > 0 && !charged) {
                HandTransforms.crossbowCharge(matrix, s, time, UseAnimations.chargeTicks(stack, player.random, player.session.registries))
            } else {
                HandTransforms.itemSwing(matrix, s, type, a)
                if (charged && a < 0.001f && hand == Hands.MAIN) HandTransforms.crossbowCharged(matrix, s)
            }
            return
        }
        if (using == null || remaining <= 0) {
            HandTransforms.itemArm(matrix, s, v)
            HandTransforms.itemSwing(matrix, s, type, a)
            return
        }
        when (animation) {
            UseAnimations.EAT, UseAnimations.DRINK -> HandTransforms.eat(matrix, s, remaining - partial + 1.0f, duration, v)
            UseAnimations.SPEAR -> {
                matrix.translateAssign(s * 0.56f, -0.52f, -0.72f)
                spearUse(stack, time)?.let { SpearAnimation.firstPersonUse(matrix, s, it, SpearAnimation.hitFeedback(if (player.lastKineticHit < 0) 0.0f else player.session.world.time.age - player.lastKineticHit + partial)) }
            }

            else -> {
                HandTransforms.itemArm(matrix, s, v)
                when (animation) {
                    UseAnimations.BLOCK -> HandTransforms.block(matrix, s, stack.item.identifier == UseAnimations.SHIELD)
                    UseAnimations.BOW -> HandTransforms.bow(matrix, s, time)
                    UseAnimations.TRIDENT -> HandTransforms.trident(matrix, s, time)
                    UseAnimations.BRUSH -> HandTransforms.brush(matrix, s > 0.0f, HandTransforms.brushAngle(remaining, partial))
                    UseAnimations.BUNDLE -> HandTransforms.whack(matrix, s, a)
                    else -> Unit
                }
            }
        }
    }

    private fun spearUse(stack: ItemStack, time: Float): SpearAnimation.Use? {
        if (time <= 0.0f) return null
        val kinetic = ItemData.kineticWeaponData(stack) ?: return null
        return SpearAnimation.Use(time, kinetic.delay, kinetic.dismount ?: 0, kinetic.knockback ?: 0, kinetic.damage ?: 0)
    }

    private fun swapScale(stack: ItemStack?): Float = swapScale(context.models.item.models, stack)

    private fun drawArm(player: LocalPlayerEntity, arm: Arms, matrix: MMat4f, projection: Mat4f, light: LightLevel) {
        val skin = context.textures.skins.getSkin(player, async = true) ?: return
        val texture = skin.texture.takeIf { it.state == DynamicTextureState.LOADED }
        val model = getModel(arm, skin.model) ?: return

        context.system.set(PlayerModel.BODY)
        val parts = player.skinParts.pack() or PlayerModelMeshBuilder.BASE_BIT
        val layer = texture?.shaderId ?: context.textures.debugTexture.shaderId
        HandTransforms.armRoll(matrix, if (arm == Arms.RIGHT) 1.0f else -1.0f)
        context.packModels?.let { models ->
            models.begin()
            val added = models.player(
                model.mesh, null, matrix.unsafe, layer, light.index, RGBAColor(0xFF, 0xFF, 0xFF, 0xFF), OverlayTexture.NO_OVERLAY, PackModels.PlayerPart.BODY, false,
                PlayerModel.BODY, hand = projection,
            ) { PlayerModelMeshBuilder.shown(it, parts) }
            if (added && models.flush()) return
        }
        shader.use()
        shader.skinParts = parts
        shader.texture = layer
        shader.tint = context.light.map.buffer[light.index]
        context.session?.world?.dimension?.let { shader.lights = CardinalLights.of(it) }

        shader.transform = projection * matrix.unsafe
        shader.fogTransform = matrix.unsafe
        model.mesh.draw()
    }

    private fun drawItem(player: LocalPlayerEntity, hand: Hands, arm: Arms, stack: ItemStack, matrix: MMat4f, projection: Mat4f, light: LightLevel) {
        val left = arm == Arms.LEFT
        val models = context.models.item.models
        var blending = true
        var culled = false
        var zOffset = false
        val mesh = if (models.loaded) {
            val state = models.resolve(stack, if (left) DisplayContext.FIRST_PERSON_LEFT_HAND else DisplayContext.FIRST_PERSON_RIGHT_HAND, player, player.id + if (left) 3 else 4)
            blending = ItemFeature.blended(state)
            culled = ItemFeature.culled(state)
            zOffset = ItemFeature.zOffset(state)
            mesh(hand, Pair(state.context, state.identity)) { builder -> ItemStackDrawer.world(context, state, stack, Vec3f.EMPTY, builder, diffuse = true) }
        } else {
            val model = stack.item.getModel(context.requireSession()) ?: return
            val display = model.getDisplay(if (left) DisplayPositions.FIRST_PERSON_LEFT_HAND else DisplayPositions.FIRST_PERSON_RIGHT_HAND)
            if (display != null) {
                val rotation = display.rotation
                HandTransforms.display(matrix, left, floatArrayOf(Math.toDegrees(rotation.x.toDouble()).toFloat(), Math.toDegrees(rotation.y.toDouble()).toFloat(), Math.toDegrees(rotation.z.toDouble()).toFloat()), floatArrayOf(display.translation.x, display.translation.y, display.translation.z), floatArrayOf(display.scale.x, display.scale.y, display.scale.z))
            } else {
                matrix.translateAssign(-0.5f, -0.5f, -0.5f)
            }
            mesh(hand, stack) { builder -> model.render(Vec3f.EMPTY, builder.glint(model.glint(stack, context.session?.tags)), stack, context.tints.getItemTint(stack, player)) }
        } ?: return

        context.system.set(ItemFeature.settings(blending, culled))
        val layered = if (zOffset) ItemFeature.layered(matrix.unsafe) else matrix.unsafe
        if (!ItemStackDrawer.drawPack(context, mesh, layered, matrix.unsafe, light, blending, culled, projection, resolved = models.loaded)) {
            itemShader.use()
            itemShader.projection = projection
            itemShader.matrix = layered
            itemShader.light = light.index
            itemShader.diffuse = models.loaded
            context.session?.world?.dimension?.let { itemShader.lights = CardinalLights.of(it) }
            ItemStackDrawer.drawMesh(mesh, matrix.unsafe)
        }
        val cubes = endCubes[hand.ordinal]?.takeIf { it.isNotEmpty() } ?: return
        EndCubeRenderer.drawItems(context, matrix.unsafe, cubes, projection)
    }

    /** The cached item mesh of [hand], rebuilt when [key] changes; the resolved model's identity changes with the compass and clock needles. */
    private fun mesh(hand: Hands, key: Any, build: (BlockMeshBuilder) -> Unit): Mesh? {
        meshes[hand.ordinal]?.let { if (meshKeys[hand.ordinal] == key) return it }
        unloadMesh(hand)
        val builder = BlockMeshBuilder(context, emission = true)
        build(builder)
        endCubes[hand.ordinal] = builder.endCubes.toList()
        val mesh = builder.bakeOrNull() ?: return null
        mesh.load()
        meshes[hand.ordinal] = mesh
        meshKeys[hand.ordinal] = key
        return mesh
    }

    private fun unloadMesh(hand: Hands) {
        meshes[hand.ordinal]?.dispose()
        meshes[hand.ordinal] = null
        meshKeys[hand.ordinal] = null
        endCubes[hand.ordinal] = null
    }

    private fun unloadMeshes() {
        for (hand in Hands.entries) unloadMesh(hand)
    }

    override fun unload() = unloadMeshes()

    data class ViewRotation(val yaw: Float, val pitch: Float)

    companion object : RendererBuilder<ArmRenderer> {
        /** rendering/camera rules 11 and 41: the local player's view yaw and pitch at the partial tick. */
        fun viewRotation(player: LocalPlayerEntity, partial: Float): ViewRotation {
            val old = player.physics.oldRotation
            val current = player.physics.rotation
            return ViewRotation(
                yaw = CameraPlacement.rotation(partial, old, current).yaw,
                pitch = FirstPersonMapLayout.interpolatedPitch(old.pitch, current.pitch, partial),
            )
        }

        /** rendering/maps rules 19 and 23.2: the two-handed map tilt uses the player's interpolated pitch. */
        fun twoHandedMapBase(
            player: LocalPlayerEntity,
            basePose: Mat4f,
            partial: Float,
            h: Float,
            w: Float,
            swingHand: Hands?,
            swingType: FirstPersonMapLayout.SwingType,
        ): FirstPersonMapLayout.TwoHandedBase = FirstPersonMapLayout.twoHandedBase(
            basePose,
            viewRotation(player, partial).pitch,
            h,
            w,
            swingHand,
            swingType,
        )

        private val LEFT_ARM_WIDE = libreblock("left_arm_wide")
        private val RIGHT_ARM_WIDE = libreblock("right_arm_wide")
        private val LEFT_ARM_SLIM = libreblock("left_arm_slim")
        private val RIGHT_ARM_SLIM = libreblock("right_arm_slim")
        private const val SPEAR_SWAP_SCALE = 1.95f

        /** The item's model swap animation scale, falling back to legacy spears. */
        fun swapScale(models: ItemModels?, stack: ItemStack?): Float {
            if (stack == null) return 1.0f
            if (models != null && models.loaded) return models.swapAnimationScale(stack)
            return if (UseAnimations.isSpear(stack)) SPEAR_SWAP_SCALE else 1.0f
        }

        fun shouldDraw(state: FirstPersonState?, panoramic: Boolean, firstPerson: Boolean, hud: Boolean, camera: Entity, player: LocalPlayerEntity) = state != null && !panoramic && shouldDraw(firstPerson, hud, camera, player)

        /** Rule 40; only the sleeping test reads the camera entity (rendering/first-person-light 12 and 13). */
        fun shouldDraw(firstPerson: Boolean, hud: Boolean, camera: Entity, player: LocalPlayerEntity): Boolean {
            if (!firstPerson) return false
            if (camera is LivingEntity && camera.isSleeping) return false
            if (!hud) return false
            return !player.isLocalSpectator
        }

        override fun build(context: RenderContext) = ArmRenderer(context)
    }
}
