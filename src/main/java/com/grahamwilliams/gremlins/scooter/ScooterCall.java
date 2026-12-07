package com.grahamwilliams.gremlins.scooter;

import com.grahamwilliams.gremlins.Gremlins;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

/**
 * Calling Scooter to a player: the first summons from a bag of treats, and every call
 * after it (the bag again, or his name yelled in chat), from any distance and any
 * dimension. After the first summons he comes only for his owner and his friends
 * ({@link #listensTo}).
 *
 * <p>A call to a Scooter who is loaded is settled at once: he runs from where he is, or
 * is first moved to a spot near the caller and runs the rest. A call to a Scooter whose
 * chunk is not loaded puts a chunk ticket on his last known position and waits for him
 * to appear ({@link #tickFetch}); a fetch that does not bring him is not tried again for
 * {@link #FETCH_COOLDOWN_TICKS}. The run itself is {@link ScooterComeGoal}; his happy
 * barking on the way and how the run ends are decided here ({@link #tick}), so they are
 * the same whatever his AI is doing.
 */
public final class ScooterCall {
    private ScooterCall() {
    }

    /** Within this many blocks of a player he is already "here": a treat or a bark, no run. */
    public static final double NEAR_RANGE = 4.0;
    /** Loaded, in the caller's dimension and this close, he runs from where he is. */
    public static final double RUN_RANGE = 24.0;
    /** Otherwise he is first put at a spot this far (blocks) from the caller... */
    public static final double SPOT_MIN = 14.0;
    public static final double SPOT_MAX = 22.0;
    /** ...at most this many blocks above or below the caller's feet... */
    public static final int SPOT_HEIGHT = 6;
    /** ...picked from this many random candidates. */
    public static final int SPOT_TRIES = 24;
    /** Longest path (blocks) a candidate spot may need to count as reachable. */
    public static final int SPOT_PATH_LENGTH = 48;
    /** A spot this many degrees or more off the direction the player is looking is behind them. */
    public static final double SPOT_BEHIND_DEGREES = 100.0;
    /** He has arrived once he is this close to the caller. */
    public static final double ARRIVE_DISTANCE = 2.0;
    /** A run that has not arrived after this long ends with a hop to the caller's side. */
    public static final int COME_TIMEOUT_TICKS = 10 * 20;
    /** How long a call waits for an unloaded Scooter to appear before it is dropped. */
    public static final int FETCH_TIMEOUT_TICKS = 5 * 20;
    /**
     * The chunk ticket that loads him: vanilla's portal ticket, which loads and ticks
     * entities, keeps an empty dimension running, and expires by itself after 300 ticks,
     * so it is never removed by hand (which could also remove a real portal's ticket).
     */
    public static final TicketType FETCH_TICKET = TicketType.PORTAL;
    /** Chunks round his last known position that the ticket makes entity-accessible. */
    public static final int FETCH_TICKET_RADIUS = 3;
    /**
     * After a fetch that could not bring him (he never appeared, or he was found on a
     * lead), no chunk is loaded for another call for this long: the caller only hears a
     * faint bark. Otherwise a dog tied up somewhere could be used to keep that place
     * loaded by shaking a bag anywhere, and a stale position would load a chunk and log
     * a warning on every call. The rest ends early when a call sets him running.
     */
    public static final int FETCH_COOLDOWN_TICKS = 2 * 60 * 20;
    /** Pitch of the happy bark he gives for a treat, and the middle pitch of his barks on a run. */
    public static final float HAPPY_BARK_PITCH = 1.3F;
    /** On a run each bark's pitch is within half of this either side of {@link #HAPPY_BARK_PITCH}. */
    public static final float RUN_BARK_PITCH_SPREAD = 0.2F;
    /** On a run he barks again after this many ticks, picked at random each time. */
    public static final int RUN_BARK_MIN_TICKS = 8;
    public static final int RUN_BARK_MAX_TICKS = 14;
    /**
     * Volume of his barks on a run. Above 1 a sound carries further (32 blocks at 2), so
     * he is heard from the spot he is brought to, {@link #SPOT_MAX} blocks away.
     */
    public static final float RUN_BARK_VOLUME = 2.0F;

