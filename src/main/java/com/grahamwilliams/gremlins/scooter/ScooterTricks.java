package com.grahamwilliams.gremlins.scooter;

import com.grahamwilliams.gremlins.scooter.ScooterState.Trick;
import java.util.List;
import java.util.Locale;
import java.util.function.BiPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What he does when he hears chat: tricks, and coming when his name is yelled. Only his
 * owner and his friends ({@link ScooterCall#listensTo}) are heard; anyone else's message
 * is ignored without a sign.
 *
 * <p>Tricks: the message is matched, case-insensitively and anywhere in it, against the
 * phrases below; the first phrase that matches (and whose extra condition holds) wins.
 * Server-authoritative: the trick lands in {@link Scooter#STATE}, which clients only
 * render.
 *
 * <p>The yell: his name with two or more o's calls him to the speaker
 * ({@link ScooterCall}), from as far as the yell carries ({@link #yellReach}). Tricks
 * come first: a message he obeyed as a trick is never also a call, and only a message
 * no trick came of is tried as a yell.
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

    // ------------------------------------------------------------------ yell

    /** His name, yelled (in lower-cased text): two or more o's, as a word of its own. */
    private static final Pattern YELL = Pattern.compile("\\bsc(o{2,})ter\\b");
    /** Blocks (horizontally) a yell with two o's carries; every further o doubles it. */
    public static final double YELL_BASE_REACH = 24.0;
    /** O's past this many add nothing: the reach is already far beyond any world's edge. */
    public static final int YELL_MAX_OS = 24;
    /** A yell is heard in another dimension only with at least this many o's. */
    public static final int YELL_OTHER_DIMENSION_OS = 8;
    /** A yell that does not carry is answered by one faint bark from this far (blocks) towards him. */
    public static final double FAINT_BARK_DISTANCE = 12.0;
    public static final float FAINT_BARK_VOLUME = 0.8F;
    /** From another dimension the bark is fainter still, and from no particular direction. */
    public static final float FAINT_BARK_VOLUME_OTHER_DIMENSION = 0.4F;

    /** The number of o's in the longest yell of his name in {@code message}; 0 if it holds none. */
    public static int yellLength(String message) {
        int longest = 0;
        Matcher matcher = YELL.matcher(message.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            longest = Math.max(longest, matcher.group(1).length());
        }
        return longest;
    }

    /** How far (blocks, horizontally) a yell with {@code os} o's carries: 24, 48, 96 and so on. */
    public static double yellReach(int os) {
        return Math.scalb(YELL_BASE_REACH, Math.min(os, YELL_MAX_OS) - 2);
    }

    /**
     * His name yelled by someone he listens to. If the yell carries to where he is (his
     * last known position if he is not loaded) he is called to the speaker, or just
     * barks if he is already within {@link ScooterCall#NEAR_RANGE} blocks. If it does not
     * carry, the speaker alone hears one faint bark from his direction. It never summons
     * a Scooter that does not exist. Returns true if anything came of it.
     */
    private static boolean yell(ServerPlayer speaker, String message, ScooterRecord record) {
        int os = yellLength(message);
        if (os == 0 || !record.exists()) {
            return false;
        }
        Wolf wolf = ScooterCall.find(speaker.level().getServer(), record);
        if (!ScooterCall.listensTo(speaker, wolf, record)) {
            return false;
        }
        GlobalPos at = wolf != null
                ? GlobalPos.of(wolf.level().dimension(), wolf.blockPosition()) : record.lastSeen().orElse(null);
        if (at == null) {
            return false;
        }
        boolean sameDimension = at.dimension().equals(speaker.level().dimension());
        Vec3 where = wolf != null ? wolf.position() : Vec3.atBottomCenterOf(at.pos());
        Vec3 toHim = new Vec3(where.x - speaker.getX(), 0.0, where.z - speaker.getZ());
        boolean carries = sameDimension ? toHim.length() <= yellReach(os) : os >= YELL_OTHER_DIMENSION_OS;
        if (!carries) {
            faintBark(speaker, sameDimension ? toHim.normalize() : null);
            return true;
        }
        if (wolf != null && sameDimension && wolf.distanceTo(speaker) <= ScooterCall.NEAR_RANGE) {
            if (Scooter.state(wolf).isBusy(wolf.level().getGameTime())) {
                return false;
            }
            perform(wolf, Command.SPEAK);
            return true;
        }
        return ScooterCall.call(speaker, record) != ScooterCall.Outcome.NOTHING;
    }

    /**
     * One quiet bark that only {@code speaker} hears, {@link #FAINT_BARK_DISTANCE} blocks
     * from them: towards him, or (null: he is in another dimension) from any direction,
     * and quieter.
     */
    static void faintBark(ServerPlayer speaker, @Nullable Vec3 direction) {
        float volume = FAINT_BARK_VOLUME;
        if (direction == null) {
            float angle = speaker.getRandom().nextFloat() * Mth.TWO_PI;
            direction = new Vec3(Mth.cos(angle), 0.0, Mth.sin(angle));
            volume = FAINT_BARK_VOLUME_OTHER_DIMENSION;
        }
        Vec3 from = speaker.getEyePosition().add(direction.scale(FAINT_BARK_DISTANCE));
        float pitch = ScooterPoseSpec.BARK_PITCH_MIN + speaker.getRandom().nextFloat() * ScooterPoseSpec.BARK_PITCH_SPREAD;
        speaker.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(Scooter.BARK),
                SoundSource.NEUTRAL, from.x, from.y, from.z, volume, pitch, speaker.getRandom().nextLong()));
    }

    // ------------------------------------------------------------------ chat

    /** Chat entry point, against the world's record. */
    public static void onChat(ServerPlayer speaker, String message) {
        onChat(speaker, message, ScooterRecord.get(speaker.level().getServer()));
    }

    /**
     * Applies a chat message: as a trick, to every Scooter within {@link #RANGE} of the
     * speaker who listens to them; if no trick came of it, as a yell of his name.
     * Spectators and the dead are ignored, and each speaker is limited to one message he
     * acted on per {@link #SPEAKER_COOLDOWN_TICKS}.
     */
    public static void onChat(ServerPlayer speaker, String message, ScooterRecord record) {
        if (speaker.isSpectator() || !speaker.isAlive()) {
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
            if (wolf.distanceTo(speaker) <= RANGE && ScooterCall.listensTo(speaker, wolf, record)) {
                obeyed |= hear(speaker, wolf, text);
            }
        }
        if (!obeyed) {
            obeyed = yell(speaker, text, record);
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
                    Scooter.setState(wolf, Scooter.state(wolf).withTrick(Trick.LIE_DOWN, now));
                }
            }
            case SPEAK -> {
                bark(wolf);
                if (!lying) { // barking does not get him up
                    Scooter.setState(wolf, Scooter.state(wolf).withTrick(Trick.SPEAK, now));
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
        Scooter.setState(wolf, Scooter.state(wolf).withTrick(trick, now));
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
            Scooter.setState(wolf, state.withTrick(Trick.GET_UP, now));
        } else if (state.isFinished(now)) {
            Scooter.setState(wolf, state.idle());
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
