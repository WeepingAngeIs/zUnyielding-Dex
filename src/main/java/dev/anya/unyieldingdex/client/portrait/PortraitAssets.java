package dev.anya.unyieldingdex.client.portrait;

import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.client.render.SpriteType;
import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/** Resolves public Cobblemon 1.8 APIs without instantiating an entity or a poser. */
final class PortraitAssets {
    record Description(ResourceLocation species, ResourceLocation sprite,
                       ResourceLocation model, ResourceLocation poser,
                       List<ResourceLocation> textures, String effectiveParameters) { }

    static FloatingState state(PortraitRequest request) {
        FloatingState state = new FloatingState();
        state.setCurrentAspects(Set.copyOf(request.aspects()));
        return state;
    }

    static Description resolve(PortraitRequest request, List<InstalledPortraitProvider> providers) {
        ResourceLocation id = ResourceLocation.parse(request.speciesId());
        for (var provider : providers) {
            var found = provider.find(request);
            if (found.isPresent()) return new Description(id, found.get(), null, null,
                    List.of(found.get()), "installed-provider-v1");
        }
        FloatingState state = state(request);
        var repository = VaryingModelRepository.INSTANCE;
        ResourceLocation sprite = repository.getSprite(id, state, SpriteType.PROFILE);
        if (sprite == null) sprite = repository.getSprite(id, state, SpriteType.PORTRAIT);
        if (sprite != null) return new Description(id, sprite, null, null, List.of(sprite), "native-sprite-v1");
        var resolver = repository.getVariations().get(id);
        var species = PokemonSpecies.INSTANCE.getByIdentifier(id);
        if (resolver == null || species == null) throw new IllegalStateException("No installed artwork");
        ResourceLocation model = resolver.getResolvedModel(state);
        ResourceLocation poser = resolver.getResolvedPoser(state);
        List<ResourceLocation> textures = new ArrayList<>();
        textures.add(resolver.getResolvedTexture(state));
        StringBuilder parameters = new StringBuilder("profile-static-t0|baseScale=")
                .append(species.getForm(state.getCurrentAspects()).getBaseScale());
        for (var layer : resolver.getResolvedLayers(state)) {
            if (layer.getTexture() != null) textures.add(layer.getTexture().invoke(state));
            var tint = layer.getTint();
            parameters.append('|').append(layer.getName()).append(':')
                    .append(Integer.toHexString(Float.floatToIntBits(tint.x))).append(',')
                    .append(Integer.toHexString(Float.floatToIntBits(tint.y))).append(',')
                    .append(Integer.toHexString(Float.floatToIntBits(tint.z))).append(',')
                    .append(Integer.toHexString(Float.floatToIntBits(tint.w)))
                    .append(':').append(layer.getEmissive()).append(':').append(layer.getTranslucent())
                    .append(':').append(layer.getTranslucent_cull());
            if (layer.getScrolling() != null) parameters.append(':')
                    .append(layer.getScrolling().getSpeedU()).append(':').append(layer.getScrolling().getSpeedV());
        }
        return new Description(id, null, model, poser, List.copyOf(textures), parameters.toString());
    }
}
