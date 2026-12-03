package dev.anya.unyieldingdex.productionprobe;

import dev.anya.unyieldingdex.data.CobblemonData;
import dev.anya.unyieldingdex.network.DexNetwork;
import java.util.LinkedHashMap;
import java.util.Map;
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
