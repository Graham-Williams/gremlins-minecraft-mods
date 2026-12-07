package com.grahamwilliams.gremlins.test;

import static com.grahamwilliams.gremlins.test.ScooterGameTests.PADDING;
import static com.grahamwilliams.gremlins.test.ScooterGameTests.assertIsScooter;
import static com.grahamwilliams.gremlins.test.ScooterGameTests.assertTrick;
import static com.grahamwilliams.gremlins.test.ScooterGameTests.drainPackets;
import static com.grahamwilliams.gremlins.test.ScooterGameTests.floor;
import static com.grahamwilliams.gremlins.test.ScooterGameTests.makeScooter;
import static com.grahamwilliams.gremlins.test.ScooterGameTests.placeOwner;
import static com.grahamwilliams.gremlins.test.ScooterGameTests.readResource;
import static com.grahamwilliams.gremlins.test.ScooterGameTests.reset;
import static com.grahamwilliams.gremlins.test.ScooterGameTests.tameWolf;

import com.google.gson.JsonObject;
import com.grahamwilliams.gremlins.Gremlins;
import com.google.gson.JsonParser;
import com.grahamwilliams.gremlins.scooter.DogTreatsItem;
import com.grahamwilliams.gremlins.scooter.Scooter;
import com.grahamwilliams.gremlins.scooter.ScooterCall;
import com.grahamwilliams.gremlins.scooter.ScooterCall.Coming;
import com.grahamwilliams.gremlins.scooter.ScooterCall.Outcome;
import com.grahamwilliams.gremlins.scooter.ScooterComeGoal;
import com.grahamwilliams.gremlins.scooter.ScooterRecord;
import com.grahamwilliams.gremlins.scooter.ScooterState.Trick;
import com.grahamwilliams.gremlins.scooter.ScooterTricks;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.Minecart;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.jspecify.annotations.Nullable;

/**
 * Game tests for the bag of Dog Treats and for calling Scooter: the first summons, the
 * treat, the run to a caller and how it ends, and fetching him from an unloaded chunk or
 * another dimension.
 *
 * <p>The rules of {@link ScooterGameTests} apply. Tests in the default batch run in
 * parallel in one world, so they never touch the world-level {@link ScooterRecord}:
 * they pass a record of their own ({@link #newRecord}) to the code under test. The few
 * tests that must go through the world's record (the real use path, the server-tick and
 * chunk-unload hooks) each have a test environment to themselves, which puts each in
 * its own batch, run alone. Tests that need him far away or running in from a distance
 * build an {@link #arena} and use {@link #ARENA_PADDING}.
 */
public class ScooterCallGameTests {
    /** Padding for a test that builds an {@link #arena}: keeps his whole range clear of other tests' chat. */
    static final int ARENA_PADDING = 32;
    /** How far (blocks) the arena floor extends beyond the 8x8 structure on every side. */
    static final int ARENA_REACH = 24;
    /** Milliseconds a tick is held back by {@link #giveChunksTime}. */
    static final long CHUNK_TIME_MILLIS = 10L;

    // ------------------------------------------------------------------ item

