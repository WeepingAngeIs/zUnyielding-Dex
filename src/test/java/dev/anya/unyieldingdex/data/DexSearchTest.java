package dev.anya.unyieldingdex.data;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DexSearchTest {
    private final DexData.SpeciesEntry nativeFox = new DexData.SpeciesEntry(
        "cobblemon:vulpix", "Vulpix", "cobblemon.species.vulpix.name", 37,
        List.of("fire"), List.of(
            new DexData.FormEntry("Normal", List.of(), List.of("fire")),
            new DexData.FormEntry("Alolan", List.of("alolan"), List.of("ice"))), true);
    private final DexData.SpeciesEntry customFox = new DexData.SpeciesEntry(
        "my_pack:vulpix", "Vúlpix Custom", "my_pack.species.vulpix.name", 37,
        List.of("fairy"), List.of(new DexData.FormEntry("Normal", List.of(), List.of("fairy"))), true);

    @Test void namespaceSearchKeepsCustomSpeciesDistinct() {
        assertEquals(List.of(customFox), DexSearch.filter(List.of(nativeFox, customFox), "my_pack:", "", null));
        assertEquals(List.of(nativeFox, customFox), DexSearch.filter(List.of(customFox, nativeFox), "vulpix", "", null));
    }

    @Test void typeFilterIncludesLoadedAlternateForms() {
        assertEquals(List.of(nativeFox), DexSearch.filter(List.of(nativeFox, customFox), "", "ICE", null));
    }

    @Test void serverBiomeResultsUseExactNamespacedSpeciesIds() {
        assertEquals(List.of(customFox), DexSearch.filter(List.of(nativeFox, customFox), "", "",
            Set.of("my_pack:vulpix")));
        assertTrue(DexSearch.filter(List.of(nativeFox, customFox), "", "", Set.of()).isEmpty());
    }

    @Test void searchSupportsAccentsAndDexNumbersWithoutPortraitWork() {
        assertEquals(List.of(customFox), DexSearch.filter(List.of(customFox), "vulpix custom", "fairy", null));
        assertEquals(List.of(nativeFox, customFox), DexSearch.filter(List.of(customFox, nativeFox), "37", "all", null));
        assertTrue(DexSearch.filter(List.of(nativeFox), "137", "", null).isEmpty());
    }

    @Test void queryNormalizationIsLocaleIndependent() {
        assertEquals("pikachu", DexSearch.normalize("  PÍKACHU  "));
        assertEquals("", DexSearch.normalize(null));
    }
}
