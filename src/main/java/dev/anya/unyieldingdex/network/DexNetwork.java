package dev.anya.unyieldingdex.network;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.pokedex.PokedexEntryProgress;
import com.google.gson.Gson;
import dev.anya.unyieldingdex.DexConfig;
import dev.anya.unyieldingdex.UnyieldingDex;
import dev.anya.unyieldingdex.data.CobblemonData;
import dev.anya.unyieldingdex.data.DexData;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.*;
import java.util.function.Consumer;

/** Optional protocol. Bounded, rate-limited, read-only and served from the server thread. */
public final class DexNetwork {
    public static final Gson GSON = new Gson();
    public static final int MAX_JSON = 24000;
    private static final Map<UUID, Long> LAST_REQUEST = new HashMap<>();
    private static Consumer<Reply> clientReceiver = reply -> {};
    public record Body(String status, String note, DexData.SpawnReport report, List<String> speciesIds) {}
    public record Query(int sequence, String kind, String value) implements CustomPacketPayload {
        public static final Type<Query> TYPE = new Type<>(id("query"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Query> CODEC = StreamCodec.of(
                (buf, q) -> { buf.writeVarInt(q.sequence); buf.writeUtf(q.kind, 12); buf.writeUtf(q.value, 128); },
                buf -> new Query(buf.readVarInt(), buf.readUtf(12), buf.readUtf(128)));
        @Override public Type<Query> type() { return TYPE; }
    }
    public record Reply(int sequence, String kind, String value, String json) implements CustomPacketPayload {
        public static final Type<Reply> TYPE = new Type<>(id("reply"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Reply> CODEC = StreamCodec.of(
                (buf, q) -> { buf.writeVarInt(q.sequence); buf.writeUtf(q.kind, 12); buf.writeUtf(q.value, 128); buf.writeUtf(q.json, MAX_JSON); },
                buf -> new Reply(buf.readVarInt(), buf.readUtf(12), buf.readUtf(128), buf.readUtf(MAX_JSON)));
        @Override public Type<Reply> type() { return TYPE; }
    }
    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(UnyieldingDex.ID, path); }
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1").optional();
        registrar.playToServer(Query.TYPE, Query.CODEC, DexNetwork::receiveQuery);
        registrar.playToClient(Reply.TYPE, Reply.CODEC, (reply, context) -> clientReceiver.accept(reply));
    }
    /** Set only from the physical client's mod subscriber. */
    public static void setClientReceiver(Consumer<Reply> receiver) { clientReceiver = Objects.requireNonNull(receiver); }
    private static void receiveQuery(Query query, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        long now = System.nanoTime();
        Long last = LAST_REQUEST.get(player.getUUID());
        if (last != null && now >= last && now - last < 100_000_000L) return;
        if (last != null && now >= last && now - last < 300_000_000L) {
            send(player, query, new Body("WAIT", "Please wait before refreshing.", null, List.of()));
            return;
        }
        LAST_REQUEST.put(player.getUUID(), now);
        if (!DexConfig.SPAWN_DETAILS.get()) {
            send(player, query, new Body("HIDDEN", "Spawn information is disabled by this server.", null, List.of()));
            return;
        }
        try {
            if (query.kind.equals("species")) {
                ResourceLocation species = ResourceLocation.tryParse(query.value);
                if (species == null) return;
                if (!allowed(player, species)) {
                    send(player, query, new Body("HIDDEN", "Discover this species first. The server restricts its spawn information.", null, List.of()));
                    return;
                }
                var report = CobblemonData.serverSpawnReport(query.value);
                var body = new Body("OK", "", report, List.of());
                while (GSON.toJson(body).length() > MAX_JSON && !report.rules().isEmpty()) {
                    report = new DexData.SpawnReport(report.speciesId(), report.source(),
                            report.rules().subList(0, report.rules().size() - 1), true,
                            report.note().contains("Response size limit") ? report.note() : report.note() + " Response size limit: additional rules omitted.");
                    body = new Body("OK", "", report, List.of());
                }
                send(player, query, body);
            } else if (query.kind.equals("biome")) {
                var ids = CobblemonData.serverMatchesBiome(query.value).stream()
                        .filter(id -> { var key = ResourceLocation.tryParse(id); return key != null && allowed(player, key); })
                        .sorted().toList();
                var body = new Body("OK", "Matches loaded biome IDs/tags in world spawn rules; not a guarantee of spawning here.", null, ids);
                if (GSON.toJson(body).length() > MAX_JSON) {
                    body = new Body("LIMIT", "Too many matches. Enter a more specific biome ID or tag.", null, List.of());
                }
                send(player, query, body);
            }
        } catch (RuntimeException | LinkageError failure) {
            UnyieldingDex.LOG.warn("Unable to read Cobblemon spawn data", failure);
            send(player, query, new Body("UNKNOWN", "The installed spawn provider could not be read. No conditions have been guessed.", null, List.of()));
        }
    }
    private static boolean allowed(ServerPlayer player, ResourceLocation species) {
        if (!DexConfig.REQUIRE_SEEN.get()) return true;
        return Cobblemon.INSTANCE.getPlayerDataManager().getPokedexData(player)
                .getHighestKnowledgeForSpecies(species) != PokedexEntryProgress.UNREGISTERED;
    }
    private static void send(ServerPlayer player, Query q, Body body) {
        String json = GSON.toJson(body);
        if (json.length() > MAX_JSON) json = GSON.toJson(new Body("LIMIT", "This entry exceeds the display limit.", null, List.of()));
        PacketDistributor.sendToPlayer(player, new Reply(q.sequence, q.kind, q.value, json));
    }
    public static void invalidateClients(List<ServerPlayer> players) {
        for (var player : players) if (player.connection.hasChannel(Reply.TYPE))
            PacketDistributor.sendToPlayer(player, new Reply(0, "invalidate", "", "{}"));
    }
    public static void forget(UUID uuid) { LAST_REQUEST.remove(uuid); }
    public static void clear() { LAST_REQUEST.clear(); }
    private DexNetwork() {}
}
