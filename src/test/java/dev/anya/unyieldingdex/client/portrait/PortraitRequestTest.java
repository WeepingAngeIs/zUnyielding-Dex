package dev.anya.unyieldingdex.client.portrait;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PortraitRequestTest {
    @Test void normalizesAspectOrderAndShinyVariant() {
        var first = new PortraitRequest("cobblemon:vulpix", "alolan", List.of("female", "alolan"), true);
        var second = new PortraitRequest("cobblemon:vulpix", "alolan", List.of("shiny", "alolan", "female"), true);
        assertEquals(first, second);
        assertEquals(List.of("alolan", "female", "shiny"), first.aspects());
        assertNotEquals(first, new PortraitRequest("cobblemon:vulpix", "alolan", first.aspects(), false));
        assertEquals(List.of("alolan", "female"),
                new PortraitRequest("cobblemon:vulpix", "alolan", first.aspects(), false).aspects());
    }

    @Test void preservesModdedNamespaceAndFormAndBoundsCallerInput() {
        var first = new PortraitRequest("example:inkyeon", "moon", List.of("moon", "custom_skin"), false);
        assertEquals("example:inkyeon", first.speciesId());
        assertEquals("moon", first.form());
        assertThrows(IllegalArgumentException.class, () -> new PortraitRequest("x".repeat(257), "normal", List.of(), false));
    }
}
