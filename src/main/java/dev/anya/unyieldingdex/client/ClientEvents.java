package dev.anya.unyieldingdex.client;

import dev.anya.unyieldingdex.UnyieldingDex;
import dev.anya.unyieldingdex.data.client.ClientProgress;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = UnyieldingDex.ID, value = Dist.CLIENT)
public final class ClientEvents {
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        while (ClientModEvents.OPEN.consumeClick()) ClientRuntime.open();
        ClientData.tick();
    }
    @SubscribeEvent public static void render(RenderFrameEvent.Pre event) { ClientRuntime.pump(); }
    @SubscribeEvent public static void login(ClientPlayerNetworkEvent.LoggingIn event) { ClientProgress.reset(); ClientData.clear(); }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { ClientProgress.reset(); ClientRuntime.disconnect(); }
    @SubscribeEvent public static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("unyieldingdex").executes(context -> { ClientRuntime.open(); return 1; })
            .then(Commands.literal("status").executes(context -> {
                context.getSource().sendSuccess(() -> Component.literal(ClientRuntime.status()), false); return 1;
            })));
    }
}
