package dev.anya.unyieldingdex.data;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.conditional.RegistryLikeCondition;
import com.cobblemon.mod.common.api.conditional.RegistryLikeIdentifierCondition;
import com.cobblemon.mod.common.api.conditional.RegistryLikeTagCondition;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.spawning.CobblemonSpawnPools;
import com.cobblemon.mod.common.api.spawning.IntRanges;
import com.cobblemon.mod.common.api.spawning.condition.*;
import com.cobblemon.mod.common.api.spawning.detail.PokemonHerdSpawnDetail;
import com.cobblemon.mod.common.api.spawning.detail.PokemonSpawnDetail;
import com.cobblemon.mod.common.api.spawning.detail.SpawnDetail;
import com.cobblemon.mod.common.api.spawning.detail.SpawnPool;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Species;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import kotlin.ranges.IntRange;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * Typed read-only adapter for Cobblemon 1.8.4. Server methods must run on the
 * server thread; they read the active pool, never client resource JSON.
 */
public final class CobblemonData {
    private static final int MAX_RULES = 64;
    private static final int MAX_CLAUSES = 32;
    private static final int MAX_BIOMES = 512;
    private static final int MAX_FIELD_TEXT = 2048;
    private static final int MAX_INDEX_DETAILS = 50_000;
    private static final int MAX_INDEX_REFERENCES = 100_000;
    private static final int MAX_BIOME_ASSOCIATIONS = 2_000_000;
    private static final String SCOPE = "Active Cobblemon world-spawn rules. Conditions are configured requirements, "
        + "not guaranteed encounters. Dynamic modifiers, custom spawners and scripted mechanics may add restrictions "
        + "or other sources. Weights are relative configuration values, not encounter percentages.";
    private static SpawnPool indexedPool;
    private static int indexedSize = -1;
    private static Map<String, List<IndexedSpawn>> spawnIndex = Map.of();
    private static Map<String, Set<String>> biomeIndex = Map.of();
    private static boolean biomeIndexComplete;
    private static boolean indexTruncated;
    private static int opaqueDetails;

    private CobblemonData() {}

    public static List<DexData.SpeciesEntry> catalog() {
        List<DexData.SpeciesEntry> entries = new ArrayList<>();
        for (Species species : PokemonSpecies.getSpecies()) {
            Map<String, DexData.FormEntry> forms = new LinkedHashMap<>();
            FormData normal = species.getStandardForm();
            forms.put(normal.getName(), form(normal));
            for (FormData candidate : species.getForms()) forms.put(candidate.getName(), form(candidate));
            entries.add(new DexData.SpeciesEntry(species.getResourceIdentifier().toString(),
                Component.translatableWithFallback(species.getTranslationKey(), species.getName()).getString(), species.getTranslationKey(),
                species.getNationalPokedexNumber(), types(species.getTypes()),
                List.copyOf(forms.values()), species.getImplemented()));
        }
        entries.sort(Comparator.comparingInt(DexData.SpeciesEntry::dexNumber)
            .thenComparing(DexData.SpeciesEntry::id));
        return List.copyOf(entries);
    }

    private static DexData.FormEntry form(FormData form) {
        return new DexData.FormEntry(form.getName(), form.getAspects(), types(form.getTypes()));
    }

    private static List<String> types(Iterable<ElementalType> values) {
        List<String> names = new ArrayList<>();
        for (ElementalType type : values) names.add(type.getShowdownId());
        return List.copyOf(names);
    }

    /** Reads native persistent knowledge; this method never marks a species as seen or caught. */
    public static DexData.Progress serverProgress(ServerPlayer player, String speciesId) {
        ResourceLocation id = ResourceLocation.tryParse(speciesId);
        if (id == null) return DexData.Progress.UNKNOWN;
        try {
            return DexData.Progress.fromNativeName(Cobblemon.INSTANCE.getPlayerDataManager()
                .getPokedexData(player).getHighestKnowledgeForSpecies(id).name());
        } catch (RuntimeException | LinkageError unavailable) {
            return DexData.Progress.UNKNOWN;
        }
    }

    public static void invalidateSpawnIndex() {
        indexedPool = null;
        indexedSize = -1;
        spawnIndex = Map.of();
        biomeIndex = Map.of();
        biomeIndexComplete = false;
        indexTruncated = false;
        opaqueDetails = 0;
    }

