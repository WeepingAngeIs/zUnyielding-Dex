package dev.anya.unyieldingdex.data.client;

import com.cobblemon.mod.common.api.storage.player.client.ClientPokedexManager;
import com.cobblemon.mod.common.client.CobblemonClient;
import dev.anya.unyieldingdex.data.DexData;
import net.minecraft.resources.ResourceLocation;

/** Client-only native sync observer. An unreceived or unsupported sync remains UNKNOWN. */
public final class ClientProgress {
    private static ClientPokedexManager synchronizedManager;

    private ClientProgress() {}

    public static void reset() { synchronizedManager = null; }

    public static void markSynchronized(ClientPokedexManager manager) {
        synchronizedManager = manager;
    }

    public static boolean isSynchronized() {
        return synchronizedManager != null
            && synchronizedManager == CobblemonClient.INSTANCE.getClientPokedexData();
    }

    public static DexData.Progress read(String speciesId) {
        if (!isSynchronized()) return DexData.Progress.UNKNOWN;
        ResourceLocation id = ResourceLocation.tryParse(speciesId);
        if (id == null) return DexData.Progress.UNKNOWN;
        try {
            return DexData.Progress.fromNativeName(synchronizedManager.getHighestKnowledgeForSpecies(id).name());
        } catch (RuntimeException | LinkageError unavailable) {
            return DexData.Progress.UNKNOWN;
        }
    }

    public static DexData.Progress readForm(String speciesId, String formName) {
        if (!isSynchronized()) return DexData.Progress.UNKNOWN;
        ResourceLocation id = ResourceLocation.tryParse(speciesId);
        if (id == null) return DexData.Progress.UNKNOWN;
        try {
            var species = synchronizedManager.getSpeciesRecord(id);
            if (species == null) return DexData.Progress.UNSEEN;
            var form = species.getFormRecord(formName);
            return form == null ? DexData.Progress.UNSEEN
                : DexData.Progress.fromNativeName(form.getKnowledge().name());
        } catch (RuntimeException | LinkageError unavailable) {
            return DexData.Progress.UNKNOWN;
        }
    }
}
