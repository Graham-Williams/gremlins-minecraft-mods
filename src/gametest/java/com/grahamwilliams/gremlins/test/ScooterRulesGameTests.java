package com.grahamwilliams.gremlins.test;

import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.ARENA_PADDING;
import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.arena;
import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.assertNothingSaid;
import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.assertUntouched;
import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.canSee;
import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.entityEvents;
import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.forceLoad;
import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.isBark;
import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.leave;
import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.newRecord;
import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.newWolf;
import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.playerAt;
import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.rattles;
import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.sittingWolf;
import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.soundId;
import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.soundPackets;
import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.sounds;
import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.watch;
import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.whenTicking;
import static com.grahamwilliams.gremlins.test.ScooterCallGameTests.worldRecord;
import static com.grahamwilliams.gremlins.test.ScooterGameTests.PADDING;
import static com.grahamwilliams.gremlins.test.ScooterGameTests.assertTrick;
import static com.grahamwilliams.gremlins.test.ScooterGameTests.capture;
import static com.grahamwilliams.gremlins.test.ScooterGameTests.drainPackets;
import static com.grahamwilliams.gremlins.test.ScooterGameTests.floor;
import static com.grahamwilliams.gremlins.test.ScooterGameTests.makeScooter;
import static com.grahamwilliams.gremlins.test.ScooterGameTests.reset;
import static com.grahamwilliams.gremlins.test.ScooterGameTests.tameWolf;

import com.grahamwilliams.gremlins.scooter.DogTreatsItem;
import com.grahamwilliams.gremlins.scooter.Scooter;
import com.grahamwilliams.gremlins.scooter.ScooterCall;
import com.grahamwilliams.gremlins.scooter.ScooterCall.Coming;
import com.grahamwilliams.gremlins.scooter.ScooterCall.Outcome;
import com.grahamwilliams.gremlins.scooter.ScooterCommand;
import com.grahamwilliams.gremlins.scooter.ScooterRecord;
import com.grahamwilliams.gremlins.scooter.ScooterState.Trick;
import com.grahamwilliams.gremlins.scooter.ScooterTricks;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Game tests for the rules round calling Scooter: who he listens to, his barking on the
 * way, where he is put, starting over with a reset, his hat, and his name yelled in
 * chat. The rules of {@link ScooterGameTests} and {@link ScooterCallGameTests} apply:
 * tests in the default batch use a record of their own, never the world's.
 */
public class ScooterRulesGameTests {
    /**
     * How far (blocks) a sound packet's position may be from where the sound was made: the
     * packet reads its coordinates back as floats, which this far from the world's
     * origin (where tests are placed) are only good to a block or so.
     */
    static final double BARK_POSITION_SLACK = 2.0;

    // ------------------------------------------------------ owner and friends

