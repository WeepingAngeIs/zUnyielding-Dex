package dev.anya.unyieldingdex.productionprobe;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.anya.unyieldingdex.UnyieldingDex;
import dev.anya.unyieldingdex.data.CobblemonData;
import dev.anya.unyieldingdex.network.DexNetwork;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarFile;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.ImmediateWindowHandler;

/** Bounded, atomic, non-player evidence shared by the two physical distributions. */
final class ProbeEvidence {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    final Map<String, Object> report = new LinkedHashMap<>();
    final List<Map<String, Object>> checks = new ArrayList<>();
    final List<Map<String, Object>> captures = new ArrayList<>();
    final long started = System.nanoTime();
    final Path directory;
    final Path productJar;
    final String side;
    private final List<Map<String, Object>> codeSources = new ArrayList<>();

    ProbeEvidence(String side) throws IOException {
        this.side = side;
        directory = explicitPath("evidence");
        productJar = explicitPath("productJar");
        if (!directory.toString().endsWith("/build/production-evidence/runtime")
            || !productJar.getParent().getFileName().toString().equals("mods")
            || !productJar.getParent().getParent().getFileName().toString().equals("run-production-" + side)) {
            throw new IOException("Probe paths are not the explicitly authorized disposable production fixture");
        }
        Files.createDirectories(directory);
        report.put("schema", 1);
        report.put("side", side);
        report.put("time", Instant.now().toString());
        report.put("scope", "Installed release launcher and exact retained packaged Dex JAR in a disposable public-input CI fixture. No development classpath, real player data, cache matrix repeat, or live/TEST installation.");
        report.put("run_id", System.getenv().getOrDefault("GITHUB_RUN_ID", "unknown"));
        report.put("run_attempt", System.getenv().getOrDefault("GITHUB_RUN_ATTEMPT", "unknown"));
        report.put("tested_probe_commit", System.getenv().getOrDefault("GITHUB_SHA", "unknown"));
        report.put("product_jar", productJar.getFileName().toString());
        report.put("product_sha256", ProductionProbe.PRODUCT_SHA);
        report.put("product_bytes", ProductionProbe.PRODUCT_BYTES);
        report.put("checks", checks);
        report.put("captures", captures);
        report.put("code_sources", codeSources);
        report.put("anya_actual_gui_scale_known", false);
        report.put("state", "started");
        report.put("status", "running");
    }

    static Path explicitPath(String name) throws IOException {
        String value = System.getProperty(ProductionProbe.PREFIX + name, "");
        if (value.isBlank()) throw new IOException("Missing explicit probe path: " + name);
        Path path = Path.of(value);
        if (!path.isAbsolute()) throw new IOException("Probe path must be absolute: " + name);
        return path.normalize();
    }

    boolean check(String name, boolean passed, Object detail) {
        checks.add(Map.of("name", name, "passed", passed, "detail", detail));
        System.out.println("UNYIELDING_DEX_PRODUCTION_CHECK " + side + " " + name + " " + passed);
        return passed;
    }

    void require(String name, boolean passed, Object detail) {
        check(name, passed, detail);
        if (!passed) throw new IllegalStateException(name + ": " + detail);
    }

