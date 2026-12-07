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
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.vehicle.minecart.Minecart;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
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
        soundPackets(shaker); // drain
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
        // The real server use path refuses a bag on cooldown before the item is asked.
        helper.assertValueEqual(shaker.gameMode.useItem(shaker, level, bag, InteractionHand.MAIN_HAND),
                InteractionResult.PASS, "use of a bag on cooldown");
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
     * nothing. Just past 4 blocks the shake calls him instead.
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

    /** On a lead or riding something he stays put and barks once; freed, the same call brings him. */
    @GameTest(padding = PADDING)
    public void aLeadOrAVehicleKeepsHimWhereHeIs(GameTestHelper helper) {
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
        soundsHeardBy(stranger); // drain
        helper.assertValueEqual(ScooterCall.call(stranger, record), Outcome.BARKED, "outcome of a call while riding");
        helper.assertValueEqual(soundsHeardBy(stranger), List.of(Scooter.BARK.location()), "sounds from a riding dog called");
        helper.assertFalse(scooter.hasAttached(Scooter.COMING), "a riding dog set off");
        helper.assertTrue(scooter.getVehicle() == cart, "the call took him out of the minecart");

        scooter.stopRiding();
        helper.assertValueEqual(ScooterCall.call(stranger, record), Outcome.COMING, "control: outcome of a call once free");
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
     * The run stops quietly, without the arrival's sit, when the caller logs out or dies,
     * and when his owner sits him or leashes him on the way.
     */
    @GameTest(padding = PADDING, maxTicks = 60)
    public void aRunStopsQuietlyWhenItCannotGoOn(GameTestHelper helper) {
        floor(helper);
        ScooterRecord record = newRecord();
        ServerPlayer owner = playerAt(helper, new Vec3(1.5, 1.0, 6.5));
        Wolf scooter = makeScooter(helper, owner, new Vec3(1.5, 1.0, 1.5));
        record.set(scooter);
        scooter.setNoAi(true); // he never gets there, so only the stop can end the run
        ServerPlayer leaver = playerAt(helper, new Vec3(6.5, 1.0, 6.5));
        ServerPlayer casualty = playerAt(helper, new Vec3(6.5, 1.0, 6.5));
        ServerPlayer stayer = playerAt(helper, new Vec3(6.5, 1.0, 6.5));
        for (ServerPlayer friend : List.of(leaver, casualty, stayer)) {
            record.addFriend(friend.getUUID());
        }

        reset(scooter, false);
        helper.assertValueEqual(ScooterCall.call(leaver, record), Outcome.COMING, "control: the first call");
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(scooter.hasAttached(Scooter.COMING), "control: the run ended by itself");
            leave(helper, leaver);
        });
        helper.runAfterDelay(4, () -> {
            helper.assertFalse(scooter.hasAttached(Scooter.COMING), "the run went on after the caller logged out");
            helper.assertFalse(scooter.isOrderedToSit(), "he sat when the caller logged out");
            ScooterCall.call(casualty, record);
            casualty.setHealth(0.0F);
        });
        helper.runAfterDelay(6, () -> {
            helper.assertFalse(scooter.hasAttached(Scooter.COMING), "the run went on after the caller died");
            ScooterCall.call(stayer, record);
            scooter.setOrderedToSit(true); // his owner's right-click
        });
        helper.runAfterDelay(8, () -> {
            helper.assertFalse(scooter.hasAttached(Scooter.COMING), "the run went on after he was sat");
            helper.assertTrue(scooter.isOrderedToSit(), "the stopped run undid his owner's sit");
            scooter.setOrderedToSit(false);
            ScooterCall.call(stayer, record);
            scooter.setLeashedTo(owner, true);
        });
        helper.runAfterDelay(10, () -> {
            helper.assertFalse(scooter.hasAttached(Scooter.COMING), "the run went on after he was leashed");
            helper.assertFalse(scooter.isOrderedToSit(), "he sat when he was leashed");
            leave(helper, owner, casualty, stayer);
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
        scooter.setAttached(Scooter.COMING, new Coming(caller.getUUID(), deadline, true, Long.MAX_VALUE));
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
        Coming coming = new Coming(caller.getUUID(), helper.getLevel().getGameTime() + 100, false, Long.MAX_VALUE);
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
     * dropped: nothing is spawned, the record is kept, and the ticket runs out by itself.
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
        });
        helper.runAfterDelay(ScooterCall.FETCH_TICKET.timeout() + 40, () -> {
            helper.assertFalse(level.isPositionEntityTicking(far), "his chunk is still loaded after the ticket's timeout");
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

    /** A plain tamed wolf, told to sit so it stays where it is put. */
    static Wolf sittingWolf(GameTestHelper helper, ServerPlayer owner, Vec3 relative) {
        Wolf wolf = tameWolf(helper, owner, relative);
        wolf.setOrderedToSit(true);
        wolf.setInSittingPose(true);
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

    private static <T> void collect(Object packet, Class<T> type, List<T> found) {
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
