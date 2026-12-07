package com.grahamwilliams.gremlins.test.client;

import com.grahamwilliams.gremlins.scooter.Scooter;
import com.grahamwilliams.gremlins.scooter.ScooterState.Trick;
import com.grahamwilliams.gremlins.client.ScooterFurLayer;
import com.grahamwilliams.gremlins.client.ScooterHatLayer;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.WolfRenderer;
import net.minecraft.client.renderer.entity.state.WolfRenderState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.phys.Vec3;

/**
 * Client game test that renders Scooter in each pose, with his hat on and with it off,
 * and saves screenshots for a human to look at (it asserts nothing about pixels). Run
 * with {@code ./gradlew runClientGameTest}; it opens a game window. Not part of
 * {@code ./gradlew build}. Screenshots land in {@code build/scooter-screenshots/}.
 */
public class ScooterClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand("time set noon");
            world.getServer().runCommand("weather clear");
            world.getServer().runCommand("gamerule advance_time false");
            UUID id = world.getServer().computeOnServer(server -> {
                ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                ServerLevel level = player.level();
                // Scooter appears at the player's feet, facing west (side-on to the camera)...
                player.teleportTo(level, player.getX(), player.getY(), player.getZ(), Set.of(), 90.0F, 0.0F, true);
                PLINTH = player.position();
                Wolf wolf = Scooter.spawn(player);
                wolf.setNoAi(true);
                // Up on a one-block plinth, so a nearly level camera sees where he meets the ground.
                level.setBlockAndUpdate(wolf.blockPosition(), Blocks.STONE.defaultBlockState());
                wolf.snapTo(wolf.getX(), wolf.getY() + 1.0, wolf.getZ(), 90.0F, 0.0F);
                // A plain puppy behind the camera, to check the hair stays off other wolves.
                Wolf plain = EntityTypes.WOLF.create(level, EntitySpawnReason.MOB_SUMMONED);
                plain.snapTo(player.getX(), player.getY(), player.getZ() - 4.0, 0.0F, 0.0F);
                plain.setBaby(true);
                plain.setNoAi(true);
                level.addFreshEntity(plain);
                PLAIN_ID = plain.getUUID();
                // ...then the player steps 1.5 blocks north and looks south, nearly level, so ground contact shows.
                player.teleportTo(level, PLINTH.x, PLINTH.y, PLINTH.z - 1.5, Set.of(), 0.0F, 20.0F, true);
                return wolf.getUUID();
            });
            context.waitTicks(20);
            // Freeze ticking so each pose holds still: elapsed time is set by back-dating the start.
            world.getServer().runCommand("tick freeze");
            context.waitTicks(10);

            try {
                checkHairLayer(context, world, id);
                checkHatLayer(context, world, id);
                // The collar's and the treats' client-side use must not swing the hand on
                // their own: the server swings it, so a refused use shows no swing.
                context.runOnClient(minecraft -> {
                    for (Item item : List.of(Scooter.COLLAR, Scooter.TREATS)) {
                        var result = item.use(minecraft.level, minecraft.player, InteractionHand.MAIN_HAND);
                        check(result instanceof InteractionResult.Success success
                                        && success.swingSource() == InteractionResult.SwingSource.NONE,
                                "the client-side use of " + item + " swings the hand: " + result);
                    }
                });
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("cannot read the wolf renderer's layers", e);
            }

            pose(context, world, id, "1-sitting", Trick.NONE, 0, true);
            pose(context, world, id, "2-idle", Trick.NONE, 0, false);
            pose(context, world, id, "3-bang-bang-falling", Trick.BANG_BANG, 4, false);
            pose(context, world, id, "4-bang-bang-down", Trick.BANG_BANG, 30, false);
            pose(context, world, id, "5-roll-over-quarter", Trick.ROLL_OVER, 9, false);
            pose(context, world, id, "6-roll-over-half", Trick.ROLL_OVER, 12, false);
            pose(context, world, id, "7-lying", Trick.LIE_DOWN, 20, true);

            // The hat from the front, from behind and side-on, then the same views without
            // it. The advancement toast for taming him would sit right over the hat.
            context.runOnClient(minecraft -> minecraft.gui.toastManager().clear());
            for (boolean hat : List.of(true, false)) {
                String suffix = hat ? "-hat-on" : "-hat-off";
                wear(world, id, hat);
                camera(context, world, -1.5, 0.0, -90.0F); // he faces west: from the west, looking east
                pose(context, world, id, "8-front-sitting" + suffix, Trick.NONE, 0, true);
                pose(context, world, id, "9-front-idle" + suffix, Trick.NONE, 0, false);
                camera(context, world, 1.5, 0.0, 90.0F);
                pose(context, world, id, "10-back-idle" + suffix, Trick.NONE, 0, false);
                camera(context, world, 0.0, -1.5, 0.0F);
                pose(context, world, id, "11-side-idle" + suffix, Trick.NONE, 0, false);
                pose(context, world, id, "12-side-bang-bang-down" + suffix, Trick.BANG_BANG, 30, false);
            }
        }
    }

    /** Puts his hat on or takes it off, as the op command does. */
    private static void wear(TestSingleplayerContext world, UUID id, boolean hat) {
        world.getServer().runOnServer(server -> {
            Wolf wolf = (Wolf) server.overworld().getEntity(id);
            Scooter.setState(wolf, Scooter.state(wolf).withHat(hat));
        });
    }

    /**
     * Moves the camera (the player) to an offset from the plinth, looking along
     * {@code yRot} and slightly down. The camera goes round him, rather than him being
     * turned, because a wolf with no AI turns only its head when it is rotated.
     */
    private static void camera(ClientGameTestContext context, TestSingleplayerContext world,
                               double dx, double dz, float yRot) {
        world.getServer().runOnServer(server -> {
            ServerPlayer player = server.getPlayerList().getPlayers().get(0);
            player.teleportTo(player.level(), PLINTH.x + dx, PLINTH.y, PLINTH.z + dz, Set.of(), yRot, 20.0F, true);
        });
        context.waitTicks(5);
    }

    /** Where the player stood when he was summoned: the foot of his plinth. */
    private static Vec3 PLINTH;

    private static void pose(ClientGameTestContext context, TestSingleplayerContext world, UUID id,
                             String name, Trick trick, int ticksIn, boolean sitting) {
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            Wolf wolf = (Wolf) level.getEntity(id);
            wolf.setOrderedToSit(sitting);
            wolf.setInSittingPose(sitting);
            Scooter.setState(wolf, Scooter.state(wolf).withTrick(trick, level.getGameTime() - ticksIn));
        });
        context.waitTicks(5);
        context.takeScreenshot(TestScreenshotOptions.of("scooter-" + name).disableCounterPrefix().withDestinationDir(outputDir()));
    }

    private static UUID PLAIN_ID;

    /**
     * The hair layer is registered on the wolf renderer and draws for Scooter's puppy
     * body only: not for a plain puppy, and not while he is invisible.
     */
    private static void checkHairLayer(ClientGameTestContext context, TestSingleplayerContext world, UUID id)
            throws ReflectiveOperationException {
        context.runOnClient(minecraft -> {
            Wolf scooter = clientWolf(minecraft, id);
            Wolf plain = clientWolf(minecraft, PLAIN_ID);
            var renderer = minecraft.getEntityRenderDispatcher().getRenderer(scooter);
            check(renderer instanceof WolfRenderer, "Scooter is not drawn by the wolf renderer: " + renderer);
            Field layersField = LivingEntityRenderer.class.getDeclaredField("layers");
            layersField.setAccessible(true);
            List<?> layers = (List<?>) layersField.get(renderer);
            check(layers.stream().anyMatch(ScooterFurLayer.class::isInstance), "no hair layer on the wolf renderer: " + layers);
            WolfRenderState scooterState = (WolfRenderState) minecraft.getEntityRenderDispatcher().extractEntity(scooter, 0.0F);
            check(scooterState.isBaby, "Scooter is not drawn as a puppy");
            check(ScooterFurLayer.shouldDraw(scooterState), "the hair layer skips Scooter");
            WolfRenderState plainState = (WolfRenderState) minecraft.getEntityRenderDispatcher().extractEntity(plain, 0.0F);
            check(plainState.isBaby, "control: the plain puppy is not a baby");
            check(!ScooterFurLayer.shouldDraw(plainState), "the hair layer draws on a plain puppy");
        });
        world.getServer().runCommand("effect give @e[type=wolf,name=Scooter] invisibility 600 0 true");
        context.waitTicks(5);
        context.runOnClient(minecraft -> {
            WolfRenderState state = (WolfRenderState) minecraft.getEntityRenderDispatcher().extractEntity(clientWolf(minecraft, id), 0.0F);
            check(state.isInvisible, "control: the invisibility effect did not reach the client");
            check(!ScooterFurLayer.shouldDraw(state), "the hair layer draws while Scooter is invisible");
        });
        world.getServer().runCommand("effect clear @e[type=wolf,name=Scooter]");
        context.waitTicks(5);
    }

    /**
     * The hat layer is registered on the wolf renderer and draws on the hair layer's
     * terms (Scooter's puppy body, not a plain puppy, not while invisible), and only
     * while his synced state says he wears the hat.
     */
    private static void checkHatLayer(ClientGameTestContext context, TestSingleplayerContext world, UUID id)
            throws ReflectiveOperationException {
        context.runOnClient(minecraft -> {
            Wolf scooter = clientWolf(minecraft, id);
            var renderer = minecraft.getEntityRenderDispatcher().getRenderer(scooter);
            Field layersField = LivingEntityRenderer.class.getDeclaredField("layers");
            layersField.setAccessible(true);
            List<?> layers = (List<?>) layersField.get(renderer);
            check(layers.stream().anyMatch(ScooterHatLayer.class::isInstance), "no hat layer on the wolf renderer: " + layers);
            check(Scooter.state(scooter).hat(), "a newly summoned Scooter has no hat on the client");
            check(ScooterHatLayer.shouldDraw(renderState(minecraft, scooter)), "the hat layer skips Scooter with his hat on");
            check(!ScooterHatLayer.shouldDraw(renderState(minecraft, clientWolf(minecraft, PLAIN_ID))),
                    "the hat layer draws on a plain puppy");
        });
        world.getServer().runCommand("effect give @e[type=wolf,name=Scooter] invisibility 600 0 true");
        context.waitTicks(5);
        context.runOnClient(minecraft -> {
            WolfRenderState state = renderState(minecraft, clientWolf(minecraft, id));
            check(state.isInvisible, "control: the invisibility effect did not reach the client");
            check(!ScooterHatLayer.shouldDraw(state), "the hat layer draws while Scooter is invisible");
        });
        world.getServer().runCommand("effect clear @e[type=wolf,name=Scooter]");
        wear(world, id, false);
        context.waitTicks(5);
        context.runOnClient(minecraft -> {
            Wolf scooter = clientWolf(minecraft, id);
            check(!Scooter.state(scooter).hat(), "taking the hat off did not reach the client");
            WolfRenderState state = renderState(minecraft, scooter);
            check(!state.isInvisible, "control: he is still invisible");
            check(!ScooterHatLayer.shouldDraw(state), "the hat layer draws with his hat off");
            check(ScooterFurLayer.shouldDraw(state), "the hair layer went with the hat");
        });
        wear(world, id, true);
        context.waitTicks(5);
        context.runOnClient(minecraft -> check(ScooterHatLayer.shouldDraw(renderState(minecraft, clientWolf(minecraft, id))),
                "putting the hat back on did not reach the client"));
    }

    private static WolfRenderState renderState(Minecraft minecraft, Wolf wolf) {
        return (WolfRenderState) minecraft.getEntityRenderDispatcher().extractEntity(wolf, 0.0F);
    }

    private static Wolf clientWolf(Minecraft minecraft, UUID id) {
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity.getUUID().equals(id)) {
                return (Wolf) entity;
            }
        }
        throw new AssertionError("wolf " + id + " is not in the client level");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static Path outputDir() {
        return Path.of(System.getProperty("gremlins.screenshotDir", "scooter-screenshots"));
    }
}
