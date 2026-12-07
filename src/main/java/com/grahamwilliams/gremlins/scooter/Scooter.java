package com.grahamwilliams.gremlins.scooter;

import com.grahamwilliams.gremlins.Gremlins;
import com.grahamwilliams.gremlins.mixin.AgeableMobAccessor;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.animal.wolf.WolfSoundVariant;
import net.minecraft.world.entity.animal.wolf.WolfSoundVariants;
import net.minecraft.world.entity.animal.wolf.WolfVariant;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Scooter module: one unique, named companion dog.
 *
 * <p>Scooter is a vanilla {@link Wolf} in the age-locked puppy (baby wolf) body,
 * invulnerable and unable to breed, wearing the
 * {@code gremlins:wheaten} wolf variant. The {@link #STATE} attachment marks him; every
 * Scooter behaviour checks it, so no other wolf is affected. A bag of Dog Treats
 * ({@link DogTreatsItem}) or Scooter's Collar summons him, at most once per world
 * ({@link ScooterRecord}); the bag and his name yelled in chat call him back from
 * anywhere ({@link ScooterCall}); chat phrases make him do tricks
 * ({@link ScooterTricks}); he chases small animals ({@link ScooterChaseGoal}).
 */
public final class Scooter {
    private Scooter() {
    }

    /** His custom name. */
    public static final String NAME = "Scooter";

    /** Base value of the {@code minecraft:scale} attribute, applied to the puppy body. */
    public static final double SCALE = 1.1;

    public static final ResourceKey<WolfVariant> VARIANT =
            ResourceKey.create(Registries.WOLF_VARIANT, Gremlins.id("wheaten"));

    /** The small-dog vanilla sound set. */
    public static final ResourceKey<WolfSoundVariant> SOUND_VARIANT = WolfSoundVariants.CUTE;

    /** Animals he chases: rabbits ({@code #gremlins:chased_by_pet}); tamed pets are skipped at runtime. */
    public static final TagKey<EntityType<?>> CHASES =
            TagKey.create(Registries.ENTITY_TYPE, Gremlins.id("chased_by_pet"));

    /** {@code gremlins:entity.wolf.yap}: his own barks. */
    public static final SoundEvent BARK = registerSound("entity.wolf.yap");

    /** {@code gremlins:entity.wolf.grumble}: his growl, used while he chases. */
    public static final SoundEvent GROWL = registerSound("entity.wolf.grumble");

    private static SoundEvent registerSound(String path) {
        return Registry.register(BuiltInRegistries.SOUND_EVENT, Gremlins.id(path),
                SoundEvent.createVariableRangeEvent(Gremlins.id(path)));
    }

    /** Marks the wolf that is Scooter and carries his trick state; saved and synced to clients. */
    public static final AttachmentType<ScooterState> STATE = AttachmentRegistry.<ScooterState>builder()
            .persistent(ScooterState.CODEC)
            .syncWith(ScooterState.STREAM_CODEC, AttachmentSyncPredicate.all())
            .buildAndRegister(Gremlins.id("pet_state"));

    /**
     * On a player: server tick count of their last chat command he obeyed (the 2 s
     * per-speaker cooldown). Not saved, not synced, and gone with the player entity, so
     * it can never outlive the server it was counted on. (A JVM-wide map once did: in
     * singleplayer, opening another world restarts the tick count, and every command
     * read as "too soon" for as long as the previous world had run.)
     */
    public static final AttachmentType<Integer> LAST_COMMAND_TICK =
            AttachmentRegistry.create(Gremlins.id("command_cooldown"));

    /**
     * On Scooter: the run he is on to a player who called him ({@link ScooterCall}). Not
     * synced. Saved with him, but only so that a run cut short by a save or an unload can
     * be undone as he loads ({@link ScooterCall#abandon}): a run never outlives his chunk
     * or the server.
     */
    public static final AttachmentType<ScooterCall.Coming> COMING =
            AttachmentRegistry.createPersistent(Gremlins.id("pet_call"), ScooterCall.Coming.CODEC);

    /**
     * On a player: server tick count at which the treat bag they shook rattles a second
     * time. Not saved, not synced, and gone with the player entity (see
     * {@link #LAST_COMMAND_TICK} for why it is not a static map).
     */
    public static final AttachmentType<Integer> RATTLE_AT =
            AttachmentRegistry.create(Gremlins.id("bag_rattle"));

    /** {@code gremlins:red_collar} ("Scooter's Collar"): summons him. */
    public static final Item COLLAR = registerCollar();

    /** {@code gremlins:dog_treats} ("Dog Treats"): summons him, treats him and calls him. */
    public static final Item TREATS = registerTreats();

    private static Item registerCollar() {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Gremlins.id("red_collar"));
        Item item = new ScootersCollarItem(new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.RARE));
        return Registry.register(BuiltInRegistries.ITEM, key, item);
    }

    private static Item registerTreats() {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Gremlins.id("dog_treats"));
        Item item = new DogTreatsItem(new Item.Properties().setId(key).stacksTo(1));
        return Registry.register(BuiltInRegistries.ITEM, key, item);
    }

    /** How often (ticks) a loaded Scooter refreshes his last-seen position in the record. */
    public static final int RECORD_REFRESH_TICKS = 100;

    public static void init() {
        ScooterCommand.init();
        // A call to a Scooter whose chunk was not loaded waits here for him to appear.
        // A Scooter who was reset while unloaded is removed here, the tick he loads.
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ScooterRecord record = ScooterRecord.get(server);
            ScooterCall.tickFetch(server, record);
            record.removeLeaving();
        });
        // A run does not outlive his chunk or the server: one he was saved with is dropped as he loads.
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Wolf wolf && isScooter(wolf)) {
                ScooterCall.abandon(wolf);
                ScooterRecord.get(level.getServer()).loaded(wolf);
            }
        });
        // Where he is saved is where he can be fetched from: note it as his chunk unloads.
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (entity instanceof Wolf wolf && isScooter(wolf)) {
                ScooterRecord.get(level.getServer()).seen(wolf);
            }
        });
        // Chat arrives on the server thread: ServerGamePacketListenerImpl hands the signed
        // message to a FutureChain whose executor is the server, so no hop is needed.
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) ->
                ScooterTricks.onChat(sender, message.signedContent()));
        // If he dies anyway (/kill, the void), forget him so a new collar works.
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
            if (isScooter(entity) && entity.level() instanceof ServerLevel level) {
                ScooterRecord record = ScooterRecord.get(level.getServer());
                if (record.scooter().filter(entity.getUUID()::equals).isPresent()) {
                    record.clear();
                }
            }
        });
    }

    /** True if {@code entity} is Scooter. Works on both sides (the marker is synced). */
    public static boolean isScooter(@Nullable Entity entity) {
        return entity instanceof Wolf && entity.hasAttached(STATE);
    }

    public static ScooterState state(Wolf wolf) {
        return wolf.getAttachedOrElse(STATE, ScooterState.IDLE);
    }

    public static void setState(Wolf wolf, ScooterState state) {
        wolf.setAttached(STATE, state);
    }

    /**
     * Turns a freshly created wolf into Scooter owned by {@code owner}: tame, sitting,
     * named, invulnerable, terrier-sized, Scooter's look and a red collar. Does not touch
     * the world record; {@link ScootersCollarItem} does that.
     */
    public static void makeScooter(Wolf wolf, ServerPlayer owner) {
        wolf.tame(owner);
        // A puppy for good: the baby wolf body, age-locked (AgeableMobMixin keeps it so).
        wolf.setBaby(true);
        ((AgeableMobAccessor) wolf).gremlins$setAgeLocked(true);
        wolf.setOrderedToSit(true);
        wolf.setInSittingPose(true);
        wolf.setCustomName(Component.literal(NAME));
        wolf.setPermanentlyInvulnerable(true);
        wolf.getAttribute(Attributes.SCALE).setBaseValue(SCALE);
        var registries = wolf.registryAccess();
        wolf.setComponent(DataComponents.WOLF_VARIANT,
                registries.lookupOrThrow(Registries.WOLF_VARIANT).getOrThrow(VARIANT));
        wolf.setComponent(DataComponents.WOLF_SOUND_VARIANT,
                registries.lookupOrThrow(Registries.WOLF_SOUND_VARIANT).getOrThrow(SOUND_VARIANT));
        wolf.setComponent(DataComponents.WOLF_COLLAR, DyeColor.RED);
        setState(wolf, ScooterState.IDLE.withHat(true));
    }

    /**
     * Starts over ({@code /gremlins gift reset}): forgets him and his friends, drops any
     * call waiting for him, and removes him. If he is loaded he goes at once; if not, his
     * UUID is retired and he goes when he next loads. The next first shake of a bag then
     * summons a new Scooter.
     */
    public static void startOver(MinecraftServer server, ScooterRecord record) {
        Wolf wolf = ScooterCall.find(server, record);
        if (wolf != null) {
            remove(wolf);
            record.clear();
        } else {
            record.retire();
        }
    }

    /** Takes him out of the world with no death: no effects, and no drops but a lead he was on. */
    static void remove(Wolf wolf) {
        if (wolf.isLeashed()) {
            wolf.dropLeash();
        }
        wolf.discard();
    }

    /** How far round the spawn point to look for ground if its own column has none. */
    private static final int SPAWN_SEARCH_RADIUS = 8;

    /**
     * Moves him out of the void to safety, unhurt, and returns true (so vanilla's
     * out-of-world damage is skipped). Destinations, in order:
     *
     * <ol>
     *   <li>his owner, if online (in the player list), alive, not a spectator, in the
     *       same dimension and above solid ground there (he lands on that ground);</li>
     *   <li>the world spawn point, in its own dimension (usually the overworld, even if he
     *       fell out of the End or the Nether), on solid ground at or near it;</li>
     *   <li>the overworld spawn point, the same way.</li>
     * </ol>
     *
     * Every landing needs ground he can stand on (a full block below, or a shorter block
     * such as farmland or a slab that he stands on top of), clear space above and no
     * lava, below any ceiling (never on the Nether roof), so he cannot land in the void
     * again and loop. Sky-open columns are searched only a few blocks below their top, so
     * he never ends up in a cave under the owner or under the spawn point.
     * If he was on a lead, the lead drops as an item where he lands.
     */
    public static boolean rescueFromVoid(Wolf wolf) {
        if (!(wolf.level() instanceof ServerLevel level)) {
            return false;
        }
        ServerLevel targetLevel = null;
        Vec3 to = null;
        var ownerRef = wolf.getOwnerReference();
        ServerPlayer owner = ownerRef == null ? null : level.getServer().getPlayerList().getPlayer(ownerRef.getUUID());
        if (owner != null && owner.level() == level && owner.isAlive() && !owner.isSpectator()
                && owner.getY() >= level.getMinY()) {
            to = landingBeside(level, owner);
            targetLevel = to != null ? level : null;
        }
        if (to == null) {
            var respawn = level.getRespawnData();
            ServerLevel spawnLevel = level.getServer().getLevel(respawn.dimension());
            if (spawnLevel != null) {
                to = safeLandingNear(spawnLevel, respawn.pos());
                targetLevel = to != null ? spawnLevel : null;
            }
        }
        if (to == null) {
            ServerLevel overworld = level.getServer().overworld();
            BlockPos spawn = overworld.getRespawnData().pos();
            to = safeLandingNear(overworld, spawn);
            targetLevel = overworld;
            if (to == null) {
                to = Vec3.atBottomCenterOf(spawn); // a world with no ground anywhere near spawn: best effort
            }
        }
        ScooterRecord.get(level.getServer()).seen(relocate(wolf, targetLevel, to));
        return true;
    }

    /**
     * Moves him to {@code to} in {@code targetLevel}, across dimensions if need be, and
     * returns the wolf that is there now: the same entity within a dimension, and a copy
     * with the same UUID and attachments across dimensions. He arrives standing still,
     * and a lead he was on drops as an item where he lands. Used by the void rescue and
     * by {@link ScooterCall}.
     */
    public static Wolf relocate(Wolf wolf, ServerLevel targetLevel, Vec3 to) {
        boolean wasLeashed = wolf.isLeashed();
        if (wasLeashed) {
            wolf.removeLeash(); // the lead item is dropped where he lands, not where he left
        }
        wolf.getNavigation().stop();
        wolf.setDeltaMovement(Vec3.ZERO);
        wolf.resetFallDistance();
        Wolf landed = wolf;
        if (targetLevel == wolf.level()) {
            wolf.teleportTo(to.x, to.y, to.z);
        } else {
            if (wolf.teleport(new TeleportTransition(targetLevel, to, Vec3.ZERO, wolf.getYRot(), wolf.getXRot(),
                    TeleportTransition.DO_NOTHING)) instanceof Wolf moved) {
                landed = moved;
            }
            // Vanilla removes the old entity before the new level takes the copy, and does not
            // say if it refused it (its UUID is already known there): he would be gone, silently.
            if (targetLevel.getEntity(landed.getUUID()) != landed) {
                Gremlins.LOGGER.warn("[Gremlins] the recorded pet could not be placed in {}; he may no longer be in the world",
                        targetLevel.dimension().identifier());
            }
        }
        if (wasLeashed) {
            ItemEntity lead = new ItemEntity(landed.level(), to.x, to.y + 0.5, to.z, new ItemStack(Items.LEAD));
            lead.setDefaultPickUpDelay();
            landed.level().addFreshEntity(lead);
        }
        return landed;
    }

    /**
     * Solid ground beside {@code entity}: in its own column first (starting in the block
     * its body is in, so farmland or a slab it stands on counts as the ground, and
     * looking only a few blocks down), else the surface round it, which cannot dive into
     * caves and is null over the void.
     */
    public static @Nullable Vec3 landingBeside(ServerLevel level, LivingEntity entity) {
        BlockPos start = BlockPos.containing(entity.getX(), entity.getY() + 0.99, entity.getZ());
        Vec3 to = landingInColumn(level, start, OPEN_SKY_DIVE);
        return to != null ? to : safeLandingNear(level, entity.blockPosition());
    }

    /** How many blocks below its top a sky-open column is searched before moving on. */
    private static final int OPEN_SKY_DIVE = 4;

    /**
     * Where he would land near {@code center}: the column itself first, then rings out to
     * {@link #SPAWN_SEARCH_RADIUS}. A sky-open column is searched only
     * {@link #OPEN_SKY_DIVE} blocks below its top, so a blocked column moves on to the
     * next one instead of returning a cave; in a ceiling dimension (the Nether) each
     * column is searched all the way down from below the roof.
     */
    public static @Nullable Vec3 safeLandingNear(ServerLevel level, BlockPos center) {
        boolean ceiling = level.dimensionType().hasCeiling();
        for (int r = 0; r <= SPAWN_SEARCH_RADIUS; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
                        continue;
                    }
                    int x = center.getX() + dx;
                    int z = center.getZ() + dz;
                    int top = ceiling ? ceilingLimit(level)
                            : level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    Vec3 found = landingInColumn(level, new BlockPos(x, top, z),
                            ceiling ? Integer.MAX_VALUE : OPEN_SKY_DIVE);
                    if (found != null) {
                        return found;
                    }
                }
            }
        }
        return null;
    }

    /** The first landing at or below {@code from} (at most {@code depth} blocks down), or null. */
    private static @Nullable Vec3 landingInColumn(ServerLevel level, BlockPos from, int depth) {
        int top = Math.min(from.getY(), ceilingLimit(level));
        int bottom = (int) Math.max(level.getMinY() + 1L, (long) from.getY() - depth);
        for (int y = top; y >= bottom; y--) {
            Vec3 landing = landingAt(level, new BlockPos(from.getX(), y, from.getZ()));
            if (landing != null) {
                return landing;
            }
        }
        return null;
    }

    /** Highest Y worth standing at: below the roof in a ceiling dimension (the Nether). */
    private static int ceilingLimit(ServerLevel level) {
        return level.dimensionType().hasCeiling()
                ? level.getMinY() + level.dimensionType().logicalHeight() - 8
                : level.getMaxY();
    }

    /**
     * Where he stands if his feet are in the block {@code feet}, or null if that is not
     * safe. A block shorter than a full block in that space (farmland, a slab, a carpet,
     * snow) is the ground and he stands on top of it; otherwise the block below must
     * collide, and he stands on top of its shape. The space above must be clear, and
     * nothing involved may be lava.
     */
    static @Nullable Vec3 landingAt(ServerLevel level, BlockPos feet) {
        if (feet.getY() <= level.getMinY() || feet.getY() > level.getMaxY()) {
            return null;
        }
        BlockState feetState = level.getBlockState(feet);
        if (feetState.getFluidState().is(FluidTags.LAVA) || feetState.is(Blocks.POWDER_SNOW)
                || !isClear(level, feet.above())) {
            return null;
        }
        VoxelShape feetShape = feetState.getCollisionShape(level, feet);
        if (!feetShape.isEmpty()) {
            double height = feetShape.max(Direction.Axis.Y);
            return height < 0.99 ? new Vec3(feet.getX() + 0.5, feet.getY() + height, feet.getZ() + 0.5) : null;
        }
        BlockPos ground = feet.below();
        BlockState groundState = level.getBlockState(ground);
        VoxelShape groundShape = groundState.getCollisionShape(level, ground);
        if (groundShape.isEmpty() || groundState.getFluidState().is(FluidTags.LAVA)) {
            return null;
        }
        return new Vec3(feet.getX() + 0.5, ground.getY() + groundShape.max(Direction.Axis.Y), feet.getZ() + 0.5);
    }

    /**
     * Nothing to bump into and nothing harmful. Powder snow reports no collision when
     * asked without an entity, so it is rejected by name.
     */
    private static boolean isClear(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getCollisionShape(level, pos).isEmpty() && !state.getFluidState().is(FluidTags.LAVA)
                && !state.is(Blocks.POWDER_SNOW);
    }

    /** Creates Scooter at {@code owner}'s feet, facing the way they face, and adds him to the level. */
    public static @Nullable Wolf spawn(ServerPlayer owner) {
        return spawn(owner, EntityTypes.WOLF.create(owner.level(), EntitySpawnReason.MOB_SUMMONED));
    }

    /**
     * Turns {@code wolf} into Scooter at {@code owner}'s feet and adds him to the level.
     * Returns null if there is no wolf or the level refused it (for example a UUID clash).
     */
    public static @Nullable Wolf spawn(ServerPlayer owner, @Nullable Wolf wolf) {
        return spawn(owner, wolf, owner.position(), owner.getYRot());
    }

    /**
     * Turns {@code wolf} into Scooter at {@code at} in {@code owner}'s level, facing
     * {@code yRot}, and adds him to the level. Returns null if there is no wolf or the
     * level refused it.
     */
    public static @Nullable Wolf spawn(ServerPlayer owner, @Nullable Wolf wolf, Vec3 at, float yRot) {
        ServerLevel level = owner.level();
        if (wolf == null) {
            return null;
        }
        wolf.snapTo(at.x, at.y, at.z, yRot, 0.0F);
        wolf.setYHeadRot(yRot);
        wolf.setYBodyRot(yRot);
        makeScooter(wolf, owner);
        return level.addFreshEntity(wolf) ? wolf : null;
    }
}
