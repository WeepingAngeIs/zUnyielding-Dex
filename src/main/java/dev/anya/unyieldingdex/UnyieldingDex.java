package dev.anya.unyieldingdex;

import com.mojang.logging.LogUtils;
import dev.anya.unyieldingdex.data.CobblemonData;
import dev.anya.unyieldingdex.network.DexNetwork;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;

/** Common entry point: never references client, OpenGL, or portrait classes. */
@Mod(UnyieldingDex.ID)
public final class UnyieldingDex {
    public static final String ID = "unyieldingdex";
    public static final Logger LOG = LogUtils.getLogger();

    public UnyieldingDex(IEventBus bus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, DexConfig.CLIENT);
        container.registerConfig(ModConfig.Type.SERVER, DexConfig.SERVER);
        bus.addListener(DexNetwork::register);
        NeoForge.EVENT_BUS.addListener((OnDatapackSyncEvent event) -> {
            if (event.getPlayer() == null) {
                CobblemonData.invalidateSpawnIndex();
                DexNetwork.invalidateClients(event.getPlayerList().getPlayers());
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> DexNetwork.forget(event.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            CobblemonData.invalidateSpawnIndex();
            DexNetwork.clear();
        });
    }
}
