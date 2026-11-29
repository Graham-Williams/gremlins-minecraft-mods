package com.grahamwilliams.gremlins.scooter;

import com.grahamwilliams.gremlins.Gremlins;
import com.grahamwilliams.gremlins.mixin.AgeableMobAccessor;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.animal.wolf.WolfSoundVariant;
import net.minecraft.world.entity.animal.wolf.WolfSoundVariants;
import net.minecraft.world.entity.animal.wolf.WolfVariant;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import org.jspecify.annotations.Nullable;

/**
 * Scooter module: one unique, named companion dog.
 *
 * <p>Scooter is a vanilla {@link Wolf} in the age-locked puppy (baby wolf) body,
 * invulnerable and unable to breed, wearing the
 * {@code gremlins:scooter} wolf variant. The {@link #STATE} attachment marks him; every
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
            ResourceKey.create(Registries.WOLF_VARIANT, Gremlins.id("scooter"));

    /** The small-dog vanilla sound set. */
    public static final ResourceKey<WolfSoundVariant> SOUND_VARIANT = WolfSoundVariants.CUTE;

    /** Animals he chases (cats only while untamed; checked at runtime). */
    public static final TagKey<EntityType<?>> CHASES =
            TagKey.create(Registries.ENTITY_TYPE, Gremlins.id("scooter_chases"));

    /** {@code gremlins:entity.scooter.bark}: his own barks. */
    public static final SoundEvent BARK = registerSound("entity.scooter.bark");

    /** {@code gremlins:entity.scooter.growl}: played once as a chase starts. */
    public static final SoundEvent GROWL = registerSound("entity.scooter.growl");

    private static SoundEvent registerSound(String path) {
        return Registry.register(BuiltInRegistries.SOUND_EVENT, Gremlins.id(path),
                SoundEvent.createVariableRangeEvent(Gremlins.id(path)));
    }

    /** Marks the wolf that is Scooter and carries his trick state; saved and synced to clients. */
    public static final AttachmentType<ScooterState> STATE = AttachmentRegistry.<ScooterState>builder()
            .persistent(ScooterState.CODEC)
            .syncWith(ScooterState.STREAM_CODEC, AttachmentSyncPredicate.all())
            .buildAndRegister(Gremlins.id("scooter"));

    /**
     * On a player: server tick count of their last chat command he obeyed (the 2 s
     * per-speaker cooldown). Not saved, not synced, and gone with the player entity, so
     * it can never outlive the server it was counted on. (A JVM-wide map once did: in
     * singleplayer, opening another world restarts the tick count, and every command
     * read as "too soon" for as long as the previous world had run.)
     */
    public static final AttachmentType<Integer> LAST_COMMAND_TICK =
            AttachmentRegistry.create(Gremlins.id("scooter_last_command"));

    /** {@code gremlins:scooters_collar}: summons him. */
    public static final Item COLLAR = registerCollar();

    private static Item registerCollar() {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Gremlins.id("scooters_collar"));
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
        // Debug only: nothing at INFO or above may name this module (see CLAUDE.md).
        Gremlins.LOGGER.debug("[Gremlins] companion module initialized");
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