    /**
     * He listens to his owner and his friends, and to nobody else: a stranger's bag only
     * rattles, and their call, yell and trick phrases are ignored without a sign. A
     * friend is heard from the moment they are one until they no longer are.
     */
    @GameTest(padding = PADDING)
    public void heOnlyListensToHisOwnerAndFriends(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        ScooterRecord record = newRecord();
        ServerPlayer owner = playerAt(helper, new Vec3(1.5, 1.0, 1.5));
        ServerPlayer friend = playerAt(helper, new Vec3(1.5, 1.0, 6.5));
        ServerPlayer stranger = playerAt(helper, new Vec3(6.5, 1.0, 1.5));
        Wolf scooter = makeScooter(helper, owner, new Vec3(3.5, 1.0, 3.5));
        scooter.setNoAi(true);
        record.set(scooter);
        Vec3 at = scooter.position();
        ItemStack bag = new ItemStack(Scooter.TREATS);
        ScooterCallGameTests.NoWolf none = new ScooterCallGameTests.NoWolf();
        List<String> phrases = List.of("speak", "lie down", "roll over", "bang bang");
        List<Trick> tricks = List.of(Trick.SPEAK, Trick.LIE_DOWN, Trick.ROLL_OVER, Trick.BANG_BANG);
        for (ServerPlayer player : List.of(owner, friend, stranger)) {
            aim(player, scooter);
            watch(player, scooter);
            helper.assertTrue(player.distanceTo(scooter) < ScooterCall.NEAR_RANGE, "control: a player is not near him");
        }

        // The stranger (and the friend-to-be, who is still one): nothing but the rattle.
        for (ServerPlayer player : List.of(stranger, friend)) {
            helper.assertFalse(ScooterCall.listensTo(player, scooter, record), "he listens to a stranger");
            drainPackets(player);
            DogTreatsItem.shake(player, bag, record, none);
            List<Object> packets = drainPackets(player);
            helper.assertValueEqual(rattles(sounds(packets)).size(), 1, "rattles from a stranger's bag");
            helper.assertValueEqual(sounds(packets).size(), 1, "sounds from a stranger's bag");
            helper.assertValueEqual(entityEvents(packets).size(), 0, "hearts for a stranger's bag");
            assertNothingSaid(helper, packets, "a stranger's bag");
            helper.assertTrue(player.getCooldowns().isOnCooldown(bag), "a stranger's bag did not cool down");
            helper.assertValueEqual(ScooterCall.call(player, record), Outcome.NOTHING, "outcome of a stranger's call");
            helper.assertValueEqual(ScooterCall.call(player, scooter, record), Outcome.NOTHING,
                    "outcome of a stranger's call to him directly");
            ScooterTricks.onChat(player, yell(10), record);
            for (String phrase : phrases) {
                ScooterTricks.onChat(player, phrase, record);
                assertTrick(helper, scooter, Trick.NONE, "'" + phrase + "' from a stranger");
            }
            List<Object> ignored = drainPackets(player);
            helper.assertValueEqual(sounds(ignored).size(), 0, "sounds a stranger heard for a call, a yell and tricks");
            assertNothingSaid(helper, ignored, "a stranger's call, yell and tricks");
            helper.assertFalse(player.hasAttached(Scooter.LAST_COMMAND_TICK), "a stranger's chat started a cooldown");
            helper.assertFalse(scooter.hasAttached(Scooter.COMING), "he set off for a stranger");
            helper.assertTrue(scooter.position().equals(at) && scooter.isOrderedToSit() && scooter.isInSittingPose(),
                    "he moved or got up for a stranger");
        }
        // From afar a stranger's bag does not call him either.
        Vec3 near = stranger.position();
        stranger.snapTo(near.x, near.y, near.z + 5.0, 0.0F, 0.0F);
        helper.assertTrue(stranger.distanceTo(scooter) > ScooterCall.NEAR_RANGE, "control: the stranger did not step away");
        drainPackets(stranger);
        DogTreatsItem.shake(stranger, bag, record, none);
        assertNothingSaid(helper, drainPackets(stranger), "a stranger's bag from afar");
        helper.assertFalse(scooter.hasAttached(Scooter.COMING), "he set off for a stranger's bag");
        helper.assertValueEqual(none.asked, 0, "wolves asked for while he exists");

        // His owner, and a friend once they are one: the treat, the tricks, the yell and the call.
        record.addFriend(friend.getUUID());
        for (ServerPlayer player : List.of(owner, friend)) {
            helper.assertTrue(ScooterCall.listensTo(player, scooter, record), "he does not listen to his owner or a friend");
            drainPackets(player);
            DogTreatsItem.shake(player, bag, record, none);
            helper.assertValueEqual(entityEvents(drainPackets(player)).stream()
                    .filter(event -> event.getEventId() == EntityEvent.TAMING_SUCCEEDED).count(), 1L, "hearts for a treat");
            for (int i = 0; i < phrases.size(); i++) {
                reset(scooter, true);
                ScooterTricks.clearCooldown(player);
                ScooterTricks.onChat(player, phrases.get(i), record);
                assertTrick(helper, scooter, tricks.get(i), "'" + phrases.get(i) + "' from someone he listens to");
            }
            reset(scooter, true);
            ScooterTricks.clearCooldown(player);
            ScooterTricks.onChat(player, "scooter", record);
            assertTrick(helper, scooter, Trick.SPEAK, "his name from someone beside him");
            reset(scooter, true);
            helper.assertValueEqual(ScooterCall.call(player, record), Outcome.COMING, "outcome of a call he listens to");
            // Standing by his owner, sitting by a friend.
            helper.assertValueEqual(scooter.getAttached(Scooter.COMING).sitOnArrival(), player != owner,
                    "whether he will sit when he arrives");
            scooter.removeAttached(Scooter.COMING);
            reset(scooter, true);
        }

        // No longer a friend: a stranger again.
        record.removeFriend(friend.getUUID());
        helper.assertFalse(ScooterCall.listensTo(friend, scooter, record), "he still listens to a former friend");
        helper.assertValueEqual(ScooterCall.call(friend, record), Outcome.NOTHING, "outcome of a former friend's call");
        ScooterTricks.clearCooldown(friend);
        ScooterTricks.onChat(friend, "roll over", record);
        assertTrick(helper, scooter, Trick.NONE, "'roll over' from a former friend");
        drainPackets(friend);
        DogTreatsItem.shake(friend, bag, record, none);
        helper.assertValueEqual(entityEvents(drainPackets(friend)).size(), 0, "hearts for a former friend's bag");
        // His owner is his owner even in a record that does not say so (one from before owners were kept).
        ScooterRecord old = newRecord();
        helper.assertTrue(ScooterCall.listensTo(owner, scooter, old), "he does not listen to his owner without the record");
        helper.assertFalse(ScooterCall.listensTo(owner, null, old), "an unloaded dog with no recorded owner listens to someone");
        leave(helper, owner, friend, stranger);
        helper.succeed();
    }

    // ----------------------------------------------------------------- barks

    /** On a run he barks happily every 8 to 14 ticks, from setting off until he arrives, and then stops. */
    @GameTest(padding = ARENA_PADDING, maxTicks = 300)
    public void heBarksHappilyAllTheWayAndStopsWhenHeArrives(GameTestHelper helper) {
        arena(helper, () -> {
            ScooterRecord record = newRecord();
            ServerPlayer owner = playerAt(helper, new Vec3(-8.5, 1.0, 4.5));
            Wolf scooter = makeScooter(helper, owner, new Vec3(-8.5 + ScooterCall.RUN_RANGE - 1.0, 1.0, 4.5));
            record.set(scooter);
            soundPackets(owner); // drain
            List<Integer> barkTicks = new ArrayList<>();
            List<Float> pitches = new ArrayList<>();
            List<String> others = new ArrayList<>();
            int[] arrived = {-1};
            Runnable listen = () -> {
                for (ClientboundSoundPacket packet : soundPackets(owner)) {
                    if (isBark(packet)) {
                        barkTicks.add((int) helper.getTick());
                        pitches.add(packet.getPitch());
                        helper.assertValueEqual(packet.getVolume(), ScooterCall.RUN_BARK_VOLUME, "volume of a bark on the run");
                    } else if (soundId(packet).equals(Scooter.GROWL.location())) {
                        others.add("growl on tick " + helper.getTick());
                    }
                }
                if (arrived[0] < 0 && !scooter.hasAttached(Scooter.COMING)) {
                    arrived[0] = (int) helper.getTick();
                }
            };
            helper.assertValueEqual(ScooterCall.call(owner, record), Outcome.COMING, "control: outcome of the call");
            int start = (int) helper.getTick();
            listen.run();
            helper.assertValueEqual(barkTicks, List.of(start), "barks as he set off");
            helper.onEachTick(listen);
            helper.startSequence()
                    .thenWaitUntil(() -> helper.assertTrue(arrived[0] >= 0, "he is still on his way"))
                    .thenIdle(40)
                    .thenExecute(() -> {
                        helper.assertTrue(barkTicks.size() >= 3, "he barked only " + barkTicks.size() + " times on the way");
                        for (int i = 1; i < barkTicks.size(); i++) {
                            int gap = barkTicks.get(i) - barkTicks.get(i - 1);
                            helper.assertTrue(gap >= 8 && gap <= 14, "barks " + gap + " ticks apart: " + barkTicks);
                        }
                        int last = barkTicks.get(barkTicks.size() - 1);
                        helper.assertTrue(last < arrived[0], "he barked after he arrived (tick " + arrived[0] + "): " + barkTicks);
                        helper.assertTrue(arrived[0] - last <= 14, "he went quiet before he arrived (tick " + arrived[0]
                                + "): " + barkTicks);
                        for (float pitch : pitches) {
                            helper.assertTrue(pitch >= 1.2F && pitch <= 1.4F, "a bark at pitch " + pitch);
                        }
                        helper.assertTrue(Set.copyOf(pitches).size() > 1, "every bark had the same pitch: " + pitches);
                        helper.assertTrue(others.isEmpty(), "he growled on the way: " + others);
                        helper.assertValueEqual(ScooterCall.RUN_BARK_MIN_TICKS, 8, "least ticks between barks");
                        helper.assertValueEqual(ScooterCall.RUN_BARK_MAX_TICKS, 14, "most ticks between barks");
                        leave(helper, owner);
                    })
                    .thenSucceed();
        });
    }

