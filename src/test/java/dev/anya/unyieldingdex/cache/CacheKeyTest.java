package dev.anya.unyieldingdex.cache;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CacheKeyTest {
    @Test
    void equivalentAspectSetsAndParametersProduceTheSameStableDigest() {
        Map<String, String> firstParameters = new LinkedHashMap<>();
        firstParameters.put("height", "96");
        firstParameters.put("width", "96");
        Map<String, String> secondParameters = new LinkedHashMap<>();
        secondParameters.put("width", "96");
        secondParameters.put("height", "96");

        CacheKey first = key("normal", List.of("female", "winter"), false, "resources-A", "renderer-1", firstParameters);
        CacheKey second = key("normal", List.of("winter", "female", "winter"), false, "resources-A", "renderer-1", secondParameters);

        assertEquals(first, second);
        assertEquals(first.digest(), second.digest());
        assertTrue(first.digest().matches("[0-9a-f]{64}"));
    }

    @Test
    void everyPixelRelevantIdentityComponentInvalidatesIndependently() {
        CacheKey original = key("normal", List.of("female"), false, "resources-A", "renderer-1", Map.of("width", "96"));
        List<CacheKey> changed = List.of(
                new CacheKey("cobblemon:glaceon", "normal", List.of("female"), false, "resources-A", "renderer-1", Map.of("width", "96")),
                key("special", List.of("female"), false, "resources-A", "renderer-1", Map.of("width", "96")),
                key("normal", List.of("male"), false, "resources-A", "renderer-1", Map.of("width", "96")),
                key("normal", List.of("female"), true, "resources-A", "renderer-1", Map.of("width", "96")),
                key("normal", List.of("female"), false, "resources-B", "renderer-1", Map.of("width", "96")),
                key("normal", List.of("female"), false, "resources-A", "renderer-2", Map.of("width", "96")),
                key("normal", List.of("female"), false, "resources-A", "renderer-1", Map.of("width", "128")));

        changed.forEach(value -> assertNotEquals(original.digest(), value.digest()));
    }

    @Test
    void delimitersInsideValuesCannotAliasSeparateValues() {
        CacheKey joined = key("normal", List.of("one,two"), false, "A", "B:C", Map.of());
        CacheKey separate = key("normal", List.of("one", "two"), false, "A:B", "C", Map.of());
        assertNotEquals(joined.digest(), separate.digest());
    }

    @Test
    void constructionTakesAnImmutableSnapshot() {
        var aspects = new java.util.ArrayList<>(List.of("female"));
        var parameters = new LinkedHashMap<>(Map.of("width", "96"));
        CacheKey key = key("normal", aspects, false, "A", "1", parameters);
        String originalDigest = key.digest();
        aspects.add("winter");
        parameters.put("width", "256");

        assertEquals(List.of("female"), key.aspects());
        assertEquals("96", key.renderParameters().get("width"));
        assertEquals(originalDigest, key.digest());
        assertThrows(UnsupportedOperationException.class, () -> key.aspects().add("other"));
        assertThrows(UnsupportedOperationException.class, () -> key.renderParameters().put("width", "1"));
    }

    @Test
    void malformedIdentifiersAndUnboundedKeyInputsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new CacheKey("../outside", "", List.of(), false, "A", "1", Map.of()));
        assertThrows(IllegalArgumentException.class, () -> key("normal", List.of("x".repeat(257)), false, "A", "1", Map.of()));
        assertThrows(IllegalArgumentException.class, () -> key("normal", List.of(), false, "", "1", Map.of()));
    }

    private static CacheKey key(String form, List<String> aspects, boolean shiny, String fingerprint,
                                String renderer, Map<String, String> parameters) {
        return new CacheKey("cobblemon:eevee", form, aspects, shiny, fingerprint, renderer, parameters);
    }
}
