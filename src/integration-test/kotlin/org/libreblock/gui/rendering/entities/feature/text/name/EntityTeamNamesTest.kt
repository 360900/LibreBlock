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

package org.libreblock.gui.rendering.entities.feature.text.name

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import java.util.UUID
import kotlin.time.TimeSource.Monotonic.markNow
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.block.MobSpawnerBlockEntity
import org.libreblock.data.entities.block.SpawnerEntity
import org.libreblock.data.entities.block.trial.TrialSpawnerBlockEntity
import org.libreblock.data.entities.entities.AgeableMob
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LightningBolt
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.TamableAnimal
import org.libreblock.data.entities.entities.animal.Sniffer
import org.libreblock.data.entities.entities.animal.water.ZombieNautilus
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.entities.entities.decoration.Painting
import org.libreblock.data.entities.entities.display.BlockDisplayEntity
import org.libreblock.data.entities.entities.display.ItemDisplayEntity
import org.libreblock.data.entities.entities.display.TextDisplayEntity
import org.libreblock.data.entities.entities.item.FallingBlockEntity
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.entities.entities.item.OminousItemSpawner
import org.libreblock.data.entities.entities.monster.EvokerFangs
import org.libreblock.data.entities.entities.monster.raid.Illusioner
import org.libreblock.data.entities.entities.npc.villager.data.VillagerData
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.Motif
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.TrialSpawnerStates
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.entities.variants.MobVariant
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.scoreboard.NameTagVisibilities
import org.libreblock.data.scoreboard.ScoreboardObjective
import org.libreblock.data.scoreboard.ScoreboardPositions
import org.libreblock.data.scoreboard.ScoreboardScore
import org.libreblock.data.scoreboard.TeamCollisionRules
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.scoreboard.team.TeamFormatting
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.hover.EntityHoverEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors.BLUE
import org.libreblock.data.text.formatting.color.ChatColors.GREEN
import org.libreblock.data.text.formatting.color.ChatColors.RED
import org.libreblock.data.text.formatting.color.ChatColors.WHITE
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.createEntity
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.setInvisible
import org.libreblock.gui.rendering.entities.PickupAnimations
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.model.code.EntityLight
import org.libreblock.gui.rendering.entities.renderer.DummyEntityRenderer
import org.libreblock.gui.rendering.entities.renderer.EntityDisplay
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.EvokerFangsRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.ItemFrameRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.LightningBoltRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.PaintingRenderer
import org.libreblock.gui.rendering.entities.renderer.display.BlockDisplayRenderer
import org.libreblock.gui.rendering.entities.renderer.display.ItemDisplayRenderer
import org.libreblock.gui.rendering.entities.renderer.display.TextDisplayRenderer
import org.libreblock.gui.rendering.entities.renderer.item.FallingBlockEntityRenderer
import org.libreblock.gui.rendering.entities.renderer.item.ItemEntityRenderer
import org.libreblock.gui.rendering.entities.renderer.item.OminousItemSpawnerRenderer
import org.libreblock.gui.rendering.entities.renderer.living.aquatic.NautilusRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.IllagerRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.types.empty.EmptyCodeRenderer
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.gui.atlas.textures.CodeTexturePart
import org.libreblock.gui.rendering.models.block.state.builder.BuiltModel
import org.libreblock.gui.rendering.models.block.state.render.property.FullBlockPropertyRenderer
import org.libreblock.gui.rendering.models.item.ItemDefinition
import org.libreblock.gui.rendering.models.item.ItemModelNode
import org.libreblock.gui.rendering.particle.types.ItemPickupParticle
import org.libreblock.gui.rendering.post.EntityOutline
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.varInt
import org.libreblock.protocol.packets.s2c.play.scoreboard.format.BlankFormat
import org.libreblock.protocol.packets.s2c.play.scoreboard.format.FixedFormat
import org.libreblock.protocol.packets.s2c.play.scoreboard.format.StyledFormat
import org.libreblock.protocol.packets.s2c.play.scoreboard.objective.CreateObjectiveS2CP.ObjectiveUnits
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.test.testEntryGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** rendering/entity-team-names */
@Test(groups = ["entities", "rendering"])
class EntityTeamNamesTest {
    private class Scene {
        val render = EntityRendererTestUtil.create()
        val session = render.session
        val board = session.scoreboard
        val red = Team("R", TeamFormatting(TextComponent("Red"), TextComponent("["), TextComponent("]"), RED.rgb()))
        val blue = Team("B", TeamFormatting(TextComponent("Blue"), color = BLUE.rgb()))
        val points = ScoreboardObjective("points", TextComponent("Points"))
        val view = render.context.camera.view.view as FirstPersonView
        val language = mutableMapOf(
            "entity.minecraft.pig" to "Pig", "entity.minecraft.wolf" to "Wolf", "entity.minecraft.horse" to "Horse",
            "entity.minecraft.rabbit" to "Rabbit", "entity.minecraft.killer_bunny" to "The Killer Bunny",
            "entity.minecraft.villager.none" to "Villager", "entity.minecraft.villager.librarian" to "Librarian",
            "entity.minecraft.zombie_villager" to "Zombie Villager", "entity.minecraft.falling_block_type" to "Falling %s",
            "block.minecraft.sand" to "Sand", "block.minecraft.gravel" to "Gravel", "item.minecraft.stick" to "Stick",
            "entity.minecraft.armor_stand" to "Armor Stand", "entity.minecraft.mannequin" to "Mannequin",
            "entity.minecraft.mannequin.label" to "NPC",
        )
        private var id = 17

        init {
            session.registries.parent = CreativeTestUtil.vanilla
            session.language = LanguageFile("en_us", Namespaces.MINECRAFT, language)
            board.teams["R"] = red
            board.teams["B"] = blue
            board.positions[ScoreboardPositions.BELOW_NAME] = points
            render.context.font = FontManager(Font(emptyList(), EmptyCodeRenderer(5.0f)))
            render.context.textures::whiteTexture.forceSet(CodeTexturePart(DummyTexture(), size = Vec2i(16, 16)))
        }

        /** The renderer takes the flag from the HUD once per frame. */
        fun hud(visible: Boolean) = render::hudHidden.forceSet(!visible)

        fun world(type: String, name: String? = null, team: Team? = red, uuid: UUID = UUID(0, id.toLong())): EntityRenderer<*> {
            val entity = session.registries.entityType[minecraft(type)]!!.build(session, Vec3d.EMPTY, EntityRotation.EMPTY, null, uuid)!!
            entity.init()
            session.world.entities.add(id++, uuid, entity)
            if (team != null) board.join(team, uuid.toString())
            entity.data[Entity.CUSTOM_NAME_VISIBLE_DATA] = true
            entity.data[Entity.CUSTOM_NAME_DATA] = name?.let { TextComponent(it) }
            return DummyEntityRenderer(render, entity)
        }

        fun kai(): Entity {
            val player = render.createEntity(RemotePlayerEntity)
            player.additional.name = "Kai"
            session.world.entities.add(id++, UUID(1L, 2L), player)
            board.join(red, "Kai")
            board.join(blue, player.uuid.toString())
            return player
        }

