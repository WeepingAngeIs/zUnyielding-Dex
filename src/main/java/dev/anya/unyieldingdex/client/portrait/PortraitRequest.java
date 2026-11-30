package dev.anya.unyieldingdex.client.portrait;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;

/** Semantic variant identity; every variant is independently cached. */
public record PortraitRequest(String speciesId, String form, List<String> aspects, boolean shiny) {
    public PortraitRequest {
        Objects.requireNonNull(speciesId);
        form = Objects.requireNonNullElse(form, "normal");
        TreeSet<String> sorted = new TreeSet<>(Objects.requireNonNull(aspects));
        if (shiny) sorted.add("shiny");
        else sorted.remove("shiny");
        aspects = List.copyOf(sorted);
        if (speciesId.length() > 256 || form.length() > 256 || aspects.size() > 64
                || aspects.stream().anyMatch(x -> x.length() > 256)) {
            throw new IllegalArgumentException("Portrait variant exceeds bounds");
        }
    }

    public PortraitRequest(String speciesId, String form, Collection<String> aspects, boolean shiny) {
        this(speciesId, form, List.copyOf(aspects), shiny);
    }
}
