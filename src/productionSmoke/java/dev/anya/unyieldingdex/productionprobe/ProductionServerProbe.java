package dev.anya.unyieldingdex.productionprobe;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.pokedex.PokedexEntryProgress;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import dev.anya.unyieldingdex.data.CobblemonData;
import dev.anya.unyieldingdex.network.DexNetwork;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Dedicated linkage/readiness and a real TCP join. No client/render references. */
final class ProductionServerProbe {
    private ProbeEvidence evidence;
    private int ticksAfterJoin;
    private boolean observedJoin;
    private boolean connectionWritten;
    private boolean disconnectWritten;
    private int loginSequence;
    private Map<String, String> seededJournal;
    private boolean journalVerified;

    void started(ServerStartedEvent event) {
        if (!ProductionProbe.side("server")) return;
        try {
            evidence = new ProbeEvidence("server");
            evidence.runtimeIdentity();
            evidence.require("physical-dedicated-server", event.getServer().isDedicatedServer(),
                "Actual installed-release dedicated server; no integrated-server substitution");
            var catalog = CobblemonData.catalog();
            evidence.report.put("native_species_count", catalog.size());
            evidence.require("native-cobblemon-data-loaded", catalog.size() >= 1000,
                "Reads the running dedicated server registry without synthetic fixture species");
            evidence.require("no-old-synthetic-species", catalog.stream().noneMatch(
                entry -> entry.id().startsWith("unyieldingdex_smoke:")), "Old synthetic cache fixture absent");
            evidence.report.put("active_server_data_pack_stack", event.getServer().getResourceManager().listPacks()
                .map(pack -> pack.packId()).toList());
            evidence.report.put("joined_server_coverage", "pending actual client TCP connection");
            evidence.report.put("screenshots", "none: dedicated-server checks are headless");
            evidence.complete("dedicated-ready");
            System.out.println("UNYIELDING_DEX_PRODUCTION_SERVER_READY " + evidence.report.get("passed"));
        } catch (Throwable failure) {
            fail(failure);
        }
        // Launcher owns lifecycle and gracefully sends stop after client evidence finishes.
    }

    void joined(PlayerEvent.PlayerLoggedInEvent event) {
        if (!ProductionProbe.side("server") || evidence == null || !(event.getEntity() instanceof ServerPlayer player)) return;
        try {
            boolean remote = !player.connection.getConnection().isMemoryConnection();
            evidence.require("actual-tcp-client-logged-in", remote,
                "Native PlayerLoggedInEvent on the dedicated process; no player identity recorded");
            evidence.report.put("joined_server_coverage", "actual TCP login observed; awaiting settled client protocol");
            observedJoin = true;
            connectionWritten = false;
            disconnectWritten = false;
            loginSequence++;
            ticksAfterJoin = 0;
        } catch (Throwable failure) { fail(failure); }
    }

