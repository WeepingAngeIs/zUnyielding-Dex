package dev.anya.unyieldingdex.smoke;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.spawning.CobblemonSpawnPools;
import com.cobblemon.mod.common.api.spawning.detail.PokemonHerdSpawnDetail;
import com.cobblemon.mod.common.api.spawning.detail.PokemonSpawnDetail;
import com.cobblemon.mod.common.api.spawning.detail.SpawnDetail;
import com.google.gson.GsonBuilder;
import dev.anya.unyieldingdex.data.CobblemonData;
import dev.anya.unyieldingdex.data.DexData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** CI fixture only. Never packaged in the distributable mod JAR. */
@Mod(SmokeMod.ID)
public final class SmokeMod {
    public static final String ID = "unyieldingdex_smoke";
    private static final String INTEGRATED_WORLD = "unyielding-dex-ci";

    public SmokeMod(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(this::serverStarted);
    }

    private void serverStarted(ServerStartedEvent event) {
        boolean integrated = integratedFixtureRequested();
        if (FMLEnvironment.dist != Dist.DEDICATED_SERVER && !integrated) return;
        Map<String, Object> report = new LinkedHashMap<>();
        List<Map<String, Object>> checks = new ArrayList<>();
        boolean fullpack = Boolean.getBoolean("unyieldingdex.smoke.fullpack");
        report.put("fixture", integrated ? "unyielding-derived-pack-integrated-server"
            : fullpack ? "unyielding-derived-pack-dedicated-server" : "dedicated-server-real-cobblemon");
        report.put("scope", integrated
            ? "Native logical-server data in the explicitly flagged disposable integrated world. The physical client mod set is verified by the matching client report; this is not a dedicated mod-set, remote handshake or dedicated-server linkage check."
            : fullpack
            ? "Prepared Unyielding-derived dedicated fixture; exact exclusions and substitutions remain in its SHA-identified provenance. Complete full-pack parity is not asserted."
            : "Baseline Cobblemon dedicated server plus one original synthetic data fixture.");
        if (integrated) {
            report.put("phase", integratedPhase());
            report.put("physical_distribution", FMLEnvironment.dist.name());
            report.put("logical_server_is_dedicated", event.getServer().isDedicatedServer());
            report.put("world_root_basename", worldRootBasename(event.getServer()));
            report.put("client_activation_report", "smoke-client-" + integratedPhase() + ".json");
            report.put("network_scope", "This startup report has no player connection yet. The phase-specific native seed report verifies the real in-memory connection, and the client fixture exercises the ordinary serialized payload handlers.");
        }
        report.put("time", Instant.now().toString());
        report.put("checks", checks);
        report.put("jvm_heap_at_server_ready_bytes", Map.of(
            "max", Runtime.getRuntime().maxMemory(),
            "committed", Runtime.getRuntime().totalMemory(),
            "free_in_committed", Runtime.getRuntime().freeMemory()));
        long started = System.nanoTime();
        try {
            if (integrated) {
                check(checks, "authorized-disposable-integrated-world", isIntegratedFixtureServer(event.getServer()),
                    "Requires the explicit fullpack, client and integrated fixture flags, a supported phase, a non-dedicated server and normalized world-root basename " + INTEGRATED_WORLD);
                if (!isIntegratedFixtureServer(event.getServer())) return;
            } else if (fullpack) {
                long gateStart = System.nanoTime();
                var provenance = FullpackProvenance.load();
                boolean verified = provenance.verifyMods("server", report, checks);
                report.put("fullpack_activation_gate_ms", (System.nanoTime() - gateStart) / 1_000_000.0);
                if (!verified) return;
            }
            if (fullpack) {
                report.put("active_server_data_pack_stack", event.getServer().getResourceManager().listPacks()
                    .map(pack -> pack.packId()).toList());
            }
            runChecks(report, checks, !integrated);
        } catch (Throwable failure) {
            report.put("failure", failure.getClass().getName() + ": " + failure.getMessage());
            check(checks, "uncaught-fixture-error", false, failure.toString());
            failure.printStackTrace();
        } finally {
            report.put("elapsed_ms", (System.nanoTime() - started) / 1_000_000.0);
            report.put("passed", !checks.isEmpty() && checks.stream().allMatch(row -> Boolean.TRUE.equals(row.get("passed"))));
            // Never halt an integrated world from this startup callback. The client fixture
            // needs the server for its actual interaction, and owns the eventual shutdown.
            boolean keepAlive = integrated || (Boolean.getBoolean("unyieldingdex.smoke.keepAlive") && Boolean.TRUE.equals(report.get("passed")));
            report.put("keep_alive_for_client_fixture", keepAlive);
            try {
                String filename = integrated ? "smoke-integrated-server-" + integratedPhase() + ".json" : "smoke-server.json";
                Files.writeString(Path.of(filename), new GsonBuilder().setPrettyPrinting().create().toJson(report));
                System.out.println((integrated ? "UNYIELDING_DEX_INTEGRATED_SERVER_SMOKE " : "UNYIELDING_DEX_SERVER_SMOKE ") + report.get("passed"));
            } catch (Exception writeFailure) {
                writeFailure.printStackTrace();
            }
            // This is the ephemeral Actions fixture, never a player world or external server.
            if (!keepAlive) event.getServer().halt(false);
        }
    }