    /** A plain, mundane item: its name and files never mention him, and nothing makes or lists it. */
    @GameTest
    public void dogTreatsArePlainAndHidden(GameTestHelper helper) {
        ItemStack bag = new ItemStack(Scooter.TREATS);
        helper.assertValueEqual(bag.getMaxStackSize(), 1, "stack size of the treats");
        helper.assertValueEqual(Scooter.TREATS.getDescriptionId(), "item.gremlins.dog_treats", "translation key");
        JsonObject lang = JsonParser.parseString(new String(
                readResource(helper, "assets/gremlins/lang/en_us.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        helper.assertValueEqual(lang.get("item.gremlins.dog_treats").getAsString(), "Dog Treats", "display name");
        JsonObject definition = JsonParser.parseString(new String(
                readResource(helper, "assets/gremlins/items/dog_treats.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        helper.assertValueEqual(definition.getAsJsonObject("model").get("model").getAsString(),
                "gremlins:item/dog_treats", "item model");
        JsonObject model = JsonParser.parseString(new String(
                readResource(helper, "assets/gremlins/models/item/dog_treats.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        helper.assertValueEqual(model.getAsJsonObject("textures").get("layer0").getAsString(),
                "gremlins:item/dog_treats", "item texture");
        byte[] png = readResource(helper, "assets/gremlins/textures/item/dog_treats.png");
        // PNG header, then the IHDR chunk: width and height are big-endian ints at bytes 16 and 20.
        helper.assertTrue(png.length > 24 && png[1] == 'P' && png[2] == 'N' && png[3] == 'G'
                && png[19] == 16 && png[23] == 16, "the treats texture is not a 16x16 PNG");
        // No recipe of the mod's makes it: the only two are the Wither Wings ones.
        List<String> recipes = helper.getLevel().getServer().getRecipeManager().getRecipes().stream()
                .map(recipe -> recipe.id().identifier())
                .filter(id -> id.getNamespace().equals("gremlins")).map(Identifier::toString).sorted().toList();
        helper.assertValueEqual(recipes, List.of("gremlins:wither_wing_template", "gremlins:wither_wings"),
                "the mod's recipes");
        helper.succeed();
    }

    /** Spectators cannot shake it, and a bag on cooldown is not used at all. */
    @GameTest(padding = PADDING, maxTicks = 40)
    public void theBagRattlesTwiceAndCoolsDown(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer shaker = playerAt(helper, new Vec3(4.0, 0.0, 4.0));
        ItemStack bag = new ItemStack(Scooter.TREATS);
        shaker.setItemInHand(InteractionHand.MAIN_HAND, bag);
        ScooterRecord record = newRecord();

        ServerPlayer spectator = (ServerPlayer) helper.makeMockServerPlayer(GameType.SPECTATOR);
        spectator.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Scooter.TREATS));
        // Control for every "nothing was said" check: both kinds of message are seen when one is sent.
        drainPackets(shaker);
        shaker.sendSystemMessage(Component.literal("control"));
        shaker.sendOverlayMessage(Component.literal("control"));
        helper.assertValueEqual(messages(drainPackets(shaker)).size(), 2, "control: messages seen when two are sent");
        helper.assertValueEqual(Scooter.TREATS.use(level, spectator, InteractionHand.MAIN_HAND), InteractionResult.PASS,
                "a spectator's use of the bag");
        helper.assertValueEqual(soundPackets(shaker).size(), 0, "sounds from a spectator's bag");

        DogTreatsItem.shake(shaker, bag, record, newWolf(level));
        Wolf scooter = ScooterCall.find(server, record);
        List<ClientboundSoundPacket> first = rattles(soundPackets(shaker));
        helper.assertValueEqual(first.size(), 1, "rattles as the bag is shaken");
        helper.assertValueEqual(first.get(0).getPitch(), DogTreatsItem.RATTLE_PITCH, "pitch of the first rattle");
        helper.assertTrue(first.get(0).getVolume() > 0.0F, "the rattle is silent");
        helper.assertTrue(shaker.getCooldowns().isOnCooldown(bag), "the bag is not on cooldown after a shake");
        // The real server use path refuses a bag on cooldown before the item is asked, and says nothing.
        drainPackets(shaker);
        helper.assertValueEqual(shaker.gameMode.useItem(shaker, level, bag, InteractionHand.MAIN_HAND),
                InteractionResult.PASS, "use of a bag on cooldown");
        List<Object> onCooldown = drainPackets(shaker);
        helper.assertValueEqual(sounds(onCooldown).size(), 0, "sounds from a bag on cooldown");
        assertNothingSaid(helper, onCooldown, "a bag on cooldown");
        helper.assertValueEqual(DogTreatsItem.COOLDOWN_TICKS, 40, "cooldown ticks");
        bag.inventoryTick(level, shaker, null);
        helper.assertValueEqual(rattles(soundPackets(shaker)).size(), 0, "rattles before the second one is due");

        helper.runAfterDelay(DogTreatsItem.SECOND_RATTLE_TICKS, () -> {
            bag.inventoryTick(level, shaker, null);
            List<ClientboundSoundPacket> second = rattles(soundPackets(shaker));
            helper.assertValueEqual(second.size(), 1, "second rattles");
            helper.assertValueEqual(second.get(0).getPitch(), DogTreatsItem.SECOND_RATTLE_PITCH, "pitch of the second rattle");
            bag.inventoryTick(level, shaker, null);
            helper.assertValueEqual(rattles(soundPackets(shaker)).size(), 0, "rattles after the second one");
            // A bag put away mid-shake does not rattle when it is carried again later.
            DogTreatsItem.shake(shaker, bag, record, newWolf(level));
            soundPackets(shaker); // drain
        });
        helper.runAfterDelay(DogTreatsItem.SECOND_RATTLE_TICKS + 10, () -> {
            bag.inventoryTick(level, shaker, null);
            helper.assertValueEqual(rattles(soundPackets(shaker)).size(), 0, "rattles from a bag picked up again late");
            helper.assertFalse(shaker.hasAttached(Scooter.RATTLE_AT), "the late rattle is still pending");
            scooter.discard();
            leave(helper, shaker);
            helper.succeed();
        });
    }

    // ---------------------------------------------------------------- summon

    /**
     * The first shake (of a bag renamed in an anvil) summons him 14 to 22 blocks off,
     * tamed to the shaker and wearing his hat; he barks, runs over and sits. The bag is
     * kept, and another shake makes no second dog. A plain tamed wolf beside the shaker
     * does not react.
     */
    @GameTest(padding = ARENA_PADDING, maxTicks = 200)
    public void treatsSummonHimSomeWayOffAndHeRunsOverAndSits(GameTestHelper helper) {
        arena(helper, () -> {
            ServerLevel level = helper.getLevel();
            ScooterRecord record = newRecord();
            ServerPlayer shaker = playerAt(helper, new Vec3(4.5, 1.0, 4.5));
            Wolf plain = sittingWolf(helper, shaker, new Vec3(6.5, 1.0, 4.5));
            Vec3 plainAt = plain.position();
            ItemStack bag = renamedInAnAnvil(helper, shaker, new ItemStack(Scooter.TREATS), "Snacks");
            soundsHeardBy(shaker); // drain

            DogTreatsItem.shake(shaker, bag, record, newWolf(level));
            Wolf scooter = ScooterCall.find(level.getServer(), record);
            helper.assertTrue(scooter != null, "no recorded dog in the level after the first shake");
            double away = scooter.distanceTo(shaker);
            helper.assertTrue(away >= ScooterCall.SPOT_MIN && away <= ScooterCall.SPOT_MAX,
                    "he appeared " + away + " blocks from the shaker");
            helper.assertValueEqual(ScooterCall.SPOT_MIN, 14.0, "nearest he appears");
            helper.assertValueEqual(ScooterCall.SPOT_MAX, 22.0, "furthest he appears");
            helper.assertValueEqual(ScooterCall.ARRIVE_DISTANCE, 2.0, "blocks from the caller at which he has arrived");
            helper.assertTrue(scooter.onGround() || level.getBlockState(scooter.blockPosition().below()).is(Blocks.STONE),
                    "he did not appear on the ground: " + scooter.position());
            helper.assertValueEqual(record.lastSeen().orElseThrow(),
                    GlobalPos.of(level.dimension(), scooter.blockPosition()), "where the record saw him appear");
            helper.assertValueEqual(bag.getCount(), 1, "bags left after the summons");
            helper.assertValueEqual(bag.getHoverName().getString(), "Snacks", "the bag's name after the summons");
            List<Identifier> heard = soundsHeardBy(shaker);
            helper.assertValueEqual(heard.stream().filter(Scooter.BARK.location()::equals).count(), 1L,
                    "barks as he appeared (heard " + heard + ")");
            helper.assertTrue(scooter.isOwnedBy(shaker), "he is not tamed to the shaker");
            helper.assertValueEqual(record.owner().orElseThrow(), shaker.getUUID(), "his recorded owner");
            helper.assertTrue(Scooter.state(scooter).hat(), "he was summoned without his hat");
            Coming coming = scooter.getAttached(Scooter.COMING);
            helper.assertTrue(coming != null && coming.caller().equals(shaker.getUUID()) && coming.sitOnArrival(),
                    "he is not set to run to the shaker and sit: " + coming);
            helper.assertFalse(scooter.isOrderedToSit(), "he was left sitting where he appeared");

            // Shaking again while he runs: no second dog, and he still sits when he arrives.
            NoWolf none = new NoWolf();
            DogTreatsItem.shake(shaker, bag, record, none);
            helper.assertValueEqual(none.asked, 0, "wolves asked for by a second shake");
            helper.assertValueEqual(scootersWithin(shaker, 40.0), 1, "Scooters after a second shake");
            helper.assertValueEqual(record.scooter().orElseThrow(), scooter.getUUID(), "recorded dog after a second shake");

            helper.succeedWhen(() -> {
                helper.assertFalse(scooter.hasAttached(Scooter.COMING), "he is still on his way");
                helper.assertTrue(scooter.distanceTo(shaker) <= ScooterCall.ARRIVE_DISTANCE + 0.5,
                        "he stopped " + scooter.distanceTo(shaker) + " blocks from the shaker");
                assertIsScooter(helper, scooter, shaker);
                helper.assertTrue(scooter.isInSittingPose(), "he is not sitting by the shaker");
                assertUntouched(helper, plain, plainAt, "the first summons");
                leave(helper, shaker);
            });
        });
    }

    /**
     * With cover about, he appears where the shaker cannot see him, and still gets to
     * them: a walled yard round the shaker, with a gateway in each side.
     */
    @GameTest(padding = ARENA_PADDING, maxTicks = 200)
    public void summonSpotIsOutOfSightWhenThereIsCover(GameTestHelper helper) {
        arena(helper, () -> {
            ServerLevel level = helper.getLevel();
            for (int i = -3; i <= 10; i++) {
                boolean gateway = i == 3 || i == 4;
                for (int y = 1; y <= 3 && !gateway; y++) {
                    helper.setBlock(i, y, -3, Blocks.STONE);
                    helper.setBlock(i, y, 10, Blocks.STONE);
                    helper.setBlock(-3, y, i, Blocks.STONE);
                    helper.setBlock(10, y, i, Blocks.STONE);
                }
            }
            ServerPlayer shaker = playerAt(helper, new Vec3(4.0, 1.0, 4.0));
            for (int i = 0; i < 10; i++) {
                Vec3 spot = ScooterCall.spotNear(shaker);
                double away = spot.distanceTo(shaker.position());
                helper.assertTrue(away >= ScooterCall.SPOT_MIN && away <= ScooterCall.SPOT_MAX,
                        "a spot " + away + " blocks from the shaker");
                helper.assertFalse(canSee(shaker, spot), "a spot in plain view at " + spot);
            }
            ScooterRecord record = newRecord();
            DogTreatsItem.shake(shaker, new ItemStack(Scooter.TREATS), record, newWolf(level));
            Wolf scooter = ScooterCall.find(level.getServer(), record);
            helper.assertFalse(canSee(shaker, scooter.position()), "he appeared in plain view at " + scooter.position());
            double[] longestStep = {0.0};
            Vec3[] last = {scooter.position()};
            helper.onEachTick(() -> {
                longestStep[0] = Math.max(longestStep[0], scooter.position().distanceTo(last[0]));
                last[0] = scooter.position();
            });
            helper.succeedWhen(() -> {
                helper.assertFalse(scooter.hasAttached(Scooter.COMING), "he is still on his way");
                helper.assertTrue(scooter.distanceTo(shaker) <= ScooterCall.ARRIVE_DISTANCE + 0.5,
                        "he stopped " + scooter.distanceTo(shaker) + " blocks from the shaker");
                // He walked in through a gateway: no step long enough to be the timeout's hop.
                helper.assertTrue(longestStep[0] < 2.0, "he jumped " + longestStep[0] + " blocks in one tick");
                leave(helper, shaker);
            });
        });
    }

    /** No safe ground 14 to 22 blocks away at all (the bare test cage): he appears at the shaker's feet. */
    @GameTest(padding = PADDING, maxTicks = 40)
    public void summonFallsBackToTheShakersFeet(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ScooterRecord record = newRecord();
        ServerPlayer shaker = playerAt(helper, new Vec3(4.0, 0.0, 4.0));
        helper.assertValueEqual(ScooterCall.spotNear(shaker), shaker.position(), "the spot with no ground in range");
        DogTreatsItem.shake(shaker, new ItemStack(Scooter.TREATS), record, newWolf(level));
        Wolf scooter = ScooterCall.find(level.getServer(), record);
        helper.assertTrue(scooter != null && scooter.position().distanceTo(shaker.position()) < 0.01,
                "he did not appear at the shaker's feet");
        helper.succeedWhen(() -> {
            assertIsScooter(helper, scooter, shaker);
            helper.assertFalse(scooter.hasAttached(Scooter.COMING), "he is still on his way");
            leave(helper, shaker);
        });
    }

    /** A wolf the level refuses (a UUID clash) is not recorded, so the next shake can try again. */
    @GameTest(padding = PADDING)
    public void aRefusedSummonsIsNotRecorded(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ScooterRecord record = newRecord();
        ServerPlayer shaker = playerAt(helper, new Vec3(4.0, 0.0, 4.0));
        Wolf clash = helper.spawnWithNoFreeWill(EntityTypes.WOLF, new Vec3(6.5, 1.0, 6.5));
        Wolf duplicate = EntityTypes.WOLF.create(level, EntitySpawnReason.MOB_SUMMONED);
        duplicate.setUUID(clash.getUUID());
        helper.assertTrue(ScooterCall.summon(shaker, record, duplicate) == null, "a refused wolf was returned as him");
        helper.assertFalse(record.exists(), "a refused summons was recorded");
        // Through the bag, a summons that fails (a refused wolf, or no wolf at all) rattles and says nothing.
        NoWolf none = new NoWolf();
        for (Supplier<@Nullable Wolf> wolf : List.<Supplier<@Nullable Wolf>>of(() -> duplicate, none)) {
            drainPackets(shaker);
            DogTreatsItem.shake(shaker, new ItemStack(Scooter.TREATS), record, wolf);
            List<Object> packets = drainPackets(shaker);
            helper.assertValueEqual(sounds(packets).size(), 1, "sounds from a shake whose summons failed");
            helper.assertValueEqual(rattles(sounds(packets)).size(), 1, "rattles from a shake whose summons failed");
            assertNothingSaid(helper, packets, "a shake whose summons failed");
            helper.assertFalse(record.exists(), "a failed summons was recorded");
        }
        helper.assertValueEqual(none.asked, 1, "control: wolves asked for by the shake with none to give");
        Wolf scooter = ScooterCall.summon(shaker, record, EntityTypes.WOLF.create(level, EntitySpawnReason.MOB_SUMMONED));
        helper.assertTrue(scooter != null && record.scooter().orElseThrow().equals(scooter.getUUID()),
                "control: an accepted summons was not recorded");
        scooter.discard();
        leave(helper, shaker);
        helper.succeed();
    }

    // ----------------------------------------------------------------- treat

    /**
     * Within 4 blocks a shake is a treat: hearts and one happy bark, and nothing else
     * (he does not move and a sit stays a sit). A plain tamed wolf just as close gets
     * nothing. Just past 4 blocks the shake calls him instead, unless he is still within
     * the shaker's reach for a click (a creative player's is longer): a bag held out to
     * him is never a call.
     */
    @GameTest(padding = PADDING, maxTicks = 40)
    public void aShakeWhenHeIsCloseIsATreat(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        ScooterRecord record = newRecord();
        ServerPlayer shaker = playerAt(helper, new Vec3(4.5, 1.0, 4.5));
        Wolf scooter = makeScooter(helper, shaker, new Vec3(4.5 - (ScooterCall.NEAR_RANGE - 0.1), 1.0, 4.5));
        record.set(scooter);
        Wolf plain = sittingWolf(helper, shaker, new Vec3(6.5, 1.0, 4.5));
        Vec3 at = scooter.position();
        Vec3 plainAt = plain.position();
        watch(shaker, scooter);
        watch(shaker, plain);
        ItemStack bag = new ItemStack(Scooter.TREATS);
        NoWolf none = new NoWolf();
        drainPackets(shaker);

        DogTreatsItem.shake(shaker, bag, record, none);
        List<Object> packets = drainPackets(shaker);
        List<ClientboundEntityEventPacket> events = entityEvents(packets);
        helper.assertValueEqual(events.size(), 1, "entity events from a treat");
        helper.assertTrue(events.get(0).getEntity(level) == scooter
                        && events.get(0).getEventId() == EntityEvent.TAMING_SUCCEEDED,
                "the treat's event is not hearts on him");
        List<ClientboundSoundPacket> barks = sounds(packets).stream().filter(ScooterCallGameTests::isBark).toList();
        helper.assertValueEqual(barks.size(), 1, "barks for a treat");
        helper.assertValueEqual(barks.get(0).getPitch(), ScooterCall.HAPPY_BARK_PITCH, "pitch of the happy bark");
        helper.assertTrue(ScooterCall.HAPPY_BARK_PITCH > 1.1F, "the happy bark is not raised above his usual pitch");
        helper.assertValueEqual(rattles(sounds(packets)).size(), 1, "rattles with a treat");
        helper.assertTrue(scooter.position().equals(at), "the treat moved him");
        helper.assertTrue(scooter.isOrderedToSit() && scooter.isInSittingPose(), "the treat got him up");
        helper.assertFalse(scooter.hasAttached(Scooter.COMING), "the treat called him");
        assertTrick(helper, scooter, Trick.NONE, "a treat");
        assertUntouched(helper, plain, plainAt, "a treat");
        helper.assertValueEqual(bag.getCount(), 1, "bags left after a treat");
        helper.assertValueEqual(ScooterCall.NEAR_RANGE, 4.0, "blocks within which a shake is a treat");

        // Just out of reach: no treat, he is called over.
        scooter.snapTo(shaker.getX() - (ScooterCall.NEAR_RANGE + 0.1), scooter.getY(), scooter.getZ(), 0.0F, 0.0F);
        DogTreatsItem.shake(shaker, bag, record, none);
        helper.assertValueEqual(entityEvents(drainPackets(shaker)).size(), 0, "hearts from 4.1 blocks");
        helper.assertTrue(scooter.hasAttached(Scooter.COMING), "a shake from 4.1 blocks did not call him");
        helper.assertValueEqual(none.asked, 0, "wolves asked for while he exists");
        assertUntouched(helper, plain, plainAt, "a call");

        // Within reach of a click is close enough, whatever the distance. A creative
        // player's reach is 5 blocks from the eyes (set by hand here: the game applies
        // it as a player ticks, and mock players never do).
        scooter.removeAttached(Scooter.COMING);
        reset(scooter, true);
        scooter.snapTo(shaker.getX() - 4.5, scooter.getY(), scooter.getZ(), 0.0F, 0.0F);
        helper.assertFalse(shaker.isWithinEntityInteractionRange(scooter, 0.0), "control: 4.5 blocks is within a survival reach");
        shaker.getAttribute(Attributes.ENTITY_INTERACTION_RANGE).setBaseValue(
                3.0 + Player.CREATIVE_ENTITY_INTERACTION_RANGE_MODIFIER_VALUE);
        helper.assertTrue(shaker.isWithinEntityInteractionRange(scooter, 0.0), "control: 4.5 blocks is out of a creative reach");
        drainPackets(shaker);
        DogTreatsItem.shake(shaker, bag, record, none);
        helper.assertValueEqual(entityEvents(drainPackets(shaker)).stream()
                .filter(event -> event.getEventId() == EntityEvent.TAMING_SUCCEEDED).count(), 1L,
                "hearts from 4.5 blocks, within reach");
        helper.assertFalse(scooter.hasAttached(Scooter.COMING), "a shake within reach of him called him");
        helper.assertTrue(scooter.isOrderedToSit() && scooter.isInSittingPose(), "a shake within reach of him got him up");
        // Past that reach too: called.
        scooter.snapTo(shaker.getX() - 5.6, scooter.getY(), scooter.getZ(), 0.0F, 0.0F);
        helper.assertFalse(shaker.isWithinEntityInteractionRange(scooter, 0.0), "control: 5.6 blocks is within a creative reach");
        DogTreatsItem.shake(shaker, bag, record, none);
        helper.assertTrue(scooter.hasAttached(Scooter.COMING), "a shake from beyond reach did not call him");
        leave(helper, shaker);
        helper.succeed();
    }

    // ------------------------------------------------------------------ call

    /**
     * Called by his owner from more than 24 blocks: he is put 14 to 22 blocks from them,
     * barks, runs the rest and stays standing. Plain tamed wolves by him and by the
     * caller do nothing.
     */
    @GameTest(padding = ARENA_PADDING, maxTicks = 200)
    public void aFarCallBringsHimNearAndHeRunsTheRestToHisOwner(GameTestHelper helper) {
        arena(helper, () -> {
            ServerLevel level = helper.getLevel();
            ScooterRecord record = newRecord();
            ServerPlayer owner = playerAt(helper, new Vec3(-8.5, 1.0, 4.5));
            Wolf scooter = makeScooter(helper, owner, new Vec3(-8.5 + ScooterCall.RUN_RANGE + 1.0, 1.0, 4.5));
            record.set(scooter);
            Wolf byHim = sittingWolf(helper, owner, new Vec3(-8.5 + ScooterCall.RUN_RANGE + 1.0, 1.0, 6.5));
            Wolf byCaller = sittingWolf(helper, owner, new Vec3(-6.5, 1.0, 4.5));
            Vec3 byHimAt = byHim.position();
            Vec3 byCallerAt = byCaller.position();
            soundsHeardBy(owner); // drain
            long now = level.getGameTime();
            // A run to the same caller that has all but timed out: a call that moves him starts the clock again.
            scooter.setAttached(Scooter.COMING, new Coming(owner.getUUID(), now + 5, false, Long.MAX_VALUE, false));

            helper.assertValueEqual(ScooterCall.call(owner, record), Outcome.COMING, "outcome of a call from 25 blocks");
            double away = scooter.distanceTo(owner);
            helper.assertTrue(away >= ScooterCall.SPOT_MIN && away <= ScooterCall.SPOT_MAX,
                    "he was put " + away + " blocks from the caller");
            helper.assertValueEqual(soundsHeardBy(owner).stream().filter(Scooter.BARK.location()::equals).count(), 1L,
                    "barks from where he was put");
            helper.assertValueEqual(record.lastSeen().orElseThrow().pos(), scooter.blockPosition(),
                    "where the record saw him put");
            Coming coming = scooter.getAttached(Scooter.COMING);
            helper.assertTrue(coming != null && coming.caller().equals(owner.getUUID())
                    && coming.deadline() == now + ScooterCall.COME_TIMEOUT_TICKS && !coming.sitOnArrival(),
                    "his run is not to his owner, for 200 ticks, ending on his feet: " + coming);
            helper.assertValueEqual(ScooterCall.COME_TIMEOUT_TICKS, 200, "ticks before a run times out");
            helper.assertValueEqual(ScooterCall.RUN_RANGE, 24.0, "blocks within which he runs from where he is");
            helper.assertFalse(scooter.isOrderedToSit(), "the call left him sitting");

            helper.succeedWhen(() -> {
                helper.assertFalse(scooter.hasAttached(Scooter.COMING), "he is still on his way");
                helper.assertTrue(scooter.distanceTo(owner) <= ScooterCall.ARRIVE_DISTANCE + 0.5,
                        "he stopped " + scooter.distanceTo(owner) + " blocks from his owner");
                helper.assertFalse(scooter.isOrderedToSit(), "he sat when he reached his owner");
                assertUntouched(helper, byHim, byHimAt, "a far call");
                assertUntouched(helper, byCaller, byCallerAt, "a far call");
                leave(helper, owner);
            });
        });
    }

    /**
     * Called by a friend from within 24 blocks: he runs from where he is (no hop), a sit
     * order is lifted for the run, and he sits when he arrives.
     */
    @GameTest(padding = ARENA_PADDING, maxTicks = 200)
    public void aFriendCallsHimFromWhereHeIsAndHeSitsOnArrival(GameTestHelper helper) {
        arena(helper, () -> {
            ScooterRecord record = newRecord();
            ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL); // offline
            ServerPlayer stranger = playerAt(helper, new Vec3(-8.5, 1.0, 4.5));
            Wolf scooter = makeScooter(helper, owner, new Vec3(-8.5 + ScooterCall.RUN_RANGE - 1.0, 1.0, 4.5));
            record.set(scooter);
            record.addFriend(stranger.getUUID());
            Vec3 at = scooter.position();
            soundsHeardBy(stranger); // drain

            helper.assertValueEqual(ScooterCall.call(stranger, record), Outcome.COMING, "outcome of a call from 23 blocks");
            helper.assertTrue(scooter.position().equals(at), "he was moved before the run");
            helper.assertValueEqual(soundsHeardBy(stranger).stream().filter(Scooter.BARK.location()::equals).count(), 1L,
                    "barks as he set off from where he was");
            helper.assertFalse(scooter.isOrderedToSit() || scooter.isInSittingPose(), "the sit order was not lifted for the run");
            helper.assertTrue(scooter.getAttached(Scooter.COMING).sitOnArrival(), "he is not set to sit by a friend");
            double[] longestStep = {0.0};
            Vec3[] last = {at};
            helper.onEachTick(() -> {
                longestStep[0] = Math.max(longestStep[0], scooter.position().distanceTo(last[0]));
                last[0] = scooter.position();
            });
            helper.succeedWhen(() -> {
                helper.assertFalse(scooter.hasAttached(Scooter.COMING), "he is still on his way");
                helper.assertTrue(scooter.distanceTo(stranger) <= ScooterCall.ARRIVE_DISTANCE + 0.5,
                        "he stopped " + scooter.distanceTo(stranger) + " blocks from the caller");
                helper.assertTrue(scooter.isOrderedToSit() && scooter.isInSittingPose(), "he did not sit by his friend");
                helper.assertTrue(longestStep[0] < 2.0, "he jumped " + longestStep[0] + " blocks in one tick");
                leave(helper, stranger);
            });
        });
    }

    /**
     * On a lead (only his owner can put him on one) he stays put and barks once. Riding
     * something does not hold him: anyone can push him into a boat or a minecart, so a
     * call gets him out of it and he comes.
     */
    @GameTest(padding = PADDING)
    public void aLeadKeepsHimWhereHeIsAndAVehicleDoesNot(GameTestHelper helper) {
        floor(helper);
        ScooterRecord record = newRecord();
        ServerPlayer owner = playerAt(helper, new Vec3(1.5, 1.0, 1.5));
        ServerPlayer stranger = playerAt(helper, new Vec3(6.5, 1.0, 6.5));
        Wolf scooter = makeScooter(helper, owner, new Vec3(1.5, 1.0, 3.5));
        record.set(scooter);
        record.addFriend(stranger.getUUID());
        reset(scooter, false); // standing
        scooter.setNoAi(true);
        Vec3 at = scooter.position();

        scooter.setLeashedTo(owner, true);
        soundsHeardBy(stranger); // drain
        helper.assertValueEqual(ScooterCall.call(stranger, record), Outcome.BARKED, "outcome of a call while leashed");
        helper.assertValueEqual(soundsHeardBy(stranger), List.of(Scooter.BARK.location()), "sounds from a leashed dog called");
        helper.assertFalse(scooter.hasAttached(Scooter.COMING), "a leashed dog set off");
        helper.assertTrue(scooter.isLeashed() && scooter.position().equals(at), "the call moved or freed a leashed dog");

        scooter.removeLeash();
        Minecart cart = helper.spawn(EntityTypes.MINECART, new Vec3(1.5, 1.0, 3.5));
        helper.assertTrue(scooter.startRiding(cart, true, false), "control: he could not be put in a minecart");
        helper.assertValueEqual(ScooterCall.call(stranger, record), Outcome.COMING, "outcome of a call while riding");
        helper.assertFalse(scooter.isPassenger(), "the call left him in the minecart");
        Coming coming = scooter.getAttached(Scooter.COMING);
        helper.assertTrue(coming != null && coming.caller().equals(stranger.getUUID()), "a riding dog did not set off: " + coming);
        leave(helper, owner, stranger);
        helper.succeed();
    }

    /** Mid flop or roll a call is ignored; lying down is ended by one. */
    @GameTest(padding = PADDING, maxTicks = 100)
    public void aFlopOrRollIgnoresACallAndLyingDownEndsWithOne(GameTestHelper helper) {
        floor(helper);
        ScooterRecord record = newRecord();
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL); // offline
        ServerPlayer caller = playerAt(helper, new Vec3(6.5, 1.0, 6.5));
        Wolf scooter = makeScooter(helper, owner, new Vec3(1.5, 1.0, 1.5));
        record.set(scooter);
        record.addFriend(caller.getUUID());
        for (ScooterTricks.Command trick : List.of(ScooterTricks.Command.BANG_BANG, ScooterTricks.Command.ROLL_OVER)) {
            reset(scooter, true);
            ScooterTricks.perform(scooter, trick);
            Trick playing = Scooter.state(scooter).trick();
            helper.assertValueEqual(ScooterCall.call(caller, record), Outcome.NOTHING, "outcome of a call during " + trick);
            helper.assertFalse(scooter.hasAttached(Scooter.COMING), "he set off during " + trick);
            helper.assertTrue(scooter.isOrderedToSit(), "a call during " + trick + " lifted his sit order");
            assertTrick(helper, scooter, playing, "a call during " + trick);
        }

        reset(scooter, false);
        ScooterTricks.perform(scooter, ScooterTricks.Command.LIE_DOWN);
        helper.assertTrue(scooter.isOrderedToSit(), "control: lying down did not hold him");
        helper.assertValueEqual(ScooterCall.call(caller, record), Outcome.COMING, "outcome of a call while lying down");
        helper.assertFalse(scooter.isOrderedToSit(), "the call left him held down");
        helper.runAfterDelay(2, () -> assertTrick(helper, scooter, Trick.GET_UP, "a call while lying down"));
        helper.startSequence()
                .thenIdle(3)
                .thenWaitUntil(() -> {
                    helper.assertFalse(scooter.hasAttached(Scooter.COMING), "he is still on his way");
                    assertTrick(helper, scooter, Trick.NONE, "he arrived");
                    helper.assertTrue(scooter.distanceTo(caller) <= ScooterCall.ARRIVE_DISTANCE + 0.5,
                            "he stopped " + scooter.distanceTo(caller) + " blocks from the caller");
                    helper.assertTrue(scooter.isOrderedToSit(), "he did not sit by the caller");
                })
                .thenExecute(() -> leave(helper, caller))
                .thenSucceed();
    }

    /**
     * A run that cannot go on is dropped: when the caller logs out or dies, and when he
     * is sat, leashed or put in a vehicle on the way. He is left as he should be without it:
     * sitting if he was sitting when he was called or the run was to end in a sit,
     * standing otherwise.
     */
    @GameTest(padding = PADDING, maxTicks = 60)
    public void aRunThatCannotGoOnLeavesHimAsHeShouldBe(GameTestHelper helper) {
        floor(helper);
        ScooterRecord record = newRecord();
        ServerPlayer owner = playerAt(helper, new Vec3(1.5, 1.0, 6.5));
        Wolf scooter = makeScooter(helper, owner, new Vec3(1.5, 1.0, 1.5));
        record.set(scooter);
        scooter.setNoAi(true); // he never gets there, so only the drop can end the run
        ServerPlayer leaver = playerAt(helper, new Vec3(6.5, 1.0, 6.5));
        ServerPlayer casualty = playerAt(helper, new Vec3(6.5, 1.0, 6.5));
        ServerPlayer stayer = playerAt(helper, new Vec3(6.5, 1.0, 6.5));
        for (ServerPlayer friend : List.of(leaver, casualty, stayer)) {
            record.addFriend(friend.getUUID());
        }
        long far = helper.getLevel().getGameTime() + 1000;

        // Sitting when a friend called him, who then logs out: sitting again.
        reset(scooter, true);
        helper.assertValueEqual(ScooterCall.call(leaver, record), Outcome.COMING, "control: the first call");
        Coming first = scooter.getAttached(Scooter.COMING);
        helper.assertTrue(first.wasSitting() && first.sitOnArrival(), "the run does not know he was sitting: " + first);
        helper.assertFalse(scooter.isOrderedToSit() || scooter.isInSittingPose(), "control: the call left him sitting");
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(scooter.hasAttached(Scooter.COMING), "control: the run ended by itself");
            leave(helper, leaver);
        });
        helper.runAfterDelay(4, () -> {
            helper.assertFalse(scooter.hasAttached(Scooter.COMING), "the run went on after the caller logged out");
            helper.assertTrue(scooter.isOrderedToSit() && scooter.isInSittingPose(),
                    "a dog who was sitting was left standing when the caller logged out");
            // Standing when he was called, on a run that owed no sit (his owner's), and the caller dies: standing.
            reset(scooter, false);
            scooter.setAttached(Scooter.COMING, new Coming(casualty.getUUID(), far, false, Long.MAX_VALUE, false));
            casualty.setHealth(0.0F);
        });
        helper.runAfterDelay(6, () -> {
            helper.assertFalse(scooter.hasAttached(Scooter.COMING), "the run went on after the caller died");
            helper.assertFalse(scooter.isOrderedToSit() || scooter.isInSittingPose(),
                    "he sat after a dropped run that owed him no sit");
            // The same run for a dog who was sitting: sitting again.
            scooter.setAttached(Scooter.COMING, new Coming(casualty.getUUID(), far, false, Long.MAX_VALUE, true));
        });
        helper.runAfterDelay(8, () -> {
            helper.assertFalse(scooter.hasAttached(Scooter.COMING), "the run went on for a dead caller");
            helper.assertTrue(scooter.isOrderedToSit() && scooter.isInSittingPose(),
                    "a dog who was sitting was left standing when the caller died");
            // Standing when a friend called him (a run that ends in a sit), then sat by his owner: sitting.
            reset(scooter, false);
            helper.assertValueEqual(ScooterCall.call(stayer, record), Outcome.COMING, "control: a friend's call");
            helper.assertFalse(scooter.getAttached(Scooter.COMING).wasSitting(), "the run thinks he was sitting");
            scooter.setOrderedToSit(true); // his owner's right-click
        });
        helper.runAfterDelay(10, () -> {
            helper.assertFalse(scooter.hasAttached(Scooter.COMING), "the run went on after he was sat");
            helper.assertTrue(scooter.isOrderedToSit(), "the dropped run undid his owner's sit");
            // Standing, on a run that owed no sit, then leashed by his owner: standing.
            reset(scooter, false);
            scooter.setAttached(Scooter.COMING, new Coming(stayer.getUUID(), far, false, Long.MAX_VALUE, false));
            scooter.setLeashedTo(owner, true);
        });
        helper.runAfterDelay(12, () -> {
            helper.assertFalse(scooter.hasAttached(Scooter.COMING), "the run went on after he was leashed");
            helper.assertFalse(scooter.isOrderedToSit(), "he sat when he was leashed");
            // A friend's run (it ends in a sit) cut short by the friend logging out: sitting.
            scooter.removeLeash();
            helper.assertValueEqual(ScooterCall.call(stayer, record), Outcome.COMING, "control: the last call");
            leave(helper, stayer);
        });
        helper.runAfterDelay(14, () -> {
            helper.assertFalse(scooter.hasAttached(Scooter.COMING), "the run went on after the friend logged out");
            helper.assertTrue(scooter.isOrderedToSit() && scooter.isInSittingPose(),
                    "a run that was to end in a sit left him standing when it was dropped");
            // Standing, called by his owner, then put in a minecart: the run is dropped and he stays in it.
            reset(scooter, false);
            helper.assertValueEqual(ScooterCall.call(owner, record), Outcome.COMING, "control: his owner's call");
            Minecart cart = helper.spawn(EntityTypes.MINECART, new Vec3(1.5, 1.0, 1.5));
            helper.assertTrue(scooter.startRiding(cart, true, false), "control: he could not be put in a minecart");
        });
        helper.runAfterDelay(16, () -> {
            helper.assertFalse(scooter.hasAttached(Scooter.COMING), "the run went on after he was put in a minecart");
            helper.assertTrue(scooter.isPassenger() && !scooter.isOrderedToSit(), "the dropped run took him out of the minecart or sat him");
            leave(helper, owner, casualty);
            helper.succeed();
        });
    }

    /** A run that has not arrived by its deadline ends with a hop to the caller's side, and the sit it promised. */
    @GameTest(padding = PADDING, maxTicks = 60)
    public void aRunThatCannotArriveEndsWithAHopToTheCaller(GameTestHelper helper) {
        floor(helper);
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL); // offline
        ServerPlayer caller = playerAt(helper, new Vec3(6.5, 1.0, 6.5));
        Wolf scooter = makeScooter(helper, owner, new Vec3(1.5, 1.0, 1.5));
        reset(scooter, false);
        scooter.setNoAi(true); // stuck
        long deadline = helper.getLevel().getGameTime() + 20;
        scooter.setAttached(Scooter.COMING, new Coming(caller.getUUID(), deadline, true, Long.MAX_VALUE, false));
        helper.runAfterDelay(15, () -> {
            helper.assertTrue(scooter.hasAttached(Scooter.COMING) && scooter.distanceTo(caller) > 5.0,
                    "control: the run ended before its deadline");
        });
        helper.runAfterDelay(22, () -> {
            helper.assertFalse(scooter.hasAttached(Scooter.COMING), "the run went on past its deadline");
            helper.assertTrue(scooter.distanceTo(caller) <= 1.5,
                    "he was not brought to the caller's side (" + scooter.distanceTo(caller) + " blocks off)");
            helper.assertTrue(scooter.isOrderedToSit() && scooter.isInSittingPose(), "he did not sit after the hop");
            leave(helper, caller);
            helper.succeed();
        });
    }

