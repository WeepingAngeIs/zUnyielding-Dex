package dev.anya.unyieldingdex.api.map;

import org.junit.jupiter.api.Test;
import static dev.anya.unyieldingdex.api.map.MapVisibilityPolicy.Evidence.*;
import static org.junit.jupiter.api.Assertions.*;

class MapVisibilityPolicyTest {
    private MapVisibilityPolicy.Context context(MapVisibilityPolicy.Evidence permission,
            MapVisibilityPolicy.Evidence seen, boolean tracked, boolean visible,
            String dimension, double distance, double range, long expiry) {
        return new MapVisibilityPolicy.Context(permission, seen, tracked, visible,
                "minecraft:overworld", dimension, distance, range, expiry, 100);
    }

    @Test void permitsOnlyCurrentAuthorizedVisibleKnownInRangeEntity() {
        assertTrue(MapVisibilityPolicy.permits(context(ALLOWED, ALLOWED, true, true,
                "minecraft:overworld", 64 * 64, 64, 100)));
    }

    @Test void unknownOrDeniedPermissionAndUnseenAreNeverMarkers() {
        for (var evidence : new MapVisibilityPolicy.Evidence[]{UNKNOWN, DENIED}) {
            assertFalse(MapVisibilityPolicy.permits(context(evidence, ALLOWED, true, true,
                    "minecraft:overworld", 1, 64, 100)));
            assertFalse(MapVisibilityPolicy.permits(context(ALLOWED, evidence, true, true,
                    "minecraft:overworld", 1, 64, 100)));
        }
    }

    @Test void doesNotLeakAcrossTrackingVisibilityDimensionRangeOrExpiry() {
        assertFalse(MapVisibilityPolicy.permits(context(ALLOWED, ALLOWED, false, true, "minecraft:overworld", 1, 64, 100)));
        assertFalse(MapVisibilityPolicy.permits(context(ALLOWED, ALLOWED, true, false, "minecraft:overworld", 1, 64, 100)));
        assertFalse(MapVisibilityPolicy.permits(context(ALLOWED, ALLOWED, true, true, "minecraft:the_nether", 1, 64, 100)));
        assertFalse(MapVisibilityPolicy.permits(context(ALLOWED, ALLOWED, true, true, "minecraft:overworld", 4097, 64, 100)));
        assertFalse(MapVisibilityPolicy.permits(context(ALLOWED, ALLOWED, true, true, "minecraft:overworld", 1, 64, 99)));
    }

    @Test void invalidNumericInputsFailClosed() {
        for (double bad : new double[]{Double.NaN, Double.POSITIVE_INFINITY, -1}) {
            assertFalse(MapVisibilityPolicy.permits(context(ALLOWED, ALLOWED, true, true,
                    "minecraft:overworld", bad, 64, 100)));
        }
        for (double bad : new double[]{Double.NaN, Double.POSITIVE_INFINITY, -1, 0, 1025}) {
            assertFalse(MapVisibilityPolicy.permits(context(ALLOWED, ALLOWED, true, true,
                    "minecraft:overworld", 0, bad, 100)));
        }
    }
}