    void tick(ServerTickEvent.Post event) {
        if (!ProductionProbe.side("server") || evidence == null || !observedJoin) return;
        if (connectionWritten) {
            if (ProductionProbe.compactProgressFilterProfile() && !journalVerified && ++ticksAfterJoin % 20 == 0) {
                try { verifyJournalCompletion(event); }
                catch (Throwable failure) { journalVerified = true; fail(failure); }
            }
            if (ProductionProbe.warmCacheRestartProfile() && !disconnectWritten
                && event.getServer().getPlayerList().getPlayers().isEmpty()) {
                try {
                    evidence.write("production-server-disconnected.json", Map.of("schema", 1, "status", "ready",
                        "passed", true, "login_sequence", loginSequence, "player_count", 0,
                        "product_sha256", ProductionProbe.PRODUCT_SHA,
                        "scope", "Same dedicated process observed zero connected fixture players after the client exited; no player identity recorded"));
                    disconnectWritten = true;
                } catch (Throwable failure) { fail(failure); }
            }
            return;
        }
        if (++ticksAfterJoin < 80) return;
        connectionWritten = true;
        try {
            var players = event.getServer().getPlayerList().getPlayers();
            evidence.require("one-disposable-test-client", players.size() == 1,
                "Only the disposable CI client may be connected to the loopback fixture");
            var player = players.getFirst();
            if (ProductionProbe.compactProgressFilterProfile()) seedJournal(player);
            var connection = new LinkedHashMap<String, Object>();
            connection.put("actual_dedicated_server", event.getServer().isDedicatedServer());
            connection.put("memory_connection", player.connection.getConnection().isMemoryConnection());
            connection.put("dex_reply_channel", player.connection.hasChannel(DexNetwork.Reply.TYPE));
            connection.put("native_bulbasaur_progress", CobblemonData.serverProgress(player, "cobblemon:bulbasaur").name());
            connection.put("ticks_after_login", ticksAfterJoin);
            connection.put("identity_recorded", false);
            connection.put("login_sequence", loginSequence);
            evidence.report.put("connection", connection);
            evidence.require("joined-dex-payload-channel", Boolean.TRUE.equals(connection.get("dex_reply_channel")), connection);
            evidence.report.put("joined_server_coverage", "actual TCP client login and optional Dex reply channel observed on the physical dedicated server");
            evidence.complete("dedicated-client-joined");
            evidence.write("production-server-connection.json", Map.of("schema", 1,
                "status", evidence.report.get("status"), "passed", evidence.report.get("passed"),
                "connection", connection, "product_sha256", ProductionProbe.PRODUCT_SHA, "login_sequence", loginSequence));
        } catch (Throwable failure) { fail(failure); }
    }

    private void seedJournal(ServerPlayer player) throws Exception {
        evidence.require("journal-fixture-authorized-synthetic-player", seededJournal == null && loginSequence == 1
            && "true".equals(System.getenv("GITHUB_ACTIONS"))
            && "github-hosted".equals(System.getenv("RUNNER_ENVIRONMENT"))
            && "WeepingAngeIs/zUnyielding-Dex".equals(System.getenv("GITHUB_REPOSITORY"))
            && "refs/heads/work/unyielding-dex-0.1.0".equals(System.getenv("GITHUB_REF"))
            && player.getGameProfile().getName().equals("DexProbe")
            && !player.connection.getConnection().isMemoryConnection(),
            "One generated CI identity in the explicitly disposable hosted dedicated fixture; identity not exported");
        Map<String, String> before = nativeJournal(player);
        evidence.require("journal-fixture-starts-unregistered", before.size() >= 1000
            && before.values().stream().allMatch("UNREGISTERED"::equals), journalSummary(before));
        var manager = Cobblemon.INSTANCE.getPlayerDataManager().getPokedexData(player);
        var bulbasaur = ResourceLocation.parse("cobblemon:bulbasaur");
        var eevee = ResourceLocation.parse("cobblemon:eevee");
        // Explicit synthetic setup only: native server records and native sync.
        // No client record injection, existing-record deletion, Pokemon award or catch simulation.
        manager.getOrCreateSpeciesRecord(bulbasaur).getOrCreateFormRecord(
            PokemonSpecies.getByIdentifier(bulbasaur).getStandardForm().getName())
            .setKnowledgeProgress(PokedexEntryProgress.SEEN);
        manager.getOrCreateSpeciesRecord(eevee).getOrCreateFormRecord(
            PokemonSpecies.getByIdentifier(eevee).getStandardForm().getName())
            .setKnowledgeProgress(PokedexEntryProgress.OWNED);
        seededJournal = nativeJournal(player);
        Map<String, String> expected = new TreeMap<>(before);
        expected.put("cobblemon:bulbasaur", "SEEN"); expected.put("cobblemon:eevee", "OWNED");
        evidence.require("journal-exact-two-record-synthetic-setup", seededJournal.equals(expected)
            && seededJournal.get("cobblemon:vulpix").equals("UNREGISTERED"), journalSummary(seededJournal));
        var report = journalReceipt("seeded");
        report.put("before", journalSummary(before)); report.put("after", journalSummary(seededJournal));
        report.put("records_changed", 2);
        report.put("unrelated_records_unchanged", true);
        report.put("native_sync_required", "Client must independently observe the raw synced manager values before native filter clicks; this seed receipt alone is insufficient");
        evidence.report.put("synthetic_journal_setup", report);
        evidence.write("production-journal-seed.json", report);
    }