    /** ID fragments or an exact #namespace:tag resolved against the running server registry. */
    public static Set<String> serverMatchesBiome(String query) {
        String wanted = DexSearch.normalize(query);
        if (wanted.length() > 128) return Set.of();
        ensureSpawnIndex();
        if (!biomeIndexComplete) throw new IllegalStateException("Spawn biome index exceeds its configured safety bounds");
        Set<String> matches = new LinkedHashSet<>();
        if (wanted.startsWith("#")) {
            ResourceLocation tagId = ResourceLocation.tryParse(wanted.substring(1));
            if (tagId == null) return Set.of();
            var server = ServerLifecycleHooks.getCurrentServer();
            if (server == null) throw new IllegalStateException("No authoritative server biome registry available");
            var registry = server.registryAccess().registryOrThrow(Registries.BIOME);
            var tag = registry.getTag(TagKey.create(Registries.BIOME, tagId));
            if (tag.isPresent()) {
                for (var biome : tag.get()) {
                    biome.unwrapKey().ifPresent(key -> matches.addAll(
                        biomeIndex.getOrDefault(key.location().toString(), Set.of())));
                }
            }
            return Set.copyOf(matches);
        }
        for (Map.Entry<String, Set<String>> entry : biomeIndex.entrySet()) {
            if (entry.getKey().contains(wanted)) matches.addAll(entry.getValue());
        }
        return Set.copyOf(matches);
    }

    public static DexData.SpawnReport serverSpawnReport(String speciesId) {
        ResourceLocation id = ResourceLocation.tryParse(speciesId);
        if (id == null || PokemonSpecies.getByIdentifier(id) == null) {
            return DexData.SpawnReport.unknown(speciesId, "Species is absent from the loaded server registry.");
        }
        try {
            ensureSpawnIndex();
            List<IndexedSpawn> found = spawnIndex.getOrDefault(id.toString(), List.of());
            List<DexData.SpawnRule> rules = new ArrayList<>();
            boolean truncated = indexTruncated || found.size() > MAX_RULES;
            for (IndexedSpawn indexed : found.stream().limit(MAX_RULES).toList()) {
                rules.add(rule(indexed));
            }
            String note = SCOPE;
            if (found.isEmpty()) note = "No matching entry in the loaded native world-spawn pool. "
                + "This does not prove this species is unobtainable. " + SCOPE;
            if (opaqueDetails != 0) note += " " + opaqueDetails
                + " pool entries use unenumerated/custom or random species sources.";
            if (truncated) note += " The display is bounded; some configured entries were omitted.";
            return new DexData.SpawnReport(id.toString(), DexData.Source.NATIVE, rules, truncated, note);
        } catch (RuntimeException | LinkageError unavailable) {
            return DexData.SpawnReport.unknown(speciesId,
                "The loaded server spawn API is unavailable (" + unavailable.getClass().getSimpleName() + ").");
        }
    }

    private static void ensureSpawnIndex() {
        SpawnPool pool = CobblemonSpawnPools.INSTANCE.getWORLD_SPAWN_POOL();
        if (pool == indexedPool && indexedSize == pool.getDetails().size()) return;
        Map<String, List<IndexedSpawn>> next = new LinkedHashMap<>();
        int handled = 0;
        int references = 0;
        int opaque = 0;
        boolean limited = pool.getDetails().size() > MAX_INDEX_DETAILS;
        for (SpawnDetail detail : pool.getDetails()) {
            if (handled++ >= MAX_INDEX_DETAILS || references >= MAX_INDEX_REFERENCES) {
                limited = true;
                break;
            }
            if (detail instanceof PokemonSpawnDetail pokemon) {
                references++;
                if (!add(next, new IndexedSpawn(detail, pokemon.getPokemon(),
                    range(pokemon.getLevelRange()), false))) opaque++;
            } else if (detail instanceof PokemonHerdSpawnDetail herd) {
                for (PokemonHerdSpawnDetail.Herdable member : herd.getHerdablePokemon()) {
                    if (references++ >= MAX_INDEX_REFERENCES) {
                        limited = true;
                        break;
                    }
                    if (!add(next, new IndexedSpawn(detail, member.getPokemon(),
                        range(member.getLevelRange() != null ? member.getLevelRange() : herd.getLevelRange()), true))) opaque++;
                }
            } else {
                opaque++;
            }
        }
        next.replaceAll((key, values) -> List.copyOf(values));
        spawnIndex = Map.copyOf(next);
        Map<String, Set<String>> byBiome = new LinkedHashMap<>();
        int associations = 0;
        boolean biomeComplete = !limited;
        biomeBuild:
        for (var entry : spawnIndex.entrySet()) {
            for (IndexedSpawn spawn : entry.getValue()) {
                for (ResourceLocation biome : spawn.detail().getValidBiomes()) {
                    if (associations++ >= MAX_BIOME_ASSOCIATIONS) {
                        biomeComplete = false;
                        break biomeBuild;
                    }
                    byBiome.computeIfAbsent(biome.toString(), unused -> new LinkedHashSet<>()).add(entry.getKey());
                }
            }
        }
        byBiome.replaceAll((key, values) -> Set.copyOf(values));
        biomeIndex = Map.copyOf(byBiome);
        biomeIndexComplete = biomeComplete;
        indexedPool = pool;
        indexedSize = pool.getDetails().size();
        indexTruncated = limited;
        opaqueDetails = opaque;
    }

