package dev.anya.unyieldingdex;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class DexConfig {
    public static final ModConfigSpec CLIENT;
    public static final ModConfigSpec SERVER;
    public static final ModConfigSpec.IntValue DISK_MIB;
    public static final ModConfigSpec.IntValue MEMORY_ENTRIES;
    public static final ModConfigSpec.BooleanValue SPAWN_DETAILS;
    public static final ModConfigSpec.BooleanValue REQUIRE_SEEN;
    static {
        var client = new ModConfigSpec.Builder();
        DISK_MIB = client.comment("Maximum persistent portrait cache size. Does not touch other mods' caches.")
                .defineInRange("portraitDiskMiB", 256, 16, 2048);
        MEMORY_ENTRIES = client.comment("Maximum resident portrait textures; each portrait is bounded in size.")
                .defineInRange("portraitMemoryEntries", 128, 16, 512);
        CLIENT = client.build();
        var server = new ModConfigSpec.Builder();
        SPAWN_DETAILS = server.comment("Allow clients to request the actual loaded world spawn conditions.")
                .define("shareSpawnConditions", true);
        REQUIRE_SEEN = server.comment("Only disclose spawn conditions and biome matches for species recorded as seen/owned by Cobblemon.")
                .define("spawnConditionsRequireSeen", true);
        SERVER = server.build();
    }
    private DexConfig() {}
}
