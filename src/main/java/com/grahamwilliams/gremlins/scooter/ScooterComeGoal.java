package com.grahamwilliams.gremlins.scooter;

import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.Path;
import org.jspecify.annotations.Nullable;

/**
 * Scooter runs to the player who called him ({@link ScooterCall}), at a sprint. It only
 * moves him: when the run starts, when it is over and what he does then are decided by
 * {@link ScooterCall#tick}, which clears the {@link Scooter#COMING} marker this goal
 * follows.
 *
 * <p>It outranks sitting, following and the rabbit chase, and yields only to
 * {@link ScooterTrickGoal}, so a flop or roll pauses the run. Like that goal it leaves
 * the jump flag free for vanilla's float goal. Added to every wolf by the wolf mixin;
 * inert unless the wolf is Scooter.
 */
public class ScooterComeGoal extends Goal {
    /** As fast as he chases. */
    public static final double SPEED = ScooterChaseGoal.SPEED;
    /** Longest path (blocks) he plans at once; a longer run is walked in stages. */
    public static final int PATH_LENGTH = 48;
    /** Ticks between new paths to a caller who may be moving. */
    public static final int REPATH_TICKS = 5;
    /** How much harder than a wolf usually does he searches for a path (round walls, through gateways). */
    public static final float PATH_EFFORT = 4.0F;

    private final Wolf wolf;
    private @Nullable Player caller;

    public ScooterComeGoal(Wolf wolf) {
        this.wolf = wolf;
        // Not JUMP: FloatGoal needs it to keep him afloat in water.
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        caller = Scooter.isScooter(wolf) ? ScooterCall.target(wolf) : null;
        return caller != null;
    }

    @Override
    public void start() {
        wolf.getNavigation().setMaxVisitedNodesMultiplier(PATH_EFFORT);
        runToCaller();
    }

    @Override
    public void tick() {
        wolf.getLookControl().setLookAt(caller, 30.0F, 30.0F);
        if (wolf.tickCount % REPATH_TICKS == 0 || wolf.getNavigation().isDone()) {
            runToCaller();
        }
    }

    private void runToCaller() {
        // No path while he is in the air (mid-hop): keep the one he has.
        Path path = wolf.getNavigation().createPath(caller.blockPosition(), 1, PATH_LENGTH);
        if (path != null) {
            wolf.getNavigation().moveTo(path, SPEED);
        }
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void stop() {
        caller = null;
        wolf.getNavigation().resetMaxVisitedNodesMultiplier();
        wolf.getNavigation().stop();
    }
}