    private static boolean add(Map<String, List<IndexedSpawn>> index, IndexedSpawn spawn) {
        String name = spawn.properties().getSpecies();
        if (name == null || name.equalsIgnoreCase("random")) return false;
        String canonical = name.contains(":") ? name : "cobblemon:" + name;
        ResourceLocation id = ResourceLocation.tryParse(canonical.toLowerCase(Locale.ROOT));
        if (id == null || PokemonSpecies.getByIdentifier(id) == null) return false;
        index.computeIfAbsent(id.toString(), unused -> new ArrayList<>()).add(spawn);
        return true;
    }

    private static DexData.SpawnRule rule(IndexedSpawn indexed) {
        SpawnDetail detail = indexed.detail();
        List<DexData.ConditionClause> positive = clauses(detail.getConditions());
        List<DexData.ConditionClause> negative = clauses(detail.getAnticonditions());
        CompositeSpawningCondition composite = detail.getCompositeCondition();
        List<DexData.ConditionClause> extraPositive = composite == null ? List.of() : clauses(composite.getConditions());
        List<DexData.ConditionClause> extraNegative = composite == null ? List.of() : clauses(composite.getAnticonditions());
        List<String> notes = new ArrayList<>();
        boolean partial = detail.getConditions().size() > MAX_CLAUSES
            || detail.getAnticonditions().size() > MAX_CLAUSES
            || detail.getValidBiomes().size() > MAX_BIOMES;
        if (composite != null && (composite.getConditions().size() > MAX_CLAUSES
            || composite.getAnticonditions().size() > MAX_CLAUSES)) partial = true;
        partial |= positive.stream().anyMatch(DexData.ConditionClause::partial)
            || negative.stream().anyMatch(DexData.ConditionClause::partial)
            || extraPositive.stream().anyMatch(DexData.ConditionClause::partial)
            || extraNegative.stream().anyMatch(DexData.ConditionClause::partial);
        if (!detail.getWeightMultipliers().isEmpty()) {
            partial = true;
            notes.add("Dynamic weight multipliers are present; no encounter chance is calculated.");
        }
        if (indexed.herd()) {
            partial = true;
            notes.add("Herd member; role, per-herd limits and relative member weights also apply. "
                + "Displayed level is the configured range; herd offsets and dynamic level rules may change it.");
        }
        if (detail.getPercentage() >= 0) {
            notes.add("A native percentage selector is configured; it is not an overall encounter probability.");
        }
        if (partial) notes.add("Partial conditions view. Additional or truncated requirements may apply.");
        String level = indexed.properties().getLevel() != null
            ? indexed.properties().getLevel().toString() : indexed.level();
        return new DexData.SpawnRule(text(detail.getId()), text(indexed.properties().asString(" ")),
            text(detail.getBucket()), text(detail.getSpawnablePositionType().getName()),
            level, Float.isFinite(detail.getWeight()) && detail.getWeight() >= 0
                ? Float.toString(detail.getWeight()) : "unspecified",
            positive, negative, extraPositive, extraNegative,
            detail.getValidBiomes().stream().map(Object::toString).sorted().limit(MAX_BIOMES).toList(),
            partial, notes);
    }

    private static List<DexData.ConditionClause> clauses(List<? extends SpawningCondition<?>> input) {
        return input.stream().limit(MAX_CLAUSES).map(CobblemonData::clause).toList();
    }