        fun spawn(type: String, data: JsonObject, trial: Boolean = false): Entity? {
            val input = mapOf("entity" to (mapOf("id" to "minecraft:$type", "CustomNameVisible" to 1.toByte()) + data))
            if (trial) {
                val block = TestBlocks.TestBlock(minecraft("trial_spawner"))
                val state = BlockState(block, mapOf(BlockProperties.TRIAL_SPAWNER_STATE to TrialSpawnerStates.ACTIVE), BlockStateFlags.of(block))
                val spawner = TrialSpawnerBlockEntity(session, BlockPosition(2, 64, 0), state)
                spawner.load(mapOf("spawn_data" to input))
                spawner.prepareRender()
                return spawner.displayEntity?.entity
            }
            val spawner = MobSpawnerBlockEntity(session, BlockPosition(20, 0, 0), TestBlocks.TestBlock(minecraft("spawner")).states.default)
            spawner.load(mapOf("SpawnData" to input))
            spawner.prepareRender()
            val built = spawner.displayEntity
            spawner.prepareRender()
            assertSame(spawner.displayEntity, built)
            return built?.entity
        }

        fun display(type: String, data: JsonObject, trial: Boolean = false) = DummyEntityRenderer(render, spawn(type, data, trial)!!).apply {
            display = EntityDisplay().apply {
                position = SpawnerEntity.position(data)
                light = LightLevel(1, 7)
                draw(BlockEntityRenderLogic.spawnerTransform(37.0f, entity.dimensions.x, entity.dimensions.y))
            }
        }

        fun submit(entity: EntityRenderer<*>): EntityDrawer {
            entity.updateVisibility(EntityVisibilityLevels.VISIBLE)
            entity.name.compute()
            return EntityDrawer(render).also { entity.name.collect(it) }
        }

        fun stack(type: String, vararg components: Pair<String, Any>) = ItemStack(session.registries.item[minecraft(type)]!!,
            components = ItemComponents(added = components.associate { minecraft(it.first) to it.second }))

        fun score(renderer: EntityRenderer<*>, value: Int = 3) = ScoreboardScore(red, value, TextComponent("Other", BLUE)).also {
            points.scores[renderer.entity.uuid.toString()] = it
        }
    }

    private val uuid = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff")
    private val words = intArrayOf(1, 2, 3, -1)
    private val shared = UUID.fromString("00000001-0000-0002-0000-0003ffffffff")
    private val spider = mapOf("Team" to "R", "CustomName" to "C", "UUID" to words)

    private fun EntityRenderer<*>.main(expected: String?, color: RGBAColor? = RED) {
        name.extract()
        val text = name.text
        assertEquals(text?.message, expected)
        if (expected != null) for (i in 1..expected.length) assertEquals(text!!.getTextAt(i).color, color, "$expected at $i")
    }

    private fun EntityRenderer<*>.owner(owner: Entity, tame: Boolean = true) {
        entity.data[19] = owner.uuid
        entity.data[18] = if (tame) 4 else 0
    }

    private fun EntityRenderer<*>.target(value: Boolean = true) {
        val target = if (value) EntityTarget(Vec3d.EMPTY, 2.0, Directions.DOWN, entity) else null
        entity.session.camera.target::target.forceSet(DataObserver(target))
    }

    private fun EntityRenderer<*>.limits(main: Double, below: Double) {
        val attributes = (entity as LivingEntity).attributes
        attributes.getOrCreate(MinecraftAttributes.NAME_TAG_DISTANCE).base = main
        attributes.getOrCreate(MinecraftAttributes.BELOW_NAME_DISTANCE).base = below
    }

    private fun EntityRenderer<*>.lines(main: String?, secondary: String? = "3 Points", color: RGBAColor? = RED) {
        main(main, color)
        val text = score.text
        assertEquals(text?.message, secondary)
        if (secondary != null) for (i in 1..secondary.length) {
            val part = text!!.getTextAt(i)
            assertEquals(part.color, if (secondary == "Here") BLUE else null)
            assertEquals(FormattingCodes.ITALIC in part.formatting, secondary == "Here")
        }
        assertEquals(name.offset, if (secondary == null) 0.0f else 0.25875f, 1e-6f)
    }

    fun `only the exact spawn UUID joins and current decoration is read every time`() = with(Scene()) {
        val pig = world("pig", "Pip", null, uuid)
        assertEquals(pig.entity.id, 17)
        for (wrong in listOf("Pip", "17", uuid.toString().uppercase())) {
            board.join(red, wrong)
            pig.main("Pip", null)
            board.leave(red, wrong)
        }
        board.join(red, uuid.toString())
        pig.main("[Pip]")
        red.formatting = red.formatting.copy(prefix = TextComponent("A"), suffix = null, color = BLUE.rgb())
        pig.main("APip", BLUE)
        pig.entity.data[Entity.CUSTOM_NAME_DATA] = null
        pig.main("APig", BLUE)
        assertSame(pig.entity.team, red)
    }

    fun `a glowing tamed animal takes the colour of its resolved team`() = with(Scene()) {
        val wolf = world("wolf", team = null)
        val player = kai()
        wolf.owner(player)
        assertEquals(EntityOutline.color(wolf.entity), 0)
        wolf.entity.data[Entity.FLAGS_DATA] = 0x40
        assertEquals(EntityOutline.color(wolf.entity), 0xFFFF5555.toInt())
        val plain = Team("W", TeamFormatting(TextComponent("White")))
        board.teams["W"] = plain
        board.join(plain, wolf.entity.uuid.toString())
        assertEquals(EntityOutline.color(wolf.entity), 0xFFFFFFFF.toInt())
        board.leave(plain, wolf.entity.uuid.toString())
        session.world.entities.remove(player)
        assertEquals(EntityOutline.color(wolf.entity), 0xFFFFFFFF.toInt())
    }

    fun `an invisible tamed animal is seen by the team of its owner`() = with(Scene()) {
        val wolf = world("wolf", team = null)
        wolf.entity.setInvisible(true)
        board.join(red, session.player.additional.name)
        assertFalse(wolf.entity.isVisibleTo(session.player))
        wolf.owner(kai())
        assertTrue(wolf.entity.isVisibleTo(session.player))
        board.join(blue, wolf.entity.uuid.toString())
        assertFalse(wolf.entity.isVisibleTo(session.player))
    }

    fun `ultimate player then direct membership then owner unloaded`() = with(Scene()) {
        val wolf = world("wolf", team = null)
        val parent = world("wolf", team = blue)
        val player = kai()
        wolf.owner(parent.entity)
        parent.owner(player)
        val key = wolf.entity.uuid.toString()
        score(wolf)
        score(parent, 8)
        wolf.lines("[Wolf]")
        board.join(blue, key)
        wolf.lines("Wolf", color = BLUE)
        board.leave(blue, key)
        session.world.entities.remove(player)
        wolf.lines("Wolf", color = null)
        assertEquals(wolf.entity.uuid.toString(), key)
    }

