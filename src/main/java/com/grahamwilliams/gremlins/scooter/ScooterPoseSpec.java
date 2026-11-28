package com.grahamwilliams.gremlins.scooter;

/**
 * Every number that shapes Scooter's trick poses, in one place. The server uses the
 * durations to end tricks; the client renderer uses the curves. Tweaking a pose is a
 * one-line change here.
 *
 * <p>Units: px = 1/16 block, in his model space (after vanilla's body-yaw rotation and
 * inside the entity-scale transform, so they scale with him). Roll is about his body's
 * long axis (Z), positive degrees. Times are in seconds; ticks are 1/20 s.
 *
 * <p>Roll transform: translate up {@code (PIVOT_PX + dy) / 16}, rotate Z by theta,
 * translate down {@code PIVOT_PX / 16}, where {@code dy(theta) = -DROP_PX * min(1, a / 90)}
 * and {@code a} is theta folded into 0..180: 0 upright, -DROP on his side or back.
 */
public final class ScooterPoseSpec {
    private ScooterPoseSpec() {
    }

    // Sized for the puppy (baby wolf) body.
    /** Height of the roll pivot above his feet. */
    public static final float PIVOT_PX = 5.0F;
    /** How far he drops while on his side or back. */
    public static final float DROP_PX = 3.0F;
    /** How far "lie down" lowers him (legs sink into the floor so he looks flat). */
    public static final float LIE_DROP_PX = 3.0F;

    // Bang bang: standing pose, 3.6 s in all.
    /** Falls to {@link #BANG_TIP_DEGREES} with ease-in. */
    public static final float BANG_TIP_SECONDS = 0.25F;
    public static final float BANG_TIP_DEGREES = 110.0F;
    /** Then settles onto his back (180) with ease-out. */
    public static final float BANG_SETTLE_UNTIL_SECONDS = 0.45F;
    /** Holds belly-up until this time... */
    public static final float BANG_HOLD_UNTIL_SECONDS = 3.0F;
    /** ...then rolls on round to upright (360) with ease-in-out. */
    public static final float BANG_TOTAL_SECONDS = 3.6F;

    /** Roll over: one full turn with ease-in-out. */
    public static final float ROLL_TOTAL_SECONDS = 1.2F;

    /** Lie down: lowers with ease-out... */
    public static final float LIE_LOWER_SECONDS = 0.4F;
    /** ...and, once released, rises with ease-in. */
    public static final float LIE_RISE_SECONDS = 0.3F;

    /** How long the speak state lasts (only so it can be observed; no pose). */
    public static final float SPEAK_SECONDS = 0.5F;

    /** Bark pitch range and volume. */
    public static final float BARK_PITCH_MIN = 0.9F;
    public static final float BARK_PITCH_SPREAD = 0.2F;
    public static final float BARK_VOLUME = 1.0F;

    /** Growl (once, as a chase starts) pitch range and volume. */
    public static final float GROWL_PITCH_MIN = 0.95F;
    public static final float GROWL_PITCH_SPREAD = 0.1F;
    public static final float GROWL_VOLUME = 1.0F;

    public static int ticks(float seconds) {
        return Math.round(seconds * 20.0F);
    }

    // ------------------------------------------------------------------ curves

    public static float easeIn(float t) {
        return t * t;
    }

    public static float easeOut(float t) {
        return 1.0F - (1.0F - t) * (1.0F - t);
    }

    public static float easeInOut(float t) {
        if (t < 0.5F) {
            return 4.0F * t * t * t;
        }
        float u = -2.0F * t + 2.0F;
        return 1.0F - u * u * u / 2.0F;
    }

    private static float clamp01(float t) {
        return Math.max(0.0F, Math.min(1.0F, t));
    }

    /** Bang-bang roll angle (degrees) at {@code seconds} into the trick. */
    public static float bangTheta(float seconds) {
        if (seconds <= BANG_TIP_SECONDS) {
            return BANG_TIP_DEGREES * easeIn(clamp01(seconds / BANG_TIP_SECONDS));
        }
        if (seconds <= BANG_SETTLE_UNTIL_SECONDS) {
            float t = (seconds - BANG_TIP_SECONDS) / (BANG_SETTLE_UNTIL_SECONDS - BANG_TIP_SECONDS);
            return BANG_TIP_DEGREES + (180.0F - BANG_TIP_DEGREES) * easeOut(clamp01(t));
        }
        if (seconds <= BANG_HOLD_UNTIL_SECONDS) {
            return 180.0F;
        }
        float t = (seconds - BANG_HOLD_UNTIL_SECONDS) / (BANG_TOTAL_SECONDS - BANG_HOLD_UNTIL_SECONDS);
        return 180.0F + 180.0F * easeInOut(clamp01(t));
    }

    /** Roll-over angle (degrees) at {@code seconds} into the trick. */
    public static float rollTheta(float seconds) {
        return 360.0F * easeInOut(clamp01(seconds / ROLL_TOTAL_SECONDS));
    }

    /** Vertical offset (px) that goes with roll angle {@code theta}. */
    public static float rollDy(float theta) {
        float a = theta <= 180.0F ? theta : 360.0F - theta;
        return -DROP_PX * Math.min(1.0F, Math.max(0.0F, a) / 90.0F);
    }

    /** Lie-down offset (px) at {@code seconds} after lying down. */
    public static float lieDy(float seconds) {
        return -LIE_DROP_PX * easeOut(clamp01(seconds / LIE_LOWER_SECONDS));
    }

    /** Getting-up offset (px) at {@code seconds} after being released from lying down. */
    public static float riseDy(float seconds) {
        return -LIE_DROP_PX * (1.0F - easeIn(clamp01(seconds / LIE_RISE_SECONDS)));
    }
}
