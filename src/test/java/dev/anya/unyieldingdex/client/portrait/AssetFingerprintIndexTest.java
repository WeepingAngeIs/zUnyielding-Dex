package dev.anya.unyieldingdex.client.portrait;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AssetFingerprintIndexTest {
    private ResourceLocation id(String value) { return ResourceLocation.parse(value); }

    private PackResources pack(String name) {
        return (PackResources) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{PackResources.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "packId", "toString" -> name;
                    case "close" -> null;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private ResourceManager resources(Map<ResourceLocation, byte[]> files, List<String> stack, AtomicInteger scans) {
        PackResources source = pack(stack.getLast());
        return (ResourceManager) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ResourceManager.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getResource" -> Optional.ofNullable(files.get(args[0]))
                            .map(bytes -> new Resource(source, () -> new ByteArrayInputStream(bytes)));
                    case "listPacks" -> stack.stream().map(this::pack);
                    case "listResources" -> { scans.incrementAndGet(); yield Map.of(); }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private PortraitAssets.Description sprite(String species, String path) {
        return new PortraitAssets.Description(id(species), id(path), null, null, List.of(id(path)), "native-sprite-v1");
    }

    @Test void unchangedResourcesProduceSameFingerprintAcrossServiceRestartWithoutRosterScan() throws Exception {
        AtomicInteger scans = new AtomicInteger();
        var description = sprite("example:inkyeon", "example:textures/inkyeon.png");
        var manager = resources(Map.of(description.sprite(), new byte[]{1, 2, 3}), List.of("base", "pack"), scans);
        String cold = new AssetFingerprintIndex(manager, "1.8.4").fingerprint(description);
        String relaunched = new AssetFingerprintIndex(manager, "1.8.4").fingerprint(description);
        assertEquals(cold, relaunched);
        assertEquals(0, scans.get(), "Installed sprite lookup must not enumerate models or the roster");
    }

    @Test void reloadInvalidatesOnlyChangedWinnerAndIgnoresUnrelatedPackReordering() throws Exception {
        AtomicInteger scans = new AtomicInteger();
        var first = sprite("cobblemon:vulpix", "test:textures/vulpix.png");
        var second = sprite("example:inkyeon", "test:textures/inkyeon.png");
        var before = resources(Map.of(first.sprite(), new byte[]{1}, second.sprite(), new byte[]{2}), List.of("base", "pack"), scans);
        var after = resources(Map.of(first.sprite(), new byte[]{3}, second.sprite(), new byte[]{2}), List.of("base", "pack"), scans);
        var beforeIndex = new AssetFingerprintIndex(before, "1.8.4");
        var afterIndex = new AssetFingerprintIndex(after, "1.8.4");
        assertNotEquals(beforeIndex.fingerprint(first), afterIndex.fingerprint(first));
        assertEquals(beforeIndex.fingerprint(second), afterIndex.fingerprint(second));
        var reordered = resources(Map.of(first.sprite(), new byte[]{1}, second.sprite(), new byte[]{2}), List.of("pack", "base"), scans);
        assertEquals(beforeIndex.fingerprint(second), new AssetFingerprintIndex(reordered, "1.8.4").fingerprint(second));
    }
}