    fun `untamed unresolved cyclic and nonterminal owners`() = with(Scene()) {
        val wolf = world("wolf", team = null)
        val parent = world("wolf")
        wolf.owner(kai(), false)
        wolf.main("Wolf", null)
        wolf.owner(parent.entity)
        parent.owner(wolf.entity)
        wolf.main("Wolf", null)
        wolf.owner(world("pig").entity)
        wolf.main("[Wolf]")
        for (type in listOf("vex", "camel", "trader_llama", "item")) {
            wolf.owner(world(type).entity)
            wolf.main("Wolf", null)
        }
    }

    fun `untamed intermediary team is ignored and player profile controls admission`() = with(Scene()) {
        val wolf = world("wolf", team = null)
        val cat = world("cat", team = blue)
        cat.owner(kai(), false)
        wolf.owner(cat.entity)
        wolf.main("[Wolf]")
        red.visibility.name = NameTagVisibilities.NEVER
        wolf.main(null)
        board.leave(red, "Kai")
        wolf.main("Wolf", null)
        assertNull(wolf.entity.team)
    }

    fun `spawner owner resolution retries and does not grant horses a team`() = with(Scene()) {
        for (trial in listOf(false, true)) {
            val wolf = display("wolf", mapOf("Owner" to words), trial)
            val horse = display("horse", mapOf("Owner" to words, "Tame" to 1), trial)
            assertTrue((wolf.entity as TamableAnimal).isTamed)
            wolf.main("Wolf", null)
            horse.main("Horse", null)
            val pig = world("pig", uuid = shared)
            wolf.main("[Wolf]")
            horse.main("Horse", null)
            session.world.entities.remove(pig.entity)
            wolf.main("Wolf", null)
            horse.main("Horse", null)
        }
    }

    fun `string owner lengths and earlier team join`() = with(Scene()) {
        world("pig", uuid = uuid)
        display("wolf", mapOf("Owner" to uuid.toString())).main("[Wolf]")
        display("wolf", mapOf("Owner" to "")).main("Wolf", null)
        assertNull(spawn("wolf", mapOf("UUID" to words, "Owner" to "Kai", "Team" to "R")))
        assertSame(board.getTeam(shared.toString()), red)
    }

    fun `spawner UUID needs a four integer array rather than a string or list`() = with(Scene()) {
        for (raw in listOf(shared.toString(), words.toList(), words.copyOf(3))) {
            val mob = display("cave_spider", spider + ("UUID" to raw))
            assertEquals(mob.entity.uuid!!.version(), 4)
            mob.main("[C]")
            assertNull(board.getTeam(shared.toString()))
        }
    }

    fun `generated UUID joins once and depth first passengers change only the root label`() = with(Scene()) {
        val generated = display("cave_spider", spider - "UUID")
        assertEquals(generated.entity.uuid!!.version(), 4)
        assertEquals(generated.entity.uuid!!.variant(), 2)
        generated.main("[C]")
        board.leave(red, generated.entity.uuid.toString())
        generated.main("C", null)
        val passenger = spider + mapOf("id" to "minecraft:pig", "Team" to "B", "CustomName" to "P", "CustomNameVisible" to 1)
        val root = display("cave_spider", spider + ("Passengers" to listOf(passenger)))
        assertEquals(root.entity.uuid, shared)
        root.main("C", BLUE)
        assertNull(session.world.entities[shared])
    }

    fun `spawner join affects world entity next extraction`() = with(Scene()) {
        val pig = world("pig", "Pip", blue, shared)
        pig.main("Pip", BLUE)
        val cave = display("cave_spider", spider)
        cave.main("[C]")
        assertEquals(pig.name.text?.message, "Pip")
        pig.main("[Pip]")
        cave.main("[C]")
        assertTrue(shared.toString() !in blue.members)
    }

    fun `rabbit name is supplied on load only and does not grant visibility`() = with(Scene()) {
        val world = world("rabbit")
        world.entity.data[18] = 99
        world.main("[Rabbit]")
        for (trial in listOf(false, true)) {
            val data = mapOf("Team" to "R", "RabbitType" to 99)
            display("rabbit", data, trial).main("[The Killer Bunny]")
            display("rabbit", data + ("CustomName" to ""), trial).main("[]")
            val named = display("rabbit", data + ("CustomName" to mapOf("text" to "B", "color" to "blue")), trial)
            named.name.extract()
            val text = named.name.text!!
            assertEquals(text.message, "[B]")
            assertEquals((1..3).map { text.getTextAt(it).color }, listOf(RED, BLUE, RED))
            display("rabbit", data - "RabbitType", trial).main("[Rabbit]")
            display("rabbit", data + ("CustomNameVisible" to 0), trial).main(null)
        }
    }

    fun `hud hidden keeps non-living names`() = with(Scene()) {
        hud(false)
        world("item", "Drop").main("[Drop]")
        world("pig", "Pip", team = null).main(null)
    }

    fun `profession is used only for villagers and only without a custom name`() = with(Scene()) {
        val villager = world("villager")
        val zombie = world("zombie_villager")
        for ((job, label) in listOf("librarian" to "Librarian", "none" to "Villager")) {
            val data = VillagerData(minecraft("plains"), session.registries.villagerProfession[minecraft(job)]!!, 1)
            villager.entity.data[19] = data
            zombie.entity.data[21] = data
            villager.main("[$label]")
            zombie.main("[Zombie Villager]")
        }
        villager.entity.data[Entity.CUSTOM_NAME_DATA] = TextComponent("V")
        villager.main("[V]")
        zombie.main("[Zombie Villager]")
    }

    fun `falling block and dropped item use carried block and base item names`() = with(Scene()) {
        val falling = world("falling_block")
        falling.entity.setObjectData(session.registries.blockState.getId(session.registries.block[minecraft("sand")]!!.states.default))
        falling.main("[Falling Sand]")
        falling.entity.data[Entity.CUSTOM_NAME_DATA] = TextComponent("S")
        falling.main("[S]")
        val item = world("item")
        item.entity.data[ItemEntity.ITEM_DATA] = stack("stick", "custom_name" to "Stick A")
        item.main("[Stick]")
        item.entity.data[ItemEntity.ITEM_DATA] = ItemStack(stack("stick").item, components = ItemComponents(removed = setOf(minecraft("item_name"))))
        item.main("[]")
        item.entity.data[Entity.CUSTOM_NAME_DATA] = TextComponent("Drop")
        item.main("[Drop]")
    }

    fun `both spawners read profession block state and item with defaults`() = with(Scene()) {
        for (trial in listOf(false, true)) {
            val data = mapOf("Team" to "R")
            display("villager", data, trial).main("[Villager]")
            display("falling_block", data, trial).main("[Falling Sand]")
            display("item", data, trial).main(null)
            display("villager", data + ("VillagerData" to mapOf("profession" to "minecraft:librarian")), trial).main("[Librarian]")
            display("falling_block", data + ("BlockState" to "minecraft:gravel"), trial).main("[Falling Gravel]")
            val stick = mapOf("id" to "minecraft:stick", "components" to mapOf("minecraft:custom_name" to "A"))
            display("item", data + ("Item" to stick), trial).main("[Stick]")
        }
    }

    fun `armor stand and mannequin use type names regardless of skin profile`() = with(Scene()) {
        world("armor_stand").main("[Armor Stand]")
        val mannequin = world("mannequin")
        mannequin.entity.data[17] = mapOf("username" to "Kai")
        mannequin.main("[Mannequin]")
    }