    // ------------------------------------------------------------------ spot

    /**
     * In the open there is nowhere out of sight, so he is put behind the player: 100
     * degrees or more off the way they are looking. Looking straight up nothing is
     * behind them, and any ground in range will do.
     */
    @GameTest(padding = ARENA_PADDING, maxTicks = 100)
    public void theSpotIsBehindThePlayerWhenThereIsNoCover(GameTestHelper helper) {
        arena(helper, () -> {
            ServerPlayer player = playerAt(helper, new Vec3(4.5, 1.0, 4.5));
            double limit = Math.cos(Math.toRadians(100.0));
            for (float yRot : List.of(-90.0F, 0.0F, 135.0F)) {
                player.snapTo(player.getX(), player.getY(), player.getZ(), yRot, 0.0F);
                player.setYHeadRot(yRot);
                Vec3 look = player.getViewVector(1.0F);
                for (int i = 0; i < 8; i++) {
                    Vec3 spot = ScooterCall.spotNear(player);
                    double away = spot.distanceTo(player.position());
                    helper.assertTrue(away >= 14.0 && away <= 22.0, "a spot " + away + " blocks from the player");
                    helper.assertTrue(canSee(player, spot), "control: a spot out of sight on open ground");
                    double dot = look.dot(spot.add(0.0, 0.5, 0.0).subtract(player.getEyePosition()).normalize());
                    helper.assertTrue(dot <= limit + 1.0e-6, "a spot in view (cosine " + dot + ") looking " + yRot);
                }
            }
            helper.assertValueEqual(ScooterCall.SPOT_BEHIND_DEGREES, 100.0, "degrees off their view that count as behind");
            player.snapTo(player.getX(), player.getY(), player.getZ(), 0.0F, -90.0F);
            for (int i = 0; i < 8; i++) {
                double away = ScooterCall.spotNear(player).distanceTo(player.position());
                helper.assertTrue(away >= 14.0 && away <= 22.0, "a spot " + away + " blocks from a player looking up");
            }
            leave(helper, player);
            helper.succeed();
        });
    }

    /**
     * Among spots that are all out of sight, one he can walk from is taken over one he
     * cannot: a walled yard with gateways on three sides, and on the fourth a walled-off
     * pocket with no way in.
     */
    @GameTest(padding = ARENA_PADDING, maxTicks = 100)
    public void theSpotIsOneHeCanWalkFromWhenThereIsAChoice(GameTestHelper helper) {
        arena(helper, () -> {
            int edge = 7 + ScooterCallGameTests.ARENA_REACH;
            for (int y = 1; y <= 3; y++) {
                for (int i = -3; i <= 10; i++) {
                    boolean gateway = i == 3 || i == 4;
                    if (!gateway) {
                        helper.setBlock(i, y, -3, Blocks.STONE);
                        helper.setBlock(i, y, 10, Blocks.STONE);
                        helper.setBlock(-3, y, i, Blocks.STONE);
                    }
                    helper.setBlock(10, y, i, Blocks.STONE); // no gateway on this side
                }
                for (int x = 11; x <= edge; x++) {
                    helper.setBlock(x, y, -3, Blocks.STONE);
                    helper.setBlock(x, y, 10, Blocks.STONE);
                }
            }
            ServerPlayer player = playerAt(helper, new Vec3(4.0, 1.0, 4.0));
            Vec3 origin = helper.absoluteVec(Vec3.ZERO);
            int pocket = 0;
            for (int i = 0; i < 30; i++) {
                Vec3 spot = ScooterCall.spotNear(player).subtract(origin);
                helper.assertFalse(canSee(player, spot.add(origin)), "a spot in plain view at " + spot);
                // On the pocket's floor, that is: the top of its walls is ground he can jump down from.
                if (spot.x > 11.0 && spot.z > -2.0 && spot.z < 10.0 && spot.y < 2.0) {
                    pocket++;
                }
            }
            helper.assertValueEqual(pocket, 0, "spots (of 30) in the pocket he cannot walk out of");
            leave(helper, player);
            helper.succeed();
        });
    }

    /**
     * Being out of sight comes before being able to walk over: with a wall right across
     * the arena, every spot beyond it is hidden but cut off, every spot on the player's
     * side is in the open and behind them, and he is put beyond the wall.
     */
    @GameTest(padding = ARENA_PADDING, maxTicks = 100)
    public void theSpotIsOutOfSightEvenWhenHeCannotWalkFromIt(GameTestHelper helper) {
        arena(helper, () -> {
            for (int y = 1; y <= 3; y++) {
                for (int z = -ScooterCallGameTests.ARENA_REACH; z <= 7 + ScooterCallGameTests.ARENA_REACH; z++) {
                    helper.setBlock(10, y, z, Blocks.STONE);
                }
            }
            ServerPlayer player = playerAt(helper, new Vec3(4.5, 1.0, 4.5));
            player.snapTo(player.getX(), player.getY(), player.getZ(), -90.0F, 0.0F); // facing the wall
            player.setYHeadRot(-90.0F);
            Vec3 origin = helper.absoluteVec(Vec3.ZERO);
            for (int i = 0; i < 20; i++) {
                Vec3 spot = ScooterCall.spotNear(player).subtract(origin);
                helper.assertTrue(spot.x > 11.0 && spot.y < 2.0, "a spot on the player's side of the wall at " + spot);
                helper.assertFalse(canSee(player, spot.add(origin)), "a spot in plain view at " + spot);
            }
            leave(helper, player);
            helper.succeed();
        });
    }

