package com.grahamwilliams.gremlins.test.client;

import com.grahamwilliams.gremlins.scooter.Scooter;
import com.grahamwilliams.gremlins.scooter.ScooterState.Trick;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.animal.wolf.Wolf;

/**
 * End to end: real chat typed on the client reaches the server's chat path, changes
 * Scooter's trick state, and the change syncs back to the client. The server game
 * tests call {@code ScooterTricks.onChat} directly, so they cannot catch a break
 * anywhere along this path. Run with {@code ./gradlew runClientGameTest}.
 */
public class ScooterChatClientGameTest implements FabricClientGameTest {
    private static final int TIMEOUT = 100;

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand("time set noon");
            world.getServer().runCommand("gamerule advance_time false");
            UUID id = world.getServer().computeOnServer(server -> {
                ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                Wolf wolf = Scooter.spawn(player);
                // He stands two blocks in front of the player, who looks at him.
                player.teleportTo(player.level(), player.getX(), player.getY(), player.getZ() - 2.0,
                        Set.of(), 0.0F, 30.0F, true);
                return wolf.getUUID();
            });
            context.waitTicks(20);

            // Summoned sitting: "up" stands him, "sit" sits him again.
            chat(context, "up");
            awaitServer(context, world, id, wolf -> !wolf.isOrderedToSit(), "'up' did not stand him up");
            chat(context, "sit");
            awaitServer(context, world, id, Wolf::isOrderedToSit, "'sit' did not sit him");
            chat(context, "roll over");
            awaitServer(context, world, id, wolf -> Scooter.state(wolf).trick() == Trick.ROLL_OVER,
                    "'roll over' did not start a roll");
            awaitClient(context, id, Trick.ROLL_OVER, "the roll did not reach the client");
            context.waitTicks(30);
            chat(context, "lie down");
            awaitServer(context, world, id, wolf -> Scooter.state(wolf).trick() == Trick.LIE_DOWN,
                    "'lie down' did not lay him down");
            awaitClient(context, id, Trick.LIE_DOWN, "lying down did not reach the client");
            lookAt(world, id); // he may have wandered since he was summoned
            chat(context, "bang bang");
            awaitServer(context, world, id, wolf -> Scooter.state(wolf).trick() == Trick.BANG_BANG,
                    "'bang bang' (looking at him) did not flop him");
            awaitClient(context, id, Trick.BANG_BANG, "the flop did not reach the client");
            context.waitTicks(80);