    fun `prefix name children and suffix inherit independently including explicit white`() = with(Scene()) {
        val pig = world("pig")
        red.formatting = red.formatting.copy(prefix = TextComponent("P", BLUE).bold(), suffix = TextComponent("S"))
        val child = mapOf("text" to "x", "color" to "green", "italic" to true)
        pig.entity.data[Entity.CUSTOM_NAME_DATA] = ChatComponent.of(mapOf("text" to "N", "color" to "white", "extra" to listOf(child)))
        pig.name.extract()
        val text = pig.name.text!!
        assertEquals(text.message, "PNxS")
        val runs = (1..4).map { text.getTextAt(it) }
        assertEquals(runs.map { it.color }, listOf(BLUE, WHITE, GREEN, RED))
        assertEquals(runs.map { FormattingCodes.BOLD in it.formatting }, listOf(true, false, false, false))
        assertEquals(runs.map { FormattingCodes.ITALIC in it.formatting }, listOf(false, false, true, false))
        val root = text.getTextAt(0)
        assertEquals(root.insertion, pig.entity.uuid.toString())
        val hover = root.hoverEvent as EntityHoverEvent
        assertEquals(hover.uuid, pig.entity.uuid)
        assertEquals(hover.type, minecraft("pig"))
        assertEquals(hover.name?.message, "Nx")
    }

    fun `empty custom name retains precisely the supplied uncolored affixes`() = with(Scene()) {
        red.formatting = red.formatting.copy(color = null, prefix = TextComponent("< "), suffix = TextComponent(">"))
        world("pig", "").main("< >", null)
    }

    fun `translation argument keeps its style`() = with(Scene()) {
        val click = mapOf("action" to "copy_to_clipboard", "value" to "test")
        val arg = mapOf("text" to "A", "color" to "blue", "click_event" to click)
        val name = ChatComponent.of(mapOf("translate" to "%s", "with" to listOf(arg), "click_event" to click,
            "extra" to listOf(mapOf("text" to "B", "click_event" to click))), session.language)
        val pig = world("pig")
        pig.entity.data[Entity.CUSTOM_NAME_DATA] = name
        pig.name.extract()
        val text = pig.name.text!!
        assertEquals(text.message, "[AB]")
        assertEquals((1..4).map { text.getTextAt(it).color }, listOf(RED, BLUE, RED, RED))
    }

    fun `team visibility and decoration change independently on pigs and stands`() = with(Scene()) {
        val pig = world("pig", "Pip")
        val stand = world("armor_stand", "Stand")
        red.formatting = red.formatting.copy(prefix = null, suffix = null, color = null)
        pig.main("Pip", null)
        stand.main("Stand", null)
        red.visibility.name = NameTagVisibilities.NEVER
        pig.main(null)
        stand.main("Stand", null)
        red.formatting = red.formatting.copy(prefix = TextComponent("["), suffix = TextComponent("]"), color = RED.rgb())
        pig.main(null)
        stand.main("[Stand]")
    }

    fun `friendly invisibility is read on each extraction and unrelated team edits do nothing`() = with(Scene()) {
        val pig = world("pig", "Pip")
        board.join(red, session.player.additional.name)
        pig.entity.setInvisible(true)
        for (enabled in listOf(false, true, false)) {
            red.visibility.invisibleTeam = enabled
            pig.main(if (enabled) "[Pip]" else null)
        }
        pig.entity.setInvisible(false)
        red.formatting = red.formatting.copy(name = TextComponent("New", BLUE))
        pig.main("[Pip]")
        red.friendlyFire = !red.friendlyFire
        pig.main("[Pip]")
        red.collisions = TeamCollisionRules.NEVER
        pig.main("[Pip]")
        assertFalse(pig.entity.isInvisible)
    }

    fun `both frame types ignore the frame and team name color and visibility`() = with(Scene()) {
        for (type in listOf("item_frame", "glow_item_frame")) {
            val frame = world(type, "Frame")
            frame.target()
            frame.entity.data[9] = stack("stick", "custom_name" to mapOf("text" to "Held", "color" to "green"))
            frame.main("Held", GREEN)
            assertFalse(FormattingCodes.ITALIC in frame.name.text!!.getTextAt(1).formatting)
            red.visibility.name = NameTagVisibilities.NEVER
            red.formatting = red.formatting.copy(prefix = TextComponent("<"), suffix = TextComponent(">"))
            frame.main("Held", GREEN)
            frame.entity.data[9] = stack("stick")
            frame.main(null)
        }
    }

    fun `targeted frame requires the HUD and custom hover name`() = with(Scene()) {
        val frame = world("item_frame", "Frame")
        score(frame)
        frame.target()
        val named = stack("stick", "custom_name" to TextComponent("Held", GREEN))
        frame.entity.data[9] = named
        frame.lines("Held", color = GREEN)
        frame.entity.data[9] = stack("stick")
        frame.lines(null, null)
        frame.entity.data[9] = named
        frame.target(false)
        frame.lines(null, null)
        frame.target()
        hud(false)
        frame.lines(null, null)
    }

    fun `raw book title Unicode blank explicit empty and rare frame names`() = with(Scene()) {
        val frame = world("item_frame")
        score(frame)
        frame.target()
        fun book(title: String) = "written_book_content" to mapOf("title" to mapOf("raw" to title, "filtered" to "Other"))
        frame.entity.data[9] = stack("written_book", book("Draft"))
        frame.lines("Draft", color = null)
        for (title in listOf("\u00a0", "", "\u0009\u000b\u000d\u001c\u001f\u2028\u2029\u2007\u202f")) {
            frame.entity.data[9] = stack("written_book", book(title))
            frame.lines(null, null)
        }
        frame.entity.data[9] = stack("written_book", book("Draft"), "custom_name" to "")
        frame.lines("", color = null)
        frame.entity.data[9] = stack("beacon", "custom_name" to "Held")
        frame.lines("Held", color = null)
        assertFalse(FormattingCodes.ITALIC in frame.name.text!!.getTextAt(1).formatting)
    }

    fun `mannequin description has its own style and clearing it never falls back to score`() = with(Scene()) {
        val guide = world("mannequin", "Guide")
        score(guide)
        guide.entity.data[17] = mapOf("username" to "Other")
        guide.lines("[Guide]", "NPC")
        guide.entity.data[19] = TextComponent("Here", BLUE).italic()
        guide.lines("[Guide]", "Here")
        guide.entity.data[19] = null
        guide.lines("[Guide]", null)
        guide.entity.data[Entity.CUSTOM_NAME_DATA] = null
        guide.lines("[Mannequin]", null)
    }

    fun `description and main line can pass their distances alone`() = with(Scene()) {
        val guide = world("mannequin", "Guide")
        guide.entity.data[19] = TextComponent("Here", BLUE).italic()
        guide.distance2 = 25.0
        guide.limits(4.0, 6.0)
        guide.lines(null, "Here")
        guide.updateVisibility(EntityVisibilityLevels.VISIBLE)
        assertTrue(guide.score.isVisible())
        assertEquals(guide.score.offset, 0.0f)
        guide.limits(6.0, 4.0)
        guide.lines("[Guide]", null)
    }