    void runtimeIdentity() throws Exception {
        var version = FMLLoader.versionInfo();
        String target = FMLLoader.launcherHandlerName();
        Map<String, Object> launch = new LinkedHashMap<>();
        launch.put("launch_target", target);
        launch.put("fml_loader_production", FMLLoader.isProduction());
        launch.put("fml_environment_production", FMLEnvironment.production);
        launch.put("production_override_property_present", System.getProperty("production") != null);
        launch.put("mod_classes_environment_present", System.getenv("MOD_CLASSES") != null);
        launch.put("java_feature", Runtime.version().feature());
        launch.put("minecraft", version.mcVersion());
        launch.put("neoforge", version.neoForgeVersion());
        launch.put("fml", version.fmlVersion());
        launch.put("physical_distribution", FMLEnvironment.dist.name());
        report.put("launch", launch);
        require("actual-installed-production-launch", FMLLoader.isProduction() && FMLEnvironment.production
            && target.equals(side.equals("client") ? "forgeclient" : "forgeserver")
            && System.getProperty("production") == null && System.getenv("MOD_CLASSES") == null,
            launch);
        require("exact-minecraft-neoforge-java", "1.21.1".equals(version.mcVersion())
            && "21.1.249".equals(version.neoForgeVersion()) && "4.0.44".equals(version.fmlVersion())
            && Runtime.version().feature() == 21, launch);
        require("exact-retained-product-jar", regular(productJar) && Files.size(productJar) == ProductionProbe.PRODUCT_BYTES
            && sha256(productJar).equals(ProductionProbe.PRODUCT_SHA), productJar.getFileName().toString());
        Path owning = ModList.get().getModFileById(UnyieldingDex.ID).getFile().getFilePath().toRealPath();
        require("fml-product-owning-file-is-staged-jar", owning.equals(productJar.toRealPath()), owning.toString());
        require("old-smoke-mod-absent", !ModList.get().isLoaded("unyieldingdex_smoke"),
            "The previous source-set fixture and synthetic species must not be loaded");
        productClass(UnyieldingDex.class);
        productClass(CobblemonData.class);
        productClass(DexNetwork.class);
        Path provenance = explicitPath("provenance");
        require("prepared-provenance-present", regular(provenance) && Files.size(provenance) < 16 * 1024 * 1024,
            provenance.getFileName().toString());
        report.put("prepared_provenance_sha256", sha256(provenance));
        report.put("active_mods", ModList.get().getMods().stream().map(mod -> Map.of(
            "id", mod.getModId(), "version", mod.getVersion().toString())).toList());
        report.put("heap_bytes", Map.of("maximum", Runtime.getRuntime().maxMemory(),
            "committed", Runtime.getRuntime().totalMemory(), "free_in_committed", Runtime.getRuntime().freeMemory()));
    }

    /** Resolve the actual CodeSource through SecureJar's public primary-path API. */
    void productClass(Class<?> type) throws Exception {
        URL location = type.getProtectionDomain().getCodeSource().getLocation();
        Path source = sourcePath(location);
        String resourceName = type.getName().replace('.', '/') + ".class";
        byte[] resource;
        try (var input = type.getResourceAsStream("/" + resourceName)) {
            if (input == null) throw new IOException("Class resource absent: " + type.getName());
            resource = input.readNBytes(1024 * 1024 + 1);
        }
        byte[] entry;
        try (var jar = new JarFile(productJar.toFile())) {
            var item = jar.getJarEntry(resourceName);
            if (item == null) throw new IOException("Product class not in retained JAR: " + type.getName());
            try (var input = jar.getInputStream(item)) { entry = input.readNBytes(1024 * 1024 + 1); }
        }
        boolean exact = source.toRealPath().equals(productJar.toRealPath()) && regular(source)
            && sha256(source).equals(ProductionProbe.PRODUCT_SHA) && resource.length <= 1024 * 1024
            && MessageDigest.isEqual(resource, entry);
        var proof = new LinkedHashMap<String, Object>();
        proof.put("class", type.getName());
        proof.put("code_source", location.toExternalForm());
        proof.put("resolved_jar", source.toString());
        proof.put("resolution_method", location.getProtocol().equals("union")
            ? "SecureJarHandler 3.0.8 UnionFileSystem public getPrimaryPath(), real-path equality, physical-JAR SHA and class-resource bytes"
            : "file URI real-path equality, physical-JAR SHA and class-resource bytes");
        proof.put("resolved_sha256", sha256(source));
        proof.put("class_resource_sha256", sha256(resource));
        proof.put("matches_retained_jar_entry", MessageDigest.isEqual(resource, entry));
        proof.put("module", type.getModule().getName() == null ? "unnamed" : type.getModule().getName());
        codeSources.add(proof);
        require("packaged-class-" + type.getSimpleName(), exact, proof);
    }

    private static Path sourcePath(URL location) throws Exception {
        URI uri = location.toURI();
        if ("file".equals(uri.getScheme())) return Path.of(uri);
        if ("union".equals(uri.getScheme())) {
            var fs = Path.of(uri).getFileSystem();
            if (!fs.getClass().getName().equals("cpw.mods.niofs.union.UnionFileSystem")) {
                throw new IOException("Unrecognized union CodeSource filesystem");
            }
            // Public read method in the exact official securejarhandler 3.0.8 sources.
            Object primary = fs.getClass().getMethod("getPrimaryPath").invoke(fs);
            if (primary instanceof Path path) return path;
        }
        throw new IOException("Unrecognized packaged class CodeSource scheme: " + uri.getScheme());
    }

