package com.jwchoi0307.discordbridge;

import com.mojang.logging.LogUtils;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import org.slf4j.Logger;

// The value here should match an entry in the META-INF/mods.toml file
@Mod(DiscordBridge.MOD_ID)
public class DiscordBridge {
    // Define the MOD_ID so it can be used elsewhere
    public static final String MOD_ID = "discordbridge";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static WebSocketClientManager client;

    public DiscordBridge() {
        // Register the config file
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, Config.SPEC);

        // Register ourselves for server and other game events we are interested in
        MinecraftForge.EVENT_BUS.register(this);
        // Register the player event handler
        MinecraftForge.EVENT_BUS.register(new PlayerEventHandler());
    }

    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
        LOGGER.info("Starting Discord Bridge Mod");
        client = new WebSocketClientManager(Config.WEBSOCKET_URI.get());
        client.connect();
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        LOGGER.info("Stopping Discord Bridge Mod");
        if (client != null && client.isOpen()) {
            client.close();
        }
    }

    public static WebSocketClientManager getWebSocketClient() {
        return client;
    }
}