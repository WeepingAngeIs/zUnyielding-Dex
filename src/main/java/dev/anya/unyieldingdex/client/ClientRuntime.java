package dev.anya.unyieldingdex.client;

import dev.anya.unyieldingdex.DexConfig;
import dev.anya.unyieldingdex.UnyieldingDex;
import dev.anya.unyieldingdex.client.portrait.PortraitService;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManager;

public final class ClientRuntime {
    private static PortraitService portraits;
    private static volatile boolean reloading;
    private ClientRuntime() {}
    public static PortraitService portraits() {
        if (portraits == null) {
            portraits = new PortraitService(Minecraft.getInstance().gameDirectory.toPath().resolve("cache/unyieldingdex/v1"),
                    DexConfig.DISK_MIB.get().longValue() * 1024 * 1024, DexConfig.MEMORY_ENTRIES.get());
            if (reloading) portraits.onReloadStart();
            else portraits.onReloadComplete(Minecraft.getInstance().getResourceManager());
        }
        return portraits;
    }
    public static void beginReload() { reloading = true; if (portraits != null) portraits.onReloadStart(); }
    public static void endReload(ResourceManager resources) {
        reloading = false;
        if (portraits != null) portraits.onReloadComplete(resources);
        ClientData.refresh();
    }
    public static void pump() { if (portraits != null && !reloading) portraits.pump(); }
    public static void disconnect() { ClientData.clear(); if (portraits != null) portraits.onDisconnect(); }
    public static String status() { return portraits == null ? "No portraits requested; cache idle." : portraits.metrics().toString(); }
    public static void open() {
        if (Minecraft.getInstance().player == null) return;
        long start = System.nanoTime();
        ClientData.refresh();
        Minecraft.getInstance().setScreen(new DexScreen());
        UnyieldingDex.LOG.info("Unyielding Dex open: {} ms; {}", (System.nanoTime()-start)/1_000_000.0, status());
    }
}