    fun `spawner mannequins have default styled hidden and empty descriptions`() = with(Scene()) {
        for (trial in listOf(false, true)) {
            val data = spider + ("CustomName" to "Guide")
            points.scores[shared.toString()] = ScoreboardScore(null, 3)
            val styled = data + ("description" to mapOf("text" to "Here", "color" to "blue", "italic" to 1.toByte()))
            display("mannequin", data, trial).lines("[Guide]", "NPC")
            display("mannequin", styled, trial).lines("[Guide]", "Here")
            for (input in listOf(data, styled)) {
                display("mannequin", input + ("hide_description" to 1), trial).lines("[Guide]", null)
            }
            display("mannequin", data + mapOf("description" to "", "hide_description" to 0), trial).lines("[Guide]", "")
        }
    }

    fun `UUID score wins over the name and ignores display and hearts`() = with(Scene()) {
        val pig = world("pig", "Pip")
        score(pig, -7)
        points.scores["Pip"] = ScoreboardScore(red, 42)
        points.unit = ObjectiveUnits.HEARTS
        pig.lines("[Pip]", "-7 Points")
        points.scores.remove(pig.entity.uuid.toString())
        pig.lines("[Pip]", null)
    }

    fun `styled objective fixed and blank score formats do not style separator or title`() = with(Scene()) {
        val pig = world("pig", "Pip")
        val entry = score(pig, -7)
        points.format = StyledFormat(mapOf("color" to "green"))
        pig.main("[Pip]")
        val text = pig.score.text!!
        assertEquals(text.message, "-7 Points")
        for (i in 1..text.length) assertEquals(text.getTextAt(i).color, if (i <= 2) GREEN else null)
        entry.format = FixedFormat(TextComponent("OK"))
        pig.lines("[Pip]", "OK Points")
        entry.format = BlankFormat
        pig.lines("[Pip]", " Points")
        board.positions.remove(ScoreboardPositions.BELOW_NAME)
        pig.lines("[Pip]", null)
    }

    fun `team visibility gates both lines for mates enemies and unteamed viewers`() = with(Scene()) {
        val pig = world("pig", "Pip")
        score(pig)
        for (rule in listOf(NameTagVisibilities.HIDE_FOR_MATES, NameTagVisibilities.HIDE_FOR_ENEMIES)) {
            red.visibility.name = rule
            for (viewer in listOf(red, blue, null)) {
                val name = session.player.additional.name
                board.getTeam(name)?.let { board.leave(it, name) }
                if (viewer != null) board.join(viewer, name)
                val hidden = if (rule == NameTagVisibilities.HIDE_FOR_MATES) red else blue
                if (viewer === hidden) pig.lines(null, null) else pig.lines("[Pip]")
            }
        }
    }

    fun `crosshair admits custom named mob but never substitutes for stand flag`() = with(Scene()) {
        val pig = world("pig", "Pip")
        val stand = world("armor_stand", "Stand")
        for (renderer in listOf(pig, stand)) renderer.entity.data[Entity.CUSTOM_NAME_VISIBLE_DATA] = false
        pig.target()
        pig.main("[Pip]")
        stand.target()
        stand.main(null)
        pig.main(null)
    }

    fun `discrete stand at forty blocks uses both strict attributes without the living gate`() = with(Scene()) {
        val stand = world("armor_stand", "Stand")
        score(stand)
        stand.entity.data[Entity.FLAGS_DATA] = 2
        stand.distance2 = 1600.0
        stand.limits(41.0, 41.0)
        stand.lines("[Stand]")
        assertEquals(submit(stand).apply { prepare() }.size, 2)
        for (line in listOf(stand.name, stand.score)) {
            assertTrue(line.discrete)
            assertSame(line.faded.layer, EntityLayer.Translucent)
        }
        stand.limits(40.0, 41.0)
        stand.lines(null)
        stand.limits(41.0, 40.0)
        stand.lines("[Stand]", null)
    }

    fun `dragon uses base admission and strict fixed limits from current position`() = with(Scene()) {
        val dragon = world("ender_dragon", "Drake")
        val pig = world("pig", "Pip")
        red.visibility.name = NameTagVisibilities.NEVER
        for (renderer in listOf(pig, dragon)) {
            score(renderer)
            renderer.distance2 = 64.0
        }
        pig.lines(null, null)
        dragon.lines("[Drake]")
        dragon.entity.data[Entity.FLAGS_DATA] = 2
        dragon.limits(0.0, 0.0)
        dragon.entity.age = 1
        view.eyePosition = Vec3d(1.0, 0.0, 0.0)
        for (distance in listOf(9.5, 10.0, 63.5, 64.0)) {
            dragon.entity.forceTeleport(Vec3d(distance + 1.0, 0.0, 0.0))
            dragon.entity.physics.setOld(Vec3d(distance + 0.5, 0.0, 0.0), EntityRotation.EMPTY)
            dragon.entity.renderInfo.sync()
            TickTimer.GAME.withResidual(0.0f) { dragon.updateRenderInfo() }
            assertEquals(dragon.distance2, distance * distance)
            assertEquals(dragon.entity.renderInfo.position.x, distance + 0.5)
            dragon.lines(if (distance < 64.0) "[Drake]" else null, if (distance < 10.0) "3 Points" else null)
        }
    }

    fun `team bypasses HUD and vehicle checks but not the discrete gate`() = with(Scene()) {
        val pig = world("pig", "Pip")
        score(pig)
        pig.entity.attachment.passengers.add(world("wolf").entity)
        hud(false)
        pig.lines("[Pip]")
        pig.limits(64.0, 64.0)
        pig.distance2 = 1024.0
        pig.entity.data[Entity.FLAGS_DATA] = 2
        pig.lines(null, null)
        pig.distance2 = 4.0
        board.leave(red, pig.entity.uuid.toString())
        pig.lines(null, null)
    }

    fun `no camera denies both lines even with a team`() = with(Scene()) {
        val pig = world("pig", "Pip")
        score(pig)
        session.camera::entity.forceSet(DataObserver<Entity?>(null))
        pig.lines(null, null)
    }

    fun `nonmodel falling state and dropped stack without model layers suppress both lines`() = with(Scene()) {
        val falling = FallingBlockEntityRenderer(render, world("falling_block").entity as FallingBlockEntity)
        score(falling)
        fun state(block: String) {
            falling.entity.setObjectData(session.registries.blockState.getId(session.registries.block[minecraft(block)]!!.states.default))
            falling.update(markNow())
        }
        state("sand")
        falling.lines("[Falling Sand]")
        falling.entity.data[Entity.CUSTOM_NAME_DATA] = TextComponent("S")
        falling.lines("[S]")
        state("water")
        falling.lines(null, null)
        val drop = ItemEntityRenderer(render, world("item").entity as ItemEntity)
        score(drop)
        drop.updateVisibility(EntityVisibilityLevels.VISIBLE)
        drop.entity.data[ItemEntity.ITEM_DATA] = stack("stick", "custom_name" to "Stick A")
        drop.update(markNow())
        drop.lines("[Stick]")
        drop.entity.data[Entity.CUSTOM_NAME_DATA] = TextComponent("Drop")
        drop.lines("[Drop]")
        drop.entity.data[ItemEntity.ITEM_DATA] = ItemStack(stack("stick").item, components = ItemComponents(removed = setOf(minecraft("item_model"))))
        drop.update(markNow())
        drop.lines(null, null)
    }

