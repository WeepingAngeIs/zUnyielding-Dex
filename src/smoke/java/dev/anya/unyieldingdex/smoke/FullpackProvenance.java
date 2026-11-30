package dev.anya.unyieldingdex.smoke;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLLoader;

/**
 * CI-only activation gate. Reads the preparer's public metadata report, never the
 * pack's configuration or player data. No client classes are referenced here.
 */
final class FullpackProvenance {
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    // Match the preparer's per-artifact cap; the pinned ReactiveMusic JAR alone
    // is 294,837,148 bytes. Hashing remains streamed through a small buffer.
    private static final long MAX_INSPECTED_FILE_BYTES = 512L * 1024 * 1024;
    private static final List<String> CONTENT_IDS = List.of(
        "biomesoplenty", "mega_showdown", "globalpacks", "uwudimension");
    private static final List<String> RENDERER_IDS = List.of(
        "ixeris", "sodium", "sodium_extra", "iris", "reeses_sodium_options", "sspb");
    private static final String IXERIS_SHA256 = "5eb9504cd247709ca398aecef88aeaf6af5036da5000aaa935eaa94d6f6ef065";
    private final JsonObject provenance;
    private final String filename;
    private final String sha256;

    private FullpackProvenance(JsonObject provenance, String filename, String sha256) {
        this.provenance = provenance;
        this.filename = filename;
        this.sha256 = sha256;
    }

