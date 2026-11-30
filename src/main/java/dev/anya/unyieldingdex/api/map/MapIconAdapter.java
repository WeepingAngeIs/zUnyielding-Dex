package dev.anya.unyieldingdex.api.map;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

/**
 * Optional adapter contract; no map implementation is bundled or automatically authorized.
 * Adapters use the client PortraitService after the visibility gate succeeds. They must not
 * issue their own sprite generation pass, inspect untracked entities, or cache permissions
 * across connection changes. Texture handles are valid only until the next resource reload.
 */
public interface MapIconAdapter {
    String mapModId();

    record Candidate(UUID entityId, String speciesId, String form,
                     Collection<String> aspects, boolean shiny,
                     MapVisibilityPolicy.Context visibility) {
        public Candidate { aspects = java.util.List.copyOf(aspects); }
    }

    /**
     * Call for a currently tracked entity already selected by the map's ordinary range rules.
     * An empty result means no marker; adapters must not replace it with a species silhouette.
     */
    Optional<Icon> iconFor(Candidate candidate);

    /** Minecraft resource-location string; side-neutral so server startup does not load GL. */
    record Icon(String textureId, int width, int height) { }
}
