package com.grahamwilliams.gremlins.scooter;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Scooter's Collar. Using it (in the air or on a block: the client falls back to a plain
 * use when the block ignores the click) summons Scooter at the user and consumes the
 * collar, unless the world already has him, in which case it only says so.
 */
public class ScootersCollarItem extends Item {
    /** Action-bar text when the world already has a Scooter. */
    public static final String ALREADY_HERE = Scooter.NAME + " is already here";

    public ScootersCollarItem(Item.Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            // Client: the server decides. CONSUME does not swing the hand; on success the
            // server's SUCCESS_SERVER swings it, so a refused collar shows no swing.
            return InteractionResult.CONSUME;
        }
        return summon(serverPlayer, player.getItemInHand(hand),
                EntityTypes.WOLF.create(serverPlayer.level(), EntitySpawnReason.MOB_SUMMONED));
    }

    /**
     * The collar's server-side effect, with the wolf to become Scooter passed in. The
     * record is set and the collar consumed only once the level has accepted him.
     */
    public static InteractionResult summon(ServerPlayer player, ItemStack collar, @Nullable Wolf candidate) {
        ScooterRecord record = ScooterRecord.get(player.level().getServer());
        if (record.exists()) {
            player.sendOverlayMessage(Component.literal(ALREADY_HERE));
            return InteractionResult.FAIL;
        }
        Wolf scooter = Scooter.spawn(player, candidate);
        if (scooter == null) {
            return InteractionResult.FAIL;
        }
        record.set(scooter.getUUID());
        collar.consume(1, player);
        return InteractionResult.SUCCESS_SERVER;
    }
}
