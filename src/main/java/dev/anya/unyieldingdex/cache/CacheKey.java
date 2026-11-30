package dev.anya.unyieldingdex.cache;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * The complete identity of a rendered portrait. This class deliberately has no game or renderer
 * dependencies. Callers must fingerprint the resources actually used by their renderer and include
 * every rendering parameter that can change the resulting pixels.
 *
 * <p>The serialization is versioned and length-prefixed. Aspect and parameter order cannot change
 * the digest, and user-supplied identifiers are never interpreted as filesystem paths.</p>
 */
public final class CacheKey {
    private static final Pattern RESOURCE_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final String FORMAT = "unyielding-dex-portrait-key-v1";

    private final String speciesId;
    private final String form;
    private final List<String> aspects;
    private final boolean shiny;
    private final String resourceFingerprint;
    private final String rendererVersion;
    private final SortedMap<String, String> renderParameters;
    private final byte[] digestBytes;
    private final String digest;

    public CacheKey(String speciesId, String form, Collection<String> aspects, boolean shiny,
                    String resourceFingerprint, String rendererVersion,
                    Map<String, String> renderParameters) {
        this.speciesId = checkedString(speciesId, "speciesId", 512, false);
        if (!RESOURCE_ID.matcher(this.speciesId).matches()) {
            throw new IllegalArgumentException("speciesId must be a namespaced resource identifier");
        }
        this.form = checkedString(form, "form", 256, true);
        Objects.requireNonNull(aspects, "aspects");
        if (aspects.size() > 128) {
            throw new IllegalArgumentException("Too many portrait aspects");
        }
        TreeSet<String> sortedAspects = new TreeSet<>();
        for (String aspect : aspects) {
            sortedAspects.add(checkedString(aspect, "aspect", 256, false));
        }
        this.aspects = List.copyOf(sortedAspects);
        this.shiny = shiny;
        this.resourceFingerprint = checkedString(resourceFingerprint, "resourceFingerprint", 1024, false);
        this.rendererVersion = checkedString(rendererVersion, "rendererVersion", 256, false);
        Objects.requireNonNull(renderParameters, "renderParameters");
        if (renderParameters.size() > 64) {
            throw new IllegalArgumentException("Too many rendering parameters");
        }
        TreeMap<String, String> sortedParameters = new TreeMap<>();
        renderParameters.forEach((name, value) -> sortedParameters.put(
                checkedString(name, "render parameter name", 256, false),
                checkedString(value, "render parameter value", 1024, true)));
        this.renderParameters = Collections.unmodifiableSortedMap(sortedParameters);
        this.digestBytes = sha256(serialize());
        this.digest = HexFormat.of().formatHex(digestBytes);
    }

    public String speciesId() { return speciesId; }
    public String form() { return form; }
    public List<String> aspects() { return aspects; }
    public boolean shiny() { return shiny; }
    public String resourceFingerprint() { return resourceFingerprint; }
    public String rendererVersion() { return rendererVersion; }
    public Map<String, String> renderParameters() { return renderParameters; }
    public String digest() { return digest; }

    byte[] digestBytes() {
        return digestBytes.clone();
    }

    static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("The Java runtime does not provide SHA-256", impossible);
        }
    }

    private byte[] serialize() {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                writeString(output, FORMAT);
                writeString(output, speciesId);
                writeString(output, form);
                output.writeInt(aspects.size());
                for (String aspect : aspects) {
                    writeString(output, aspect);
                }
                output.writeBoolean(shiny);
                writeString(output, resourceFingerprint);
                writeString(output, rendererVersion);
                output.writeInt(renderParameters.size());
                for (Map.Entry<String, String> parameter : renderParameters.entrySet()) {
                    writeString(output, parameter.getKey());
                    writeString(output, parameter.getValue());
                }
            }
            return bytes.toByteArray();
        } catch (IOException impossible) {
            throw new IllegalStateException("Cannot encode an in-memory cache key", impossible);
        }
    }

    private static void writeString(DataOutputStream output, String value) throws IOException {
        byte[] utf8 = value.getBytes(StandardCharsets.UTF_8);
        output.writeInt(utf8.length);
        output.write(utf8);
    }

    private static String checkedString(String value, String name, int maxLength, boolean allowEmpty) {
        Objects.requireNonNull(value, name);
        if (value.length() > maxLength || (!allowEmpty && value.isBlank()) || value.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Invalid " + name);
        }
        return value;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof CacheKey key && digest.equals(key.digest);
    }

    @Override
    public int hashCode() {
        return digest.hashCode();
    }

    @Override
    public String toString() {
        return digest;
    }
}
