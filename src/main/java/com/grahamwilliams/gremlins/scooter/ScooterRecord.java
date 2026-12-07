package com.grahamwilliams.gremlins.scooter;

import com.grahamwilliams.gremlins.Gremlins;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

/**
 * World-level record of the one Scooter, kept in the overworld's saved data
 * ({@code data/gremlins/pet_record.dat}; neutral IDs, see CLAUDE.md). Once he is
 * summoned it holds:
 *
 * <ul>
 *   <li>his UUID, which is what stops a second summons;</li>
 *   <li>his owner's UUID and the UUIDs of his friends: the only players he listens to;</li>
 *   <li>the dimension and block he was last seen at, which is how he is found again
 *       when his chunk is not loaded.</li>
 * </ul>
 *
 * His death clears those. {@code /gremlins gift reset} clears them and removes him; if
 * he is not loaded at the time his UUID goes on the retired list, and he is removed
 * when he next loads. Only a UUID on that list is ever removed that way: an empty or
 * lost record never deletes a dog.
 *
 * <p>Every field but the UUID is optional and read leniently, so a record written
 * before it existed (a UUID only) still loads; owner and position fill in the next
 * time he is loaded.
 */
public final class ScooterRecord extends SavedData {
    private static final Codec<ScooterRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.optionalFieldOf("pet").forGetter(record -> record.scooter),
            UUIDUtil.CODEC.lenientOptionalFieldOf("owner").forGetter(record -> record.owner),
            GlobalPos.CODEC.lenientOptionalFieldOf("last_seen").forGetter(record -> record.lastSeen),
            UUIDUtil.CODEC_LINKED_SET.lenientOptionalFieldOf("friends", Set.of()).forGetter(record -> record.friends),
            UUIDUtil.CODEC_LINKED_SET.lenientOptionalFieldOf("retired", Set.of()).forGetter(record -> record.retired)
    ).apply(instance, ScooterRecord::new));

    // A null DataFixTypes is allowed: Fabric API skips data fixing for it.
    public static final SavedDataType<ScooterRecord> TYPE =
            new SavedDataType<>(Gremlins.id("pet_record"), ScooterRecord::new, CODEC, null);

    /**
     * A call waiting for his chunk to load.
     *
     * @param caller   who he goes to once he is found; the newest caller wins
     * @param at       where his chunk ticket was placed
     * @param deadline server tick count after which the call is dropped
     */
    public record Fetch(UUID caller, GlobalPos at, int deadline) {
    }

    private Optional<UUID> scooter;
    private Optional<UUID> owner;
    private Optional<GlobalPos> lastSeen;
    private final Set<UUID> friends;
    private final Set<UUID> retired;
    /** Not saved: it lives and dies with this server, like the ticket it waits on. */
    private @Nullable Fetch fetch;
    /** Not saved: server tick count before which no new fetch is started. */
    private int fetchesRestUntil;
    /** Not saved: a call has found this record with nowhere to look for him (it is logged once, not per call). */
    private boolean nowhereToLook;
    /** Not saved: retired wolves that have loaded and are removed at the end of the tick. */
    private final List<Wolf> leaving = new ArrayList<>();

    private ScooterRecord() {
        this(Optional.empty(), Optional.empty(), Optional.empty(), Set.of(), Set.of());
    }

    private ScooterRecord(Optional<UUID> scooter, Optional<UUID> owner, Optional<GlobalPos> lastSeen,
                          Set<UUID> friends, Set<UUID> retired) {
        this.scooter = scooter;
        this.owner = owner;
        this.lastSeen = lastSeen;
        this.friends = new LinkedHashSet<>(friends);
        this.retired = new LinkedHashSet<>(retired);
    }

    public static ScooterRecord get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public Optional<UUID> scooter() {
        return scooter;
    }

    /** His owner, as last seen on him. Empty in a record from before owners were kept, until he next loads. */
    public Optional<UUID> owner() {
        return owner;
    }

    /** Where he was last seen: kept current while he is loaded, so it is where he is saved. */
    public Optional<GlobalPos> lastSeen() {
        return lastSeen;
    }

    public boolean exists() {
        return scooter.isPresent();
    }

    /** Records {@code wolf} as the world's Scooter, with his owner, where he stands now. */
    public void set(Wolf wolf) {
        scooter = Optional.of(wolf.getUUID());
        owner = ownerOf(wolf);
        lastSeen = Optional.of(positionOf(wolf));
        setDirty();
    }

    /** Notes where he is and whose he is, if {@code wolf} is the recorded Scooter and either has changed. */
    public void seen(Wolf wolf) {
        if (scooter.filter(wolf.getUUID()::equals).isEmpty()) {
            return;
        }
        Optional<GlobalPos> at = Optional.of(positionOf(wolf));
        Optional<UUID> whose = ownerOf(wolf);
        if (!at.equals(lastSeen) || !whose.equals(owner)) {
            lastSeen = at;
            owner = whose;
            setDirty();
        }
    }

    /**
     * Forgets him: his UUID, owner, position and friends, any call waiting for him and
     * the rest from fetching. The retired list is kept.
     */
    public void clear() {
        scooter = Optional.empty();
        owner = Optional.empty();
        lastSeen = Optional.empty();
        friends.clear();
        fetch = null;
        fetchesRestUntil = 0;
        setDirty();
    }

    // --------------------------------------------------------------- friends

    /** The players, besides his owner, he listens to. */
    public Set<UUID> friends() {
        return Collections.unmodifiableSet(friends);
    }

    /** True if {@code player} is his recorded owner or one of his friends. */
    public boolean listensTo(UUID player) {
        return owner.filter(player::equals).isPresent() || friends.contains(player);
    }

    /** Returns false if they already were one. */
    public boolean addFriend(UUID player) {
        boolean added = friends.add(player);
        if (added) {
            setDirty();
        }
        return added;
    }

    /** Returns false if they were not one. */
    public boolean removeFriend(UUID player) {
        boolean removed = friends.remove(player);
        if (removed) {
            setDirty();
        }
        return removed;
    }

    // --------------------------------------------------------------- retired

    /**
     * Forgets him as {@link #clear} does and puts his UUID on the retired list, so he is
     * removed when he next loads. For a reset while he is not loaded.
     */
    public void retire() {
        scooter.ifPresent(retired::add);
        clear();
    }

    /** UUIDs of Scooters that were reset while unloaded and have not loaded since. */
    public Set<UUID> retired() {
        return Collections.unmodifiableSet(retired);
    }

    /**
     * Called as a wolf loads: if it is a Scooter on the retired list it is queued, and
     * {@link #removeLeaving} removes it. Any other wolf, marked or not, is left alone.
     */
    public void loaded(Wolf wolf) {
        if (Scooter.isScooter(wolf) && retired.contains(wolf.getUUID())) {
            leaving.add(wolf);
        }
    }

    /** Removes the retired Scooters that have loaded, and takes them off the list. Returns how many. */
    public int removeLeaving() {
        int removed = 0;
        for (Wolf wolf : leaving) {
            // One that unloaded again before it could be removed stays on the list.
            if (!wolf.isRemoved()) {
                Scooter.remove(wolf);
                retired.remove(wolf.getUUID());
                setDirty();
                removed++;
            }
        }
        leaving.clear();
        return removed;
    }

    // ----------------------------------------------------------------- fetch

    public @Nullable Fetch fetch() {
        return fetch;
    }

    void setFetch(@Nullable Fetch fetch) {
        this.fetch = fetch;
    }

    /** Server tick count before which a call to him while he is unloaded loads nothing (see {@code ScooterCall}). */
    public int fetchesRestUntil() {
        return fetchesRestUntil;
    }

    void restFetches(int untilTick) {
        this.fetchesRestUntil = untilTick;
    }

    /** True the first time it is asked: the warning for it is logged once, not per call. */
    boolean firstCallWithNowhereToLook() {
        boolean first = !nowhereToLook;
        nowhereToLook = true;
        return first;
    }

    private static GlobalPos positionOf(Wolf wolf) {
        return GlobalPos.of(wolf.level().dimension(), wolf.blockPosition());
    }

    private static Optional<UUID> ownerOf(Wolf wolf) {
        return Optional.ofNullable(wolf.getOwnerReference()).map(reference -> reference.getUUID());
    }
}
