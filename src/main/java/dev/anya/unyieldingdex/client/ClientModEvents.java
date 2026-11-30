package dev.anya.unyieldingdex.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.anya.unyieldingdex.UnyieldingDex;
import dev.anya.unyieldingdex.network.DexNetwork;
import net.minecraft.client.KeyMapping;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@EventBusSubscriber(modid = UnyieldingDex.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class ClientModEvents {
    public static final KeyMapping OPEN = new KeyMapping("key.unyieldingdex.open", KeyConflictContext.IN_GAME,
            KeyModifier.CONTROL, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, "key.categories.unyieldingdex");
    @SubscribeEvent public static void bindings(RegisterKeyMappingsEvent event) { event.register(OPEN); }
    @SubscribeEvent public static void setup(FMLClientSetupEvent event) { DexNetwork.setClientReceiver(ClientData::receive); }
    @SubscribeEvent public static void reload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new PreparableReloadListener() {
            @Override public CompletableFuture<Void> reload(PreparationBarrier barrier, ResourceManager manager,
                    ProfilerFiller prepareProfiler, ProfilerFiller applyProfiler, Executor backgroundExecutor, Executor gameExecutor) {
                ClientRuntime.beginReload();
                return barrier.wait(null).thenRunAsync(() -> ClientRuntime.endReload(manager), gameExecutor);
            }
        });
    }
}
