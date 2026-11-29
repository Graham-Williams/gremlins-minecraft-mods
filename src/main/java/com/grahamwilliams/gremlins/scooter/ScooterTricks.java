package com.grahamwilliams.gremlins.scooter;

import com.grahamwilliams.gremlins.scooter.ScooterState.Trick;
import java.util.List;
import java.util.Locale;
import java.util.function.BiPredicate;
import java.util.regex.Pattern;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Chat tricks. Any player's chat message is matched, case-insensitively and anywhere in
 * the message, against the phrases below; the first phrase that matches (and whose extra
 * condition holds) wins. Server-authoritative: the trick lands in {@link Scooter#STATE},
 * which clients only render.
 */
public final class ScooterTricks {
    private ScooterTricks() {
    }

    /** The speaker must be this close (blocks) and in the same level. */
    public static final double RANGE = 16.0;

    /** After a speaker's command is acted on, their next one is ignored for this long. */
    public static final int SPEAKER_COOLDOWN_TICKS = 40;


    /** "bang bang" needs the speaker looking within this many degrees of him. */
    public static final double LOOK_CONE_DEGREES = 15.0;

    /** What a matched phrase does. */
    public enum Command {
        BANG_BANG, ROLL_OVER, LIE_DOWN, SPEAK
    }

    private record Phrase(Pattern pattern, Command command, BiPredicate<ServerPlayer, Wolf> condition) {
    }

    // Word boundaries keep "speak" out of "unspeakable". Sitting and standing are not
    // chat commands: only the owner's right-click (vanilla) sits or stands him.
    private static final List<Phrase> PHRASES = List.of(
            phrase("\\bbang[\\s,!.]*bang\\b", Command.BANG_BANG, ScooterTricks::isLookingAt),
            phrase("\\broll\\s+over\\b", Command.ROLL_OVER, null),
            phrase("\\blie\\s+down\\b", Command.LIE_DOWN, null),
            phrase("\\bspeak\\b", Command.SPEAK, null));

    private static Phrase phrase(String regex, Command command, BiPredicate<ServerPlayer, Wolf> condition) {
        return new Phrase(Pattern.compile(regex), command,
                condition != null ? condition : (speaker, wolf) -> true);
    }

    /**
     * Chat entry point: applies the message to every Scooter within range of the speaker.
     * Any player may command him except spectators; each speaker is limited to one
     * obeyed command per {@link #SPEAKER_COOLDOWN_TICKS}.
     */
    public static void onChat(ServerPlayer speaker, String message) {
        if (speaker.isSpectator()) {
            return;
        }
        int now = speaker.level().getServer().getTickCount();
        Integer last = speaker.getAttached(Scooter.LAST_COMMAND_TICK);
        if (last != null && now >= last && now - last < SPEAKER_COOLDOWN_TICKS) {
            return;
        }
        String text = message.toLowerCase(Locale.ROOT);
        boolean obeyed = false;
        AABB area = speaker.getBoundingBox().inflate(RANGE);
        for (Wolf wolf : speaker.level().getEntitiesOfClass(Wolf.class, area, Scooter::isScooter)) {
            if (wolf.distanceTo(speaker) <= RANGE) {
                obeyed |= hear(speaker, wolf, text);
            }
        }
        if (obeyed) {
            speaker.setAttached(Scooter.LAST_COMMAND_TICK, now);
        }
    }

    /** Forgets one speaker's cooldown (used by tests). */
    public static void clearCooldown(ServerPlayer speaker) {
        speaker.removeAttached(Scooter.LAST_COMMAND_TICK);
    }

    /** Returns true if he acted on the message. */
    private static boolean hear(ServerPlayer speaker, Wolf wolf, String text) {
        long now = wolf.level().getGameTime();
        boolean busy = Scooter.state(wolf).isBusy(now);
        for (Phrase phrase : PHRASES) {
            if (phrase.pattern.matcher(text).find() && phrase.condition.test(speaker, wolf)) {
                // Mid-flop or mid-roll, only another flop or roll gets through.
                if (!busy || phrase.command == Command.BANG_BANG || phrase.command == Command.ROLL_OVER) {
                    perform(wolf, phrase.command);
                    return true;
                }
                return false;
            }
        }
        return false;
    }

    /** Applies one command to Scooter, unconditionally. */
    public static void perform(Wolf wolf, Command command) {
        long now = wolf.level().getGameTime();
        boolean lying = Scooter.state(wolf).trick() == Trick.LIE_DOWN;
        switch (command) {
            // Flop and roll end lying (not sitting) and are drawn in the standing pose.
            case BANG_BANG -> startTimed(wolf, Trick.BANG_BANG, now);
            case ROLL_OVER -> startTimed(wolf, Trick.ROLL_OVER, now);
            case LIE_DOWN -> {
                if (!lying) {
                    orderSit(wolf, true); // keeps him put; the renderer draws him lying, not sitting
                    Scooter.setState(wolf, new ScooterState(Trick.LIE_DOWN, now));
                }
            }
            case SPEAK -> {
                bark(wolf);
                if (!lying) { // barking does not get him up
                    Scooter.setState(wolf, new ScooterState(Trick.SPEAK, now));
                }
            }
        }
    }

    /**
     * Starts a flop or roll. Lying down ends (he gets up afterwards); a sit order is kept,
     * so he is still sitting when it is over. The trick goal holds movement meanwhile and
     * the renderer draws the trick, not the sit.
     */
    private static void startTimed(Wolf wolf, Trick trick, long now) {
        if (Scooter.state(wolf).trick() == Trick.LIE_DOWN) {
            orderSit(wolf, false);
        } else {
            wolf.getNavigation().stop();
            wolf.setTarget(null);
        }
        Scooter.setState(wolf, new ScooterState(trick, now));
    }

    private static void orderSit(Wolf wolf, boolean sit) {
        wolf.setOrderedToSit(sit);
        wolf.setInSittingPose(sit);
        wolf.getNavigation().stop();
        wolf.setTarget(null);
    }

    public static void bark(Wolf wolf) {
        wolf.playSound(Scooter.BARK, ScooterPoseSpec.BARK_VOLUME,
                ScooterPoseSpec.BARK_PITCH_MIN + wolf.getRandom().nextFloat() * ScooterPoseSpec.BARK_PITCH_SPREAD);
    }

    public static void growl(Wolf wolf) {
        wolf.playSound(Scooter.GROWL, ScooterPoseSpec.GROWL_VOLUME,
                ScooterPoseSpec.GROWL_PITCH_MIN + wolf.getRandom().nextFloat() * ScooterPoseSpec.GROWL_PITCH_SPREAD);
    }

    /**
     * Server tick for Scooter: ends timed tricks, and starts him getting up once he is no
     * longer ordered to sit while lying down (his owner right-clicked him, or he was hurt).
     */
    public static void tick(Wolf wolf) {
        ScooterState state = Scooter.state(wolf);
        if (state.trick() == Trick.NONE) {
            return;
        }
        long now = wolf.level().getGameTime();
        if (state.trick() == Trick.LIE_DOWN && !wolf.isOrderedToSit()) {
            // Clear the pose too: vanilla's sit goal only clears it if it ever started,
            // and it does not start while he is off the ground or in water.
            wolf.setInSittingPose(false);
            Scooter.setState(wolf, new ScooterState(Trick.GET_UP, now));
        } else if (state.isFinished(now)) {
            Scooter.setState(wolf, ScooterState.IDLE);
        }
    }

    /**
     * True if the speaker is looking at him: the eye-line passes within
     * {@link #LOOK_CONE_DEGREES} of his centre, or hits his slightly inflated box, with a
     * clear line of sight either way.
     */
    public static boolean isLookingAt(ServerPlayer speaker, Wolf wolf) {
        if (!speaker.hasLineOfSight(wolf)) {
            return false;
        }
        Vec3 eye = speaker.getEyePosition();
        Vec3 look = speaker.getViewVector(1.0F);
        AABB box = wolf.getBoundingBox().inflate(0.3);
        if (box.clip(eye, eye.add(look.scale(RANGE + 2.0))).isPresent()) {
            return true;
        }
        Vec3 toWolf = box.getCenter().subtract(eye).normalize();
        return look.dot(toWolf) >= Math.cos(Math.toRadians(LOOK_CONE_DEGREES));
    }
}