    static FullpackProvenance load() throws IOException {
        String configured = System.getProperty("unyieldingdex.smoke.provenance", "");
        if (configured.isBlank()) throw new IOException("Fullpack fixture has no explicit provenance path");
        Path path = Path.of(configured);
        if (!path.isAbsolute()) throw new IOException("Fullpack provenance path must be absolute");
        long size = Files.size(path);
        if (size < 2 || size > MAX_BYTES) throw new IOException("Fullpack provenance exceeds the inspection limit");
        byte[] bytes;
        try (var input = Files.newInputStream(path)) {
            bytes = input.readNBytes(MAX_BYTES + 1);
        }
        if (bytes.length > MAX_BYTES) throw new IOException("Fullpack provenance grew beyond the inspection limit");
        JsonObject document = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
        if (document.get("schema").getAsInt() != 1) throw new IOException("Unsupported fullpack provenance schema");
        try {
            String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            return new FullpackProvenance(document, path.getFileName().toString(), digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IOException("SHA-256 unavailable", impossible);
        }
    }

    boolean verifyMods(String side, Map<String, Object> report, List<Map<String, Object>> checks) {
        if (!side.equals("client") && !side.equals("server")) throw new IllegalArgumentException("Unknown fixture side");
        JsonObject source = object(provenance, "source");
        Map<String, Object> identity = new LinkedHashMap<>();
        identity.put("file", filename);
        identity.put("sha256", sha256);
        identity.put("side", side);
        identity.put("source_project_id", source.get("project_id").getAsInt());
        identity.put("source_file_id", source.get("file_id").getAsInt());
        identity.put("source_archive_sha256", text(source, "sha256"));
        identity.put("manifest_version", text(source, "manifest_version"));
        report.put("fullpack_provenance", identity);
        boolean ready = provenance.get("runtime_ready").getAsBoolean()
            && text(provenance, "preparation_status").equals("ready");
        check(checks, "fullpack-preparation-ready", ready,
            "The exact bounded provenance file is identified by SHA-256; preparation must have succeeded");
        if (!ready) return false;
        boolean runtimeEnvironmentVerified = verifyRuntimeEnvironment(side, report, checks);

        Map<String, String> loaded = new TreeMap<>();
        ModList.get().getMods().forEach(mod -> loaded.put(mod.getModId(), mod.getVersion().toString()));
        report.put("loaded_mod_versions", loaded);
        Map<String, String> expected = new TreeMap<>();
        Map<String, List<String>> expectedSources = new TreeMap<>();
        List<Map<String, Object>> uncertain = new ArrayList<>();
        List<Map<String, Object>> serviceLibraries = new ArrayList<>();
        List<Map<String, Object>> bundledObservations = new ArrayList<>();
        List<Map<String, Object>> sideExcluded = new ArrayList<>();
        List<Map<String, Object>> optimizerRenames = new ArrayList<>();
        Map<String, String> provenOptimizerDisabled = new TreeMap<>();
        boolean optimizerPolicyVerified = verifyOptimizerPolicy(report, checks);
        int stagedArtifacts = 0, providedArtifacts = 0, omittedArtifacts = 0;
        for (JsonElement element : array(provenance, "manifest_entries", 2000)) {
            JsonObject entry = element.getAsJsonObject();
            String status = text(entry, "status");
            if (status.equals("explicitly_omitted")) { omittedArtifacts++; continue; }
            if (!status.equals("resolved") && !status.equals("provided_by_classpath")) {
                throw new IllegalStateException("Ready provenance contains an unresolved manifest entry");
            }
            boolean provided = status.equals("provided_by_classpath");
            JsonObject metadata = provided ? object(entry, "runtime_metadata") : entry;
            if (!text(metadata, "kind").equals("mod")) continue;
            String coordinate = entry.get("project_id").getAsInt() + "/" + entry.get("file_id").getAsInt();
            List<String> sides = strings(array(entry, "runtime_sides", 2));
            if (!sides.contains(side)) {
                sideExcluded.add(Map.of("artifact", coordinate, "runtime_sides", sides));
                continue;
            }
            if (provided) providedArtifacts++; else stagedArtifacts++;
            String metadataPath = text(metadata, "metadata_path");
            boolean toml = metadataPath.equals("META-INF/neoforge.mods.toml") || metadataPath.equals("META-INF/mods.toml");
            boolean library = text(metadata, "fml_mod_type").equals("LIBRARY");
            boolean ixerisWrapper = entry.get("project_id").getAsInt() == 1285307
                && entry.get("file_id").getAsInt() == 8904022
                && text(entry, "sha256").equals(IXERIS_SHA256);
            boolean renamedByOptimizer = side.equals("server") && observeOptimizerRename(
                entry, coordinate, optimizerPolicyVerified, optimizerRenames);
            JsonArray declared = optionalArray(metadata, "mods", 128);
            for (JsonElement declaration : declared) {
                JsonObject mod = declaration.getAsJsonObject();
                String id = text(mod, "id"), version = text(mod, "version");
                if (ixerisWrapper && id.equals("ixeris_dummy")) {
                    serviceLibraries.add(observation(coordinate, id, version, loaded,
                        "Exact pinned Ixeris service wrapper declaration; require its inspected nested ixeris game mod instead"));
                } else if (library) {
                    serviceLibraries.add(observation(coordinate, id, version, loaded,
                        "FMLModType=LIBRARY declaration belongs to the service layer, not necessarily ModList; actual game identities are checked separately"));
                } else if (toml) {
                    require(expected, expectedSources, id, version, coordinate + " top-level TOML");
                    if (renamedByOptimizer) provenOptimizerDisabled.put(id, coordinate);
                } else {
                    uncertain.add(observation(coordinate, id, version, loaded,
                        "Non-NeoForge top-level metadata; no unverified Fabric alias or exact runtime-version equivalence assumed"));
                }
            }
            if (declared.isEmpty()) {
                serviceLibraries.add(Map.of("artifact", coordinate, "metadata_path", metadataPath,
                    "reason", "No declared top-level game-mod identity; no fabricated ModList ID",
                    "artifact_sha256", text(entry, provided ? "runtime_sha256" : "sha256")));
            }
            for (JsonElement nestedElement : optionalArray(metadata, "embedded_libraries", 128)) {
                JsonObject nested = nestedElement.getAsJsonObject();
                for (JsonElement declaration : optionalArray(nested, "mods", 128)) {
                    JsonObject mod = declaration.getAsJsonObject();
                    String id = text(mod, "id"), version = text(mod, "version");
                    bundledObservations.add(observation(coordinate, id, version, loaded,
                        "Bundled declaration only: Jar-in-Jar selection may choose another compatible artifact; exact equality is not asserted here"));
                }
            }
            int project = entry.get("project_id").getAsInt();
            if (project == 351264) requireNested(metadata, "kotlinforforge", coordinate, expected, expectedSources);
            if (project == 394468) requireNested(metadata, "sodium", coordinate, expected, expectedSources);
            if (ixerisWrapper) requireNested(metadata, "ixeris", coordinate, expected, expectedSources);
        }

        JsonObject sets = object(provenance, "runtime_mod_sets");
        boolean complete = stagedArtifacts == sets.get(side + "_artifacts").getAsInt()
            && providedArtifacts == sets.get("baseline_classpath_artifacts").getAsInt()
            && stagedArtifacts > 0 && expected.size() >= 100;
        check(checks, "fullpack-provenance-mod-set", complete,
            "Expected " + stagedArtifacts + " staged " + side + " artifacts and " + providedArtifacts
                + " provided dependencies; " + expected.size() + " concrete game-mod identities");

        List<String> missing = new ArrayList<>();
        List<Map<String, String>> mismatched = new ArrayList<>();
        List<Map<String, String>> unresolvedVersions = new ArrayList<>();
        List<Map<String, String>> effectiveOptimizerExclusions = new ArrayList<>();
        for (var entry : expected.entrySet()) {
            String id = entry.getKey(), version = entry.getValue(), actual = loaded.get(id);
            if (actual == null && provenOptimizerDisabled.containsKey(id)) {
                effectiveOptimizerExclusions.add(Map.of("id", id, "artifact", provenOptimizerDisabled.get(id),
                    "expected_version", version,
                    "reason", "Pinned pack policy and actual regular renamed .jar.client with matching SHA-256; original .jar absent"));
            } else if (actual == null) {
                missing.add(id);
            }
            if (!knownVersion(version)) {
                unresolvedVersions.add(Map.of("id", id, "declared_version", version,
                    "actual_version", actual == null ? "absent" : actual,
                    "reason", "Inspected metadata did not resolve a version; presence required, exact equality unverified"));
            } else if (actual != null && !version.equals(actual)) {
                mismatched.add(Map.of("id", id, "expected", version, "actual", actual));
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("expected_versions", expected);
        result.put("expectation_sources", expectedSources);
        result.put("loaded_mod_count", loaded.size());
        result.put("expected_identity_count", expected.size());
        result.put("staged_artifact_count", stagedArtifacts);
        result.put("provided_artifact_count", providedArtifacts);
        result.put("explicit_omission_count", omittedArtifacts);
        result.put("excluded_on_this_side", sideExcluded);
        result.put("pack_optimizer_rename_observations", optimizerRenames);
        result.put("effective_pack_optimizer_exclusions", effectiveOptimizerExclusions);
        result.put("effective_pack_optimizer_excluded_ids", effectiveOptimizerExclusions.stream().map(row -> row.get("id")).toList());
        result.put("effective_pack_optimizer_excluded_identity_count", effectiveOptimizerExclusions.size());
        result.put("effective_pack_optimizer_excluded_artifact_count", effectiveOptimizerExclusions.stream()
            .map(row -> row.get("artifact")).distinct().count());
        result.put("missing_required_ids", missing);
        result.put("version_mismatches", mismatched);
        result.put("unresolved_version_checks", unresolvedVersions);
        result.put("service_or_library_declarations", serviceLibraries);
        result.put("uncertain_metadata_or_aliases", uncertain);
        result.put("bundled_declarations_observed_without_exact_selection_claim", bundledObservations);
        report.put("fullpack_mod_activation", result);
        check(checks, "fullpack-required-mod-identities", missing.isEmpty(),
            missing.isEmpty() ? "Every expected " + side + " game-mod identity is active or explicitly proven disabled by the pinned server pack policy; "
                + effectiveOptimizerExclusions.size() + " rename-proven exclusions recorded" : "Missing expected IDs: " + missing);
        check(checks, "fullpack-known-mod-versions", mismatched.isEmpty(),
            mismatched.isEmpty() ? "Every active expected ID with a resolved version matches; unresolved placeholders and proven-disabled server artifacts are reported separately"
                : "Version mismatches: " + mismatched);
        boolean content = CONTENT_IDS.stream().allMatch(id -> expected.containsKey(id) && loaded.containsKey(id));
        check(checks, "fullpack-content-mods-active", content,
            "Provenance and runtime must both contain representative content IDs: " + CONTENT_IDS);
        boolean renderers = !side.equals("client")
            || RENDERER_IDS.stream().allMatch(id -> expected.containsKey(id) && loaded.containsKey(id));
        if (side.equals("client")) check(checks, "fullpack-original-renderers-active", renderers,
            "All six retained renderer/input game IDs must actually be loaded: " + RENDERER_IDS);
        return runtimeEnvironmentVerified && optimizerPolicyVerified && complete && missing.isEmpty()
            && mismatched.isEmpty() && content && renderers;
    }

    private static boolean verifyRuntimeEnvironment(String side, Map<String, Object> report,
                                                     List<Map<String, Object>> checks) {
        // FML 4.0.44 explicitly supports this property in FMLEnvironment. The
        // actual launch handler remains a dev handler, preserving its locators.
        // This must never be represented as an installed production launch.
        String target = FMLLoader.launcherHandlerName();
        boolean environmentProduction = FMLEnvironment.production;
        boolean loaderProduction = FMLLoader.isProduction();
        String configured = System.getProperty("production", "absent");
        String expectedTarget = side.equals("client") ? "forgeclientdev" : "forgeserverdev";
        Map<String, Object> environment = new LinkedHashMap<>();
        environment.put("launch_handler", target);
        environment.put("dist", FMLEnvironment.dist.name());
        environment.put("fml_environment_production", environmentProduction);
        environment.put("fml_loader_production", loaderProduction);
        environment.put("production_system_property", configured);
        environment.put("scope", "NeoForge development launch with the loader-supported production environment flag for unmodified published mod JARs; not an installed or packaged production launcher");
        report.put("fullpack_runtime_environment", environment);
        report.put("runtime_scope", environment.get("scope"));
        boolean verified = environmentProduction && !loaderProduction && configured.equals("true")
            && expectedTarget.equals(target);
        check(checks, "fullpack-production-mod-branches-with-dev-launcher", verified,
            "Require FMLEnvironment.production=true, FMLLoader.isProduction=false and the explicit " + expectedTarget
                + " handler; release-mod branches and development launch infrastructure are reported separately");
        return verified;
    }

    private boolean verifyOptimizerPolicy(Map<String, Object> report, List<Map<String, Object>> checks) {
        JsonObject policy = object(provenance, "mods_optimizer_policy");
        JsonObject database = object(policy, "source_database");
        JsonObject override = object(policy, "source_override");
        JsonObject configuration = object(policy, "configuration");
        boolean expectedPaths = text(database, "runtime_path").equals("config/mods_optimizer/mods-database.json")
            && text(override, "runtime_path").equals("config/mods_optimizer/mods-database-override.json")
            && text(configuration, "runtime_path").equals("config/mods_optimizer/config.toml");
        if (!expectedPaths) throw new IllegalStateException("Unexpected pack optimizer policy file paths");
        int project = policy.get("project_id").getAsInt(), file = policy.get("file_id").getAsInt();
        if (project != 947247 || file != 7330072) throw new IllegalStateException("Unreviewed pack optimizer engine pin");
        FileEvidence engine = inspectFile(Path.of("mods", "cf-" + project + "-" + file + ".jar"));
        FileEvidence actualDatabase = inspectFile(Path.of(text(database, "runtime_path")));
        FileEvidence actualOverride = inspectFile(Path.of(text(override, "runtime_path")));
        FileEvidence actualConfiguration = inspectFile(Path.of(text(configuration, "runtime_path")));
        boolean verified = !policy.get("remote_database_updates").getAsBoolean()
            && engine.matches(text(policy, "artifact_sha256"))
            && actualDatabase.matches(text(database, "sha256"))
            && actualOverride.matches(text(override, "sha256"))
            && actualConfiguration.matches(text(configuration, "effective_sha256"));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("verified", verified);
        result.put("remote_database_updates", policy.get("remote_database_updates").getAsBoolean());
        result.put("expected_engine_sha256", text(policy, "artifact_sha256"));
        result.put("expected_database_sha256", text(database, "sha256"));
        result.put("expected_override_sha256", text(override, "sha256"));
        result.put("expected_effective_config_sha256", text(configuration, "effective_sha256"));
        result.put("engine", engine);
        result.put("database", actualDatabase);
        result.put("override", actualOverride);
        result.put("configuration", actualConfiguration);
        result.put("reviewed_client_ids", strings(array(policy, "matched_client_ids", 512)));
        result.put("reviewed_metadata_candidates", metadataEvidenceRows(policy));
        result.put("reviewed_alias_candidates", aliasEvidenceRows(policy));
        result.put("scope", "Inspected files only, with no configuration contents emitted. Classification alone never excuses an absent mod; the exact renamed artifact must also be observed on the server.");
        report.put("fullpack_pack_optimizer_policy", result);
        check(checks, "fullpack-pack-optimizer-policy-pinned", verified,
            "The reviewed optimizer engine, archived database, archived override and remote-updates-disabled config must retain their prepared hashes");
        return verified;
    }

    private boolean observeOptimizerRename(JsonObject entry, String coordinate, boolean policyVerified,
                                            List<Map<String, Object>> observations) {
        if (!entry.has("pack_optimizer")) return false;
        JsonObject candidate = object(entry, "pack_optimizer");
        if (!candidate.get("server_disable_candidate").getAsBoolean()) return false;
        JsonObject policy = object(provenance, "mods_optimizer_policy");
        int project = entry.get("project_id").getAsInt(), file = entry.get("file_id").getAsInt();
        String basename = "cf-" + project + "-" + file + ".jar";
        String expectedPath = "run-fullpack-server/mods/" + basename + ".client";
        List<String> matched = strings(array(candidate, "matched_ids", 128));
        Set<String> reviewed = new LinkedHashSet<>(strings(array(policy, "matched_client_ids", 512)));
        String classificationSource = text(candidate, "classification_source");
        List<Map<String, Object>> classificationEvidence = new ArrayList<>();
        boolean reviewedSource;
        if (classificationSource.equals("archived_pack_database")) {
            reviewedSource = reviewed.containsAll(matched);
        } else if (classificationSource.equals("archived_pack_database_alias")) {
            reviewedSource = true;
            for (String id : matched) {
                List<JsonObject> matches = new ArrayList<>();
                for (JsonElement element : array(policy, "reviewed_alias_candidates", 16)) {
                    JsonObject row = element.getAsJsonObject();
                    if (text(row, "id").equals(id) && row.get("project_id").getAsInt() == project
                        && row.get("file_id").getAsInt() == file
                        && text(row, "sha256").equals(text(entry, "sha256"))) matches.add(row);
                }
                if (matches.size() != 1 || !reviewedSameJarAlias(matches.getFirst())) {
                    reviewedSource = false;
                } else {
                    classificationEvidence.add(aliasEvidence(matches.getFirst()));
                }
            }
        } else if (classificationSource.equals("pinned_mod_metadata")) {
            reviewedSource = true;
            for (String id : matched) {
                List<JsonObject> matches = new ArrayList<>();
                for (JsonElement element : array(policy, "reviewed_metadata_candidates", 128)) {
                    JsonObject row = element.getAsJsonObject();
                    if (text(row, "id").equals(id) && row.get("project_id").getAsInt() == project
                        && row.get("file_id").getAsInt() == file
                        && text(row, "sha256").equals(text(entry, "sha256"))) matches.add(row);
                }
                if (matches.size() != 1 || !reviewedMetadataField(matches.getFirst(), id)) {
                    reviewedSource = false;
                } else {
                    classificationEvidence.add(metadataEvidence(matches.getFirst()));
                }
            }
        } else {
            reviewedSource = false;
        }
        Set<String> declared = new LinkedHashSet<>();
        for (JsonElement element : optionalArray(entry, "mods", 128)) declared.add(text(element.getAsJsonObject(), "id"));
        boolean reviewedCandidate = text(candidate, "classification").equals("client")
            && !matched.isEmpty() && reviewedSource && declared.containsAll(matched)
            && text(candidate, "database_sha256").equals(text(object(policy, "source_database"), "sha256"))
            && text(candidate, "override_sha256").equals(text(object(policy, "source_override"), "sha256"))
            && text(candidate, "expected_server_renamed_path").equals(expectedPath)
            && text(candidate, "expected_sha256").equals(text(entry, "sha256"));
        if (!reviewedCandidate) throw new IllegalStateException("Unverified pack optimizer disable candidate: " + coordinate);
        Path original = Path.of("mods", basename);
        FileEvidence renamed = inspectFile(Path.of("mods", basename + ".client"));
        boolean originalAbsent = !Files.exists(original, LinkOption.NOFOLLOW_LINKS);
        boolean verified = policyVerified && originalAbsent && renamed.matches(text(entry, "sha256"));
        observations.add(Map.of("artifact", coordinate, "matched_reviewed_client_ids", matched,
            "expected_sha256", text(entry, "sha256"), "original_jar_absent", originalAbsent,
            "renamed_file", renamed, "verified_disable_evidence", verified,
            "classification_source", classificationSource, "classification_evidence", classificationEvidence));
        return verified;
    }

    private static boolean reviewedSameJarAlias(JsonObject row) {
        // One reviewed, merged artifact carries two loader identities. The
        // provider uses its Fabric identity for the archived database lookup;
        // NeoForge uses its own TOML identity. This is not a general ID alias.
        return text(row, "id").equals("betterbiomereblend")
            && text(row, "provider_id").equals("betterbiomeblend")
            && row.get("project_id").getAsInt() == 1018276
            && row.get("file_id").getAsInt() == 6386138
            && text(row, "sha256").equals("5f632bf837b9b3c28eeaa4182fef6b24634a492e793ca98e7ba1ec0ffbb11083")
            && text(row, "runtime_metadata_path").equals("META-INF/neoforge.mods.toml")
            && text(row, "provider_metadata_path").equals("fabric.mod.json")
            && text(row, "database_id").equals("betterbiomeblend")
            && text(row, "database_classification").equals("client");
    }

    private static List<Map<String, Object>> aliasEvidenceRows(JsonObject policy) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (JsonElement element : array(policy, "reviewed_alias_candidates", 16)) {
            result.add(aliasEvidence(element.getAsJsonObject()));
        }
        return result;
    }

    private static Map<String, Object> aliasEvidence(JsonObject row) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("project_id", row.get("project_id").getAsInt());
        result.put("file_id", row.get("file_id").getAsInt());
        for (String key : List.of("id", "provider_id", "sha256", "runtime_metadata_path", "provider_metadata_path",
            "database_id", "database_classification", "source_url", "observed_run_url", "rationale")) {
            result.put(key, text(row, key));
        }
        return result;
    }

    private static boolean reviewedMetadataField(JsonObject row, String id) {
        String path = text(row, "metadata_path"), field = text(row, "field"), value = text(row, "value");
        // These reproduce the reviewed pack provider's interpretation only. A
        // dependency-side field does not establish universal physical-side support.
        return path.equals("fabric.mod.json") && field.equals("environment") && value.equals("client")
            || (path.equals("META-INF/mods.toml") || path.equals("META-INF/neoforge.mods.toml"))
                && field.equals("dependencies." + id + "[0].side") && value.equals("CLIENT")
                && Set.of("minecraft", "forge", "neoforge").contains(text(row, "platform_dependency"));
    }

    private static List<Map<String, Object>> metadataEvidenceRows(JsonObject policy) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (JsonElement element : array(policy, "reviewed_metadata_candidates", 128)) {
            result.add(metadataEvidence(element.getAsJsonObject()));
        }
        return result;
    }