    // ----------------------------------------------------------------- reset

    /**
     * A reset starts over: the record, his friends and the dog himself go (with no
     * death, and nothing dropped but the lead he was on), and the next first shake, by
     * anyone, summons a new dog that is theirs. A call waiting for him is dropped.
     */
    @GameTest(padding = PADDING)
    public void aResetRemovesHimAndTheNextShakeSummonsANewDog(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ScooterRecord record = newRecord();
        ServerPlayer first = playerAt(helper, new Vec3(1.5, 1.0, 1.5));
        ServerPlayer second = playerAt(helper, new Vec3(6.5, 1.0, 6.5));
        DogTreatsItem.shake(first, new ItemStack(Scooter.TREATS), record, newWolf(level));
        Wolf scooter = ScooterCall.find(server, record);
        helper.assertTrue(scooter != null && scooter.isOwnedBy(first), "control: the first shake did not summon him");
        record.addFriend(second.getUUID());
        scooter.setLeashedTo(first, true);

        Scooter.startOver(server, record);
        helper.assertTrue(scooter.isRemoved(), "the reset left him in the world");
        helper.assertValueEqual(scooter.getRemovalReason(), Entity.RemovalReason.DISCARDED, "how he left the world");
        helper.assertFalse(scooter.isDeadOrDying(), "the reset killed him");
        helper.assertFalse(record.exists() || record.owner().isPresent() || record.lastSeen().isPresent(),
                "the reset left something of him in the record");
        helper.assertValueEqual(record.friends(), Set.of(), "friends after a reset");
        helper.assertValueEqual(record.retired(), Set.of(), "retired UUIDs after resetting a loaded dog");
        List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, scooter.getBoundingBox().inflate(3.0));
        helper.assertTrue(drops.size() == 1 && drops.get(0).getItem().is(Items.LEAD) && drops.get(0).getItem().getCount() == 1,
                "what he dropped: " + drops.stream().map(ItemEntity::getItem).toList());
        drops.forEach(Entity::discard);

        helper.assertValueEqual(ScooterCall.call(first, record), Outcome.NOTHING, "outcome of a call after a reset");
        DogTreatsItem.shake(second, new ItemStack(Scooter.TREATS), record, newWolf(level));
        Wolf next = ScooterCall.find(server, record);
        helper.assertTrue(next != null && !next.getUUID().equals(scooter.getUUID()), "no new dog after the reset: " + next);
        helper.assertTrue(next.isOwnedBy(second) && !next.isOwnedBy(first), "the new dog is not the second shaker's");
        helper.assertValueEqual(record.owner().orElseThrow(), second.getUUID(), "the new dog's recorded owner");
        helper.assertTrue(ScooterCall.listensTo(second, next, record) && !ScooterCall.listensTo(first, next, record),
                "the new dog listens to the wrong player");
        next.discard();

