package de.teamlapen.vampirism.entity.player.vampire;

/** Relative-health-preserving Disguise transition, with no upward float rounding. */
final class DisguiseHealthPolicy {
    private DisguiseHealthPolicy() {}

    static float preserveFraction(float health, float oldMax, float newMax) {
        if (!(health > 0.0F)) return 0.0F;
        if (!(oldMax > 0.0F) || !(newMax > 0.0F)
                || !Float.isFinite(health) || !Float.isFinite(oldMax) || !Float.isFinite(newMax)) {
            return health;
        }
        // Float operands have at most 24 significant bits. Their products are
        // exact in double, so this cross-product check prevents a rounded-up
        // target from providing a repeatable fractional heal on toggling.
        double numerator = (double) Math.min(health, oldMax) * newMax;
        float scaled = (float) (numerator / oldMax);
        if ((double) scaled * oldMax > numerator) scaled = Math.nextDown(scaled);
        // At subnormal precision there may be no positive representable value
        // below the target. Preserve life rather than causing a synthetic death.
        return Math.max(Float.MIN_VALUE, Math.min(newMax, scaled));
    }
}