    /** The run is his alone: a plain wolf carrying the same marker does not move for it. */
    @GameTest(padding = PADDING)
    public void aPlainWolfNeverRunsToACaller(GameTestHelper helper) {
        floor(helper);
        ServerPlayer caller = playerAt(helper, new Vec3(6.5, 1.0, 6.5));
        Wolf scooter = makeScooter(helper, caller, new Vec3(1.5, 1.0, 1.5));
        Wolf plain = tameWolf(helper, caller, new Vec3(1.5, 1.0, 3.5));
        Coming coming = new Coming(caller.getUUID(), helper.getLevel().getGameTime() + 100, false, Long.MAX_VALUE, false);
        for (Wolf wolf : List.of(scooter, plain)) {
            wolf.setOrderedToSit(false);
            wolf.setInSittingPose(false);
            wolf.setAttached(Scooter.COMING, coming);
        }
        helper.assertTrue(new ScooterComeGoal(scooter).canUse(), "control: his run cannot start");
        helper.assertFalse(new ScooterComeGoal(plain).canUse(), "a plain wolf's run can start");
        leave(helper, caller);
        helper.succeed();
    }

    /**
     * Called from another dimension he crosses over: the same UUID, still Scooter, with
     * the record following him, and he runs to the caller from 14 to 22 blocks off.
     */
    @GameTest(padding = ARENA_PADDING, maxTicks = 200)
    public void aCallAcrossDimensionsKeepsHimHimself(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerLevel end = level.getServer().getLevel(Level.END);
        helper.assertTrue(end != null, "control: the test server has no End");
        BlockPos far = new BlockPos(20000, 60, -20000);
        forceLoad(end, far, far);
        arena(helper, () -> whenTicking(helper, end, far, far, () -> {
            ScooterRecord record = newRecord();
            ServerPlayer owner = playerAt(helper, new Vec3(4.5, 1.0, 4.5));
            Wolf wolf = EntityTypes.WOLF.create(end, EntitySpawnReason.MOB_SUMMONED);
            wolf.snapTo(far.getX() + 0.5, far.getY(), far.getZ() + 0.5, 0.0F, 0.0F);
            Scooter.makeScooter(wolf, owner);
            helper.assertTrue(end.addFreshEntity(wolf), "control: the End refused the wolf");
            record.set(wolf);
            UUID id = wolf.getUUID();
            helper.assertValueEqual(record.lastSeen().orElseThrow().dimension(), Level.END, "control: where he was recorded");
            helper.assertTrue(ScooterCall.find(level.getServer(), record) == wolf, "control: he is not loaded in the End");

            helper.assertValueEqual(ScooterCall.call(owner, record), Outcome.COMING, "outcome of a call from the End");
            end.setChunkForced(far.getX() >> 4, far.getZ() >> 4, false);
            Wolf scooter = ScooterCall.find(level.getServer(), record);
            helper.assertTrue(scooter != null && scooter.level() == level, "he is not in the caller's dimension: " + scooter);
            helper.assertValueEqual(scooter.getUUID(), id, "his UUID after crossing");
            helper.assertTrue(wolf.isRemoved() && end.getEntity(id) == null, "a copy of him was left in the End");
            helper.assertTrue(Scooter.isScooter(scooter) && scooter.isOwnedBy(owner), "he is not himself after crossing");
            helper.assertValueEqual(record.scooter().orElseThrow(), id, "the recorded dog after crossing");
            helper.assertValueEqual(record.lastSeen().orElseThrow(),
                    GlobalPos.of(level.dimension(), scooter.blockPosition()), "where the record saw him arrive");
            double away = scooter.distanceTo(owner);
            helper.assertTrue(away >= ScooterCall.SPOT_MIN && away <= ScooterCall.SPOT_MAX,
                    "he arrived " + away + " blocks from the caller");
            helper.assertTrue(scooter.hasAttached(Scooter.COMING), "he is not running to the caller after crossing");
            helper.succeedWhen(() -> {
                helper.assertFalse(scooter.hasAttached(Scooter.COMING), "he is still on his way");
                helper.assertTrue(scooter.distanceTo(owner) <= ScooterCall.ARRIVE_DISTANCE + 0.5,
                        "he stopped " + scooter.distanceTo(owner) + " blocks from his owner");
                helper.assertTrue(Scooter.isScooter(scooter) && scooter.getUUID().equals(id), "he changed on the way");
                leave(helper, owner);
            });
        }));
    }

