package dev.anya.unyieldingdex.smoke;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.pokedex.PokedexEntryProgress;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.google.gson.GsonBuilder;
import dev.anya.unyieldingdex.DexConfig;
import dev.anya.unyieldingdex.network.DexNetwork;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Disposable Actions data setup only. This class and its mod are excluded from the
 * published/test delivery JAR. It modifies only the ephemeral CI player's records.
 */
@EventBusSubscriber(modid = SmokeMod.ID)
public final class SeedNativeProgress {
    private static final Map<ServerPlayer, Boolean> SEEDED = new IdentityHashMap<>();
    private static int connections;
    private static volatile long integratedSeedCompleted;

    private SeedNativeProgress() {}

    static long integratedSeedCompletedNanos() { return integratedSeedCompleted; }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        boolean integrated = SmokeMod.isIntegratedFixtureServer(event.getServer());
        boolean dedicated = FMLEnvironment.dist == Dist.DEDICATED_SERVER
            && event.getServer().isDedicatedServer() && Boolean.getBoolean("unyieldingdex.smoke.keepAlive");
        if (!dedicated && !integrated) return;
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            if (player.tickCount < 40 || SEEDED.containsKey(player) || !player.connection.hasChannel(DexNetwork.Query.TYPE)) continue;
            SEEDED.put(player, true);
            Map<String, Object> report = new LinkedHashMap<>();
            report.put("fixture", "disposable-native-pokedex-seed");
            report.put("scope", integrated ? "Explicit disposable integrated fixture; serialized in-memory connection, not a remote server handshake"
                : "Disposable dedicated-server fixture player");
            report.put("time", Instant.now().toString());
            report.put("connection", ++connections);
            report.put("player_tick", player.tickCount);
            boolean memoryConnection = player.connection.getConnection().isMemoryConnection();
            report.put("memory_connection", memoryConnection);
            report.put("logical_server_is_dedicated", event.getServer().isDedicatedServer());
            if (integrated) report.put("phase", SmokeMod.integratedPhase());
            try {
                if (integrated && !memoryConnection) {
                    throw new IllegalStateException("The integrated smoke fixture may seed only its local in-memory player connection");
                }
                var manager = Cobblemon.INSTANCE.getPlayerDataManager().getPokedexData(player);
                var bulbasaur = ResourceLocation.parse("cobblemon:bulbasaur");
                var eevee = ResourceLocation.parse("cobblemon:eevee");
                var vulpix = ResourceLocation.parse("cobblemon:vulpix");
                // Reset only these three known fixture records so both cold and warm
                // sessions exercise the same assertions. No production mod uses this path.
                manager.deleteSpeciesRecord(bulbasaur);
                manager.deleteSpeciesRecord(eevee);
                manager.deleteSpeciesRecord(vulpix);
                manager.getOrCreateSpeciesRecord(bulbasaur).getOrCreateFormRecord(
                    PokemonSpecies.getByIdentifier(bulbasaur).getStandardForm().getName())
                    .setKnowledgeProgress(PokedexEntryProgress.SEEN);
                manager.getOrCreateSpeciesRecord(eevee).getOrCreateFormRecord(
                    PokemonSpecies.getByIdentifier(eevee).getStandardForm().getName())
                    .setKnowledgeProgress(PokedexEntryProgress.OWNED);
                manager.getOrCreateSpeciesRecord(vulpix).getOrCreateFormRecord(
                    PokemonSpecies.getByIdentifier(vulpix).getStandardForm().getName())
                    .setKnowledgeProgress(PokedexEntryProgress.UNREGISTERED);
                report.put("bulbasaur", manager.getHighestKnowledgeForSpecies(bulbasaur).name());
                report.put("eevee", manager.getHighestKnowledgeForSpecies(eevee).name());
                report.put("vulpix", manager.getHighestKnowledgeForSpecies(vulpix).name());
                report.put("spawn_conditions_require_seen", DexConfig.REQUIRE_SEEN.get());
                report.put("passed", manager.getHighestKnowledgeForSpecies(bulbasaur) == PokedexEntryProgress.SEEN
                    && manager.getHighestKnowledgeForSpecies(eevee) == PokedexEntryProgress.OWNED
                    && manager.getHighestKnowledgeForSpecies(vulpix) == PokedexEntryProgress.UNREGISTERED
                    && DexConfig.REQUIRE_SEEN.get());
            } catch (Throwable failure) {
                report.put("passed", false);
                report.put("failure", failure.toString());
                failure.printStackTrace();
            }
            try {
                String phase = integrated ? SmokeMod.integratedPhase() + "-" : "";
                Files.writeString(Path.of("smoke-progress-seed-" + phase + connections + ".json"),
                    new GsonBuilder().setPrettyPrinting().create().toJson(report));
                if (integrated && Boolean.TRUE.equals(report.get("passed"))) integratedSeedCompleted = System.nanoTime();
                System.out.println("UNYIELDING_DEX_PROGRESS_SEED " + report.get("passed"));
            } catch (Exception failure) {
                failure.printStackTrace();
            }
        }
    }
}
