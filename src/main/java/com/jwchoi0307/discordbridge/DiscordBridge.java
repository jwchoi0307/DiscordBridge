package com.jwchoi0307.discordbridge;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;

/** Dedicated servers only: on a client (including singleplayer) this class is never constructed. */
@Mod(value = DiscordBridge.MOD_ID, dist = Dist.DEDICATED_SERVER)
public class DiscordBridge {
    public static final String MOD_ID = "discordbridge";
    private static final Logger LOGGER = LogUtils.getLogger();

    private BotConnection connection;

    public DiscordBridge(ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        NeoForge.EVENT_BUS.register(this);
        NeoForge.EVENT_BUS.register(new PlayerEventHandler(this::send));
    }

    // The bot announces "server started" when we connect, so connect only once players can actually join.
    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent event) {
        String address = Config.WEBSOCKET_URI.get().trim();
        if (address.isEmpty()) {
            LOGGER.warn("Discord bridge is disabled: set websocket_uri in config/{}-common.toml", MOD_ID);
            return;
        }
        URI uri = parseUri(address);
        if (uri == null) {
            LOGGER.error("Discord bridge is disabled: websocket_uri must look like ws://host:port or wss://host");
            return;
        }
        String token = Config.AUTH_TOKEN.get().trim();
        if (!isValidToken(token)) {
            LOGGER.error("Discord bridge is disabled: auth_token may only contain visible ASCII characters");
            return;
        }
        if (!token.isEmpty() && uri.getScheme().equalsIgnoreCase("ws") && !isLoopback(uri.getHost())) {
            LOGGER.warn("auth_token is sent unencrypted over ws://, use wss:// for a bot on another machine");
        }
        BotMessageHandler handler = new BotMessageHandler(event.getServer(), this::send);
        connection = new BotConnection(uri, token, handler::handle);
        connection.start();
    }

    // Stopped rather than Stopping, so that the leave events of players kicked by the shutdown are still sent.
    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent event) {
        if (connection != null) {
            connection.close(Duration.ofSeconds(3));
            connection = null;
        }
    }

    // Only called on the server thread, like the two events above.
    private void send(JsonObject message) {
        if (connection != null) {
            connection.send(message.toString());
        }
    }

    private static URI parseUri(String address) {
        try {
            URI uri = new URI(address);
            boolean webSocket = "ws".equalsIgnoreCase(uri.getScheme()) || "wss".equalsIgnoreCase(uri.getScheme());
            return webSocket && uri.getHost() != null && uri.getFragment() == null ? uri : null;
        } catch (URISyntaxException e) {
            return null;
        }
    }

    private static boolean isValidToken(String token) {
        return token.chars().allMatch(c -> c > 0x20 && c < 0x7F);
    }

    private static boolean isLoopback(String host) {
        return host.equalsIgnoreCase("localhost") || host.startsWith("127.") || host.equals("[::1]");
    }
}