    private void verifyJournalCompletion(ServerTickEvent.Post event) throws Exception {
        var done = evidence.readSignal("production-journal-client-complete.json");
        if (done == null) return;
        journalVerified = true;
        evidence.require("journal-completion-matches-current-run", done.has("passed") && done.get("passed").getAsBoolean()
            && done.get("product_sha256").getAsString().equals(ProductionProbe.PRODUCT_SHA)
            && done.get("commit").getAsString().equals(System.getenv("GITHUB_SHA"))
            && done.get("run_id").getAsString().equals(System.getenv("GITHUB_RUN_ID")),
            "Matching client receipt follows native Seen, Caught and Close outcomes");
        var players = event.getServer().getPlayerList().getPlayers();
        evidence.require("journal-one-client-remains-connected", players.size() == 1 && seededJournal != null,
            "Final journal read occurs on the same server thread before client cleanup");
        Map<String, String> after = nativeJournal(players.getFirst());
        evidence.require("journal-server-records-unchanged-by-filtering", after.equals(seededJournal), journalSummary(after));
        var report = journalReceipt("verified");
        report.put("after_native_controls", journalSummary(after));
        report.put("all_native_species_records_unchanged", true);
        evidence.report.put("synthetic_journal_final", report);
        evidence.complete("dedicated-journal-filter-verified");
        evidence.write("production-journal-verified.json", report);
    }

    private Map<String, Object> journalReceipt(String status) {
        var value = new LinkedHashMap<String, Object>();
        value.put("schema", 1); value.put("status", status); value.put("passed", true);
        value.put("synthetic_fixture", true); value.put("identity_recorded", false);
        value.put("product_sha256", ProductionProbe.PRODUCT_SHA);
        value.put("commit", System.getenv("GITHUB_SHA")); value.put("run_id", System.getenv("GITHUB_RUN_ID"));
        value.put("scope", "Controlled synthetic native journal in the disposable CI player only: Bulbasaur SEEN, Eevee OWNED, Vulpix UNREGISTERED. Tests native Seen-to-Caught filtering, not catching mechanics or a private collection.");
        return value;
    }

    private static Map<String, String> nativeJournal(ServerPlayer player) {
        var manager = Cobblemon.INSTANCE.getPlayerDataManager().getPokedexData(player);
        Map<String, String> values = new TreeMap<>();
        for (var species : PokemonSpecies.getSpecies()) {
            var id = species.getResourceIdentifier();
            values.put(id.toString(), manager.getHighestKnowledgeForSpecies(id).name());
        }
        return values;
    }

    private static Map<String, Object> journalSummary(Map<String, String> values) {
        Map<String, Integer> counts = new TreeMap<>();
        values.values().forEach(state -> counts.merge(state, 1, Integer::sum));
        return Map.of("species_count", values.size(), "native_state_counts", counts,
            "bulbasaur", values.get("cobblemon:bulbasaur"), "eevee", values.get("cobblemon:eevee"),
            "vulpix", values.get("cobblemon:vulpix"));
    }

    private void fail(Throwable failure) {
        failure.printStackTrace();
        if (evidence == null) return;
        try {
            evidence.check("dedicated-probe-exception", false, failure.getClass().getName() + ": " + failure.getMessage());
            evidence.report.put("failure", failure.getClass().getName() + ": " + failure.getMessage());
            evidence.complete("failed");
        } catch (Exception writeFailure) { writeFailure.printStackTrace(); }
    }
}
