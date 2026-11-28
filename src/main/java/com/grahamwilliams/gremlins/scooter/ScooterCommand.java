package com.grahamwilliams.gremlins.scooter;

import com.grahamwilliams.gremlins.Gremlins;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Operator subcommands under {@code /gremlins}:
 *
 * <ul>
 *   <li>{@code /gremlins scooter collar [player]}: gives one Scooter's Collar, refused if
 *       the world already has a Scooter.</li>
 *   <li>{@code /gremlins scooter reset}: forgets the recorded Scooter (recovery after a
 *       {@code /kill}); does not remove any entity.</li>
 * </ul>
 *
 * <p>The {@code scooter} node carries the permission check, so bare {@code /gremlins}
 * stays open to everyone. Brigadier merges this {@code gremlins} literal into the one
 * {@code GremlinsCommand} registers.
 */
public final class ScooterCommand {
    private ScooterCommand() {
    }

    public static final String GIVE_REFUSED =
            Scooter.NAME + " is already here; /gremlins scooter reset forgets him";
    public static final String RESET_DONE = "Forgot the recorded " + Scooter.NAME;

    public static void init() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal(Gremlins.MOD_ID)
                        .then(Commands.literal("scooter")
                                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                .then(Commands.literal("collar")
                                        .executes(context -> giveCollar(
                                                context.getSource(), context.getSource().getPlayerOrException()))
                                        .then(Commands.argument("player", EntityArgument.player())
                                                .executes(context -> giveCollar(
                                                        context.getSource(),
                                                        EntityArgument.getPlayer(context, "player")))))
                                .then(Commands.literal("reset")
                                        .executes(context -> reset(context.getSource()))))));
    }

    private static int giveCollar(CommandSourceStack source, ServerPlayer target) throws CommandSyntaxException {
        if (ScooterRecord.get(source.getServer()).exists()) {
            source.sendFailure(Component.literal(GIVE_REFUSED));
            return 0;
        }
        ItemStack collar = new ItemStack(Scooter.COLLAR);
        if (!target.getInventory().add(collar)) {
            // Full inventory: drop it at their feet, reserved for them (as /give does).
            ItemEntity drop = target.createItemStackToDrop(collar, false, false);
            if (drop != null) {
                drop.setNoPickUpDelay();
                drop.setTarget(target.getUUID());
                drop.level().addFreshEntity(drop);
            }
        }
        source.sendSuccess(() -> Component.literal(
                "Gave " + Scooter.NAME + "'s Collar to " + target.getName().getString()), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int reset(CommandSourceStack source) {
        ScooterRecord.get(source.getServer()).clear();
        source.sendSuccess(() -> Component.literal(RESET_DONE), true);
        return Command.SINGLE_SUCCESS;
    }
}
