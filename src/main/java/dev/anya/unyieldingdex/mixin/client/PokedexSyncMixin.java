package dev.anya.unyieldingdex.mixin.client;

import com.cobblemon.mod.common.api.storage.player.client.ClientInstancedPlayerData;
import com.cobblemon.mod.common.api.storage.player.client.ClientPokedexManager;
import dev.anya.unyieldingdex.data.client.ClientProgress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observes only the completed native full sync. Never sends, edits or fabricates progress. */
@Mixin(value = ClientPokedexManager.Companion.class, remap = false)
public abstract class PokedexSyncMixin {
    @Inject(method = "runAction", at = @At("TAIL"), require = 0, remap = false)
    private void unyieldingdex$nativeSync(ClientInstancedPlayerData data, CallbackInfo ci) {
        if (data instanceof ClientPokedexManager manager) ClientProgress.markSynchronized(manager);
    }
}
