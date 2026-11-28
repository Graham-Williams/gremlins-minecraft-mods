package com.grahamwilliams.gremlins.scooter;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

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
            // Client: the server decides; just show the use.
            return InteractionResult.SUCCESS;
        }
        ScooterRecord record = ScooterRecord.get(serverPlayer.level().getServer());
        if (record.exists()) {
            serverPlayer.sendOverlayMessage(Component.literal(ALREADY_HERE));
            return InteractionResult.FAIL;
        }
        Wolf scooter = Scooter.spawn(serverPlayer);
        if (scooter == null) {
            return InteractionResult.FAIL;
        }
        record.set(scooter.getUUID());
        ItemStack stack = player.getItemInHand(hand);
        stack.consume(1, player);
        return InteractionResult.SUCCESS_SERVER;
    }
}
