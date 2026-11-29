package com.grahamwilliams.gremlins.scooter;

import com.grahamwilliams.gremlins.Gremlins;
import com.grahamwilliams.gremlins.mixin.AgeableMobAccessor;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Scooter module: one unique, named companion dog.
 *
 * <p>Scooter is a vanilla {@link Wolf} in the age-locked puppy (baby wolf) body,
 * invulnerable and unable to breed, wearing the
 * {@code gremlins:wheaten} wolf variant. The {@link #STATE} attachment marks him; every
 * Scooter behaviour checks it, so no other wolf is affected. Scooter's Collar summons
 * him, at most once per world ({@link ScooterRecord}); chat phrases make him do tricks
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

    /** {@code gremlins:red_collar} ("Scooter's Collar"): summons him. */
    public static final Item COLLAR = registerCollar();

    private static Item registerCollar() {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Gremlins.id("red_collar"));
        Item item = new ScootersCollarItem(new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.RARE));
        return Registry.register(BuiltInRegistries.ITEM, key, item);
    }

    public static void init() {
        ScooterCommand.init();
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
        setState(wolf, ScooterState.IDLE);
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
     * Every candidate must have solid ground with two clear blocks above it, below any
     * ceiling (never on the Nether roof), so he cannot land in the void again and loop.
     * If he was on a lead, the lead drops as an item where he lands.
     */
    public static boolean rescueFromVoid(Wolf wolf) {
        if (!(wolf.level() instanceof ServerLevel level)) {
            return false;
        }
        boolean wasLeashed = wolf.isLeashed();
        if (wasLeashed) {
            wolf.removeLeash(); // the lead item is dropped where he lands, not into the void
        }
        wolf.setDeltaMovement(Vec3.ZERO);
        wolf.resetFallDistance();

        ServerLevel targetLevel = null;
        BlockPos target = null;
        var ownerRef = wolf.getOwnerReference();
        ServerPlayer owner = ownerRef == null ? null : level.getServer().getPlayerList().getPlayer(ownerRef.getUUID());
        if (owner != null && owner.level() == level && owner.isAlive() && !owner.isSpectator()
                && owner.getY() >= level.getMinY()) {
            target = groundBelow(level, owner.blockPosition());
            targetLevel = target != null ? level : null;
        }
        if (target == null) {
            var respawn = level.getRespawnData();
            ServerLevel spawnLevel = level.getServer().getLevel(respawn.dimension());
            if (spawnLevel != null) {
                target = groundNear(spawnLevel, respawn.pos());
                targetLevel = target != null ? spawnLevel : null;
            }
        }
        if (target == null) {
            ServerLevel overworld = level.getServer().overworld();
            BlockPos spawn = overworld.getRespawnData().pos();
            target = groundNear(overworld, spawn);
            targetLevel = overworld;
            if (target == null) {
                target = spawn; // a world with no ground anywhere near spawn: best effort
            }
        }

        Vec3 to = Vec3.atBottomCenterOf(target);
        Wolf landed = wolf;
        if (targetLevel == level) {
            wolf.teleportTo(to.x, to.y, to.z);
        } else if (wolf.teleport(new TeleportTransition(targetLevel, to, Vec3.ZERO, wolf.getYRot(), wolf.getXRot(),
                TeleportTransition.DO_NOTHING)) instanceof Wolf moved) {
            landed = moved;
        }
        if (wasLeashed) {
            ItemEntity lead = new ItemEntity(landed.level(), to.x, to.y + 0.5, to.z, new ItemStack(Items.LEAD));
            lead.setDefaultPickUpDelay();
            landed.level().addFreshEntity(lead);
        }
        return true;
    }

    /** The first safe standing spot at or below {@code from} in its column, or null. */
    private static @Nullable BlockPos groundBelow(ServerLevel level, BlockPos from) {
        int top = Math.min(from.getY(), ceilingLimit(level));
        for (int y = top; y > level.getMinY(); y--) {
            BlockPos pos = new BlockPos(from.getX(), y, from.getZ());
            if (isSafeStandingSpot(level, pos)) {
                return pos;
            }
        }
        return null;
    }

    /**
     * A safe standing spot at or near {@code spawn}: searched top-down (below any
     * ceiling) in the spawn column first, then in rings out to {@link #SPAWN_SEARCH_RADIUS}.
     */
    private static @Nullable BlockPos groundNear(ServerLevel level, BlockPos spawn) {
        for (int r = 0; r <= SPAWN_SEARCH_RADIUS; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
                        continue;
                    }
                    int x = spawn.getX() + dx;
                    int z = spawn.getZ() + dz;
                    int top = level.dimensionType().hasCeiling()
                            ? ceilingLimit(level)
                            : Math.min(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), ceilingLimit(level));
                    BlockPos found = groundBelow(level, new BlockPos(x, top, z));
                    if (found != null) {
                        return found;
                    }
                }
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

    /** Solid ground below, two non-colliding blocks for him, and no lava. */
    private static boolean isSafeStandingSpot(ServerLevel level, BlockPos feet) {
        BlockPos ground = feet.below();
        if (ground.getY() < level.getMinY()) {
            return false;
        }
        BlockState groundState = level.getBlockState(ground);
        if (groundState.getCollisionShape(level, ground).isEmpty()) {
            return false;
        }
        for (BlockPos pos : new BlockPos[] {feet, feet.above()}) {
            BlockState state = level.getBlockState(pos);
            if (!state.getCollisionShape(level, pos).isEmpty() || state.getFluidState().is(FluidTags.LAVA)) {
                return false;
            }
        }
        return !groundState.getFluidState().is(FluidTags.LAVA);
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
        ServerLevel level = owner.level();
        if (wolf == null) {
            return null;
        }
        wolf.snapTo(owner.getX(), owner.getY(), owner.getZ(), owner.getYRot(), 0.0F);
        wolf.setYHeadRot(owner.getYRot());
        wolf.setYBodyRot(owner.getYRot());
        makeScooter(wolf, owner);
        return level.addFreshEntity(wolf) ? wolf : null;
    }
}
