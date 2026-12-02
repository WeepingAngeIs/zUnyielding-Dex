package dev.anya.unyieldingdex.productionprobe;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;

/** Separate, explicitly enabled CI instrumentation. Never included in the Dex JAR. */
@Mod(ProductionProbe.ID)
public final class ProductionProbe {
    public static final String ID = "unyieldingdex_production_probe";
    public static final String PRODUCT_SHA = "c81115a98003e2ac7b29468e9bc61d3de57500bb56d440f7fb3a50aefb509c7f";
    public static final long PRODUCT_BYTES = 134172;
    public static final String PREFIX = "unyieldingdex.productionProbe.";

    public ProductionProbe(IEventBus ignored) {
        if (!enabled()) return;
        // This common entry point and its server listener contain no client or render types.
        var server = new ProductionServerProbe();
        NeoForge.EVENT_BUS.addListener(server::started);
        NeoForge.EVENT_BUS.addListener(server::joined);
        NeoForge.EVENT_BUS.addListener(server::tick);
    }

    public static boolean enabled() {
        return Boolean.getBoolean("unyieldingdex.productionProbe");
    }

    public static boolean side(String side) {
        return enabled() && side.equals(System.getProperty(PREFIX + "side", ""));
    }

    public static boolean coldGui3Profile() {
        return "cold-gui3".equals(System.getProperty(PREFIX + "profile", "native-ui"));
    }

    public static boolean worldVisibilityProfile() {
        return "world-visibility".equals(System.getProperty(PREFIX + "profile", "native-ui"));
    }

    public static boolean nativeKeyObservationProfile() {
        return cacheRecoveryProfile() || worldVisibilityProfile();
    }

    public static boolean cacheRecoveryProfile() {
        return "cache-recovery".equals(System.getProperty(PREFIX + "profile", "native-ui"));
    }
}