        // A reset while he is not loaded: his UUID is retired, and a call waiting for him is dropped.
        ScooterRecord away = newRecord();
        Wolf unloaded = EntityTypes.WOLF.create(level, EntitySpawnReason.MOB_SUMMONED);
        unloaded.snapTo(first.getX(), first.getY(), first.getZ(), 0.0F, 0.0F);
        Scooter.makeScooter(unloaded, first);
        away.set(unloaded);
        helper.assertValueEqual(ScooterCall.call(first, away), Outcome.FETCHING, "control: outcome of a call to an unloaded dog");
        Scooter.startOver(server, away);
        helper.assertTrue(away.fetch() == null, "a call is still waiting after the reset");
        helper.assertFalse(away.exists(), "the reset did not clear the record of an unloaded dog");
        helper.assertValueEqual(away.retired(), Set.of(unloaded.getUUID()), "retired UUIDs after resetting an unloaded dog");
        leave(helper, first, second);
        helper.succeed();
    }

    /**
     * A retired Scooter is removed when he loads. No other wolf ever is: not a Scooter
     * whose UUID is not on the list (even with an empty record, so a lost record file
     * can never delete a dog), and not a plain wolf whose UUID is.
     */
    @GameTest(padding = PADDING)
    public void onlyARetiredDogIsRemovedWhenHeLoads(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        ScooterRecord record = newRecord();
        Wolf retired = makeScooter(helper, owner, new Vec3(1.5, 1.0, 1.5));
        Wolf unknown = makeScooter(helper, owner, new Vec3(3.5, 1.0, 3.5));
        Wolf plain = tameWolf(helper, owner, new Vec3(5.5, 1.0, 5.5));
        Wolf twin = EntityTypes.WOLF.create(level, EntitySpawnReason.MOB_SUMMONED);
        twin.setUUID(plain.getUUID());
        Scooter.makeScooter(twin, owner);
        for (Wolf gone : List.of(retired, twin)) {
            record.set(gone);
            record.retire();
        }
        helper.assertValueEqual(record.retired(), Set.of(retired.getUUID(), plain.getUUID()), "control: retired UUIDs");

        for (Wolf wolf : List.of(retired, unknown, plain)) {
            record.loaded(wolf);
        }
        helper.assertValueEqual(record.removeLeaving(), 1, "wolves removed as they loaded");
        helper.assertTrue(retired.isRemoved(), "the retired dog was not removed");
        helper.assertValueEqual(retired.getRemovalReason(), Entity.RemovalReason.DISCARDED, "how the retired dog left");
        helper.assertTrue(unknown.isAlive() && !unknown.isRemoved(), "a Scooter that was never retired was removed");
        helper.assertTrue(plain.isAlive() && !plain.isRemoved(), "a plain wolf was removed");
        helper.assertValueEqual(record.retired(), Set.of(plain.getUUID()), "retired UUIDs once he was removed");
        helper.assertValueEqual(record.removeLeaving(), 0, "wolves removed by a second pass");

        // An empty record (new, or lost and made again) removes nothing, reset or not.
        ScooterRecord empty = newRecord();
        empty.loaded(unknown);
        helper.assertValueEqual(empty.removeLeaving(), 0, "wolves removed by an empty record");
        Scooter.startOver(level.getServer(), empty);
        empty.loaded(unknown);
        helper.assertValueEqual(empty.removeLeaving(), 0, "wolves removed by an empty record after a reset");
        helper.assertTrue(empty.retired().isEmpty(), "a reset with nothing recorded retired something");
        helper.assertTrue(unknown.isAlive() && !unknown.isRemoved(), "an empty record removed a Scooter");

        // One that unloads again before it can be removed stays on the list for next time.
        ScooterRecord again = newRecord();
        again.set(unknown);
        again.retire();
        again.loaded(unknown);
        unknown.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        helper.assertValueEqual(again.removeLeaving(), 0, "wolves removed after unloading again");
        helper.assertValueEqual(again.retired(), Set.of(unknown.getUUID()), "retired UUIDs after he unloaded again");
        helper.succeed();
    }

    /**
     * Through the world's own record, the real command and the server's own hooks: a dog
     * reset while his chunk is not loaded is gone as soon as it loads again.
     */
    @GameTest(environment = "gremlins-test:record_reset", maxTicks = 600)
    public void aDogResetWhileUnloadedIsRemovedWhenHisChunkLoads(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ScooterRecord record = worldRecord(server);
        BlockPos away = helper.absolutePos(new BlockPos(3000, 1, 0));
        BlockPos home = new BlockPos((away.getX() & ~15) + 8, away.getY(), (away.getZ() & ~15) + 8);
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        String[] phase = {"setting up"};
        UUID[] id = {null};
        forceLoad(level, home, home);
        whenTicking(helper, level, home, home, () -> {
            level.setBlockAndUpdate(home.below(), Blocks.STONE.defaultBlockState());
            Wolf wolf = EntityTypes.WOLF.create(level, EntitySpawnReason.MOB_SUMMONED);
            wolf.snapTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0.0F, 0.0F);
            Scooter.makeScooter(wolf, owner);
            helper.assertTrue(level.addFreshEntity(wolf), "control: the level refused the wolf");
            record.set(wolf);
            id[0] = wolf.getUUID();
            level.setChunkForced(home.getX() >> 4, home.getZ() >> 4, false);
            phase[0] = "unloading";
        });
        helper.onEachTick(() -> {
            if (phase[0].equals("unloading") && ScooterCall.find(server, record) == null) {
                List<String> output = new ArrayList<>();
                server.getCommands().performPrefixedCommand(
                        capture(level, output).withPermission(PermissionSet.ALL_PERMISSIONS), "gremlins gift reset");
                helper.assertValueEqual(output, List.of(ScooterCommand.RESET_DONE), "reset output");
                helper.assertFalse(record.exists(), "the reset did not clear the record");
                helper.assertValueEqual(record.retired(), Set.of(id[0]), "retired UUIDs after the reset");
                forceLoad(level, home, home);
                phase[0] = "loading";
            }
        });
        helper.succeedWhen(() -> {
            helper.assertValueEqual(phase[0], "loading", "phase");
            helper.assertTrue(level.isPositionEntityTicking(home), "his chunk has not loaded again yet");
            // The list is emptied only by removing him, so this also says he did load.
            helper.assertValueEqual(record.retired(), Set.of(), "retired UUIDs once his chunk loaded");
            helper.assertTrue(level.getEntity(id[0]) == null, "he is still in the world after his chunk loaded");
            level.setBlockAndUpdate(home.below(), Blocks.AIR.defaultBlockState());
            level.setChunkForced(home.getX() >> 4, home.getZ() >> 4, false);
        });
    }

    // ------------------------------------------------------------------- hat

    /** The hat is his until it is taken off: every trick, and getting up again, leaves it as it was. */
    @GameTest(padding = PADDING, maxTicks = 300)
    public void theHatStaysAsItIsThroughEveryTrick(GameTestHelper helper) {
        floor(helper);
        ServerPlayer owner = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        Wolf hatted = makeScooter(helper, owner, new Vec3(2.5, 1.0, 2.5));
        Wolf bare = makeScooter(helper, owner, new Vec3(5.5, 1.0, 5.5));
        helper.assertTrue(Scooter.state(hatted).hat(), "a new Scooter has no hat");
        Scooter.setState(bare, Scooter.state(bare).withHat(false));
        helper.assertFalse(Scooter.state(bare).hat(), "control: the hat did not come off");
        Map<Wolf, Boolean> hats = Map.of(hatted, true, bare, false);
        Runnable check = () -> hats.forEach((wolf, hat) -> helper.assertValueEqual(Scooter.state(wolf).hat(), hat,
                "hat during or after " + Scooter.state(wolf).trick()));
        helper.onEachTick(check);
        int bang = Trick.BANG_BANG.durationTicks + 3;
        int roll = Trick.ROLL_OVER.durationTicks + 3;
        int rise = Trick.GET_UP.durationTicks + 3;
        helper.startSequence()
                .thenExecute(() -> hats.keySet().forEach(wolf -> ScooterTricks.perform(wolf, ScooterTricks.Command.BANG_BANG)))
                .thenIdle(bang)
                .thenExecute(() -> hats.keySet().forEach(wolf -> {
                    assertTrick(helper, wolf, Trick.NONE, "the flop ended");
                    ScooterTricks.perform(wolf, ScooterTricks.Command.ROLL_OVER);
                }))
                .thenIdle(roll)
                .thenExecute(() -> hats.keySet().forEach(wolf -> {
                    ScooterTricks.perform(wolf, ScooterTricks.Command.SPEAK);
                    assertTrick(helper, wolf, Trick.SPEAK, "speak");
                    ScooterTricks.perform(wolf, ScooterTricks.Command.LIE_DOWN);
                    assertTrick(helper, wolf, Trick.LIE_DOWN, "lie down");
                    ScooterTricks.perform(wolf, ScooterTricks.Command.SPEAK); // a bark while lying
                }))
                .thenIdle(5)
                .thenExecute(() -> hats.keySet().forEach(wolf -> wolf.setOrderedToSit(false))) // gets up
                .thenIdle(2)
                .thenExecute(() -> hats.keySet().forEach(wolf -> assertTrick(helper, wolf, Trick.GET_UP, "getting up")))
                .thenIdle(rise)
                .thenExecute(() -> hats.keySet().forEach(wolf -> assertTrick(helper, wolf, Trick.NONE, "he got up")))
                .thenExecute(check)
                .thenSucceed();
    }

    // ------------------------------------------------------------------ yell

    /** Two o's carry 24 blocks and every further o doubles it; anything else is not his name. */
    @GameTest
    public void aYellCarriesFurtherWithEveryO(GameTestHelper helper) {
        Map<String, Integer> lengths = Map.ofEntries(
                Map.entry("scooter", 2), Map.entry("Scooter", 2), Map.entry("SCOOOTER", 3), Map.entry("ScOoOoTeR!", 4),
                Map.entry("hey " + yell(5) + ", here boy", 5), Map.entry("scooter " + yell(8) + " scooter", 8),
                Map.entry(yell(40), 40), Map.entry("(scooter)", 2), Map.entry("scooter's", 2),
                Map.entry("scoter", 0), Map.entry("scooters", 0), Map.entry("ascooter", 0), Map.entry("scooterx", 0),
                Map.entry("sco oter", 0), Map.entry("scooter_", 0), Map.entry("sc00ter", 0), Map.entry("", 0));
        helper.assertValueEqual(yell(3), "scoooter", "control: a yell with three o's");
        lengths.forEach((message, os) ->
                helper.assertValueEqual(ScooterTricks.yellLength(message), os, "o's heard in '" + message + "'"));
        Map<Integer, Double> reaches = Map.of(2, 24.0, 3, 48.0, 4, 96.0, 5, 192.0, 6, 384.0, 7, 768.0, 8, 1536.0, 9, 3072.0);
        reaches.forEach((os, reach) ->
                helper.assertValueEqual(ScooterTricks.yellReach(os), reach, "blocks a yell with " + os + " o's carries"));
        helper.assertValueEqual(ScooterTricks.yellReach(ScooterTricks.YELL_MAX_OS), 24.0 * (1 << 22), "the longest reach");
        helper.assertValueEqual(ScooterTricks.yellReach(250), ScooterTricks.yellReach(ScooterTricks.YELL_MAX_OS),
                "the reach of a yell with more o's than count");
        helper.assertTrue(ScooterTricks.yellReach(ScooterTricks.YELL_MAX_OS) > 6.0e7, "the longest yell does not cross a world");
        helper.assertValueEqual(ScooterTricks.YELL_OTHER_DIMENSION_OS, 8, "o's needed to be heard in another dimension");
        helper.succeed();
    }

    /**
     * A yell calls him as a shake of the bag does, but only from as far as it carries:
     * 24 blocks for his plain name, 48 with a third o. One that does not carry gets a
     * faint bark from his direction, heard by the speaker alone, and he stays put. The
     * speaker's cooldown applies, and near misses of his name do nothing.
     */
    @GameTest(padding = ARENA_PADDING, maxTicks = 100)
    public void aYellCallsHimFromAsFarAsItCarries(GameTestHelper helper) {
        arena(helper, () -> {
            ScooterRecord record = newRecord();
            ServerPlayer owner = playerAt(helper, new Vec3(-16.5, 1.0, 4.5));
            ServerPlayer bystander = playerAt(helper, new Vec3(-16.5, 1.0, 6.5));
            Wolf scooter = makeScooter(helper, owner, new Vec3(-16.5 + 25.0, 1.0, 4.5));
            scooter.setNoAi(true);
            record.set(scooter);
            record.addFriend(bystander.getUUID());
            Wolf plain = sittingWolf(helper, owner, new Vec3(-14.5, 1.0, 4.5));
            Vec3 plainAt = plain.position();
            Vec3 at = scooter.position();
            drainPackets(owner);
            drainPackets(bystander);

            // 25 blocks off, his plain name carries 24: a faint bark, and he stays.
            ScooterTricks.onChat(owner, "scooter", record);
            List<ClientboundSoundPacket> heard = soundPackets(owner);
            helper.assertValueEqual(heard.size(), 1, "sounds the speaker heard for a yell that did not carry");
            ClientboundSoundPacket faint = heard.get(0);
            helper.assertTrue(isBark(faint), "the faint sound is not his bark: " + soundId(faint));
            helper.assertValueEqual(faint.getVolume(), ScooterTricks.FAINT_BARK_VOLUME, "volume of the faint bark");
            helper.assertTrue(ScooterTricks.FAINT_BARK_VOLUME < 1.0F, "the faint bark is not quiet");
            helper.assertValueEqual(faint.getSource(), SoundSource.NEUTRAL, "sound category of the faint bark");
            Vec3 from = new Vec3(faint.getX(), faint.getY(), faint.getZ());
            Vec3 expected = owner.getEyePosition().add(ScooterTricks.FAINT_BARK_DISTANCE, 0.0, 0.0);
            helper.assertTrue(from.distanceTo(expected) < BARK_POSITION_SLACK, "the faint bark came from " + from + ", not " + expected);
            helper.assertValueEqual(ScooterTricks.FAINT_BARK_DISTANCE, 12.0, "blocks away the faint bark sounds");
            helper.assertValueEqual(soundPackets(bystander).size(), 0, "sounds a bystander heard for the faint bark");
            helper.assertTrue(scooter.position().equals(at) && scooter.isOrderedToSit() && !scooter.hasAttached(Scooter.COMING),
                    "a yell that did not carry moved him");
            helper.assertTrue(owner.hasAttached(Scooter.LAST_COMMAND_TICK), "the faint bark did not start the cooldown");

            // Inside the cooldown even a yell that would carry is ignored.
            ScooterTricks.onChat(owner, yell(3), record);
            helper.assertFalse(scooter.hasAttached(Scooter.COMING), "a yell inside the cooldown called him");
            helper.assertValueEqual(soundPackets(owner).size(), 0, "sounds for a yell inside the cooldown");

            // Near misses of his name, with o's to spare, are not yells.
            for (String miss : List.of(yell(6) + "s", "a" + yell(6), yell(6) + "x", "scoter", "sc " + "o".repeat(6) + "ter")) {
                ScooterTricks.clearCooldown(owner);
                ScooterTricks.onChat(owner, miss, record);
                helper.assertFalse(scooter.hasAttached(Scooter.COMING), "'" + miss + "' called him");
                helper.assertFalse(owner.hasAttached(Scooter.LAST_COMMAND_TICK), "'" + miss + "' started the cooldown");
            }
            helper.assertValueEqual(soundPackets(owner).size(), 0, "sounds for near misses of his name");

            // A third o carries 48 blocks: he is brought near and runs the rest.
            ScooterTricks.onChat(owner, "here, ScoOoter!", record);
            helper.assertTrue(scooter.hasAttached(Scooter.COMING), "a yell that carried did not call him");
            double away = scooter.distanceTo(owner);
            helper.assertTrue(away >= ScooterCall.SPOT_MIN && away <= ScooterCall.SPOT_MAX,
                    "he was put " + away + " blocks from the speaker");
            helper.assertTrue(owner.hasAttached(Scooter.LAST_COMMAND_TICK), "the call did not start the cooldown");
            scooter.removeAttached(Scooter.COMING);

            // 23 blocks off his plain name carries: he runs from where he is. A friend's yell works as his owner's.
            for (ServerPlayer speaker : List.of(owner, bystander)) {
                reset(scooter, true);
                scooter.snapTo(speaker.getX() + 23.0, speaker.getY(), speaker.getZ(), 0.0F, 0.0F);
                Vec3 there = scooter.position();
                ScooterTricks.clearCooldown(speaker);
                drainPackets(speaker);
                ScooterTricks.onChat(speaker, "SCOOTER", record);
                Coming coming = scooter.getAttached(Scooter.COMING);
                helper.assertTrue(coming != null && coming.caller().equals(speaker.getUUID()),
                        "his plain name from 23 blocks did not call him: " + coming);
                helper.assertTrue(scooter.position().equals(there), "he was moved before a run from 23 blocks");
                helper.assertFalse(scooter.isOrderedToSit(), "the yell left him sitting");
                scooter.removeAttached(Scooter.COMING);
            }
            assertUntouched(helper, plain, plainAt, "the yells");
            leave(helper, owner, bystander);
            helper.succeed();
        });
    }

    /**
     * A yell never summons a Scooter that does not exist, and a plain wolf does not
     * answer to the name. Before he exists his name and his tricks get no answer of any
     * kind: no sound, no message and no cooldown.
     */
    @GameTest(padding = PADDING)
    public void aYellNeverSummonsAndPlainWolvesDoNotAnswer(GameTestHelper helper) {
        floor(helper);
        ScooterRecord record = newRecord();
        ServerPlayer speaker = playerAt(helper, new Vec3(1.5, 1.0, 1.5));
        Wolf plain = sittingWolf(helper, speaker, new Vec3(1.5, 1.0, 6.5));
        Vec3 plainAt = plain.position();
        drainPackets(speaker);
        for (String message : List.of(yell(16), "Scooter!", "scooter, roll over", "speak", "bang bang")) {
            ScooterTricks.onChat(speaker, message, record);
        }
        helper.assertFalse(record.exists(), "a yell recorded a dog");
        helper.assertTrue(record.fetch() == null, "a yell started a fetch for a dog that does not exist");
        List<Object> packets = drainPackets(speaker);
        helper.assertValueEqual(sounds(packets).size(), 0, "sounds for a yell with no dog");
        assertNothingSaid(helper, packets, "a yell and tricks with no dog");
        helper.assertFalse(speaker.hasAttached(Scooter.LAST_COMMAND_TICK), "a yell with no dog started the cooldown");
        helper.assertValueEqual(helper.getLevel().getEntitiesOfClass(Wolf.class, speaker.getBoundingBox().inflate(8.0),
                Scooter::isScooter).size(), 0, "Scooters near the speaker after a yell with no dog");
        assertUntouched(helper, plain, plainAt, "a yell with no dog");
        leave(helper, speaker);
        helper.succeed();
    }

    /**
     * Tricks come first: his name with a trick he obeys is the trick, not a call. His
     * name alone calls him, or from within 4 blocks just makes him bark; and a trick
     * phrase nothing came of leaves the message to be heard as a yell.
     */
    @GameTest(padding = PADDING)
    public void tricksComeBeforeTheYellAndUpCloseHeJustBarks(GameTestHelper helper) {
        floor(helper);
        ScooterRecord record = newRecord();
        ServerPlayer owner = playerAt(helper, new Vec3(1.5, 1.0, 1.5));
        Wolf scooter = makeScooter(helper, owner, new Vec3(1.5, 1.0, 7.5));
        scooter.setNoAi(true);
        record.set(scooter);
        Vec3 at = scooter.position();

        ScooterTricks.onChat(owner, "Scooter, speak!", record);
        assertTrick(helper, scooter, Trick.SPEAK, "his name with 'speak'");
        helper.assertFalse(scooter.hasAttached(Scooter.COMING), "his name with a trick he obeyed also called him");

        reset(scooter, true);
        ScooterTricks.clearCooldown(owner);
        ScooterTricks.onChat(owner, "Scooter!", record);
        helper.assertTrue(scooter.hasAttached(Scooter.COMING), "his name from 6 blocks did not call him");
        scooter.removeAttached(Scooter.COMING);

        // "bang bang" needs the speaker looking at him; looking away it is no trick, so the name is heard.
        reset(scooter, true);
        ScooterTricks.clearCooldown(owner);
        owner.snapTo(owner.getX(), owner.getY(), owner.getZ(), 180.0F, 0.0F);
        owner.setYHeadRot(180.0F);
        ScooterTricks.onChat(owner, "bang bang, scooter", record);
        assertTrick(helper, scooter, Trick.NONE, "'bang bang' from a speaker looking away");
        helper.assertTrue(scooter.hasAttached(Scooter.COMING), "his name after a trick nothing came of did not call him");
        scooter.removeAttached(Scooter.COMING);

        // Within 4 blocks: one bark, and he stays where he is, as he is.
        reset(scooter, true);
        ScooterTricks.clearCooldown(owner);
        scooter.snapTo(owner.getX(), owner.getY(), owner.getZ() + 3.0, 0.0F, 0.0F);
        Vec3 beside = scooter.position();
        drainPackets(owner);
        ScooterTricks.onChat(owner, yell(7), record);
        List<ClientboundSoundPacket> heard = soundPackets(owner);
        helper.assertTrue(heard.size() == 1 && isBark(heard.get(0)), "sounds for his name from beside him: " + heard.size());
        assertTrick(helper, scooter, Trick.SPEAK, "his name from beside him");
        helper.assertFalse(scooter.hasAttached(Scooter.COMING), "his name from beside him called him");
        helper.assertTrue(scooter.position().equals(beside) && scooter.isOrderedToSit(), "his name from beside him moved him");
        helper.assertFalse(beside.equals(at), "control: he was not moved for the last check");
        leave(helper, owner);
        helper.succeed();
    }

    /** In another dimension he hears a yell of eight o's or more; a shorter one gets a fainter bark from nowhere in particular. */
    @GameTest(padding = ARENA_PADDING, maxTicks = 100)
    public void aYellReachesAnotherDimensionWithEightOs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerLevel end = level.getServer().getLevel(Level.END);
        BlockPos far = new BlockPos(-20000, 60, 20000);
        forceLoad(end, far, far);
        arena(helper, () -> whenTicking(helper, end, far, far, () -> {
            ScooterRecord record = newRecord();
            ServerPlayer owner = playerAt(helper, new Vec3(4.5, 1.0, 4.5));
            Wolf wolf = EntityTypes.WOLF.create(end, EntitySpawnReason.MOB_SUMMONED);
            wolf.snapTo(far.getX() + 0.5, far.getY(), far.getZ() + 0.5, 0.0F, 0.0F);
            Scooter.makeScooter(wolf, owner);
            helper.assertTrue(end.addFreshEntity(wolf), "control: the End refused the wolf");
            record.set(wolf);
            drainPackets(owner);

            ScooterTricks.onChat(owner, yell(7), record);
            helper.assertTrue(ScooterCall.find(level.getServer(), record) == wolf && !wolf.hasAttached(Scooter.COMING),
                    "seven o's reached another dimension");
            List<ClientboundSoundPacket> heard = soundPackets(owner);
            helper.assertTrue(heard.size() == 1 && isBark(heard.get(0)), "sounds for a yell that did not cross: " + heard.size());
            helper.assertValueEqual(heard.get(0).getVolume(), ScooterTricks.FAINT_BARK_VOLUME_OTHER_DIMENSION,
                    "volume of the bark from another dimension");
            helper.assertTrue(ScooterTricks.FAINT_BARK_VOLUME_OTHER_DIMENSION < ScooterTricks.FAINT_BARK_VOLUME,
                    "the bark from another dimension is not the fainter one");
            Vec3 eye = owner.getEyePosition();
            Vec3 from = new Vec3(heard.get(0).getX(), heard.get(0).getY(), heard.get(0).getZ());
            helper.assertTrue(Math.abs(from.y - eye.y) < 0.2 && Math.abs(from.distanceTo(eye) - 12.0) < BARK_POSITION_SLACK,
                    "the bark from another dimension came from " + from.subtract(eye) + " of the speaker");

            ScooterTricks.clearCooldown(owner);
            ScooterTricks.onChat(owner, yell(8), record);
            end.setChunkForced(far.getX() >> 4, far.getZ() >> 4, false);
            Wolf scooter = ScooterCall.find(level.getServer(), record);
            helper.assertTrue(scooter != null && scooter.level() == level && scooter.hasAttached(Scooter.COMING),
                    "eight o's did not bring him across: " + scooter);
            scooter.discard();
            leave(helper, owner);
            helper.succeed();
        }));
    }

    /**
     * When he is not loaded the yell is measured to where he was last seen: short of it,
     * a faint bark from that direction and nothing loads; reaching it, the call goes on
     * to fetch him.
     */
    @GameTest(padding = PADDING)
    public void aYellToAnUnloadedDogIsMeasuredToWhereHeWasLastSeen(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        ScooterRecord record = newRecord();
        ServerPlayer friend = playerAt(helper, new Vec3(4.5, 1.0, 4.5));
        record.addFriend(friend.getUUID());
        // 3000 blocks to the west, recorded but never added to the level.
        Wolf unloaded = EntityTypes.WOLF.create(level, EntitySpawnReason.MOB_SUMMONED);
        unloaded.snapTo(friend.getX() - 3000.0, friend.getY(), friend.getZ(), 0.0F, 0.0F);
        record.set(unloaded);
        record.addFriend(friend.getUUID());
        drainPackets(friend);

        ScooterTricks.onChat(friend, yell(8), record); // carries 1536 blocks
        helper.assertTrue(record.fetch() == null, "a yell that fell short started a fetch");
        List<ClientboundSoundPacket> heard = soundPackets(friend);
        helper.assertTrue(heard.size() == 1 && isBark(heard.get(0)), "sounds for a yell that fell short: " + heard.size());
        Vec3 from = new Vec3(heard.get(0).getX(), heard.get(0).getY(), heard.get(0).getZ());
        Vec3 expected = friend.getEyePosition().add(-ScooterTricks.FAINT_BARK_DISTANCE, 0.0, 0.0);
        helper.assertTrue(from.distanceTo(expected) < BARK_POSITION_SLACK, "the faint bark came from " + from + ", not " + expected);

        ScooterTricks.clearCooldown(friend);
        ScooterTricks.onChat(friend, yell(9), record); // carries 3072 blocks
        helper.assertTrue(record.fetch() != null && record.fetch().caller().equals(friend.getUUID()),
                "a yell that reached his last known position did not start a fetch: " + record.fetch());
        helper.assertValueEqual(soundPackets(friend).size(), 0, "sounds for a yell that reached an unloaded dog");
        leave(helper, friend);
        helper.succeed();
    }

    // --------------------------------------------------------------- helpers

    /** His name with {@code os} o's. */
    static String yell(int os) {
        return "sc" + "o".repeat(os) + "ter";
    }

    /** Turns a player to look straight at an entity (by hand: lookAt sends a packet a mock player may not take). */
    static void aim(ServerPlayer player, Entity target) {
        Vec3 d = target.getBoundingBox().getCenter().subtract(player.getEyePosition());
        float yRot = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90.0);
        float xRot = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
        player.snapTo(player.getX(), player.getY(), player.getZ(), yRot, xRot);
        player.setYHeadRot(yRot);
    }
}
