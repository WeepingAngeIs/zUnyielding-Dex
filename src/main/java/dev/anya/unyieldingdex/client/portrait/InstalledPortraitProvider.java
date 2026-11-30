package dev.anya.unyieldingdex.client.portrait;

import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * Optional local resource-pack integration, evaluated only for requested portraits.
 * Return an actual locally installed PNG resource; do not download or generate images here.
 * The supplied file is fingerprinted and normalized through the same disk cache as models.
 */
@FunctionalInterface
public interface InstalledPortraitProvider {
    Optional<ResourceLocation> find(PortraitRequest request);
}