    fun `three tick pickup of one stick captures both lines while remaining stack changes`() = with(Scene()) {
        val drop = ItemEntityRenderer(render, world("item", "Drop").entity as ItemEntity)
        val stack = stack("stick").with(count = 2)!!
        drop.entity.data[ItemEntity.ITEM_DATA] = stack
        val entry = score(drop)
        drop.entity.renderer = drop
        drop.updateVisibility(EntityVisibilityLevels.VISIBLE)
        drop.update(markNow())
        drop.lines("[Drop]")
        val collector = world("pig").entity
        val particle = ItemPickupParticle(session, drop.entity.copy(), collector, source = drop.entity)
        drop.entity.data[ItemEntity.ITEM_DATA] = stack.with(count = 1)
        red.formatting = red.formatting.copy(prefix = TextComponent("<"), suffix = TextComponent(">"), color = BLUE.rgb())
        entry.value = 4
        drop.update(markNow())
        drop.lines("<Drop>", "4 Points", BLUE)
        val pickups = PickupAnimations(render)
        hud(false)
        repeat(3) {
            val copy = pickups.sync(listOf(particle), 0.0f).single()
            copy.updateVisibility(EntityVisibilityLevels.VISIBLE)
            copy.update(markNow())
            copy.lines("[Drop]")
            assertTrue(copy.name.isVisible())
            particle.tick()
        }
        assertTrue(pickups.sync(listOf(particle), 0.0f).isEmpty())
    }

    fun `burning source item pickup freezes flame through copy and removal`() = with(Scene()) {
        val source = world("item").entity as ItemEntity
        source.data[ItemEntity.ITEM_DATA] = stack("stick")
        source.burningTime = 100
        val copy = source.copy()
        assertFalse(EntityLight.flame(copy))
        val collector = world("pig").entity
        val particle = ItemPickupParticle(session, copy, collector, source = source)
        assertTrue(particle.burning)
        val pickups = PickupAnimations(render)
        val flying = pickups.sync(listOf(particle), 0.0f).single() as ItemEntityRenderer
        assertTrue(flying.flame.frozen == true)
        session.world.entities.remove(source)
        source.burningTime = 0
        assertFalse(EntityLight.flame(source))
        assertTrue(particle.burning)
        particle.tick()
        val later = pickups.sync(listOf(particle), 0.0f).single() as ItemEntityRenderer
        assertTrue(later.flame.frozen == true)
        val cold = world("item").entity as ItemEntity
        cold.data[ItemEntity.ITEM_DATA] = stack("stick")
        val burningCopy = cold.copy()
        burningCopy.burningTime = 100
        assertTrue(EntityLight.flame(burningCopy))
        assertFalse(ItemPickupParticle(session, burningCopy, collector, source = cold).burning)
    }

    fun `text display needs both states and its own styled message is separate`() = with(Scene()) {
        val display = TextDisplayRenderer(render, world("text_display", "Board").entity as TextDisplayEntity)
        display.entity.data[23] = TextComponent("Notice", BLUE)
        display.update(markNow())
        display.lines(null, null)
        assertFalse(display.text.enabled)
        display.entity.tick()
        display.update(markNow())
        display.lines("[Board]", null)
        display.entity.data[Entity.CUSTOM_NAME_VISIBLE_DATA] = false
        display.lines(null, null)
        assertTrue(display.text.enabled)
        assertEquals(display.entity.text, TextComponent("Notice", BLUE))
        display.entity.data[Entity.CUSTOM_NAME_VISIBLE_DATA] = true
        display.entity.data[23] = null
        display.update(markNow())
        assertNotNull(display.state)
        assertTrue(display.text.enabled)
        display.entity.tick()
        display.update(markNow())
        assertTrue(display.text.enabled)
        assertSame(display.entity.shownText, ChatComponent.EMPTY)
        display.lines("[Board]", null)
    }

    fun `item display needs a resolved layer and not just a present stick`() = with(Scene()) {
        val display = ItemDisplayRenderer(render, world("item_display", "Item").entity as ItemDisplayEntity)
        score(display)
        display.updateVisibility(EntityVisibilityLevels.VISIBLE)
        val stick = stack("stick")
        display.entity.data[23] = stick
        display.entity.tick()
        display.update(markNow())
        display.lines("[Item]")
        display.entity.data[23] = ItemStack(stick.item, components = ItemComponents(removed = setOf(minecraft("item_model"))))
        display.entity.tick()
        display.update(markNow())
        assertNotNull(display.item.stack)
        display.lines(null, null)
    }

    fun `block display admits ordinary special and zero part models but not air`() = with(Scene()) {
        val display = BlockDisplayRenderer(render, world("block_display", "Block").entity as BlockDisplayEntity)
        score(display)
        val stone = TestBlocks.TestBlock(minecraft("stone")).states.default.apply { model = FullBlockPropertyRenderer }
        val zero = TestBlocks.TestBlock(minecraft("empty_model")).states.default.apply { model = BuiltModel(emptyArray()) }
        val chest = session.registries.block[minecraft("ender_chest")]!!.states.default
        val unresolved = TestBlocks.TestBlock(minecraft("unresolved")).states.default
        for ((index, state) in listOf(stone, chest, zero, unresolved, null).withIndex()) {
            val id = if (state == null) 0 else 100000 + index
            if (state != null) session.registries.blockState[id] = state
            val metadata = byteArrayOf(23, 14) + varInt(id) + 0xFF.toByte()
            display.entity.data.merge(PlayInByteBuffer(metadata, session).readEntityData())
            display.entity.tick()
            display.update(markNow())
            assertSame(display.entity.blockState, state)
            if (state == null || state === unresolved) display.lines(null, null) else display.lines("[Block]")
        }
    }

    fun `fangs gate name and score on nonzero bite progress`() = with(Scene()) {
        val fangs = EvokerFangsRenderer(render, world("evoker_fangs", "Bite").entity as EvokerFangs)
        score(fangs)
        fun frame(progress: Float) {
            TickTimer.GAME.withResidual(0.0f) { fangs.update(markNow()) }
            assertEquals(fangs.bite, progress)
            if (progress == 0.0f) fangs.lines(null, null) else fangs.lines("[Bite]")
        }
        frame(0.0f)
        fangs.entity.startAttack()
        frame(0.0f)
        repeat(10) { fangs.entity.tick() }
        frame(0.5f)
        repeat(10) { fangs.entity.tick() }
        frame(1.0f)
    }

    fun `lightning and ominous spawner skip both labels`() = with(Scene()) {
        val bolt = LightningBoltRenderer(render, world("lightning_bolt", "N").entity as LightningBolt)
        val spawner = OminousItemSpawnerRenderer(render, world("ominous_item_spawner", "N").entity as OminousItemSpawner)
        for (renderer in listOf(bolt, spawner)) {
            score(renderer)
            renderer.lines(null, null)
        }
    }

