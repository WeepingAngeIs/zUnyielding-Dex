package dev.anya.unyieldingdex.client;

import dev.anya.unyieldingdex.network.DexNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** Session-only server information. Nothing is reused across servers or a data reload. */
public final class ClientData {
    private static final LinkedHashMap<String, DexNetwork.Body> REPORTS = new LinkedHashMap<>(32, .75f, true);
    private static final LinkedHashMap<String, String> QUEUE = new LinkedHashMap<>();
    private static String biomeQuery = "";
    private static DexNetwork.Body biomeBody;
    private static DexNetwork.Query active;
    private static int nextSequence;
    private static long sentAt;
    private static long nextSend;
    private static int revision;
    private static int catalogRevision;
    private ClientData() {}
    public static int revision() { return revision; }
    public static int catalogRevision() { return catalogRevision; }
    public static boolean supported() {
        var connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(DexNetwork.Query.TYPE);
    }
    public static DexNetwork.Body report(String species) {
        if (species.length() > 128 || ResourceLocation.tryParse(species) == null) return unknown("Unsupported species identifier.");
        if (!supported()) return unknown("Optional server connection unavailable. Active server spawn conditions are unknown.");
        var cached = REPORTS.get(species);
        if (cached != null) return cached;
        if (active == null || !active.kind().equals("species") || !active.value().equals(species)) QUEUE.put("species", species);
        return unknown("Loading server spawn conditions…");
    }
    public static void filterBiome(String text) {
        String value = text.trim().toLowerCase(Locale.ROOT);
        if (value.length() > 128) value = value.substring(0, 128);
        if (value.equals(biomeQuery)) return;
        biomeQuery = value;
        biomeBody = null;
        revision++;
        QUEUE.remove("biome");
        if (!value.isEmpty() && supported()) QUEUE.put("biome", value);
    }
    public static DexNetwork.Body biomeBody() {
        if (biomeQuery.isEmpty()) return null;
        if (!supported()) return unknown("Biome filtering needs the optional server connection.");
        return biomeBody == null ? unknown("Loading biome matches…") : biomeBody;
    }
    public static Set<String> biomeMatches() {
        if (biomeQuery.isEmpty()) return null;
        return biomeBody != null && biomeBody.status().equals("OK") ? Set.copyOf(biomeBody.speciesIds()) : Set.of();
    }
    public static void receive(DexNetwork.Reply reply) {
        if (reply.kind().equals("invalidate")) {
            REPORTS.clear(); biomeBody = null; QUEUE.clear(); active = null; revision++; catalogRevision++;
            if (!biomeQuery.isEmpty()) QUEUE.put("biome", biomeQuery);
            return;
        }
        if (active == null || reply.sequence() != active.sequence() || !reply.kind().equals(active.kind())
                || !reply.value().equals(active.value())) return;
        active = null;
        try {
            var body = DexNetwork.GSON.fromJson(reply.json(), DexNetwork.Body.class);
            if (body == null || body.status() == null || body.note() == null || body.speciesIds() == null
                    || !Set.of("OK", "WAIT", "HIDDEN", "UNKNOWN", "LIMIT").contains(body.status())
                    || body.speciesIds().size() > 1536
                    || body.speciesIds().stream().anyMatch(id -> id == null || id.length() > 128 || ResourceLocation.tryParse(id) == null)
                    || (body.report() != null && (!body.report().speciesId().equals(reply.value()) || body.report().rules().size() > 64)))
                throw new IllegalArgumentException("Unsupported response");
            if (body.status().equals("WAIT")) {
                if (!reply.kind().equals("biome") || reply.value().equals(biomeQuery)) QUEUE.putIfAbsent(reply.kind(), reply.value());
                nextSend = System.nanoTime() + 600_000_000L; return;
            }
            if (reply.kind().equals("species")) {
                REPORTS.put(reply.value(), body);
                while (REPORTS.size() > 256) REPORTS.remove(REPORTS.keySet().iterator().next());
            } else if (reply.kind().equals("biome") && reply.value().equals(biomeQuery)) biomeBody = body;
            revision++;
        } catch (RuntimeException malformed) {
            if (reply.kind().equals("species")) REPORTS.put(reply.value(), unknown("The server returned unsupported information."));
            else if (reply.kind().equals("biome") && reply.value().equals(biomeQuery)) biomeBody = unknown("The server returned unsupported biome information.");
            revision++;
        }
    }
    public static void tick() {
        long now = System.nanoTime();
        if (active != null && now - sentAt > 5_000_000_000L) {
            var unavailable = unknown("The server did not return spawn information. Close and reopen to retry.");
            if (active.kind().equals("species")) REPORTS.put(active.value(), unavailable);
            if (active.kind().equals("biome") && active.value().equals(biomeQuery)) biomeBody = unavailable;
            active = null; revision++;
        }
        if (active != null || QUEUE.isEmpty() || now < nextSend || !supported()) return;
        var first = QUEUE.entrySet().iterator().next();
        active = new DexNetwork.Query(++nextSequence, first.getKey(), first.getValue());
        QUEUE.remove(first.getKey());
        PacketDistributor.sendToServer(active);
        sentAt = now; nextSend = now + 350_000_000L;
    }
    public static void clear() {
        REPORTS.clear(); QUEUE.clear(); active = null; biomeBody = null; biomeQuery = ""; nextSend = 0; revision++; catalogRevision++;
    }
    public static void refresh() { REPORTS.clear(); QUEUE.clear(); active = null; biomeBody = null; revision++; catalogRevision++; if (!biomeQuery.isEmpty()) QUEUE.put("biome", biomeQuery); }
    private static DexNetwork.Body unknown(String message) { return new DexNetwork.Body("UNKNOWN", message, null, List.of()); }
}
