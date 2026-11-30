package dev.anya.unyieldingdex.api.map;

import java.util.Objects;

/**
 * Side-neutral, fail-closed gate for optional map adapters. No entity discovery happens here.
 * An adapter must obtain the authorization and discovery decisions from its server integration;
 * having received an entity over vanilla tracking is not, by itself, marker authorization.
 */
public final class MapVisibilityPolicy {
    private MapVisibilityPolicy() { }

    public enum Evidence { ALLOWED, DENIED, UNKNOWN }

    public record Context(
            Evidence serverPermission, Evidence speciesSeen,
            boolean entityCurrentlyTracked, boolean entityVisible,
            String playerDimension, String pokemonDimension,
            double squaredDistance, double serverMaximumDistance,
            long evidenceExpiresAtTick, long currentTick) {
        public Context {
            Objects.requireNonNull(serverPermission);
            Objects.requireNonNull(speciesSeen);
            Objects.requireNonNull(playerDimension);
            Objects.requireNonNull(pokemonDimension);
        }
    }

    public static boolean permits(Context context) {
        if (context == null || context.currentTick() < 0 || context.evidenceExpiresAtTick() < 0) return false;
        if (context.serverPermission() != Evidence.ALLOWED
                || context.speciesSeen() != Evidence.ALLOWED
                || !context.entityCurrentlyTracked() || !context.entityVisible()
                || !context.playerDimension().equals(context.pokemonDimension())
                || context.evidenceExpiresAtTick() < context.currentTick()) {
            return false;
        }
        double distance = context.squaredDistance();
        double range = context.serverMaximumDistance();
        // Bound arithmetic and fail closed for invalid, non-finite or unconstrained ranges.
        if (!Double.isFinite(distance) || distance < 0 || !Double.isFinite(range)
                || range <= 0 || range > 1024) return false;
        return distance <= range * range;
    }
}
