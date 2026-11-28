package com.grahamwilliams.gremlins.test.client;

import com.grahamwilliams.gremlins.scooter.Scooter;
import com.grahamwilliams.gremlins.scooter.ScooterState;
import com.grahamwilliams.gremlins.scooter.ScooterState.Trick;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.wolf.Wolf;

/**
 * Client game test that renders Scooter in each pose and saves screenshots for a human
 * to look at (it asserts nothing about pixels). Run with {@code ./gradlew
 * runClientGameTest}; it opens a game window. Not part of {@code ./gradlew build}.
 * Screenshots land in {@code build/scooter-screenshots/}.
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
                Wolf wolf = Scooter.spawn(player);
                wolf.setNoAi(true);
                // ...then the player steps 2.5 blocks north and looks south, down at him.
                player.teleportTo(level, player.getX(), player.getY(), player.getZ() - 2.5, Set.of(), 0.0F, 25.0F, true);
                return wolf.getUUID();
            });
            context.waitTicks(20);
            // Freeze ticking so each pose holds still: elapsed time is set by back-dating the start.
            world.getServer().runCommand("tick freeze");
            context.waitTicks(10);

            pose(context, world, id, "1-sitting", Trick.NONE, 0, true);
            pose(context, world, id, "2-idle", Trick.NONE, 0, false);
            pose(context, world, id, "3-bang-bang-falling", Trick.BANG_BANG, 4, false);
            pose(context, world, id, "4-bang-bang-down", Trick.BANG_BANG, 30, false);
            pose(context, world, id, "5-roll-over-quarter", Trick.ROLL_OVER, 9, false);
            pose(context, world, id, "6-roll-over-half", Trick.ROLL_OVER, 12, false);
            pose(context, world, id, "7-lying", Trick.LIE_DOWN, 20, true);
        }
    }

    private static void pose(ClientGameTestContext context, TestSingleplayerContext world, UUID id,
                             String name, Trick trick, int ticksIn, boolean sitting) {
        world.getServer().runOnServer(server -> {
            ServerLevel level = server.overworld();
            Wolf wolf = (Wolf) level.getEntity(id);
            wolf.setOrderedToSit(sitting);
            wolf.setInSittingPose(sitting);
            Scooter.setState(wolf, new ScooterState(trick, level.getGameTime() - ticksIn));
        });
        context.waitTicks(5);
        context.takeScreenshot(TestScreenshotOptions.of("scooter-" + name).disableCounterPrefix().withDestinationDir(outputDir()));
    }

    private static Path outputDir() {
        return Path.of(System.getProperty("gremlins.screenshotDir", "scooter-screenshots"));
    }
}