    // ----------------------------------------------------------------- fetch

    /**
     * A call to a dog who is not loaded puts a ticket on his last known chunk and waits.
     * A second call only changes who he will go to. If he never appears the call is
     * dropped with one warning that does not name him: nothing is spawned, the record is
     * kept, and the ticket runs out by itself. Fetches then rest for two minutes: a call
     * in that time loads nothing and gets a faint bark from his direction.
     */
    @GameTest(maxTicks = 420)
    public void aCallToADogWhoNeverLoadsIsDropped(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ScooterRecord record = newRecord();
        BlockPos far = helper.absolutePos(new BlockPos(3000, 1, 0));
        // Recorded far away but never added to the level: a dog that cannot be found.
        Wolf ghost = EntityTypes.WOLF.create(level, EntitySpawnReason.MOB_SUMMONED);
        ghost.snapTo(far.getX() + 0.5, far.getY(), far.getZ() + 0.5, 0.0F, 0.0F);
        record.set(ghost);
        ServerPlayer first = playerAt(helper, new Vec3(2.5, 1.0, 2.5));
        ServerPlayer second = playerAt(helper, new Vec3(5.5, 1.0, 5.5));
        ServerPlayer stranger = playerAt(helper, new Vec3(5.5, 1.0, 2.5));
        record.addFriend(first.getUUID());
        record.addFriend(second.getUUID());
        helper.assertValueEqual(ScooterCall.call(stranger, record), Outcome.NOTHING, "outcome of a stranger's call to an unloaded dog");
        helper.assertTrue(record.fetch() == null, "a stranger's call started a fetch");
        helper.assertFalse(level.isPositionEntityTicking(far), "control: his chunk is loaded before the call");

        int start = server.getTickCount();
        helper.assertValueEqual(ScooterCall.call(first, record), Outcome.FETCHING, "outcome of a call to an unloaded dog");
        ScooterRecord.Fetch fetch = record.fetch();
        helper.assertValueEqual(fetch, new ScooterRecord.Fetch(first.getUUID(), GlobalPos.of(level.dimension(), far),
                start + ScooterCall.FETCH_TIMEOUT_TICKS), "the pending fetch");
        helper.assertValueEqual(ScooterCall.FETCH_TIMEOUT_TICKS, 100, "ticks a fetch waits");
        helper.assertValueEqual(ScooterCall.call(second, record), Outcome.FETCHING, "outcome of a second call");
        helper.assertValueEqual(record.fetch(), new ScooterRecord.Fetch(second.getUUID(), fetch.at(), fetch.deadline()),
                "the fetch after a second call");

        Warnings warnings = Warnings.watch();
        helper.onEachTick(() -> {
            ScooterCall.tickFetch(server, record);
            if (record.fetch() != null) {
                giveChunksTime();
            }
        });
        helper.runAfterDelay(ScooterCall.FETCH_TIMEOUT_TICKS - 2, () -> {
            helper.assertTrue(level.isPositionEntityTicking(far), "the call did not load his chunk");
            helper.assertTrue(record.fetch() != null, "the fetch gave up early");
        });
        helper.runAfterDelay(ScooterCall.FETCH_TIMEOUT_TICKS + 2, () -> {
            helper.assertTrue(record.fetch() == null, "the fetch is still pending after its deadline");
            helper.assertValueEqual(record.scooter().orElseThrow(), ghost.getUUID(), "the record after a dropped call");
            helper.assertTrue(ScooterCall.find(server, record) == null, "a dropped call made a dog");
            helper.assertTrue(ScooterCall.FETCH_TICKET.hasTimeout(), "the fetch ticket never times out");
            // Fetches now rest: a call loads nothing (the chunk check below would catch a
            // new ticket) and is answered by a faint bark from where he was last seen.
            helper.assertValueEqual(record.fetchesRestUntil(), fetch.deadline() + ScooterCall.FETCH_COOLDOWN_TICKS,
                    "the tick fetches rest until after a dropped call");
            helper.assertValueEqual(ScooterCall.FETCH_COOLDOWN_TICKS, 2400, "ticks fetches rest");
            drainPackets(first);
            drainPackets(stranger);
            helper.assertValueEqual(ScooterCall.call(first, record), Outcome.FAINT_BARK, "outcome of a call while fetches rest");
            helper.assertTrue(record.fetch() == null, "a call while fetches rest started a fetch");
            List<Object> packets = drainPackets(first);
            List<ClientboundSoundPacket> heard = sounds(packets);
            helper.assertTrue(heard.size() == 1 && isBark(heard.get(0)), "sounds for a call while fetches rest: " + heard.size());
            helper.assertValueEqual(heard.get(0).getVolume(), ScooterTricks.FAINT_BARK_VOLUME, "volume of that bark");
            Vec3 from = new Vec3(heard.get(0).getX(), heard.get(0).getY(), heard.get(0).getZ());
            Vec3 expected = first.getEyePosition().add(ScooterTricks.FAINT_BARK_DISTANCE, 0.0, 0.0);
            helper.assertTrue(from.distanceTo(expected) < 2.0, "that bark came from " + from + ", not " + expected);
            assertNothingSaid(helper, packets, "a call while fetches rest");
            helper.assertValueEqual(ScooterCall.call(stranger, record), Outcome.NOTHING, "outcome of a stranger's call while fetches rest");
            helper.assertValueEqual(sounds(drainPackets(stranger)).size(), 0, "sounds a stranger heard while fetches rest");
        });
        helper.runAfterDelay(ScooterCall.FETCH_TICKET.timeout() + 40, () -> {
            helper.assertFalse(level.isPositionEntityTicking(far), "his chunk is still loaded after the ticket's timeout");
            List<String> dropped = warnings.close().stream().filter(line -> line.contains(far.toShortString())).toList();
            helper.assertValueEqual(dropped.size(), 1, "warnings for the dropped call: " + dropped);
            helper.assertTrue(dropped.get(0).contains("did not load"), "the warning: " + dropped);
            helper.assertFalse(dropped.get(0).toLowerCase(java.util.Locale.ROOT).contains("scooter"), "the warning names him: " + dropped);
            // Once the rest is over a call fetches again.
            restFetchesUntil(record, server.getTickCount());
            helper.assertValueEqual(ScooterCall.call(first, record), Outcome.FETCHING, "outcome of a call once the rest is over");
            // Forgetting him ends a rest too.
            restFetchesUntil(record, server.getTickCount() + 1000);
            record.clear();
            helper.assertValueEqual(record.fetchesRestUntil(), 0, "the rest after the record was cleared");
            leave(helper, first, second, stranger);
            helper.succeed();
        });
    }