    fun `ordinary spawner uses loaded position block light and spinning frame`() = with(Scene()) {
        board.join(blue, shared.toString())
        points.scores[shared.toString()] = ScoreboardScore(blue, 3)
        val cave = display("cave_spider", spider)
        assertEquals(cave.entity.physics.position, Vec3d(20.5, 0.4, 0.5))
        cave.update(markNow())
        cave.lines("[C]")
        submit(cave)
        for (line in listOf(cave.name, cave.score)) {
            assertEquals(line.light(false), LightLevel(1, 7))
            assertEquals(line.light(true), LightLevel(2, 7))
            val m = line.matrices.single().unsafe
            val scale = kotlin.math.sqrt((0..2).sumOf { m[it, 0].toDouble() * m[it, 0] })
            assertEquals(scale, 0.53125 * 0.025, 1e-6)
            assertTrue(kotlin.math.abs(m[2, 0]) > 0.001f)
        }
        view.eyePosition = Vec3d(16.0, 0.0, 0.0)
        cave.lines("[C]", null)
    }

    fun `both spawners supply the model light even for bright or burning mobs`() = with(Scene()) {
        for (trial in listOf(false, true)) {
            val blaze = display("blaze", emptyMap(), trial)
            val zombie = display("zombie", mapOf("Fire" to 100.toShort()), trial)
            for (mob in listOf(blaze, zombie)) {
                mob.update(markNow())
                assertEquals(mob.light, LightLevel(1, 7), "${mob.entity.type.identifier}, trial=$trial")
            }
        }
    }

    fun `trial spawner keeps existing membership for unknown or absent teams and measures to Pos`() = with(Scene()) {
        for (data in listOf(spider - "Team", spider + ("Team" to "r"))) {
            board.join(red, shared.toString())
            points.scores[shared.toString()] = ScoreboardScore(null, 3)
            val cave = display("cave_spider", data + ("Pos" to listOf(64.0, 64.0, 0.0)), true)
            view.eyePosition = Vec3d(0.0, 64.0, 0.0)
            cave.lines(null, null)
            view.eyePosition = Vec3d(55.0, 64.0, 0.0)
            cave.lines("[C]")
            board.join(blue, shared.toString())
            cave.lines("C", color = BLUE)
        }
    }

    fun `saved distances are ignored and spinning entities cannot be targeted`() = with(Scene()) {
        val attributes = listOf("name_tag_distance", "below_name_distance").map { mapOf("id" to "minecraft:$it", "base" to 0.0) }
        view.eyePosition = Vec3d(9.0, 0.0, 0.0)
        for (trial in listOf(false, true)) {
            val cave = display("cave_spider", spider + ("attributes" to attributes), trial)
            score(cave)
            cave.lines("[C]")
            cave.entity.data[Entity.CUSTOM_NAME_VISIBLE_DATA] = false
            cave.target()
            cave.lines(null, null)
        }
    }

    fun `painting and zombie nautilus require their resolved variant`() = with(Scene()) {
        val motifs = session.registries.motif
        val variants = session.registries.zombieNautilusVariants
        motifs.parent = null
        variants.parent = null
        motifs[0] = Motif(minecraft("picture"), 1, 1)
        variants[0] = MobVariant(minecraft("temperate"), mapOf("asset_id" to "minecraft:example"))
        val painting = PaintingRenderer(render, world("painting", "N").entity as Painting)
        val nautilus = NautilusRenderer.ZOMBIE_NAUTILUS.create(render, world("zombie_nautilus", "N").entity as ZombieNautilus)
        for (renderer in listOf(painting, nautilus)) {
            score(renderer)
            renderer.lines("[N]")
        }
        motifs.clear()
        variants.clear()
        painting.lines(null, null)
        nautilus.lines(null, null)
    }

    fun `model free entities submit labels except the world marker`() = with(Scene()) {
        view.eyePosition = Vec3d(2.0, 0.0, 0.0)
        for (type in listOf("area_effect_cloud", "interaction", "marker")) {
            val entity = world(type, "M")
            score(entity)
            if (type == "marker") {
                assertFalse(entity.entity.rendersAt(4.0, 1.0))
                assertFalse(entity.entity.rendersAt(0.0, 1.0))
            } else {
                assertTrue(entity.entity.rendersAt(4.0, 1.0))
                entity.lines("[M]")
            }
            val spinning = display(type, spider + ("CustomName" to "M"))
            score(spinning)
            spinning.lines("[M]")
            submit(spinning)
            assertEquals(spinning.name.matrices.size, 1)
            assertEquals(spinning.score.matrices.size, 1)
        }
    }

    fun `invisible illusioner draws both labels at all four current offsets`() = with(Scene()) {
        val illusioner = world("illusioner", "Illusion").entity as Illusioner
        val renderer = IllagerRenderer.ILLUSIONER.create(render, illusioner) as IllagerRenderer<*>
        score(renderer)
        board.join(red, session.player.additional.name)
        red.visibility.invisibleTeam = true
        illusioner.setInvisible(true)
        illusioner.oldBodyYaw = 180.0f
        illusioner.bodyYaw = 180.0f
        illusioner.attributes.getOrCreate(MinecraftAttributes.SCALE).base = 1.5
        TickTimer.GAME.withResidual(0.0f) { renderer.update(markNow()) }
        renderer.lines("[Illusion]")
        val drawer = submit(renderer)
        drawer.prepare()
        assertEquals(drawer.size, 16) // Four copies, two lines, two passes per line.
        assertEquals(renderer.copyOffsets.size, 4)
        val bodies = renderer.opaque.draws
        assertEquals(bodies.size, 4)
        for (line in listOf(renderer.name, renderer.score)) {
            assertEquals(line.matrices.size, 4)
            for (i in 0..3) {
                val offset = renderer.copyOffsets[i] - renderer.copyOffsets[0]
                for ((axis, delta) in listOf(offset.x, offset.y, offset.z).withIndex()) {
                    val shift = line.matrices[i].unsafe[axis, 3] - line.matrices[0].unsafe[axis, 3]
                    assertEquals(shift, delta, 1e-5f)
                    assertEquals(shift, bodies[i].matrix[axis, 3] - bodies[0].matrix[axis, 3], 1e-5f)
                }
            }
        }
    }

    fun `sneaking invisible illusioner submits score then name per copy`() = with(Scene()) {
        val illusioner = world("illusioner", "Illusion").entity as Illusioner
        val renderer = IllagerRenderer.ILLUSIONER.create(render, illusioner) as IllagerRenderer<*>
        score(renderer)
        board.join(red, session.player.additional.name)
        red.visibility.invisibleTeam = true
        illusioner.setInvisible(true)
        illusioner.data[Entity.FLAGS_DATA] = 0x22
        TickTimer.GAME.withResidual(0.0f) { renderer.update(markNow()) }
        renderer.lines("[Illusion]")
        val drawer = submit(renderer)
        drawer.prepare()
        val layers = EntityDrawer::class.java.getDeclaredField("layers").apply { isAccessible = true }.get(drawer).unsafeCast<Map<EntityLayer, List<Any>>>()
        val owner = BillboardTextFeature.Pass::class.java.getDeclaredField("this$0").apply { isAccessible = true }
        val tags = layers[EntityLayer.Translucent]!!.filterIsInstance<BillboardTextFeature.Pass>()
        assertEquals(tags.size, 8)
        assertEquals(tags.map { owner.get(it) }, List(4) { listOf(renderer.score, renderer.name) }.flatten())
    }

