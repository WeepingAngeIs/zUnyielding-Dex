package dev.anya.unyieldingdex.data;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Plain, immutable views. None of these types loads a renderer or changes Cobblemon data. */
public final class DexData {
    private DexData() {}

    public enum Source { NATIVE, OPTIONAL, UNKNOWN }

    public enum Progress {
        UNKNOWN, UNSEEN, SEEN, CAUGHT;

        public boolean seen() { return this == SEEN || this == CAUGHT; }
        public boolean caught() { return this == CAUGHT; }

        public static Progress fromNativeName(String name) {
            return switch (name == null ? "" : name) {
                case "UNREGISTERED" -> UNSEEN;
                case "SEEN" -> SEEN;
                case "OWNED" -> CAUGHT;
                default -> UNKNOWN;
            };
        }
    }

    public record FormEntry(String name, List<String> aspects, List<String> types) {
        public FormEntry {
            Objects.requireNonNull(name);
            aspects = List.copyOf(aspects);
            types = List.copyOf(types);
        }
    }

    public record SpeciesEntry(String id, String displayName, String translationKey, int dexNumber,
                               List<String> types, List<FormEntry> forms, boolean implemented) {
        public SpeciesEntry {
            Objects.requireNonNull(id);
            Objects.requireNonNull(displayName);
            Objects.requireNonNull(translationKey);
            types = List.copyOf(types);
            forms = List.copyOf(forms);
        }
    }

    /** Fields within one clause are AND; the containing positive clause list is OR. */
    public record ConditionClause(String kind, Map<String, String> fields, boolean partial) {
        public ConditionClause {
            Objects.requireNonNull(kind);
            fields = Collections.unmodifiableMap(new LinkedHashMap<>(fields));
        }
    }

    /** A configured rule, never a claim that a spawn is currently possible or a percentage. */
    public record SpawnRule(String id, String pokemon, String bucket, String context,
                            String level, String rawWeight,
                            List<ConditionClause> conditions,
                            List<ConditionClause> anticonditions,
                            List<ConditionClause> compositeConditions,
                            List<ConditionClause> compositeAnticonditions,
                            List<String> biomes, boolean partial, List<String> notes) {
        public SpawnRule {
            Objects.requireNonNull(id);
            Objects.requireNonNull(pokemon);
            Objects.requireNonNull(bucket);
            Objects.requireNonNull(context);
            Objects.requireNonNull(level);
            Objects.requireNonNull(rawWeight);
            conditions = List.copyOf(conditions);
            anticonditions = List.copyOf(anticonditions);
            compositeConditions = List.copyOf(compositeConditions);
            compositeAnticonditions = List.copyOf(compositeAnticonditions);
            biomes = List.copyOf(biomes);
            notes = List.copyOf(notes);
        }
    }

    public record SpawnReport(String speciesId, Source source, List<SpawnRule> rules,
                              boolean truncated, String note) {
        public SpawnReport {
            Objects.requireNonNull(speciesId);
            Objects.requireNonNull(source);
            rules = List.copyOf(rules);
            Objects.requireNonNull(note);
        }

        public static SpawnReport unknown(String speciesId, String reason) {
            return new SpawnReport(speciesId, Source.UNKNOWN, List.of(), false, reason);
        }
    }
}