    /**
     * Through the world's own record and the server's own hooks: his position is noted
     * as his chunk unloads, a shake through the real use path then loads that chunk,
     * the server tick finds him, and he is brought to the shaker and runs over.
     */
    @GameTest(environment = "gremlins-test:record_fetch", padding = ARENA_PADDING, maxTicks = 600)
    public void anUnloadedDogIsFetchedThroughTheWorldRecord(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ScooterRecord record = worldRecord(server);
        BlockPos away = helper.absolutePos(new BlockPos(3000, 1, 0));
        // Two spots in one chunk, well inside it.
        BlockPos recorded = new BlockPos((away.getX() & ~15) + 4, away.getY(), (away.getZ() & ~15) + 8);
        BlockPos moved = recorded.east(6);
        forceLoad(level, recorded, moved);
        String[] phase = {"setting up"};
        ServerPlayer[] shakerRef = {null};
        UUID[] id = {null};
        arena(helper, () -> whenTicking(helper, level, recorded, moved, () -> {
            ServerPlayer shaker = playerAt(helper, new Vec3(4.5, 1.0, 4.5));
            shakerRef[0] = shaker;
            level.setBlockAndUpdate(recorded.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(moved.below(), Blocks.STONE.defaultBlockState());
            Wolf wolf = EntityTypes.WOLF.create(level, EntitySpawnReason.MOB_SUMMONED);
            wolf.snapTo(recorded.getX() + 0.5, recorded.getY(), recorded.getZ() + 0.5, 0.0F, 0.0F);
            Scooter.makeScooter(wolf, shaker);
            helper.assertTrue(level.addFreshEntity(wolf), "control: the level refused the wolf");
            id[0] = wolf.getUUID();
            record.set(wolf);
            // He moves on after he was recorded; only the unload hook can know where he ends up.
            wolf.snapTo(moved.getX() + 0.5, moved.getY(), moved.getZ() + 0.5, 0.0F, 0.0F);
            level.setChunkForced(recorded.getX() >> 4, recorded.getZ() >> 4, false);
            phase[0] = "unloading";
        }));
        helper.onEachTick(() -> {
            if (phase[0].equals("unloading") && ScooterCall.find(server, record) == null) {
                helper.assertValueEqual(record.lastSeen().orElseThrow(), GlobalPos.of(level.dimension(), moved),
                        "where the record saw him as his chunk unloaded");
                ServerPlayer shaker = shakerRef[0];
                ItemStack bag = new ItemStack(Scooter.TREATS);
                shaker.setItemInHand(InteractionHand.MAIN_HAND, bag);
                assertShaken(helper, shaker.gameMode.useItem(shaker, level, bag, InteractionHand.MAIN_HAND), "the shake's result");
                helper.assertTrue(record.fetch() != null && record.fetch().caller().equals(shaker.getUUID()),
                        "the shake did not start a fetch: " + record.fetch());
                phase[0] = "fetching";
            }
            if (phase[0].equals("fetching") && record.fetch() != null) {
                giveChunksTime();
            }
        });
        helper.succeedWhen(() -> {
            helper.assertValueEqual(phase[0], "fetching", "phase");
            ServerPlayer shaker = shakerRef[0];
            Wolf scooter = ScooterCall.find(server, record);
            helper.assertTrue(scooter != null, "he has not loaded yet");
            helper.assertTrue(record.fetch() == null, "the fetch is still pending");
            helper.assertFalse(scooter.hasAttached(Scooter.COMING), "he is still on his way");
            helper.assertTrue(scooter.distanceTo(shaker) <= ScooterCall.ARRIVE_DISTANCE + 0.5,
                    "he stopped " + scooter.distanceTo(shaker) + " blocks from the shaker");
            helper.assertValueEqual(scooter.getUUID(), id[0], "his UUID after the fetch");
            helper.assertTrue(Scooter.isScooter(scooter) && scooter.isOwnedBy(shaker), "he is not himself after the fetch");
            helper.assertValueEqual(record.fetchesRestUntil(), 0, "the rest from fetching after a fetch that brought him");
            record.clear();
            scooter.discard();
            level.setBlockAndUpdate(recorded.below(), Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(moved.below(), Blocks.AIR.defaultBlockState());
            leave(helper, shaker);
        });
    }

    /**
     * Through the world's own record and the real use path: the first use summons him,
     * a bag on cooldown does nothing, a later use makes no second dog, and once he has
     * settled the record catches up with where he is.
     */
    @GameTest(environment = "gremlins-test:record_bag", padding = ARENA_PADDING, maxTicks = 400)
    public void treatsWorkThroughTheRealUsePath(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ScooterRecord record = worldRecord(server);
        arena(helper, () -> {
            ServerPlayer shaker = playerAt(helper, new Vec3(4.5, 1.0, 4.5));
            ItemStack bag = new ItemStack(Scooter.TREATS);
            shaker.setItemInHand(InteractionHand.MAIN_HAND, bag);
            // A dead player's bag does nothing at all: no rattle, and no dog.
            ServerPlayer dead = playerAt(helper, new Vec3(4.5, 1.0, 5.5));
            ItemStack theirs = new ItemStack(Scooter.TREATS);
            dead.setItemInHand(InteractionHand.MAIN_HAND, theirs);
            dead.setHealth(0.0F);
            drainPackets(shaker);
            helper.assertValueEqual(dead.gameMode.useItem(dead, level, theirs, InteractionHand.MAIN_HAND),
                    InteractionResult.PASS, "a dead player's use of the bag");
            helper.assertValueEqual(sounds(drainPackets(shaker)).size(), 0, "sounds from a dead player's bag");
            helper.assertFalse(record.exists(), "a dead player's bag summoned him");
            leave(helper, dead);
            assertShaken(helper, shaker.gameMode.useItem(shaker, level, bag, InteractionHand.MAIN_HAND), "the first use");
            Wolf scooter = ScooterCall.find(server, record);
            helper.assertTrue(scooter != null && scooter.isOwnedBy(shaker), "the first use did not summon him: " + scooter);
            GlobalPos appeared = record.lastSeen().orElseThrow();
            helper.assertValueEqual(shaker.gameMode.useItem(shaker, level, bag, InteractionHand.MAIN_HAND),
                    InteractionResult.PASS, "a use during the cooldown");
            shaker.getCooldowns().removeCooldown(shaker.getCooldowns().getCooldownGroup(bag));
            assertShaken(helper, shaker.gameMode.useItem(shaker, level, bag, InteractionHand.MAIN_HAND), "a use after the cooldown");
            helper.assertValueEqual(scootersWithin(shaker, 40.0), 1, "Scooters after a second use");
            helper.assertValueEqual(record.scooter().orElseThrow(), scooter.getUUID(), "the recorded dog after a second use");
            helper.assertTrue(shaker.getMainHandItem() == bag && bag.getCount() == 1, "the bag was used up");
            helper.succeedWhen(() -> {
                assertIsScooter(helper, scooter, shaker);
                helper.assertFalse(scooter.hasAttached(Scooter.COMING), "he is still on his way");
                GlobalPos here = GlobalPos.of(level.dimension(), scooter.blockPosition());
                helper.assertFalse(here.equals(appeared), "control: he sat down where he appeared");
                helper.assertValueEqual(record.lastSeen().orElseThrow(), here, "where the record last saw him");
                // The bag held out to him (a right-click on the dog himself), as the server
                // takes it: the click passes through him, the use that follows gives him his
                // treat from his owner or a friend and only rattles for a stranger, and he
                // stays sitting.
                shaker.getCooldowns().removeCooldown(shaker.getCooldowns().getCooldownGroup(bag));
                ServerPlayer friend = playerAt(helper, new Vec3(4.5, 1.0, 4.5));
                ServerPlayer stranger = playerAt(helper, new Vec3(4.5, 1.0, 4.5));
                record.addFriend(friend.getUUID());
                for (ServerPlayer player : List.of(shaker, friend, stranger)) {
                    ItemStack held = player == shaker ? bag : new ItemStack(Scooter.TREATS);
                    player.setItemInHand(InteractionHand.MAIN_HAND, held);
                    watch(player, scooter);
                    drainPackets(player);
                    helper.assertFalse(player.interactOn(scooter, InteractionHand.MAIN_HAND, scooter.position()).consumesAction(),
                            "a click on him with the bag was taken by him");
                    assertShaken(helper, player.gameMode.useItem(player, level, held, InteractionHand.MAIN_HAND),
                            "the use that follows a click on him");
                    List<Object> packets = drainPackets(player);
                    helper.assertValueEqual(rattles(sounds(packets)).size(), 1, "rattles for the bag held out to him");
                    helper.assertValueEqual(entityEvents(packets).stream()
                            .filter(event -> event.getEventId() == EntityEvent.TAMING_SUCCEEDED).count(),
                            player == stranger ? 0L : 1L, "hearts for the bag held out to him");
                    helper.assertTrue(scooter.isOrderedToSit() && scooter.isInSittingPose(), "the bag held out to him got him up");
                }
                leave(helper, friend, stranger);
                // His owner clicks again at once, with a dye in the other hand: the bag is
                // cooling down, so nothing takes the click, and nothing about him changes.
                ItemStack dye = new ItemStack(Items.DYE.pick(DyeColor.BLUE));
                shaker.setItemInHand(InteractionHand.OFF_HAND, dye);
                DyeColor collar = scooter.getCollarColor();
                helper.assertTrue(shaker.getCooldowns().isOnCooldown(bag), "control: the bag is not cooling down after the click");
                helper.assertFalse(rightClick(shaker, scooter), "a second click on him inside the cooldown was taken");
                helper.assertTrue(scooter.isOrderedToSit() && scooter.isInSittingPose(), "a second click inside the cooldown got him up");
                helper.assertValueEqual(scooter.getCollarColor(), collar, "his collar after a second click with a dye in the off hand");
                helper.assertValueEqual(dye.getCount(), 1, "dyes left after the second click");
                shaker.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                // Chat is heard against the world's record too: his name from a few blocks off calls him.
                shaker.snapTo(shaker.getX() + 8.0, shaker.getY(), shaker.getZ(), 0.0F, 0.0F);
                ScooterTricks.clearCooldown(shaker);
                ScooterTricks.onChat(shaker, "Scooter!");
                helper.assertTrue(scooter.hasAttached(Scooter.COMING), "his name in chat did not call him");
                record.clear();
                scooter.discard();
                leave(helper, shaker);
            });
        });
    }

    /**
     * Calling him again mid-run does not put off the hop: the run keeps its deadline (and
     * what it knows of how he was), so a dog who cannot get there is at his caller's side
     * ten seconds after the first call however often he is called. Someone else's call
     * is a new run with ten seconds of its own.
     */
    @GameTest(padding = PADDING, maxTicks = 260)
    public void callingAgainDoesNotPutOffTheHop(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        ScooterRecord record = newRecord();
        ServerPlayer owner = playerAt(helper, new Vec3(6.5, 1.0, 6.5));
        ServerPlayer friend = playerAt(helper, new Vec3(6.5, 1.0, 1.5));
        Wolf scooter = makeScooter(helper, owner, new Vec3(1.5, 1.0, 1.5));
        record.set(scooter);
        record.addFriend(friend.getUUID());
        reset(scooter, true);
        scooter.setNoAi(true); // stuck
        Vec3 stuckAt = scooter.position();
        long deadline = level.getGameTime() + ScooterCall.COME_TIMEOUT_TICKS;
        helper.assertValueEqual(ScooterCall.call(owner, record), Outcome.COMING, "outcome of the first call");
        helper.assertValueEqual(scooter.getAttached(Scooter.COMING).deadline(), deadline, "the first call's deadline");
        for (int delay = 40; delay < ScooterCall.COME_TIMEOUT_TICKS; delay += 40) {
            helper.runAfterDelay(delay, () -> {
                helper.assertTrue(scooter.position().equals(stuckAt), "control: he moved before the deadline");
                helper.assertValueEqual(ScooterCall.call(owner, record), Outcome.COMING, "outcome of another call mid-run");
                Coming again = scooter.getAttached(Scooter.COMING);
                helper.assertValueEqual(again.deadline(), deadline, "the run's deadline after another call");
                helper.assertTrue(again.wasSitting() && !again.sitOnArrival() && again.caller().equals(owner.getUUID()),
                        "the run after another call: " + again);
            });
        }
        helper.runAfterDelay(ScooterCall.COME_TIMEOUT_TICKS - 3, () ->
                helper.assertTrue(scooter.hasAttached(Scooter.COMING) && scooter.position().equals(stuckAt),
                        "control: the run ended before its deadline"));
        helper.runAfterDelay(ScooterCall.COME_TIMEOUT_TICKS + 2, () -> {
            helper.assertFalse(scooter.hasAttached(Scooter.COMING), "the run went on past the first call's deadline");
            helper.assertTrue(scooter.distanceTo(owner) <= 1.5,
                    "he was not at his caller's side ten seconds after the first call (" + scooter.distanceTo(owner) + " blocks off)");
            scooter.snapTo(stuckAt.x, stuckAt.y, stuckAt.z, 0.0F, 0.0F);
            helper.assertValueEqual(ScooterCall.call(owner, record), Outcome.COMING, "control: a new call from his owner");
        });
        helper.runAfterDelay(ScooterCall.COME_TIMEOUT_TICKS + 12, () -> {
            helper.assertValueEqual(ScooterCall.call(friend, record), Outcome.COMING, "outcome of a friend's call mid-run");
            Coming theirs = scooter.getAttached(Scooter.COMING);
            helper.assertTrue(theirs.caller().equals(friend.getUUID()) && theirs.sitOnArrival(), "the friend's run: " + theirs);
            helper.assertValueEqual(theirs.deadline(), level.getGameTime() + ScooterCall.COME_TIMEOUT_TICKS,
                    "the deadline of a run to someone else");
            leave(helper, owner, friend);
            helper.succeed();
        });
    }

    /**
     * A run is saved with him, so that a dog saved or unloaded mid-run is not left as
     * the run had him: when he loads the run is dropped, and he sits again if he was
     * sitting when he was called.
     */
    @GameTest(padding = PADDING)
    public void aRunHeWasSavedWithIsDroppedWhenHeLoads(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        ScooterRecord record = newRecord();
        ServerPlayer owner = playerAt(helper, new Vec3(6.5, 1.0, 6.5));
        for (boolean sitting : List.of(true, false)) {
            Wolf scooter = makeScooter(helper, owner, new Vec3(1.5, 1.0, 1.5));
            scooter.setNoAi(true);
            record.set(scooter);
            reset(scooter, sitting);
            helper.assertValueEqual(ScooterCall.call(owner, record), Outcome.COMING, "control: the call");
            Coming run = scooter.getAttached(Scooter.COMING);
            helper.assertFalse(scooter.isOrderedToSit(), "control: the call left him sitting");

            Wolf loaded = savedAndLoaded(helper, scooter);
            helper.assertTrue(run.equals(loaded.getAttached(Scooter.COMING)),
                    "the run was not saved with him: " + loaded.getAttached(Scooter.COMING));
            helper.assertFalse(loaded.isOrderedToSit(), "control: he was saved sitting");
            helper.assertTrue(level.addFreshEntity(loaded), "control: the level refused him");
            helper.assertFalse(loaded.hasAttached(Scooter.COMING), "he loaded still on a run");
            helper.assertTrue(loaded.isOrderedToSit() == sitting && loaded.isInSittingPose() == sitting,
                    "he loaded " + (sitting ? "standing, though he was sitting when called" : "sitting, though he was not"));
            loaded.discard();
        }
        leave(helper, owner);
        helper.succeed();
    }

    /**
     * The dead call nobody: their call, their yell (in reach or out of it) and their
     * tricks do nothing, with no sound and no cooldown. Alive again, they are heard.
     * A spectator's call is ignored too.
     */
    @GameTest(padding = PADDING)
    public void theDeadAndSpectatorsCallNobody(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        ScooterRecord record = newRecord();
        ServerPlayer owner = playerAt(helper, new Vec3(6.5, 1.0, 6.5));
        Wolf scooter = makeScooter(helper, owner, new Vec3(1.5, 1.0, 1.5));
        scooter.setNoAi(true);
        record.set(scooter);
        // A second dog of theirs, recorded but not loaded, 60 blocks off: out of a short yell's reach.
        ScooterRecord away = newRecord();
        Wolf unloaded = EntityTypes.WOLF.create(level, EntitySpawnReason.MOB_SUMMONED);
        unloaded.snapTo(owner.getX() + 60.0, owner.getY(), owner.getZ(), 0.0F, 0.0F);
        Scooter.makeScooter(unloaded, owner);
        away.set(unloaded);
        Vec3 at = scooter.position();

        owner.setHealth(0.0F);
        helper.assertFalse(owner.isAlive(), "control: the owner is alive");
        drainPackets(owner);
        helper.assertValueEqual(ScooterCall.call(owner, record), Outcome.NOTHING, "outcome of a dead player's call");
        helper.assertValueEqual(ScooterCall.call(owner, scooter, record), Outcome.NOTHING,
                "outcome of a dead player's call to him directly");
        helper.assertValueEqual(ScooterCall.call(owner, away), Outcome.NOTHING,
                "outcome of a dead player's call to a dog who is not loaded");
        helper.assertTrue(away.fetch() == null, "a dead player's call started a fetch");
        ScooterTricks.onChat(owner, "scooter", record); // in reach: it would call him
        ScooterTricks.onChat(owner, "scooter", away); // out of reach: it would get a faint bark
        Vec3 beside = owner.position();
        owner.snapTo(at.x + 2.0, at.y, at.z, 0.0F, 0.0F);
        ScooterTricks.onChat(owner, "scooter", record); // beside him: it would make him bark
        ScooterTricks.onChat(owner, "roll over", record);
        assertTrick(helper, scooter, Trick.NONE, "a dead player's words");
        owner.snapTo(beside.x, beside.y, beside.z, 0.0F, 0.0F);
        List<Object> packets = drainPackets(owner);
        helper.assertValueEqual(sounds(packets).size(), 0, "sounds a dead player heard for their calls and yells");
        assertNothingSaid(helper, packets, "a dead player's calls and yells");
        helper.assertFalse(owner.hasAttached(Scooter.LAST_COMMAND_TICK), "a dead player's chat started a cooldown");
        helper.assertFalse(scooter.hasAttached(Scooter.COMING), "he set off for a dead player");
        helper.assertTrue(scooter.position().equals(at) && scooter.isOrderedToSit(), "he moved or got up for a dead player");

        // Alive again: the same yells are heard.
        owner.setHealth(owner.getMaxHealth());
        ScooterTricks.onChat(owner, "scooter", away);
        List<ClientboundSoundPacket> faint = sounds(drainPackets(owner));
        helper.assertTrue(faint.size() == 1 && isBark(faint.get(0)), "control: sounds for a yell out of reach: " + faint.size());
        ScooterTricks.clearCooldown(owner);
        ScooterTricks.onChat(owner, "scooter", record);
        helper.assertTrue(scooter.hasAttached(Scooter.COMING), "control: his name did not call him");

        scooter.removeAttached(Scooter.COMING);
        ServerPlayer spectator = (ServerPlayer) helper.makeMockServerPlayer(GameType.SPECTATOR);
        record.addFriend(spectator.getUUID());
        helper.assertTrue(ScooterCall.listensTo(spectator, scooter, record), "control: he does not listen to the spectator");
        helper.assertValueEqual(ScooterCall.call(spectator, record), Outcome.NOTHING, "outcome of a spectator's call");
        helper.assertValueEqual(ScooterCall.call(spectator, scooter, record), Outcome.NOTHING,
                "outcome of a spectator's call to him directly");
        helper.assertFalse(scooter.hasAttached(Scooter.COMING), "he set off for a spectator");
        leave(helper, owner);
        helper.succeed();
    }

    /**
     * A fetch that could not bring him rests fetches for two minutes: here, the dog who
     * turns up on a lead (he barks once and stays). The rest ends as soon as a call sets
     * him running. A dog who turns up after his caller has gone starts no rest, and nor
     * does a dog with no known position, who is not looked for at all: one warning
     * however often he is called, and a faint bark from nowhere in particular.
     */
    @GameTest(padding = PADDING)
    public void onlyAFetchThatCouldNotBringHimRestsFetches(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer owner = playerAt(helper, new Vec3(6.5, 1.0, 6.5));
        ServerPlayer friend = playerAt(helper, new Vec3(6.5, 1.0, 1.5));
        ServerPlayer goer = playerAt(helper, new Vec3(1.5, 1.0, 6.5));
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1.0, 1.5));

        // Found, but on a lead.
        ScooterRecord record = newRecord();
        Wolf leashed = notYetLoaded(level, owner, at, record);
        record.addFriend(friend.getUUID());
        helper.assertValueEqual(ScooterCall.call(friend, record), Outcome.FETCHING, "outcome of a call to a dog who is not loaded");
        helper.assertValueEqual(record.fetchesRestUntil(), 0, "control: the rest while a fetch waits");
        helper.assertTrue(level.addFreshEntity(leashed), "control: the level refused him");
        leashed.setNoAi(true);
        leashed.setLeashedTo(owner, true);
        soundsHeardBy(friend); // drain
        ScooterCall.tickFetch(server, record);
        helper.assertTrue(record.fetch() == null, "the fetch went on after he was found");
        helper.assertValueEqual(soundsHeardBy(friend), List.of(Scooter.BARK.location()), "sounds from a fetched dog on a lead");
        helper.assertTrue(leashed.isLeashed() && leashed.position().equals(at) && !leashed.hasAttached(Scooter.COMING),
                "a fetched dog on a lead moved, set off or was freed");
        helper.assertValueEqual(record.fetchesRestUntil(), server.getTickCount() + ScooterCall.FETCH_COOLDOWN_TICKS,
                "the tick fetches rest until after finding him on a lead");
        // The rest is from fetching only: loaded, he is called as ever. On his lead that changes nothing.
        int rest = record.fetchesRestUntil();
        helper.assertValueEqual(ScooterCall.call(friend, record), Outcome.BARKED, "outcome of a call to him on his lead while fetches rest");
        helper.assertValueEqual(record.fetchesRestUntil(), rest, "the rest after another call to him on his lead");
        // Off the lead he comes, and that ends the rest: unloaded again, he is fetched at once.
        leashed.removeLeash();
        helper.assertValueEqual(ScooterCall.call(friend, record), Outcome.COMING, "outcome of a call to him loaded while fetches rest");
        helper.assertValueEqual(record.fetchesRestUntil(), 0, "the rest once a call set him running");
        leashed.discard();
        helper.assertValueEqual(ScooterCall.call(friend, record), Outcome.FETCHING, "outcome of a call to him unloaded after he came");

        // Found, but the caller has gone.
        ScooterRecord left = newRecord();
        Wolf late = notYetLoaded(level, owner, at, left);
        left.addFriend(goer.getUUID());
        helper.assertValueEqual(ScooterCall.call(goer, left), Outcome.FETCHING, "outcome of a call by someone about to leave");
        leave(helper, goer);
        helper.assertTrue(level.addFreshEntity(late), "control: the level refused the second dog");
        late.setNoAi(true);
        ScooterCall.tickFetch(server, left);
        helper.assertTrue(left.fetch() == null && !late.hasAttached(Scooter.COMING), "the fetch went on for a caller who has gone");
        helper.assertValueEqual(left.fetchesRestUntil(), 0, "the rest after a fetch whose caller left");
        late.discard();
        helper.assertValueEqual(ScooterCall.call(owner, left), Outcome.FETCHING, "outcome of his owner's call after a fetch whose caller left");

        // No known position (a record from before positions were kept, and a friend added since).
        CompoundTag old = new CompoundTag();
        old.store("pet", UUIDUtil.CODEC, UUID.randomUUID());
        ScooterRecord nowhere = ScooterRecord.TYPE.codec().parse(NbtOps.INSTANCE, old).getOrThrow();
        nowhere.addFriend(friend.getUUID());
        Warnings warnings = Warnings.watch();
        drainPackets(friend);
        helper.assertValueEqual(ScooterCall.call(friend, nowhere), Outcome.FAINT_BARK, "outcome of a call to a dog with no known position");
        List<Object> first = drainPackets(friend);
        helper.assertValueEqual(ScooterCall.call(friend, nowhere), Outcome.FAINT_BARK, "outcome of a second call to him");
        List<Object> second = drainPackets(friend);
        List<String> logged = warnings.close().stream().filter(line -> line.contains("no known position")).toList();
        helper.assertTrue(nowhere.fetch() == null, "a fetch was started with nowhere to look");
        helper.assertValueEqual(nowhere.fetchesRestUntil(), 0, "the rest with nowhere to look");
        for (List<Object> packets : List.of(first, second)) {
            List<ClientboundSoundPacket> heard = sounds(packets);
            helper.assertTrue(heard.size() == 1 && isBark(heard.get(0)), "sounds for a call with nowhere to look: " + heard.size());
            helper.assertValueEqual(heard.get(0).getVolume(), ScooterTricks.FAINT_BARK_VOLUME_OTHER_DIMENSION,
                    "volume of a bark from nowhere in particular");
            assertNothingSaid(helper, packets, "a call with nowhere to look");
        }
        helper.assertValueEqual(logged.size(), 1, "warnings for two calls with nowhere to look: " + logged);
        helper.assertFalse(logged.get(0).toLowerCase(java.util.Locale.ROOT).contains("scooter"), "the warning names him: " + logged);
        leave(helper, owner, friend);
        helper.succeed();
    }