    private static Map<String, Object> metadataEvidence(JsonObject row) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("project_id", row.get("project_id").getAsInt());
        result.put("file_id", row.get("file_id").getAsInt());
        for (String key : List.of("id", "sha256", "metadata_path", "field", "value", "platform_dependency",
            "source_url", "provider_source_url", "observed_run_url", "rationale")) result.put(key, text(row, key));
        return result;
    }

    private record FileEvidence(String path, boolean exists, boolean regular_no_follow,
                                long bytes, String sha256, String inspection_error) {
        boolean matches(String expected) {
            return regular_no_follow && inspection_error.isEmpty() && expected.matches("[0-9a-f]{64}") && sha256.equals(expected);
        }
    }

    private static FileEvidence inspectFile(Path path) {
        boolean exists = Files.exists(path, LinkOption.NOFOLLOW_LINKS);
        boolean regular = Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS);
        if (!regular) return new FileEvidence(path.toString(), exists, false, 0, "", "Absent or not a regular no-follow file");
        try {
            long size = Files.size(path);
            if (size > MAX_INSPECTED_FILE_BYTES) {
                return new FileEvidence(path.toString(), true, true, size, "", "File exceeds the bounded inspection limit");
            }
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long read = 0;
            try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
                byte[] buffer = new byte[16 * 1024];
                for (int count; (count = input.read(buffer)) >= 0;) {
                    read += count;
                    if (read > MAX_INSPECTED_FILE_BYTES) throw new IOException("File grew beyond the inspection limit");
                    digest.update(buffer, 0, count);
                }
            }
            if (read != size) throw new IOException("File changed during inspection");
            return new FileEvidence(path.toString(), true, true, size, HexFormat.of().formatHex(digest.digest()), "");
        } catch (IOException | NoSuchAlgorithmException failure) {
            return new FileEvidence(path.toString(), true, regular, 0, "", failure.getClass().getSimpleName());
        }
    }

    boolean verifyClientResources(String phase, List<String> active, Map<String, Object> report,
                                  List<Map<String, Object>> checks) {
        List<String> expectedFiles = new ArrayList<>(), expectedBuiltin = new ArrayList<>();
        for (JsonElement element : array(provenance, "selected_resource_packs", 512)) {
            JsonObject pack = element.getAsJsonObject();
            String id = text(pack, "id");
            if (id.startsWith("file/")) {
                if (!text(pack, "status").equals("staged")) {
                    throw new IllegalStateException("A selected file resource pack was not staged: " + id);
                }
                expectedFiles.add(id);
            } else {
                expectedBuiltin.add(id);
            }
        }
        Set<String> present = new LinkedHashSet<>(active);
        List<String> missingFiles = expectedFiles.stream().filter(id -> !present.contains(id)).toList();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("actual_resource_manager_stack", List.copyOf(active));
        result.put("expected_staged_file_packs", expectedFiles);
        result.put("missing_staged_file_packs", missingFiles);
        result.put("expected_builtin_or_generated_packs", expectedBuiltin);
        result.put("active_expected_builtin_or_generated_packs", expectedBuiltin.stream().filter(present::contains).toList());
        result.put("missing_expected_builtin_or_generated_packs", expectedBuiltin.stream().filter(id -> !present.contains(id)).toList());
        result.put("actual_builtin_or_generated_packs", active.stream().filter(id -> !id.startsWith("file/")).toList());
        result.put("scope", "ResourceManager.listPacks after the overlay settled; staged file packs are required. Builtin/generated availability is reported explicitly, without inventing aliases or complete pack parity.");
        report.put("fullpack_resource_activation_" + phase, result);
        boolean passed = !expectedFiles.isEmpty() && missingFiles.isEmpty();
        check(checks, "fullpack-selected-file-packs-" + phase, passed,
            passed ? "All " + expectedFiles.size() + " staged selected file resource packs are active"
                : "Missing active selected file packs: " + missingFiles);
        return passed;
    }

    private static void requireNested(JsonObject metadata, String id, String coordinate,
                                      Map<String, String> expected, Map<String, List<String>> sources) {
        boolean found = false;
        for (JsonElement element : optionalArray(metadata, "embedded_libraries", 128)) {
            for (JsonElement declaration : optionalArray(element.getAsJsonObject(), "mods", 128)) {
                JsonObject mod = declaration.getAsJsonObject();
                if (text(mod, "id").equals(id)) {
                    require(expected, sources, id, text(mod, "version"), coordinate + " inspected nested game mod");
                    found = true;
                }
            }
        }
        if (!found) throw new IllegalStateException("Expected inspected nested identity missing: " + id);
    }

    private static void require(Map<String, String> expected, Map<String, List<String>> sources,
                                String id, String version, String source) {
        if (!id.matches("[a-z][a-z0-9_]{1,63}")) throw new IllegalStateException("Invalid expected mod identity");
        String previous = expected.putIfAbsent(id, version);
        if (previous != null && !previous.equals(version)) {
            throw new IllegalStateException("Conflicting expected versions for " + id);
        }
        sources.computeIfAbsent(id, unused -> new ArrayList<>()).add(source);
    }

    private static boolean knownVersion(String version) {
        return !version.isBlank() && !version.equals("unknown") && !version.contains("${");
    }

    private static Map<String, Object> observation(String coordinate, String id, String version,
                                                  Map<String, String> loaded, String reason) {
        return Map.of("artifact", coordinate, "id", id, "declared_version", version,
            "actual_version", loaded.getOrDefault(id, "absent"), "reason", reason);
    }

    private static JsonObject object(JsonObject parent, String key) {
        return parent.getAsJsonObject(key);
    }

    private static JsonArray array(JsonObject parent, String key, int maximum) {
        JsonArray result = parent.getAsJsonArray(key);
        if (result == null || result.size() > maximum) throw new IllegalStateException("Missing or oversized provenance array: " + key);
        return result;
    }

    private static JsonArray optionalArray(JsonObject parent, String key, int maximum) {
        return parent.has(key) ? array(parent, key, maximum) : new JsonArray();
    }

    private static String text(JsonObject parent, String key) {
        if (!parent.has(key) || parent.get(key).isJsonNull()) return "";
        String value = parent.get(key).getAsString();
        if (value.length() > 2048) throw new IllegalStateException("Oversized provenance field: " + key);
        return value;
    }

    private static List<String> strings(JsonArray values) {
        List<String> result = new ArrayList<>();
        for (JsonElement value : values) result.add(value.getAsString());
        return result;
    }

    private static void check(List<Map<String, Object>> checks, String id, boolean passed, String detail) {
        checks.add(Map.of("id", id, "passed", passed, "detail", detail));
    }
}
