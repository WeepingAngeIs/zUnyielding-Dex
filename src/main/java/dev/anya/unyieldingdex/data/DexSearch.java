package dev.anya.unyieldingdex.data;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Search only metadata; filtering must never request portraits. */
public final class DexSearch {
    private DexSearch() {}

    public static String normalize(String text) {
        if (text == null) return "";
        return Normalizer.normalize(text, Normalizer.Form.NFKD)
            .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).trim();
    }

    public static List<DexData.SpeciesEntry> filter(Collection<DexData.SpeciesEntry> entries,
                                                   String search, String type, Set<String> allowedIds) {
        String query = normalize(search);
        String wantedType = normalize(type);
        List<DexData.SpeciesEntry> result = new ArrayList<>();
        for (DexData.SpeciesEntry entry : entries) {
            if (allowedIds != null && !allowedIds.contains(entry.id())) continue;
            if (!query.isEmpty() && !normalize(entry.displayName()).contains(query)
                && !normalize(entry.id()).contains(query)
                && !Integer.toString(entry.dexNumber()).equals(query)) continue;
            if (!wantedType.isEmpty() && !wantedType.equals("all")
                && entry.types().stream().noneMatch(t -> normalize(t).equals(wantedType))
                && entry.forms().stream().noneMatch(f -> f.types().stream()
                    .anyMatch(t -> normalize(t).equals(wantedType)))) continue;
            result.add(entry);
        }
        result.sort(Comparator.comparingInt(DexData.SpeciesEntry::dexNumber)
            .thenComparing(DexData.SpeciesEntry::id));
        return List.copyOf(result);
    }
}