    private static DexData.ConditionClause clause(SpawningCondition<?> condition) {
        Map<String, String> fields = new LinkedHashMap<>();
        put(fields, "Dimensions", list(condition.getDimensions()));
        put(fields, "Biomes / tags", registryList(condition.getBiomes()));
        put(fields, "Time ticks", ranges(condition.getTimeRange()));
        put(fields, "Moon phases", ranges(condition.getMoonPhase()));
        put(fields, "Raining", condition.isRaining());
        put(fields, "Thundering", condition.isThundering());
        put(fields, "Can see sky", condition.getCanSeeSky());
        put(fields, "Minimum X", condition.getMinX());
        put(fields, "Maximum X", condition.getMaxX());
        put(fields, "Minimum Y", condition.getMinY());
        put(fields, "Maximum Y", condition.getMaxY());
        put(fields, "Minimum Z", condition.getMinZ());
        put(fields, "Maximum Z", condition.getMaxZ());
        put(fields, "Minimum light", condition.getMinLight());
        put(fields, "Maximum light", condition.getMaxLight());
        put(fields, "Minimum sky light", condition.getMinSkyLight());
        put(fields, "Maximum sky light", condition.getMaxSkyLight());
        put(fields, "Slime chunk", condition.isSlimeChunk());
        put(fields, "Poke Snack", condition.isPokeSnack());
        put(fields, "Markers (any)", list(condition.getMarkers()));
        if (condition.getStructures() != null) {
            put(fields, "Structures (any)", condition.getStructures().stream()
                .map(e -> e.map(Object::toString, tag -> "#" + tag.location()))
                .collect(Collectors.joining(", ")));
        }
        if (condition instanceof AreaTypeSpawningCondition<?> area) {
            put(fields, "Minimum clearance", area.getMinHeight());
            put(fields, "Maximum clearance", area.getMaxHeight());
            put(fields, "Nearby blocks (any)", registryList(area.getNeededNearbyBlocks()));
        }
        if (condition instanceof GroundedTypeSpawningCondition<?> ground) {
            put(fields, "Base blocks (any)", registryList(ground.getNeededBaseBlocks()));
        }
        if (condition instanceof SeafloorTypeSpawningCondition<?> seabed) {
            put(fields, "Base blocks (any)", registryList(seabed.getNeededBaseBlocks()));
        }
        if (condition instanceof SubmergedTypeSpawningCondition<?> submerged) {
            put(fields, "Minimum depth", submerged.getMinDepth());
            put(fields, "Maximum depth", submerged.getMaxDepth());
            put(fields, "Fluid source", submerged.getFluidIsSource());
            put(fields, "Fluid", registry(submerged.getFluid()));
        }
        if (condition instanceof SurfaceTypeSpawningCondition<?> surface) {
            put(fields, "Minimum depth", surface.getMinDepth());
            put(fields, "Maximum depth", surface.getMaxDepth());
            put(fields, "Fluid", registry(surface.getFluid()));
        }
        if (condition instanceof FishingSpawningCondition fishing) {
            put(fields, "Rod", registry(fishing.getRod()));
            put(fields, "Rod type", fishing.getRodType());
            put(fields, "Bait", fishing.getBait());
            put(fields, "Minimum lure", fishing.getMinLureLevel());
            put(fields, "Maximum lure", fishing.getMaxLureLevel());
            put(fields, "Nearby blocks (any)", registryList(fishing.getNeededNearbyBlocks()));
        }
        String className = condition.getClass().getName();
        boolean partial = !Set.of(BasicSpawningCondition.class, AreaSpawningCondition.class,
            GroundedSpawningCondition.class, SeafloorSpawningCondition.class,
            SubmergedSpawningCondition.class, SurfaceSpawningCondition.class,
            FishingSpawningCondition.class).contains(condition.getClass());
        if (!condition.getAppendages().isEmpty()) {
            partial = true;
            put(fields, "Additional requirements (not evaluated)", condition.getAppendages().stream()
                .map(value -> value.getClass().getSimpleName()).distinct().collect(Collectors.joining(", ")));
        }
        if (fields.values().stream().anyMatch(value -> value.contains("[unknown") || value.endsWith("…"))) partial = true;
        if (partial) put(fields, "Coverage", "Additional or truncated conditions may apply");
        return new DexData.ConditionClause(className.substring(className.lastIndexOf('.') + 1), fields, partial);
    }

    private static String registry(RegistryLikeCondition<?> condition) {
        if (condition == null) return null;
        if (condition instanceof RegistryLikeIdentifierCondition<?> id) return id.getIdentifier().toString();
        if (condition instanceof RegistryLikeTagCondition<?> tag) return "#" + tag.getTag().location();
        return "[unknown registry condition: " + condition.getClass().getSimpleName() + "]";
    }

    private static String registryList(Collection<? extends RegistryLikeCondition<?>> values) {
        return values == null || values.isEmpty() ? null
            : values.stream().map(CobblemonData::registry).sorted().collect(Collectors.joining(", "));
    }

    private static String list(Collection<?> values) {
        return values == null || values.isEmpty() ? null
            : values.stream().map(Object::toString).sorted().collect(Collectors.joining(", "));
    }

    private static String range(IntRange range) {
        return range == null ? "unspecified / derived" : range.getFirst() + "–" + range.getLast();
    }

    private static String ranges(IntRanges ranges) {
        return ranges == null ? null : ranges.getRanges().stream().map(CobblemonData::range)
            .collect(Collectors.joining(" or "));
    }

    private static void put(Map<String, String> fields, String key, Object value) {
        if (value != null && !value.toString().isBlank()) fields.put(key, text(value.toString()));
    }

    private static String text(String text) {
        if (text == null) return "unknown";
        String clean = text.replaceAll("[\\p{Cntrl}&&[^\\n]]", " ");
        return clean.length() > MAX_FIELD_TEXT ? clean.substring(0, MAX_FIELD_TEXT - 1) + "…" : clean;
    }

    private record IndexedSpawn(SpawnDetail detail, PokemonProperties properties, String level, boolean herd) {}
}