    /**
     * The run in progress, attached to Scooter ({@link Scooter#COMING}).
     *
     * @param caller        the player he is running to
     * @param deadline      level game time at which the run times out
     * @param sitOnArrival  whether he sits when he gets there
     * @param nextBark      level game time of his next happy bark on the way
     * @param wasSitting    whether he was under a sit order when he was called
     */
    public record Coming(UUID caller, long deadline, boolean sitOnArrival, long nextBark, boolean wasSitting) {
        /** Saved with him only so that a run cut short by a save or an unload can be put right when he loads. */
        public static final Codec<Coming> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("caller").forGetter(Coming::caller),
                Codec.LONG.fieldOf("deadline").forGetter(Coming::deadline),
                Codec.BOOL.fieldOf("sit").forGetter(Coming::sitOnArrival),
                Codec.LONG.fieldOf("next_bark").forGetter(Coming::nextBark),
                Codec.BOOL.fieldOf("was_sitting").forGetter(Coming::wasSitting)
        ).apply(instance, Coming::new));
    }

    /** What a call did. */
    public enum Outcome {
        /** No Scooter to call, he does not listen to the caller, or he ignored it (mid flop or roll). */
        NOTHING,
        /** He stayed where he is (on a lead) and barked once. */
        BARKED,
        /** He is running to the caller. */
        COMING,
        /** His chunk is being loaded; the call goes on when he appears. */
        FETCHING,
        /** He is not loaded and was not fetched (see {@link #FETCH_COOLDOWN_TICKS}); the caller heard a faint bark. */
        FAINT_BARK
    }

    // ---------------------------------------------------------------- summon

    /**
     * The first summons: turns {@code candidate} into Scooter, owned by {@code owner}, at
     * a spot some way off ({@link #spotNear}), from where he runs to them, barking, and
     * sits. Anyone may do this, and it makes them his owner. The record is set only once
     * the level has accepted him. Returns null if there is no wolf or the level refused it.
     */
    public static @Nullable Wolf summon(ServerPlayer owner, ScooterRecord record, @Nullable Wolf candidate) {
        Vec3 spot = spotNear(owner);
        Wolf scooter = Scooter.spawn(owner, candidate, spot, yRotToward(spot, owner));
        if (scooter == null) {
            return null;
        }
        record.set(scooter);
        come(scooter, owner, true, null, true);
        return scooter;
    }

    // ------------------------------------------------------------------ call

    /** The recorded Scooter if he is loaded, in any dimension. */
    public static @Nullable Wolf find(MinecraftServer server, ScooterRecord record) {
        UUID id = record.scooter().orElse(null);
        if (id == null) {
            return null;
        }
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(id) instanceof Wolf wolf && Scooter.isScooter(wolf) && wolf.isAlive()) {
                return wolf;
            }
        }
        return null;
    }

    /**
     * True if he listens to {@code player}: his owner (as he himself says when he is
     * loaded, as the record says either way) or one of his friends. Nobody else can call
     * him, treat him or command a trick.
     */
    public static boolean listensTo(ServerPlayer player, @Nullable Wolf wolf, ScooterRecord record) {
        return wolf != null && wolf.isOwnedBy(player) || record.listensTo(player.getUUID());
    }

    /**
     * Calls the recorded Scooter to {@code caller}, if he listens to them. If he is not
     * loaded, his last known chunk is loaded and the call goes on when he appears; a call
     * made while another is waiting only changes who he will go to. A dead or spectating
     * caller is ignored.
     */
    public static Outcome call(ServerPlayer caller, ScooterRecord record) {
        if (!record.exists() || !canCall(caller)) {
            return Outcome.NOTHING;
        }
        MinecraftServer server = caller.level().getServer();
        Wolf wolf = find(server, record);
        if (!listensTo(caller, wolf, record)) {
            return Outcome.NOTHING;
        }
        if (wolf != null) {
            return call(caller, wolf, record);
        }
        return startFetch(server, caller, record);
    }

    /** A caller he could go to: alive and not spectating. */
    private static boolean canCall(Player caller) {
        return caller.isAlive() && !caller.isSpectator();
    }

    /**
     * Calls a loaded Scooter to {@code caller}. In order: a dead or spectating caller, or
     * one he does not listen to, is ignored; so is anyone mid flop or roll; on a lead he
     * stays and barks once (only his owner can put him on one); riding something, he
     * gets off (anyone can push him into a boat); then within {@link #RUN_RANGE} in the
     * caller's dimension he runs from where he is, and otherwise he is moved to a spot
     * near the caller and runs the rest. He ends up standing by his owner, or sitting by
     * a friend (or vanilla's follow would take him straight back).
     */
    public static Outcome call(ServerPlayer caller, Wolf wolf, ScooterRecord record) {
        if (!canCall(caller) || !listensTo(caller, wolf, record)
                || Scooter.state(wolf).isBusy(wolf.level().getGameTime())) {
            return Outcome.NOTHING;
        }
        if (wolf.isLeashed()) {
            ScooterTricks.bark(wolf);
            return Outcome.BARKED;
        }
        if (wolf.isPassenger()) {
            wolf.stopRiding();
        }
        // Read before he is moved: across dimensions he is a new entity, which starts with no run.
        Coming already = wolf.getAttached(Scooter.COMING);
        Wolf runner = wolf;
        boolean moved = wolf.level() != caller.level() || wolf.distanceTo(caller) > RUN_RANGE;
        if (moved) {
            Vec3 spot = spotNear(caller);
            runner = Scooter.relocate(wolf, caller.level(), spot);
            float yRot = yRotToward(spot, caller);
            runner.setYRot(yRot);
            runner.setYHeadRot(yRot);
            runner.setYBodyRot(yRot);
            record.seen(runner);
        }
        come(runner, caller, !runner.isOwnedBy(caller), already, moved);
        record.restFetches(0); // he can be reached again
        return Outcome.COMING;
    }

    /**
     * Sets him running to {@code caller}, with the first of his happy barks; a sit order
     * (and so lying down) is lifted, and remembered. {@code already} is the run he was
     * on when he was called, if any, and {@code moved} whether this call put him
     * somewhere new. The same caller calling again mid-run changes little:
     *
     * <ul>
     *   <li>a run that was going to end in a sit still does (shaking the bag again while
     *       he runs over from his first summons must not leave him standing);</li>
     *   <li>unless he was moved, the run keeps its deadline, so a dog who cannot get
     *       there still hops over on time however often he is called.</li>
     * </ul>
     */
    private static void come(Wolf wolf, ServerPlayer caller, boolean sitOnArrival, @Nullable Coming already,
                             boolean moved) {
        boolean sameCaller = already != null && already.caller().equals(caller.getUUID());
        boolean sit = sitOnArrival || sameCaller && already.sitOnArrival();
        boolean wasSitting = already != null ? already.wasSitting() : wolf.isOrderedToSit();
        long now = wolf.level().getGameTime();
        long deadline = sameCaller && !moved ? already.deadline() : now + COME_TIMEOUT_TICKS;
        wolf.setOrderedToSit(false);
        wolf.setInSittingPose(false);
        wolf.setAttached(Scooter.COMING, new Coming(caller.getUUID(), deadline, sit, runBark(wolf, now), wasSitting));
    }

    /**
     * Drops the run he is on, if any, and leaves him as he should be without it: sitting,
     * if he was sitting when he was called or the run was going to end in a sit. Used
     * when a run cannot go on, and when he loads with a run still on him (he was saved
     * or unloaded mid-run): a run does not outlive his chunk or the server.
     */
    public static void abandon(Wolf wolf) {
        Coming coming = wolf.removeAttached(Scooter.COMING);
        if (coming != null && (coming.wasSitting() || coming.sitOnArrival())) {
            wolf.setOrderedToSit(true);
            wolf.setInSittingPose(true);
        }
    }

    /** One happy bark; returns the game time of the next. */
    private static long runBark(Wolf wolf, long now) {
        wolf.playSound(Scooter.BARK, RUN_BARK_VOLUME,
                HAPPY_BARK_PITCH + (wolf.getRandom().nextFloat() - 0.5F) * RUN_BARK_PITCH_SPREAD);
        return now + wolf.getRandom().nextIntBetweenInclusive(RUN_BARK_MIN_TICKS, RUN_BARK_MAX_TICKS);
    }

    /** A treat: hearts (vanilla's taming event) and one happy bark. Nothing else changes. */
    public static void treat(Wolf wolf) {
        wolf.level().broadcastEntityEvent(wolf, EntityEvent.TAMING_SUCCEEDED);
        wolf.playSound(Scooter.BARK, ScooterPoseSpec.BARK_VOLUME, HAPPY_BARK_PITCH);
    }

    // ------------------------------------------------------------------- run

    /** The player he is running to, if the run can still go on. */
    public static @Nullable Player target(Wolf wolf) {
        Coming coming = wolf.getAttached(Scooter.COMING);
        if (coming == null || wolf.isOrderedToSit() || wolf.isLeashed() || wolf.isPassenger()) {
            return null;
        }
        Player caller = wolf.level().getPlayerByUUID(coming.caller());
        return caller != null && canCall(caller) ? caller : null;
    }

    /**
     * Server tick for a Scooter who has been called. The run is abandoned
     * ({@link #abandon}) if the caller is gone (logged out, dead, another dimension,
     * spectating) or something else has taken him over (a sit order, a lead, a vehicle).
     * Until then he barks happily every
     * {@link #RUN_BARK_MIN_TICKS} to {@link #RUN_BARK_MAX_TICKS} ticks. It ends by
     * arriving, or after {@link #COME_TIMEOUT_TICKS} with a hop to safe ground beside the
     * caller; either way he then sits if the call asked for it. A flop or roll only
     * pauses it, barks and all.
     */
    public static void tick(Wolf wolf) {
        Coming coming = wolf.getAttached(Scooter.COMING);
        if (coming == null) {
            return;
        }
        Player caller = target(wolf);
        if (caller == null) {
            abandon(wolf);
            return;
        }
        long now = wolf.level().getGameTime();
        if (Scooter.state(wolf).isBusy(now)) {
            return;
        }
        boolean arrived = wolf.distanceTo(caller) <= ARRIVE_DISTANCE;
        if (!arrived && now < coming.deadline()) {
            if (now >= coming.nextBark()) {
                wolf.setAttached(Scooter.COMING, new Coming(coming.caller(), coming.deadline(),
                        coming.sitOnArrival(), runBark(wolf, now), coming.wasSitting()));
            }
            return;
        }
        if (!arrived && wolf.level() instanceof ServerLevel level) {
            Vec3 beside = Scooter.landingBeside(level, caller);
            if (beside != null) {
                Scooter.relocate(wolf, level, beside);
                ScooterRecord.get(level.getServer()).seen(wolf);
            }
        }
        wolf.removeAttached(Scooter.COMING);
        wolf.getNavigation().stop();
        if (coming.sitOnArrival()) {
            wolf.setOrderedToSit(true);
            wolf.setInSittingPose(true);
        }
    }

    // ------------------------------------------------------------------ spot

    /**
     * Where he appears when he is brought to {@code player}: safe standing ground
     * {@link #SPOT_MIN} to {@link #SPOT_MAX} blocks away, near their height, in a chunk
     * that is ticking entities. Of {@link #SPOT_TRIES} random candidates the best is
     * taken, in this order of preference:
     *
     * <ol>
     *   <li>one with no line of sight from the player's eyes;</li>
     *   <li>one outside their view: {@link #SPOT_BEHIND_DEGREES} degrees or more off the
     *       direction they are looking;</li>
     *   <li>any other.</li>
     * </ol>
     *
     * Within each, one he can walk from beats one he cannot. With no safe ground in range
     * at all, the player's own position (as the collar).
     */
    public static Vec3 spotNear(ServerPlayer player) {
        ServerLevel level = player.level();
        RandomSource random = player.getRandom();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        double behind = Math.cos(Math.toRadians(SPOT_BEHIND_DEGREES));
        Wolf probe = EntityTypes.WOLF.create(level, EntitySpawnReason.MOB_SUMMONED);
        Vec3 best = null;
        int bestScore = -1;
        for (int i = 0; i < SPOT_TRIES && bestScore < 5; i++) {
            double angle = random.nextDouble() * Mth.TWO_PI;
            double distance = SPOT_MIN + random.nextDouble() * (SPOT_MAX - SPOT_MIN);
            int x = Mth.floor(player.getX() + Math.cos(angle) * distance);
            int z = Mth.floor(player.getZ() + Math.sin(angle) * distance);
            Vec3 spot = standingSpot(level, x, player.blockPosition().getY(), z);
            if (spot == null) {
                continue;
            }
            double away = spot.distanceTo(player.position());
            if (away < SPOT_MIN || away > SPOT_MAX) {
                continue;
            }
            Vec3 body = spot.add(0.0, 0.5, 0.0);
            boolean hidden = level.clip(new ClipContext(eye, body, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, CollisionContext.empty())).getType() != HitResult.Type.MISS;
            int sight = hidden ? 2 : look.dot(body.subtract(eye).normalize()) <= behind ? 1 : 0;
            int score = 2 * sight + (canWalk(probe, spot, player) ? 1 : 0);
            if (score > bestScore) {
                best = spot;
                bestScore = score;
            }
        }
        return best != null ? best : player.position();
    }

    /** Dry, safe standing ground in the column, as near to height {@code y} as possible. */
    private static @Nullable Vec3 standingSpot(ServerLevel level, int x, int y, int z) {
        if (!level.isPositionEntityTicking(new BlockPos(x, y, z))) {
            return null;
        }
        for (int step = 0; step <= 2 * SPOT_HEIGHT; step++) {
            // 0, +1, -1, +2, -2, ...
            int dy = (step % 2 == 0 ? -1 : 1) * ((step + 1) / 2);
            BlockPos feet = new BlockPos(x, y + dy, z);
            if (level.getFluidState(feet).isEmpty()) {
                Vec3 spot = Scooter.landingAt(level, feet);
                if (spot != null) {
                    return spot;
                }
            }
        }
        return null;
    }

    /** True if a wolf standing at {@code spot} can find a path to {@code player}. */
    private static boolean canWalk(@Nullable Wolf probe, Vec3 spot, ServerPlayer player) {
        if (probe == null) {
            return false;
        }
        // The probe is never added to the level; it only lends its pathfinder.
        probe.snapTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
        probe.setOnGround(true);
        probe.getNavigation().setMaxVisitedNodesMultiplier(ScooterComeGoal.PATH_EFFORT);
        Path path = probe.getNavigation().createPath(player.blockPosition(), 1, SPOT_PATH_LENGTH);
        return path != null && path.canReach();
    }

    private static float yRotToward(Vec3 from, Entity target) {
        return (float) (Mth.atan2(target.getZ() - from.z, target.getX() - from.x) * Mth.RAD_TO_DEG) - 90.0F;
    }

    // ----------------------------------------------------------------- fetch

    /**
     * Starts (or retargets) the wait for an unloaded Scooter. While fetches are resting
     * ({@link #FETCH_COOLDOWN_TICKS}), or with nowhere to look (no last known position,
     * or a dimension that no longer exists), nothing is loaded and the caller hears a
     * faint bark instead. Nowhere to look starts no rest (it would outlast its cause) and
     * is logged once, not per call.
     */
    private static Outcome startFetch(MinecraftServer server, ServerPlayer caller, ScooterRecord record) {
        ScooterRecord.Fetch pending = record.fetch();
        if (pending != null) {
            record.setFetch(new ScooterRecord.Fetch(caller.getUUID(), pending.at(), pending.deadline()));
            return Outcome.FETCHING;
        }
        GlobalPos at = record.lastSeen().orElse(null);
        if (server.getTickCount() < record.fetchesRestUntil()) {
            faintBark(caller, at);
            return Outcome.FAINT_BARK;
        }
        ServerLevel level = at == null ? null : server.getLevel(at.dimension());
        if (level == null) {
            if (record.firstCallWithNowhereToLook()) {
                Gremlins.LOGGER.warn("[Gremlins] the recorded pet has no known position; calls to him are dropped");
            }
            faintBark(caller, null);
            return Outcome.FAINT_BARK;
        }
        level.getChunkSource().addTicketWithRadius(FETCH_TICKET, ChunkPos.containing(at.pos()), FETCH_TICKET_RADIUS);
        record.setFetch(new ScooterRecord.Fetch(caller.getUUID(), at, server.getTickCount() + FETCH_TIMEOUT_TICKS));
        return Outcome.FETCHING;
    }

    /** The faint bark a caller hears instead of a fetch: from where he was last seen, if that is in their dimension. */
    private static void faintBark(ServerPlayer caller, @Nullable GlobalPos at) {
        Vec3 direction = null;
        if (at != null && at.dimension().equals(caller.level().dimension())) {
            direction = new Vec3(at.pos().getX() + 0.5 - caller.getX(), 0.0, at.pos().getZ() + 0.5 - caller.getZ())
                    .normalize();
        }
        ScooterTricks.faintBark(caller, direction);
    }

    /**
     * Once per server tick: if a call is waiting for him to load, looks for him. Entities
     * load some ticks after their chunk does, so this polls until he appears, then calls
     * him as if he had been loaded all along. If he has not appeared by the deadline the
     * call is dropped with one warning; nothing is respawned and the record is kept. The
     * ticket runs out by itself in every case. A fetch that could not bring him (he never
     * appeared, or he was found on a lead and stayed) rests fetches for
     * {@link #FETCH_COOLDOWN_TICKS}, so the warning is logged at most once in that time.
     * A fetch whose caller has gone or died by the time he loads starts no rest: nothing
     * was wrong with where he is. Any call that sets him running ends a rest.
     */
    public static void tickFetch(MinecraftServer server, ScooterRecord record) {
        ScooterRecord.Fetch fetch = record.fetch();
        if (fetch == null) {
            return;
        }
        Wolf wolf = find(server, record);
        if (wolf == null && server.getTickCount() < fetch.deadline()) {
            return;
        }
        record.setFetch(null);
        Outcome outcome = Outcome.NOTHING;
        if (wolf != null) {
            ServerPlayer caller = server.getPlayerList().getPlayer(fetch.caller());
            if (caller != null) {
                outcome = call(caller, wolf, record);
            }
        } else {
            Gremlins.LOGGER.warn("[Gremlins] the recorded pet did not load at {} in {}; call dropped",
                    fetch.at().pos().toShortString(), fetch.at().dimension().identifier());
        }
        if (wolf == null || outcome == Outcome.BARKED) {
            record.restFetches(server.getTickCount() + FETCH_COOLDOWN_TICKS);
        }
    }
}