    void immediateProvider() {
        var provider = new LinkedHashMap<String, Object>();
        provider.put("configured_baseline_name", "drippy_early_window");
        provider.put("inspection", "Read-only exact FML 4.0.44 ImmediateWindowHandler.provider field; no provider construction or replacement");
        try {
            var field = ImmediateWindowHandler.class.getDeclaredField("provider");
            if (!field.trySetAccessible()) throw new IllegalAccessException("provider field is not open for read-only inspection");
            Object actual = field.get(null);
            if (actual == null) throw new IllegalStateException("Immediate window provider is null");
            String name = (String) Class.forName("net.neoforged.neoforgespi.earlywindow.ImmediateWindowProvider")
                .getMethod("name").invoke(actual);
            provider.put("observed_name", name);
            provider.put("observed_class", actual.getClass().getName());
            provider.put("observed_module", String.valueOf(actual.getClass().getModule().getName()));
            var cs = actual.getClass().getProtectionDomain().getCodeSource();
            provider.put("code_source", cs == null ? "unavailable" : cs.getLocation().toExternalForm());
            provider.put("authoritative_runtime_object_observed", true);
            check("early-provider-object-observed", true, provider);
            check("early-provider-is-configured-drippy", "drippy_early_window".equals(name), provider);
            try {
                if (cs == null) throw new IOException("Runtime provider CodeSource is unavailable");
                Path source = sourcePath(cs.getLocation()).toRealPath();
                String sha = sha256(source);
                provider.put("resolved_provider_jar", source.toString());
                provider.put("resolved_provider_bytes", Files.size(source));
                provider.put("resolved_provider_sha256", sha);
                provider.put("provider_origin_verified", regular(source) && Files.size(source) == 133978
                    && sha.equals("7ea6fd30ccb87a6532c66af5472e7d8dccd1d66da944081fda8050701e232870")
                    && actual.getClass().getName().equals("de.keksuccino.drippyloadingscreen.earlywindow.window.DrippyEarlyWindowProvider"));
                check("actual-provider-is-pinned-drippy-spi", Boolean.TRUE.equals(provider.get("provider_origin_verified")), provider);
            } catch (Exception unavailable) {
                provider.put("provider_origin_verified", false);
                provider.put("provider_origin_failure", unavailable.getClass().getName() + ": " + unavailable.getMessage());
                check("actual-provider-is-pinned-drippy-spi", false, provider);
            }
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            provider.put("authoritative_runtime_object_observed", false);
            provider.put("failure", unavailable.getClass().getName() + ": " + unavailable.getMessage());
            check("early-provider-object-observed", false, provider);
        }
        report.put("immediate_window_provider", provider);
    }

    Path artifact(String filename) {
        if (!filename.matches("production-[a-z0-9-]+\\.(json|png)")) throw new IllegalArgumentException("Unsafe evidence filename");
        return directory.resolve(filename);
    }

    void checkpoint(String state) throws IOException {
        report.put("state", state);
        report.put("status", "running");
        report.put("elapsed_millis", elapsedMillis());
        report.put("passed", false);
        write("production-" + side + ".json", report);
    }

    void complete(String state) throws IOException {
        complete(state, false);
    }

    void complete(String state, boolean incomplete) throws IOException {
        report.put("state", state);
        report.put("elapsed_millis", elapsedMillis());
        boolean passed = !incomplete && !checks.isEmpty() && checks.stream().allMatch(row -> Boolean.TRUE.equals(row.get("passed")));
        report.put("passed", passed);
        report.put("status", incomplete ? "incomplete" : passed ? "passed" : "failed");
        write("production-" + side + ".json", report);
    }

    void write(String filename, Object content) throws IOException {
        Path output = artifact(filename);
        Path temporary = Files.createTempFile(directory, ".production-", ".tmp");
        try {
            Files.writeString(temporary, JSON.toJson(content), StandardCharsets.UTF_8);
            try { Files.move(temporary, output, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException unsupported) { Files.move(temporary, output, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temporary); }
    }

    JsonObject readSignal(String filename) throws IOException {
        Path file = artifact(filename);
        if (!regular(file)) return null;
        if (Files.size(file) > 1024 * 1024) throw new IOException("Oversized probe signal");
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }

    long elapsedMillis() { return (System.nanoTime() - started) / 1_000_000L; }

    static boolean regular(Path path) { return Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS); }

    static String sha256(Path path) throws IOException {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            try (var input = Files.newInputStream(path)) {
                byte[] buffer = new byte[65536];
                for (int count; (count = input.read(buffer)) >= 0;) if (count > 0) digest.update(buffer, 0, count);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IOException(impossible); }
    }

    static String sha256(byte[] bytes) throws IOException {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (java.security.NoSuchAlgorithmException impossible) { throw new IOException(impossible); }
    }
}
