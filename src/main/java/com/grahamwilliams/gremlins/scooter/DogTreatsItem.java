package com.grahamwilliams.gremlins.scooter;

import java.util.function.Supplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * A bag of Dog Treats. Shaking it (using it in the air or on a block: the client falls
 * back to a plain use when the block ignores the click) rattles, and then:
 *
 * <ul>
 *   <li>if the world has no Scooter yet, summons him some way off, tamed to the shaker,
 *       whoever they are; he runs over, barking, and sits;</li>
 *   <li>if he does not listen to the shaker (they are neither his owner nor a friend),
 *       nothing more: the bag only rattles;</li>
 *   <li>if he is within {@link ScooterCall#NEAR_RANGE} blocks or within the shaker's reach
 *       for a click, gives him a treat;</li>
 *   <li>otherwise calls him to the shaker, from any distance and any dimension.</li>
 * </ul>
 *
 * The bag is never used up, and nothing about it or its name mentions him. No other
 * wolf reacts to it in any way.
 */
public class DogTreatsItem extends Item {
    /** Ticks before the same player can shake a bag again. */
    public static final int COOLDOWN_TICKS = 40;
    /** The rattle: vanilla's bundle being emptied, twice, the second a little higher. */
    public static final SoundEvent RATTLE = SoundEvents.BUNDLE_DROP_CONTENTS;
    public static final float RATTLE_VOLUME = 0.9F;
    public static final float RATTLE_PITCH = 1.0F;
    public static final float SECOND_RATTLE_PITCH = 1.2F;
    /** Ticks between the two rattles. */
    public static final int SECOND_RATTLE_TICKS = 4;

    public DogTreatsItem(Item.Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player.isSpectator() || !player.isAlive()) {
            return InteractionResult.PASS;
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            // Client: the server decides, and its SUCCESS_SERVER swings the arm.
            return InteractionResult.CONSUME;
        }
        ServerLevel serverLevel = serverPlayer.level();
        shake(serverPlayer, player.getItemInHand(hand), ScooterRecord.get(serverLevel.getServer()),
                () -> EntityTypes.WOLF.create(serverLevel, EntitySpawnReason.MOB_SUMMONED));
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * The bag's server-side effect, against {@code record}. {@code newWolf} supplies the
     * wolf that becomes Scooter, and is asked only when the record is empty.
     */
    public static void shake(ServerPlayer player, ItemStack bag, ScooterRecord record,
                             Supplier<@Nullable Wolf> newWolf) {
        MinecraftServer server = player.level().getServer();
        player.getCooldowns().addCooldown(bag, COOLDOWN_TICKS);
        rattle(player, RATTLE_PITCH);
        player.setAttached(Scooter.RATTLE_AT, server.getTickCount() + SECOND_RATTLE_TICKS);
        if (!record.exists()) {
            ScooterCall.summon(player, record, newWolf.get());
            return;
        }
        Wolf scooter = ScooterCall.find(server, record);
        if (!ScooterCall.listensTo(player, scooter, record)) {
            return;
        }
        // Close by, or within the reach of a click (a creative player's is longer, and it is
        // measured from the eyes): a bag held out to him must never call him instead.
        if (scooter != null && scooter.level() == player.level()
                && (scooter.distanceTo(player) <= ScooterCall.NEAR_RANGE
                        || player.isWithinEntityInteractionRange(scooter, 0.0))) {
            ScooterCall.treat(scooter);
        } else {
            ScooterCall.call(player, record);
        }
    }

    /** Plays the second rattle a few ticks after a shake, while the bag is still carried. */
    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, @Nullable EquipmentSlot slot) {
        Integer at = owner.getAttached(Scooter.RATTLE_AT);
        if (at != null && owner instanceof ServerPlayer player) {
            int now = level.getServer().getTickCount();
            if (now >= at) {
                player.removeAttached(Scooter.RATTLE_AT);
                // Only if it is due now: a bag put away mid-shake must not rattle when it comes back out.
                if (now - at <= 1) {
                    rattle(player, SECOND_RATTLE_PITCH);
                }
            }
        }
    }

    /** Heard by everyone near the shaker, the shaker included. */
    private static void rattle(ServerPlayer player, float pitch) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), RATTLE,
                SoundSource.PLAYERS, RATTLE_VOLUME, pitch);
    }
}