    /**
     * Vanilla takes him out of the dimension he leaves before the other one accepts him,
     * and does not say if it refuses (his UUID is already known there). That is logged,
     * once, without his name; nothing is respawned.
     */
    @GameTest(padding = PADDING, maxTicks = 200)
    public void aCrossingTheOtherDimensionRefusesIsLogged(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        ServerLevel end = level.getServer().getLevel(Level.END);
        helper.assertTrue(end != null, "control: the test server has no End");
        BlockPos far = new BlockPos(-20000, 60, -20000); // a chunk no other test uses
        forceLoad(end, far, far);
        whenTicking(helper, end, far, far, () -> {
            ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL); // offline
            Vec3 to = Vec3.atBottomCenterOf(far);
            Warnings warnings = Warnings.watch();
            // Control: a crossing the End accepts logs nothing.
            Wolf welcome = makeScooter(helper, owner, new Vec3(1.5, 1.0, 1.5));
            Wolf arrived = Scooter.relocate(welcome, end, to);
            helper.assertTrue(arrived != welcome && end.getEntity(welcome.getUUID()) == arrived, "control: he did not cross");
            arrived.discard();

            Wolf scooter = makeScooter(helper, owner, new Vec3(3.5, 1.0, 3.5));
            Wolf clash = EntityTypes.WOLF.create(end, EntitySpawnReason.MOB_SUMMONED);
            clash.setUUID(scooter.getUUID());
            clash.snapTo(to.x, to.y, to.z, 0.0F, 0.0F);
            helper.assertTrue(end.addFreshEntity(clash), "control: the End refused the wolf that is in his way");
            Scooter.relocate(scooter, end, to);
            List<String> logged = warnings.close().stream().filter(line -> line.contains("could not be placed")).toList();
            helper.assertTrue(scooter.isRemoved() && end.getEntity(scooter.getUUID()) == clash,
                    "control: the End took him in after all");
            helper.assertValueEqual(logged.size(), 1, "warnings for two crossings, one refused: " + logged);
            helper.assertTrue(logged.get(0).contains(Level.END.identifier().toString()), "the warning does not say where: " + logged);
            helper.assertFalse(logged.get(0).toLowerCase(java.util.Locale.ROOT).contains("scooter"), "the warning names him: " + logged);
            clash.discard();
            end.setChunkForced(far.getX() >> 4, far.getZ() >> 4, false);
            helper.succeed();
        });
    }

    // --------------------------------------------------------- held out to him

    /**
     * A bag held out to him is not a click on him: the click passes through to the bag,
     * whoever holds it (a renamed bag too), so his owner's click neither sits nor stands
     * him. An empty hand is still his owner's sit and stand, and any other wolf is
     * clicked as it always was, bag or no bag.
     */
    @GameTest(padding = PADDING)
    public void aBagHeldOutToHimIsNotAClickOnHim(GameTestHelper helper) {
        floor(helper);
        ServerPlayer owner = playerAt(helper, new Vec3(1.5, 1.0, 1.5));
        ServerPlayer stranger = playerAt(helper, new Vec3(1.5, 1.0, 5.5));
        Wolf scooter = makeScooter(helper, owner, new Vec3(3.5, 1.0, 3.5));
        Wolf plain = sittingWolf(helper, owner, new Vec3(5.5, 1.0, 5.5));
        scooter.setNoAi(true);
        ItemStack renamed = new ItemStack(Scooter.TREATS);
        renamed.set(DataComponents.CUSTOM_NAME, Component.literal("Snacks"));
        for (ItemStack bag : List.of(new ItemStack(Scooter.TREATS), renamed)) {
            for (ServerPlayer player : List.of(owner, stranger)) {
                player.setItemInHand(InteractionHand.MAIN_HAND, bag);
                for (boolean sitting : List.of(true, false)) {
                    reset(scooter, sitting);
                    InteractionResult result = player.interactOn(scooter, InteractionHand.MAIN_HAND, scooter.position());
                    helper.assertFalse(result.consumesAction(), "a click on him with the bag was taken by him: " + result);
                    helper.assertTrue(scooter.isOrderedToSit() == sitting && scooter.isInSittingPose() == sitting,
                            "a click on him with the bag changed his sit (was sitting: " + sitting + ")");
                }
            }
        }

        // Controls. An empty hand: his owner sits and stands him, as vanilla.
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        reset(scooter, true);
        helper.assertTrue(owner.interactOn(scooter, InteractionHand.MAIN_HAND, scooter.position()).consumesAction(),
                "his owner's empty-handed click was not taken");
        helper.assertFalse(scooter.isOrderedToSit(), "his owner's empty-handed click did not stand him");
        // A plain wolf: its owner's click sits and stands it with the bag in hand too, and a stranger's does nothing.
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Scooter.TREATS));
        for (boolean sitting : List.of(false, true)) {
            helper.assertTrue(owner.interactOn(plain, InteractionHand.MAIN_HAND, plain.position()).consumesAction(),
                    "a plain wolf's owner's click with the bag was not taken");
            helper.assertValueEqual(plain.isOrderedToSit(), sitting, "a plain wolf's sit order after its owner's click with the bag");
        }
        helper.assertFalse(stranger.interactOn(plain, InteractionHand.MAIN_HAND, plain.position()).consumesAction(),
                "a stranger's click on a plain wolf with the bag was taken");
        helper.assertTrue(plain.isOrderedToSit(), "a stranger's click with the bag changed a plain wolf's sit");
        leave(helper, owner, stranger);
        helper.succeed();
    }

    /**
     * While the bag cools down its use passes, and the game then tries the click with
     * the off hand. With the bag in the main hand that click passes through him too: a
     * second click (or a held button) neither sits nor stands him, and a dye in the off
     * hand does not reach his collar. With the bag in the off hand the main hand goes
     * first, as over any off-hand item: his owner's click is vanilla's sit and stand.
     */
    @GameTest(padding = PADDING)
    public void aClickWhileTheBagCoolsDownIsNotAClickOnHimEither(GameTestHelper helper) {
        floor(helper);
        ServerPlayer owner = playerAt(helper, new Vec3(1.5, 1.0, 1.5));
        ServerPlayer stranger = playerAt(helper, new Vec3(1.5, 1.0, 5.5));
        Wolf scooter = makeScooter(helper, owner, new Vec3(3.5, 1.0, 3.5));
        Wolf plain = sittingWolf(helper, owner, new Vec3(5.5, 1.0, 5.5));
        scooter.setNoAi(true);
        ItemStack bag = new ItemStack(Scooter.TREATS);
        ItemStack dye = new ItemStack(Items.DYE.pick(DyeColor.BLUE));
        owner.setItemInHand(InteractionHand.MAIN_HAND, bag);
        owner.setItemInHand(InteractionHand.OFF_HAND, dye);
        owner.getCooldowns().addCooldown(bag, DogTreatsItem.COOLDOWN_TICKS);
        DyeColor collar = scooter.getCollarColor();
        helper.assertTrue(collar != DyeColor.BLUE, "control: his collar is already blue");
        for (boolean sitting : List.of(true, false)) {
            reset(scooter, sitting);
            for (int click = 1; click <= 2; click++) {
                helper.assertFalse(rightClick(owner, scooter), "click " + click + " on him while the bag cools down was taken");
                helper.assertTrue(scooter.isOrderedToSit() == sitting && scooter.isInSittingPose() == sitting,
                        "click " + click + " while the bag cools down changed his sit (was sitting: " + sitting + ")");
                helper.assertValueEqual(scooter.getCollarColor(), collar, "his collar after click " + click + " with a dye in the off hand");
                helper.assertValueEqual(dye.getCount(), 1, "dyes left after click " + click);
            }
        }
        // Control: the same off-hand click does dye a plain wolf's collar.
        helper.assertTrue(owner.interactOn(plain, InteractionHand.OFF_HAND, plain.position()).consumesAction(),
                "control: the off hand's dye was not taken by a plain wolf");
        helper.assertValueEqual(plain.getCollarColor(), DyeColor.BLUE, "control: a plain wolf's collar after the off hand's dye");
        // And a plain wolf takes the whole click with its owner's main hand, bag or no bag.
        helper.assertTrue(rightClick(owner, plain), "a plain wolf's owner's click while the bag cools down was not taken");
        helper.assertFalse(plain.isOrderedToSit(), "a plain wolf's owner's click while the bag cools down did not stand it");

        // The bag in the off hand: the main hand goes first.
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        owner.setItemInHand(InteractionHand.OFF_HAND, bag);
        reset(scooter, true);
        helper.assertTrue(rightClick(owner, scooter), "his owner's empty main hand, with the bag in the other, was not taken");
        helper.assertFalse(scooter.isOrderedToSit(), "his owner's empty main hand, with the bag in the other, did not stand him");
        // The one click of his owner's that vanilla lets through the main hand is a dye of
        // the colour his collar already is: the off hand's bag is then held out to him too.
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DYE.pick(scooter.getCollarColor())));
        reset(scooter, true);
        for (InteractionHand hand : InteractionHand.values()) {
            helper.assertFalse(owner.interactOn(scooter, hand, scooter.position()).consumesAction(),
                    "his owner's click on him (" + hand + ") with the bag in the off hand, past a spent dye, was taken");
        }
        helper.assertTrue(scooter.isOrderedToSit(), "the bag in the off hand, past a spent dye, changed his sit");
        // Someone whose main-hand click he ignores anyway reaches the bag in the off hand.
        stranger.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Scooter.TREATS));
        for (InteractionHand hand : InteractionHand.values()) {
            helper.assertFalse(stranger.interactOn(scooter, hand, scooter.position()).consumesAction(),
                    "a stranger's click on him (" + hand + ") with the bag in the off hand was taken");
        }
        helper.assertTrue(scooter.isOrderedToSit(), "a stranger's click changed his sit");
        leave(helper, owner, stranger);
        helper.succeed();
    }

    // --------------------------------------------------------------- helpers

    /** A record of the test's own, never the world's: keeps parallel tests apart. */
    static ScooterRecord newRecord() {
        return ScooterRecord.TYPE.constructor().get();
    }

    /**
     * The world's own record, emptied: nothing recorded and nothing retired. The test
     * world is kept between runs, so whatever an earlier, failed run left in the record
     * must not reach this one. (Nothing in the mod takes a UUID off the retired list
     * but removing its dog, hence the reflection.)
     */
    static ScooterRecord worldRecord(MinecraftServer server) {
        ScooterRecord record = ScooterRecord.get(server);
        record.clear();
        try {
            Field retired = ScooterRecord.class.getDeclaredField("retired");
            retired.setAccessible(true);
            ((Set<?>) retired.get(record)).clear();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot empty the world's record", e);
        }
        return record;
    }

    /**
     * Turns the test's barrier cage into open ground: a stone floor {@link #ARENA_REACH}
     * blocks beyond the structure on every side, no walls or roof, and the chunks under
     * it force-loaded so entities tick out there. Runs {@code body} once they do. (The
     * forced chunks are left to the test runner, which unforces everything after each
     * batch: another test's structure may share one.)
     */
    static void arena(GameTestHelper helper, Runnable body) {
        ServerLevel level = helper.getLevel();
        BlockPos min = helper.absolutePos(new BlockPos(-ARENA_REACH, 0, -ARENA_REACH));
        BlockPos max = helper.absolutePos(new BlockPos(7 + ARENA_REACH, 0, 7 + ARENA_REACH));
        forceLoad(level, min, max);
        whenTicking(helper, level, min, max, () -> {
            for (int x = -1; x <= 8; x++) {
                for (int z = -1; z <= 8; z++) {
                    for (int y = 0; y <= 8; y++) {
                        if (helper.getBlockState(new BlockPos(x, y, z)).is(Blocks.BARRIER)) {
                            helper.setBlock(x, y, z, Blocks.AIR);
                        }
                    }
                }
            }
            for (int x = -ARENA_REACH; x <= 7 + ARENA_REACH; x++) {
                for (int z = -ARENA_REACH; z <= 7 + ARENA_REACH; z++) {
                    helper.setBlock(x, 0, z, Blocks.STONE);
                }
            }
            body.run();
        });
    }

    /**
     * Force-loads every chunk from {@code min} to {@code max} and loads them and their
     * neighbours on the spot. The test server does not wait between ticks, so chunks
     * left to load by themselves can take any number of ticks to turn up.
     */
    static void forceLoad(ServerLevel level, BlockPos min, BlockPos max) {
        for (int cx = min.getX() >> 4; cx <= max.getX() >> 4; cx++) {
            for (int cz = min.getZ() >> 4; cz <= max.getZ() >> 4; cz++) {
                level.setChunkForced(cx, cz, true);
            }
        }
        for (int cx = (min.getX() >> 4) - 2; cx <= (max.getX() >> 4) + 2; cx++) {
            for (int cz = (min.getZ() >> 4) - 2; cz <= (max.getZ() >> 4) + 2; cz++) {
                level.getChunk(cx, cz);
            }
        }
    }

    /**
     * Runs {@code body} once every chunk from {@code min} to {@code max} ticks entities.
     * A sequence step, not runAfterDelay: the body may schedule callbacks of its own,
     * which the framework cannot take while it is running its delayed callbacks.
     */
    static void whenTicking(GameTestHelper helper, ServerLevel level, BlockPos min, BlockPos max, Runnable body) {
        helper.startSequence().thenWaitUntil(() -> {
            for (int cx = min.getX() >> 4; cx <= max.getX() >> 4; cx++) {
                for (int cz = min.getZ() >> 4; cz <= max.getZ() >> 4; cz++) {
                    helper.assertTrue(level.isPositionEntityTicking(new BlockPos(cx << 4, min.getY(), cz << 4)),
                            "chunk " + cx + ", " + cz + " is not ticking entities yet");
                }
            }
        }).thenExecute(body);
    }

    /**
     * Holds the server thread back for a moment. The test server does not wait between
     * ticks, so a wait counted in ticks (the fetch's) can run out before a chunk has
     * had the time to load that it gets on a real server; a test of such a wait calls
     * this once a tick while it lasts.
     */
    static void giveChunksTime() {
        try {
            Thread.sleep(CHUNK_TIME_MILLIS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** An in-level mock player (in the player list, with a connection) at a relative position. */
    static ServerPlayer playerAt(GameTestHelper helper, Vec3 relative) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        placeOwner(helper, player, relative);
        return player;
    }

    /** Logs in-level mock players out again. */
    static void leave(GameTestHelper helper, ServerPlayer... players) {
        for (ServerPlayer player : players) {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    /** The server took the use and swings the arm itself (the client predicted nothing). */
    static void assertShaken(GameTestHelper helper, InteractionResult result, String what) {
        helper.assertTrue(result instanceof InteractionResult.Success success
                && success.swingSource() == InteractionResult.SwingSource.SERVER_ONLY, what + " was " + result);
    }

    /** A wolf supplier for when no wolf may be asked for: gives none, and counts the asking. */
    static final class NoWolf implements Supplier<@Nullable Wolf> {
        int asked;

        @Override
        public @Nullable Wolf get() {
            asked++;
            return null;
        }
    }

    static Supplier<@Nullable Wolf> newWolf(ServerLevel level) {
        return () -> EntityTypes.WOLF.create(level, EntitySpawnReason.MOB_SUMMONED);
    }

    /**
     * A plain tamed wolf, told to sit, with no AI: nothing can push it off its spot (a
     * dog running past it would, now and then), while a call that wrongly reached it
     * would still show in its sit order, its markers or a hop.
     */
    static Wolf sittingWolf(GameTestHelper helper, ServerPlayer owner, Vec3 relative) {
        Wolf wolf = tameWolf(helper, owner, relative);
        wolf.setOrderedToSit(true);
        wolf.setInSittingPose(true);
        wolf.setNoAi(true);
        return wolf;
    }

    /** A plain sitting wolf shows no reaction: where it was, still sitting, none of his markers. */
    static void assertUntouched(GameTestHelper helper, Wolf plain, Vec3 at, String after) {
        helper.assertTrue(plain.position().distanceTo(at) < 0.01, "a plain wolf moved after " + after);
        helper.assertTrue(plain.isOrderedToSit() && plain.isInSittingPose(), "a plain wolf got up after " + after);
        helper.assertFalse(plain.hasAttached(Scooter.COMING) || plain.hasAttached(Scooter.STATE),
                "a plain wolf gained one of his markers after " + after);
        helper.assertFalse(plain.isAngry() || plain.isInLove(), "a plain wolf reacted to " + after);
    }

    static int scootersWithin(ServerPlayer player, double blocks) {
        return player.level().getEntitiesOfClass(Wolf.class, player.getBoundingBox().inflate(blocks), Scooter::isScooter).size();
    }

    /** True if nothing solid lies between the player's eyes and a dog standing at {@code spot}. */
    static boolean canSee(ServerPlayer player, Vec3 spot) {
        return player.level().clip(new ClipContext(player.getEyePosition(), spot.add(0.0, 0.5, 0.0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    /** Renames a stack through a real anvil menu and returns what comes out of the result slot. */
    static ItemStack renamedInAnAnvil(GameTestHelper helper, ServerPlayer player, ItemStack stack, String name) {
        AnvilMenu anvil = new AnvilMenu(0, player.getInventory());
        anvil.getSlot(0).set(stack);
        helper.assertTrue(anvil.setItemName(name), "the anvil refused the name");
        ItemStack result = anvil.getSlot(2).getItem();
        helper.assertTrue(result.is(stack.getItem()) && result.getCount() == 1, "the anvil offered " + result);
        helper.assertValueEqual(result.get(DataComponents.CUSTOM_NAME), Component.literal(name), "the anvil result's name");
        helper.assertValueEqual(anvil.getCost(), 1, "the anvil's price for a rename");
        helper.assertTrue(anvil.getSlot(2).mayPickup(player), "the renamed stack cannot be taken out");
        return result.copy();
    }

    /** Sound events sent to an in-level mock player since the last drain. */
    static List<Identifier> soundsHeardBy(ServerPlayer player) {
        return soundPackets(player).stream().map(ScooterCallGameTests::soundId).toList();
    }

    /** Sound packets sent to an in-level mock player since the last drain. */
    static List<ClientboundSoundPacket> soundPackets(ServerPlayer player) {
        return sounds(drainPackets(player));
    }

    static List<ClientboundSoundPacket> sounds(List<Object> packets) {
        List<ClientboundSoundPacket> found = new ArrayList<>();
        packets.forEach(packet -> collect(packet, ClientboundSoundPacket.class, found));
        return found;
    }

    static List<ClientboundEntityEventPacket> entityEvents(List<Object> packets) {
        List<ClientboundEntityEventPacket> found = new ArrayList<>();
        packets.forEach(packet -> collect(packet, ClientboundEntityEventPacket.class, found));
        return found;
    }

    /**
     * Packets that would put words in front of the player: system chat (the action bar
     * included), action-bar and title text, and chat from players or commands.
     */
    static List<Object> messages(List<Object> packets) {
        List<Object> found = new ArrayList<>();
        for (Class<?> type : List.of(ClientboundSystemChatPacket.class, ClientboundSetActionBarTextPacket.class,
                ClientboundSetTitleTextPacket.class, ClientboundSetSubtitleTextPacket.class,
                ClientboundPlayerChatPacket.class, ClientboundDisguisedChatPacket.class)) {
            packets.forEach(packet -> collect(packet, type, found));
        }
        return found;
    }

    /** Nothing in {@code packets} would show the player any words. */
    static void assertNothingSaid(GameTestHelper helper, List<Object> packets, String after) {
        helper.assertValueEqual(messages(packets).size(), 0, "messages shown to the player after " + after);
    }

    /**
     * A right-click on an entity as the game makes it: each hand in turn, first the click
     * on the entity, then the use of what the hand holds, until one of them is taken.
     * Returns whether anything took it.
     */
    static boolean rightClick(ServerPlayer player, Entity entity) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (player.interactOn(entity, hand, entity.position()).consumesAction()) {
                return true;
            }
            ItemStack held = player.getItemInHand(hand);
            if (!held.isEmpty() && player.gameMode.useItem(player, player.level(), held, hand).consumesAction()) {
                return true;
            }
        }
        return false;
    }

    /** A Scooter of {@code owner}'s recorded at {@code at} who is not in the level: to the record, a dog whose chunk is not loaded. */
    static Wolf notYetLoaded(ServerLevel level, ServerPlayer owner, Vec3 at, ScooterRecord record) {
        Wolf wolf = EntityTypes.WOLF.create(level, EntitySpawnReason.MOB_SUMMONED);
        wolf.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
        Scooter.makeScooter(wolf, owner);
        record.set(wolf);
        return wolf;
    }

    /** Saves a wolf as the game would and reads it back; the original is discarded and the copy is not yet in the level. */
    static Wolf savedAndLoaded(GameTestHelper helper, Wolf wolf) {
        ServerLevel level = (ServerLevel) wolf.level();
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        wolf.saveWithoutId(out);
        CompoundTag tag = out.buildResult();
        wolf.discard();
        Entity loaded = EntityType.create(EntityTypes.WOLF,
                TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag),
                level, EntitySpawnReason.LOAD).orElse(null);
        helper.assertTrue(loaded instanceof Wolf, "the saved wolf did not load as a wolf: " + loaded);
        return (Wolf) loaded;
    }

    /** Sets the tick fetches rest until, as time passing would (the rest is two minutes long). */
    static void restFetchesUntil(ScooterRecord record, int tick) {
        try {
            Field rest = ScooterRecord.class.getDeclaredField("fetchesRestUntil");
            rest.setAccessible(true);
            rest.setInt(record, tick);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot set the record's fetch rest", e);
        }
    }

    /** The mod's own log lines at WARN or above, from {@link #watch} until {@link #close}. */
    static final class Warnings {
        private final List<String> lines = new ArrayList<>();
        private final org.apache.logging.log4j.core.Logger logger =
                (org.apache.logging.log4j.core.Logger) LogManager.getLogger(Gremlins.MOD_ID);
        private final AbstractAppender appender =
                new AbstractAppender("gremlins-test-" + UUID.randomUUID(), null, null, false, Property.EMPTY_ARRAY) {
                    @Override
                    public void append(LogEvent event) {
                        if (event.getLevel().isMoreSpecificThan(org.apache.logging.log4j.Level.WARN)) {
                            lines.add(event.getMessage().getFormattedMessage());
                        }
                    }
                };

        static Warnings watch() {
            Warnings warnings = new Warnings();
            warnings.appender.start();
            warnings.logger.addAppender(warnings.appender);
            return warnings;
        }

        /** Stops watching and returns what was logged (other tests' lines included: filter for your own). */
        List<String> close() {
            logger.removeAppender(appender);
            appender.stop();
            return List.copyOf(lines);
        }
    }

    private static <T> void collect(Object packet, Class<? extends T> type, List<T> found) {
        if (type.isInstance(packet)) {
            found.add(type.cast(packet));
        } else if (packet instanceof ClientboundBundlePacket bundle) {
            bundle.subPackets().forEach(sub -> collect(sub, type, found));
        }
    }

    static Identifier soundId(ClientboundSoundPacket packet) {
        return packet.getSound().unwrapKey().map(key -> key.identifier()).orElseGet(() -> packet.getSound().value().location());
    }

    static boolean isBark(ClientboundSoundPacket packet) {
        return soundId(packet).equals(Scooter.BARK.location());
    }

    static List<ClientboundSoundPacket> rattles(List<ClientboundSoundPacket> packets) {
        return packets.stream().filter(packet -> soundId(packet).equals(DogTreatsItem.RATTLE.location())).toList();
    }

    /**
     * Makes an in-level mock player a watcher of {@code entity}, so packets sent to the
     * entity's trackers (entity events such as hearts) reach its connection. A mock
     * player's connection never ticks, so the chunk map would never start tracking for
     * it by itself.
     */
    @SuppressWarnings("unchecked")
    static void watch(ServerPlayer player, Entity entity) {
        try {
            ChunkMap chunkMap = player.level().getChunkSource().chunkMap;
            Field entityMapField = ChunkMap.class.getDeclaredField("entityMap");
            entityMapField.setAccessible(true);
            Object tracked = ((Map<Integer, Object>) entityMapField.get(chunkMap)).get(entity.getId());
            Field seenByField = tracked.getClass().getDeclaredField("seenBy");
            seenByField.setAccessible(true);
            ((Set<Object>) seenByField.get(tracked)).add(player.connection);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot make the mock player watch " + entity, e);
        }
    }
}