            // With a rabbit in view he is off chasing; every trick must still work.
            world.getServer().runOnServer(server -> {
                ServerLevel level = server.overworld();
                Wolf wolf = (Wolf) level.getEntity(id);
                Rabbit rabbit = EntityTypes.RABBIT.create(level, EntitySpawnReason.MOB_SUMMONED);
                rabbit.snapTo(wolf.getX() + 4.0, wolf.getY(), wolf.getZ(), 0.0F, 0.0F);
                rabbit.setNoAi(true);
                level.addFreshEntity(rabbit);
            });
            context.waitTicks(60);
            chat(context, "sit");
            awaitServer(context, world, id, Wolf::isOrderedToSit, "'sit' did not sit him near a rabbit");
            context.waitTicks(20);
            awaitServer(context, world, id, Wolf::isOrderedToSit, "he got up again to chase the rabbit");
            chat(context, "up");
            awaitServer(context, world, id, wolf -> !wolf.isOrderedToSit(), "'up' did not stand him up near a rabbit");
            context.waitTicks(40);
            chat(context, "lie down");
            awaitServer(context, world, id, wolf -> Scooter.state(wolf).trick() == Trick.LIE_DOWN,
                    "'lie down' did not lay him down near a rabbit");
            context.waitTicks(20);
            awaitServer(context, world, id, wolf -> Scooter.state(wolf).trick() == Trick.LIE_DOWN,
                    "he got up from lying down to chase the rabbit");
            chat(context, "up");
            context.waitTicks(40);
            chat(context, "roll over");
            awaitServer(context, world, id, wolf -> Scooter.state(wolf).trick() == Trick.ROLL_OVER,
                    "'roll over' did not start a roll near a rabbit");
            context.waitTicks(40);
            chat(context, "sit"); // hold him still so the speaker can look at him
            awaitServer(context, world, id, Wolf::isOrderedToSit, "'sit' did not sit him near a rabbit");
            lookAt(world, id);
            chat(context, "bang bang");
            awaitServer(context, world, id, wolf -> Scooter.state(wolf).trick() == Trick.BANG_BANG,
                    "'bang bang' did not flop him near a rabbit");
            awaitClient(context, id, Trick.BANG_BANG, "the flop near a rabbit did not reach the client");
        }

        // A second world in the same game session: he must obey straight away. (Regression:
        // the speaker cooldown once outlived the integrated server, so a new world's low
        // tick count read as "too soon" for as long as the last world had run.)
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            UUID id = world.getServer().computeOnServer(server -> {
                ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                Wolf wolf = Scooter.spawn(player);
                player.teleportTo(player.level(), player.getX(), player.getY(), player.getZ() - 2.0,
                        Set.of(), 0.0F, 30.0F, true);
                return wolf.getUUID();
            });
            context.waitTicks(20);
            context.runOnClient(minecraft -> minecraft.player.connection.sendChat("up"));
            awaitServer(context, world, id, wolf -> !wolf.isOrderedToSit(), "'up' in a second world did not stand him up");
        }
    }

    /** Turns the server-side player to look straight at him (as a real player would). */
    private static void lookAt(TestSingleplayerContext world, UUID id) {
        world.getServer().runOnServer(server -> {
            ServerPlayer player = server.getPlayerList().getPlayers().get(0);
            Wolf wolf = (Wolf) server.overworld().getEntity(id);
            var d = wolf.getBoundingBox().getCenter().subtract(player.getEyePosition());
            float yRot = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90.0);
            float xRot = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
            player.teleportTo(player.level(), player.getX(), player.getY(), player.getZ(), Set.of(), yRot, xRot, true);
        });
    }

    /** Types a chat message as the client player, after the 2 s per-speaker cooldown. */
    private static void chat(ClientGameTestContext context, String message) {
        context.waitTicks(41);
        context.runOnClient(minecraft -> minecraft.player.connection.sendChat(message));
    }

    private static void awaitServer(ClientGameTestContext context, TestSingleplayerContext world, UUID id,
                                    Predicate<Wolf> condition, String failure) {
        try {
            world.getServer().waitFor(server -> {
                Entity entity = server.overworld().getEntity(id);
                return entity instanceof Wolf wolf && condition.test(wolf);
            }, TIMEOUT);
        } catch (AssertionError | RuntimeException e) {
            String state = world.getServer().computeOnServer(server -> {
                Wolf wolf = (Wolf) server.overworld().getEntity(id);
                return wolf == null ? "gone" : "sit=" + wolf.isOrderedToSit() + " state=" + Scooter.state(wolf);
            });
            throw new AssertionError(failure + " (" + state + ")", e);
        }
    }

    private static void awaitClient(ClientGameTestContext context, UUID id, Trick trick, String failure) {
        try {
            context.waitFor(minecraft -> clientTrick(minecraft, id) == trick, TIMEOUT);
        } catch (AssertionError | RuntimeException e) {
            throw new AssertionError(failure + " (client sees " + context.computeOnClient(m -> clientTrick(m, id)) + ")", e);
        }
    }

    private static Trick clientTrick(Minecraft minecraft, UUID id) {
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity.getUUID().equals(id) && entity instanceof Wolf wolf) {
                return Scooter.isScooter(wolf) ? Scooter.state(wolf).trick() : null;
            }
        }
        return null;
    }
}