    fun `the update prepares both lines before the collection`() = with(Scene()) {
        val pig = world("pig", "Pip").also { score(it) }
        pig.updateVisibility(EntityVisibilityLevels.VISIBLE)
        pig.update(markNow())
        assertEquals(listOf(pig.name, pig.score).map { it.matrices.size }, listOf(1, 1))
    }

    fun `at zero attachment score stays at half a block and name is raised one step`() = with(Scene()) {
        val marker = world("marker", "M")
        score(marker)
        marker.lines("[M]")
        submit(marker)
        assertEquals(marker.score.matrices.single().unsafe[1, 3], 0.5f, 1e-6f)
        assertEquals(marker.name.matrices.single().unsafe[1, 3], 0.75875f, 1e-6f)
    }

    fun `sniffer heights for adults and scaled babies digging awake and sleeping`() = with(Scene()) {
        val renderer = world("sniffer", "N")
        val sniffer = renderer.entity as Sniffer
        fun check(state: Sniffer.States, pose: Poses, height: Float) {
            sniffer.data[18] = state
            sniffer.data[Entity.POSE_DATA] = pose
            renderer.lines("[N]", null)
            submit(renderer)
            assertEquals(renderer.name.matrices.single().unsafe[1, 3], height, 1e-6f)
        }
        check(Sniffer.States.IDLE, Poses.STANDING, 2.55f)
        check(Sniffer.States.DIGGING, Poses.STANDING, 1.85f)
        check(Sniffer.States.IDLE, Poses.SLEEPING, 0.7f)
        sniffer.data[AgeableMob.BABY] = true
        sniffer.attributes.getOrCreate(MinecraftAttributes.SCALE).base = 1.5
        check(Sniffer.States.IDLE, Poses.STANDING, 2.0375f)
        check(Sniffer.States.DIGGING, Poses.STANDING, 1.5125f)
        check(Sniffer.States.DIGGING, Poses.SLEEPING, 0.7f)
    }

    fun `attachment uses double products through the lift before rounding`() = with(Scene()) {
        val renderer = world("pig", "Pip")
        val pig = renderer.entity as LivingEntity
        // 0.9f * 0.42f rounded before the lift produces 0.87800002 rather than 0.87799996.
        val scale = 0.42f
        pig.attributes.getOrCreate(MinecraftAttributes.SCALE).base = scale.toDouble()
        renderer.lines("[Pip]", null)
        submit(renderer)
        assertEquals(renderer.name.matrices.single().unsafe[1, 3], 0.87799996f)
    }

    fun `east frame uses the offset before cancellation and signed camera scale`() = with(Scene()) {
        val renderer = ItemFrameRenderer(render, world("item_frame", "Frame").entity as ItemFrame)
        renderer.entity.facing = Directions.EAST
        renderer.entity.data[9] = stack("stick", "custom_name" to "")
        renderer.target()
        renderer.entity.renderInfo.snapPosition(Vec3d(1.0, 2.0 - renderer.entity.dimensions.y, 3.0))
        view.rotation = EntityRotation(180.0f, 0.0f)
        renderer.lines("", null)
        submit(renderer)
        val matrix = renderer.name.matrices.single().unsafe
        assertEquals(matrix[0, 3], 1.3f, 1e-6f)
        assertEquals(matrix[1, 3], 2.25f, 1e-6f)
        assertEquals(matrix[2, 3], 3.0f, 1e-6f)
        assertEquals(matrix[0, 0], 0.025f, 1e-6f)
        assertEquals(matrix[1, 1], -0.025f, 1e-6f)
        assertEquals(matrix[2, 2], 0.025f, 1e-6f)
    }

    private fun EntityRenderer<*>.labels(main: String?, secondary: String?) {
        name.extract()
        assertEquals(name.text?.message, main)
        assertEquals(score.text?.message, secondary)
    }

    fun `hidden HUD hides living labels except armor stands and the team branch`() = with(Scene()) {
        for ((type, label) in listOf("ender_dragon" to "Drake")) {
            val renderer = world(type, label, team = null)
            score(renderer)
            renderer.updateVisibility(EntityVisibilityLevels.VISIBLE)
            hud(true)
            renderer.labels(label, "3 Points")
            hud(false)
            renderer.labels(null, null)
            assertFalse(renderer.score.isVisible())
        }
        for ((type, label) in listOf("armor_stand" to "Stand", "interaction" to "Use", "area_effect_cloud" to "Cloud", "item_display" to "Display", "painting" to "Art")) {
            val renderer = world(type, label, team = null)
            score(renderer)
            renderer.updateVisibility(EntityVisibilityLevels.VISIBLE)
            hud(true)
            renderer.labels(label, "3 Points")
            hud(false)
            renderer.labels(label, "3 Points")
            assertTrue(renderer.score.isVisible())
        }
        for (type in listOf("item_frame", "glow_item_frame")) {
            val frame = world(type, "Frame")
            frame.target()
            score(frame)
            frame.entity.data[9] = stack("stick", "custom_name" to "Held")
            frame.updateVisibility(EntityVisibilityLevels.VISIBLE)
            hud(true)
            frame.labels("Held", "3 Points")
            hud(false)
            frame.labels(null, null)
        }
        val pig = world("pig", "Pip")
        score(pig)
        pig.updateVisibility(EntityVisibilityLevels.VISIBLE)
        pig.labels("[Pip]", "3 Points")
        assertTrue(pig.score.isVisible())
        world("pig", "Solo", team = null).labels(null, null)
    }

    fun `dragon keeps the base living admission`() = with(Scene()) {
        val dragon = world("ender_dragon", "Drake")
        score(dragon)
        dragon.labels("[Drake]", "3 Points")
        hud(false)
        dragon.labels(null, null)
        hud(true)
        dragon.entity.setInvisible(true)
        dragon.labels(null, null)
        dragon.entity.setInvisible(false)
        session.player.testEntryGamemode(Gamemodes.SPECTATOR)
        session.camera.entity = dragon.entity
        dragon.labels(null, null)
        session.camera.entity = session.player
        session.player.testEntryGamemode(Gamemodes.SURVIVAL)
        val rider = world("pig", team = null).entity
        dragon.entity.attachment.passengers.add(rider)
        dragon.labels(null, null)
        dragon.entity.attachment.passengers.remove(rider)
        dragon.labels("[Drake]", "3 Points")
    }

    fun `missing type translation shows its key`() = with(Scene()) {
        val type = session.registries.entityType[minecraft("pig")]!!.copy(translationKey = minecraft("entity.minecraft.unnamed"))
        val entity = type.build(session, Vec3d.EMPTY, EntityRotation.EMPTY, null, uuid)!!
        entity.init()
        session.world.entities.add(100, uuid, entity)
        entity.data[Entity.CUSTOM_NAME_VISIBLE_DATA] = true
        DummyEntityRenderer(render, entity).labels("entity.minecraft.unnamed", null)
    }
}
