package dev.anya.unyieldingdex.client.portrait;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * Lazy resource metadata index. It never renders or reads the roster on join. Only the
 * selected model, poser, textures, and referenced animation groups are hashed on the worker.
 * The active resource-pack order and resolved model identifiers are part of every key.
 */
final class AssetFingerprintIndex {
    private static final int MAX_FILE_BYTES = 4 * 1024 * 1024;
    private static final long MAX_REQUEST_BYTES = 32L * 1024 * 1024;
    private static final Pattern ANIMATION = Pattern.compile("bedrock(?:_stateful)?\\s*\\(\\s*['\"]([^'\"]+)['\"]");
    private final ResourceManager manager;
    private Map<ResourceLocation, Resource> bedrock;
    private final Map<String, List<ResourceLocation>> byFile = new HashMap<>();
    private final Map<ResourceLocation, byte[]> digestMemo = new HashMap<>();
    private final Map<ResourceLocation, Integer> resourceSizes = new HashMap<>();
    private final Map<ResourceLocation, List<String>> animationRefs = new HashMap<>();
    private final String codeVersion;

    AssetFingerprintIndex(ResourceManager manager, String codeVersion) {
        this.manager = manager;
        this.codeVersion = codeVersion;
    }

    String fingerprint(PortraitAssets.Description assets) throws IOException {
        MessageDigest hash = sha();
        put(hash, "assets-v3");
        put(hash, codeVersion);
        // Pack order is significant even when two packs expose equal resource names.
        manager.listPacks().forEach(pack -> put(hash, pack.packId()));
        put(hash, assets.species().toString());
        put(hash, assets.effectiveParameters());
        if (assets.model() != null) put(hash, assets.model().toString());
        if (assets.poser() != null) put(hash, assets.poser().toString());
        Set<ResourceLocation> dependencies = new LinkedHashSet<>(assets.textures());
        if (assets.sprite() == null) {
            ensureIndex();
            List<ResourceLocation> models = named(assets.model(), ".json", "/models/");
            if (models.isEmpty()) throw new IOException("Model resource cannot be fingerprinted");
            dependencies.addAll(models);
            List<ResourceLocation> posers = named(assets.poser(), ".json", "/posers/");
            dependencies.addAll(posers);
            Set<String> groups = new LinkedHashSet<>();
            groups.add(assets.species().getPath());
            groups.add(assets.poser().getPath());
            for (var poser : posers) {
                digest(poser); // Reads and records animation references once per reload.
                groups.addAll(animationRefs.getOrDefault(poser, List.of()));
            }
            for (String group : groups) {
                ResourceLocation id = ResourceLocation.tryParse(group.contains(":") ? group
                        : assets.poser().getNamespace() + ":" + group);
                if (id != null) dependencies.addAll(named(id, ".animation.json", "/animations/"));
            }
            // Legacy built-in posers are versioned compiled Cobblemon code. Their matching
            // species/poser animation files are included; opaque addon code must supply assets.
            if (posers.isEmpty() && !assets.poser().getNamespace().equals("cobblemon")) {
                throw new IOException("Opaque addon poser has no fingerprintable resource");
            }
        }
        if (dependencies.size() > 256) throw new IOException("Too many portrait dependencies");
        long total = 0;
        for (var id : dependencies.stream().sorted().toList()) {
            var resource = manager.getResource(id).orElseThrow(() -> new IOException("Missing artwork " + id));
            put(hash, id.toString());
            put(hash, resource.sourcePackId());
            byte[] digest = digest(id);
            hash.update(digest);
            total += resourceSizes.getOrDefault(id, 0);
            if (total > MAX_REQUEST_BYTES) throw new IOException("Portrait dependency budget exceeded");
        }
        return HexFormat.of().formatHex(hash.digest());
    }

    byte[] readSprite(ResourceLocation id) throws IOException {
        return read(manager.getResource(id).orElseThrow(() -> new IOException("Missing sprite")));
    }

    private void ensureIndex() throws IOException {
        if (bedrock != null) return;
        Map<ResourceLocation, Resource> resources = manager.listResources("bedrock", x -> x.getPath().endsWith(".json"));
        if (resources.size() > 50_000) throw new IOException("Resource index budget exceeded");
        bedrock = resources;
        for (var id : resources.keySet()) {
            String path = id.getPath();
            String file = path.substring(path.lastIndexOf('/') + 1);
            byFile.computeIfAbsent(id.getNamespace() + ":" + file, ignored -> new ArrayList<>()).add(id);
        }
    }

    private List<ResourceLocation> named(ResourceLocation id, String suffix, String directory) {
        return byFile.getOrDefault(id.getNamespace() + ":" + id.getPath() + suffix, List.of())
                .stream().filter(x -> x.getPath().contains(directory)).sorted().toList();
    }

    private byte[] digest(ResourceLocation id) throws IOException {
        byte[] memo = digestMemo.get(id);
        if (memo != null) return memo;
        byte[] bytes = read(manager.getResource(id).orElseThrow(() -> new IOException("Missing resource " + id)));
        byte[] result = sha().digest(bytes);
        if (digestMemo.size() >= 2048) { digestMemo.clear(); resourceSizes.clear(); animationRefs.clear(); }
        digestMemo.put(id, result);
        resourceSizes.put(id, bytes.length);
        if (id.getPath().contains("/posers/") && id.getPath().endsWith(".json")) {
            List<String> references = new ArrayList<>();
            try { collectAnimationReferences(JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)), references); }
            catch (RuntimeException invalid) { throw new IOException("Invalid poser JSON", invalid); }
            animationRefs.put(id, List.copyOf(references));
        }
        return result;
    }

    private static void collectAnimationReferences(JsonElement json, List<String> output) {
        if (json.isJsonObject()) json.getAsJsonObject().entrySet().forEach(e -> collectAnimationReferences(e.getValue(), output));
        else if (json.isJsonArray()) json.getAsJsonArray().forEach(e -> collectAnimationReferences(e, output));
        else if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isString()) {
            var matcher = ANIMATION.matcher(json.getAsString());
            while (matcher.find() && output.size() < 256) output.add(matcher.group(1));
        }
    }

    private static byte[] read(Resource resource) throws IOException {
        try (var stream = resource.open()) {
            byte[] bytes = stream.readNBytes(MAX_FILE_BYTES + 1);
            if (bytes.length > MAX_FILE_BYTES) throw new IOException("Artwork exceeds per-file budget");
            return bytes;
        }
    }

    private static MessageDigest sha() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    private static void put(MessageDigest hash, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        hash.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array());
        hash.update(bytes);
    }
}