    static boolean integratedFixtureRequested() {
        return FMLEnvironment.dist == Dist.CLIENT
            && Boolean.getBoolean("unyieldingdex.smoke.fullpack")
            && Boolean.getBoolean("unyieldingdex.smoke.client")
            && Boolean.getBoolean("unyieldingdex.smoke.integrated");
    }

    static boolean isIntegratedFixtureServer(MinecraftServer server) {
        return integratedFixtureRequested() && !server.isDedicatedServer()
            && !integratedPhase().equals("invalid") && worldRootBasename(server).equals(INTEGRATED_WORLD);
    }

    static String integratedPhase() {
        return switch (System.getProperty("unyieldingdex.smoke.phase", "")) {
            case "fullpack-cold" -> "fullpack-cold";
            case "fullpack-warm" -> "fullpack-warm";
            default -> "invalid";
        };
    }

    private static String worldRootBasename(MinecraftServer server) {
        Path root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        return root.getFileName() == null ? "" : root.getFileName().toString();
    }

    private static void runChecks(Map<String, Object> report, List<Map<String, Object>> checks, boolean dedicated) {
        long catalogStart = System.nanoTime();
        List<DexData.SpeciesEntry> catalog = CobblemonData.catalog();
        report.put("catalog_ms", (System.nanoTime() - catalogStart) / 1_000_000.0);
        report.put("species_count", catalog.size());
        check(checks, "native-loaded-species", catalog.size() >= 1000, "Loaded registry size " + catalog.size());
        check(checks, "namespaced-identifiers", catalog.stream().allMatch(entry -> entry.id().contains(":")
            && ResourceLocation.tryParse(entry.id()) != null), "Every entry preserves its loaded namespace");
        check(checks, "unique-species-identifiers", catalog.stream().map(DexData.SpeciesEntry::id).distinct().count() == catalog.size(),
            "No collapsing distinct namespaces or duplicate IDs");
        check(checks, "forms-have-types", catalog.stream().allMatch(entry -> !entry.forms().isEmpty()
            && entry.forms().stream().allMatch(form -> !form.types().isEmpty())), "Loaded standard and alternate forms retain types");
        var custom = catalog.stream().filter(entry -> entry.id().equals("unyieldingdex_smoke:cache_testmon")).findFirst();
        check(checks, "custom-namespace-form", custom.isPresent() && custom.get().forms().stream()
            .anyMatch(form -> form.name().equals("Smoke") && form.types().contains("ghost") && form.aspects().contains("smoke")),
            "Synthetic data-pack species and form retain namespace, aspect and changed type");
        check(checks, "untranslated-name-fallback", custom.isPresent() && custom.get().displayName().equals("Cache Testmon"),
            "An addon without translations displays its loaded species name");

        var pool = CobblemonSpawnPools.INSTANCE.getWORLD_SPAWN_POOL();
        report.put("native_pool_entries", pool.getDetails().size());
        check(checks, "native-loaded-spawn-pool", !pool.getDetails().isEmpty(), "Reads active SpawnPool, not resource JSON");
        long firstReport = System.nanoTime();
        DexData.SpawnReport bulbasaur = CobblemonData.serverSpawnReport("cobblemon:bulbasaur");
        report.put("first_spawn_report_ms", (System.nanoTime() - firstReport) / 1_000_000.0);
        report.put("bulbasaur_rules", bulbasaur.rules().size());
        int expected = 0;
        String probeBiome = null;
        for (SpawnDetail detail : pool.getDetails()) {
            if (detail instanceof PokemonSpawnDetail pokemon && matches(pokemon.getPokemon(), "cobblemon:bulbasaur")) {
                expected++;
                if (probeBiome == null && !detail.getValidBiomes().isEmpty()) {
                    probeBiome = detail.getValidBiomes().iterator().next().toString();
                }
            } else if (detail instanceof PokemonHerdSpawnDetail herd) {
                for (PokemonHerdSpawnDetail.Herdable member : herd.getHerdablePokemon()) {
                    if (matches(member.getPokemon(), "cobblemon:bulbasaur")) {
                        expected++;
                        if (probeBiome == null && !detail.getValidBiomes().isEmpty()) {
                            probeBiome = detail.getValidBiomes().iterator().next().toString();
                        }
                    }
                }
            }
        }
        check(checks, "spawn-report-authority", bulbasaur.source() == DexData.Source.NATIVE,
            "Report came from the active server pool");
        check(checks, "spawn-report-exact-match", expected > 0 && bulbasaur.rules().size() == Math.min(64, expected),
            "Expected " + expected + " native entries; displayed " + bulbasaur.rules().size());
        check(checks, "spawn-report-identifiers", bulbasaur.rules().stream().allMatch(rule -> !rule.id().isBlank()
            && !rule.bucket().isBlank() && !rule.context().isBlank()), "Native IDs, buckets and contexts retained");
        check(checks, "spawn-report-no-guess", bulbasaur.note().contains("not encounter percentages"),
            "Configured weights are not represented as probabilities");

        long warmReport = System.nanoTime();
        DexData.SpawnReport repeat = CobblemonData.serverSpawnReport("cobblemon:bulbasaur");
        report.put("warm_spawn_report_ms", (System.nanoTime() - warmReport) / 1_000_000.0);
        check(checks, "repeatable-read", repeat.equals(bulbasaur), "No mutations or random-derived data in repeated report");

        if (probeBiome != null) {
            long biomeStart = System.nanoTime();
            Set<String> matchingSpecies = CobblemonData.serverMatchesBiome(probeBiome);
            report.put("biome_query_ms", (System.nanoTime() - biomeStart) / 1_000_000.0);
            report.put("probe_biome", probeBiome);
            check(checks, "biome-index-matches-live-pool", matchingSpecies.contains("cobblemon:bulbasaur"),
                "A biome in Bulbasaur's loaded validBiomes includes that exact species");
        } else {
            check(checks, "biome-index-matches-live-pool", false, "No test biome available in loaded Bulbasaur entries");
        }
        var biomeRegistry = ServerLifecycleHooks.getCurrentServer().registryAccess().registryOrThrow(Registries.BIOME);
        var forestTag = biomeRegistry.getTag(TagKey.create(Registries.BIOME, ResourceLocation.parse("minecraft:is_forest")));
        check(checks, "native-biome-tag-present", forestTag.isPresent(), "Reads real server minecraft:is_forest tag");
        if (forestTag.isPresent()) {
            Set<ResourceLocation> forestBiomes = new LinkedHashSet<>();
            for (var holder : forestTag.get()) holder.unwrapKey().ifPresent(key -> forestBiomes.add(key.location()));
            Set<String> expectedForest = new LinkedHashSet<>();
            for (SpawnDetail detail : pool.getDetails()) {
                if (detail.getValidBiomes().stream().noneMatch(forestBiomes::contains)) continue;
                if (detail instanceof PokemonSpawnDetail pokemon) addSpecies(expectedForest, pokemon.getPokemon());
                if (detail instanceof PokemonHerdSpawnDetail herd) {
                    for (var member : herd.getHerdablePokemon()) addSpecies(expectedForest, member.getPokemon());
                }
            }
            var actualForest = CobblemonData.serverMatchesBiome("#minecraft:is_forest");
            check(checks, "biome-tag-expansion-exact", actualForest.equals(expectedForest),
                "Expected " + expectedForest.size() + " loaded species; indexed " + actualForest.size());
        }
        check(checks, "unknown-biome-tag-empty", CobblemonData.serverMatchesBiome("#unyieldingdex:no_such_tag").isEmpty(),
            "Unknown tags do not fall back to guesses or all species");
        var customReport = CobblemonData.serverSpawnReport("unyieldingdex_smoke:cache_testmon");
        check(checks, "custom-spawn-from-loaded-pack", customReport.source() == DexData.Source.NATIVE
            && customReport.rules().size() == 1
            && customReport.rules().getFirst().id().equals("unyieldingdex-smoke-cache-testmon"),
            "Report reads the enabled synthetic pack entry from the active native pool");
        check(checks, "native-dimension-time-weather", customReport.rules().stream().flatMap(rule -> rule.conditions().stream())
            .anyMatch(clause -> "minecraft:overworld".equals(clause.fields().get("Dimensions"))
                && "false".equals(clause.fields().get("Raining")) && clause.fields().containsKey("Time ticks")),
            "False weather requirements and loaded time/dimension constraints are preserved");
        CobblemonData.invalidateSpawnIndex();
        check(checks, "reload-index-invalidation", CobblemonData.serverSpawnReport("cobblemon:bulbasaur").equals(bulbasaur),
            "Explicit invalidation safely reconstructs the live index");
        check(checks, "unknown-species-is-unknown", CobblemonData.serverSpawnReport("unyieldingdex:not_a_species").source()
            == DexData.Source.UNKNOWN, "Absent data is not reported as a zero-chance species");
        if (dedicated) {
            check(checks, "dedicated-server-linkage", true,
                "Catalog, form, live spawn and biome paths executed without client/render linkage errors");
        } else {
            check(checks, "integrated-native-data-paths", true,
                "Catalog, form, live spawn and biome paths executed on the logical server inside the physical client; dedicated linkage is not assessed by this check");
        }
    }

    private static boolean matches(PokemonProperties properties, String species) {
        String loaded = properties.getSpecies();
        if (loaded == null) return false;
        if (!loaded.contains(":")) loaded = "cobblemon:" + loaded;
        return loaded.toLowerCase(Locale.ROOT).equals(species);
    }

    private static void addSpecies(Set<String> ids, PokemonProperties properties) {
        String loaded = properties.getSpecies();
        if (loaded == null || loaded.equalsIgnoreCase("random")) return;
        if (!loaded.contains(":")) loaded = "cobblemon:" + loaded;
        ResourceLocation id = ResourceLocation.tryParse(loaded.toLowerCase(Locale.ROOT));
        if (id != null && PokemonSpecies.getByIdentifier(id) != null) ids.add(id.toString());
    }

    private static void check(List<Map<String, Object>> checks, String id, boolean passed, String detail) {
        checks.add(Map.of("id", id, "passed", passed, "detail", detail));
    }
}
