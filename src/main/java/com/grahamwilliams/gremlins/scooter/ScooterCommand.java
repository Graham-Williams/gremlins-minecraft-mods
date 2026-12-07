package com.grahamwilliams.gremlins.scooter;

import com.grahamwilliams.gremlins.Gremlins;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Collection;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Operator subcommands under {@code /gremlins}, named neutrally so an op's tab
 * completion does not give the dog away:
 *
 * <ul>
 *   <li>{@code /gremlins gift [player]}: gives one bag of Dog Treats. Never refused:
 *       any number of bags may exist, and anyone may hold one.</li>
 *   <li>{@code /gremlins gift friend <player>} and {@code unfriend <player>}: adds a
 *       player to, or takes them off, the list of friends he listens to besides his
 *       owner. One player, by name or selector; they need not be online (the name is
 *       resolved as {@code /op} and {@code /whitelist} resolve one).</li>
 *   <li>{@code /gremlins gift hat on} and {@code hat off}: puts his Santa hat on or
 *       takes it off; he must be loaded.</li>
 *   <li>{@code /gremlins gift reset}: starts over. Forgets the recorded Scooter and
 *       his friends and removes him from the world (at once if he is loaded, otherwise
 *       when he next loads), so the next first shake of a bag summons a new one.</li>
 * </ul>
 *
 * <p>The {@code gift} node carries the permission check, so bare {@code /gremlins}
 * stays open to everyone. Feedback is never broadcast to other operators, and only the
 * reset's names him. Brigadier merges this {@code gremlins} literal into the one
 * {@code GremlinsCommand} registers.
 */
public final class ScooterCommand {
    private ScooterCommand() {
    }

    /** Give feedback, before the player's name. It names the item, never him. */
    public static final String GAVE = "Gave Dog Treats to ";
    public static final String RESET_DONE = "Forgot the recorded " + Scooter.NAME;
    /** Friend feedback, before the player's name. */
    public static final String FRIEND_ADDED = "Added a friend: ";
    public static final String FRIEND_ALREADY = "Already a friend: ";
    public static final String FRIEND_REMOVED = "Removed a friend: ";
    public static final String FRIEND_NOT = "Not a friend: ";
    /** Failure: a selector that matched more than one player. */
    public static final String ONE_PLAYER = "Name one player";
    public static final String HAT_ON = "Hat on";
    public static final String HAT_OFF = "Hat off";
    /** Failure: there is no recorded Scooter to befriend. */
    public static final String NO_RECORD = "No pet is recorded";
    /** Failure: the recorded Scooter is not loaded, so his hat cannot be changed. */
    public static final String NOT_LOADED = "The recorded pet is not loaded";

    public static void init() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal(Gremlins.MOD_ID)
                        .then(Commands.literal("gift")
                                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                .executes(context -> giveTreats(
                                        context.getSource(), context.getSource().getPlayerOrException()))
                                .then(Commands.literal("reset")
                                        .executes(context -> reset(context.getSource())))
                                .then(Commands.literal("friend")
                                        .then(Commands.argument("player", GameProfileArgument.gameProfile())
                                                .executes(context -> friend(context.getSource(),
                                                        GameProfileArgument.getGameProfiles(context, "player"), true))))
                                .then(Commands.literal("unfriend")
                                        .then(Commands.argument("player", GameProfileArgument.gameProfile())
                                                .executes(context -> friend(context.getSource(),
                                                        GameProfileArgument.getGameProfiles(context, "player"), false))))
                                .then(Commands.literal("hat")
                                        .then(Commands.literal("on")
                                                .executes(context -> hat(context.getSource(), true)))
                                        .then(Commands.literal("off")
                                                .executes(context -> hat(context.getSource(), false))))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(context -> giveTreats(
                                                context.getSource(),
                                                EntityArgument.getPlayer(context, "player")))))));
    }

    private static int giveTreats(CommandSourceStack source, ServerPlayer target) throws CommandSyntaxException {
        ItemStack treats = new ItemStack(Scooter.TREATS);
        if (!target.getInventory().add(treats)) {
            // Full inventory: drop it at their feet, reserved for them (as /give does).
            ItemEntity drop = target.createItemStackToDrop(treats, false, false);
            if (drop != null) {
                drop.setNoPickUpDelay();
                drop.setTarget(target.getUUID());
                drop.level().addFreshEntity(drop);
            }
        }
        source.sendSuccess(() -> Component.literal(GAVE + target.getName().getString()), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int reset(CommandSourceStack source) {
        Scooter.startOver(source.getServer(), ScooterRecord.get(source.getServer()));
        source.sendSuccess(() -> Component.literal(RESET_DONE), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int friend(CommandSourceStack source, Collection<NameAndId> players, boolean add) {
        ScooterRecord record = ScooterRecord.get(source.getServer());
        if (!record.exists()) {
            source.sendFailure(Component.literal(NO_RECORD));
            return 0;
        }
        if (players.size() != 1) {
            source.sendFailure(Component.literal(ONE_PLAYER));
            return 0;
        }
        NameAndId player = players.iterator().next();
        boolean changed = add ? record.addFriend(player.id()) : record.removeFriend(player.id());
        String feedback = add ? (changed ? FRIEND_ADDED : FRIEND_ALREADY) : (changed ? FRIEND_REMOVED : FRIEND_NOT);
        source.sendSuccess(() -> Component.literal(feedback + player.name()), false);
        return changed ? Command.SINGLE_SUCCESS : 0;
    }

    private static int hat(CommandSourceStack source, boolean on) {
        ScooterRecord record = ScooterRecord.get(source.getServer());
        Wolf scooter = ScooterCall.find(source.getServer(), record);
        if (scooter == null) {
            source.sendFailure(Component.literal(record.exists() ? NOT_LOADED : NO_RECORD));
            return 0;
        }
        Scooter.setState(scooter, Scooter.state(scooter).withHat(on));
        source.sendSuccess(() -> Component.literal(on ? HAT_ON : HAT_OFF), false);
        return Command.SINGLE_SUCCESS;
    }
}
