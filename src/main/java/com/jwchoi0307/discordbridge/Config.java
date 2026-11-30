package com.jwchoi0307.discordbridge;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * config/discordbridge-common.toml. COMMON (not SERVER) on purpose: SERVER configs are synced to every
 * player that joins, which would hand out the bot address and token.
 */
public final class Config {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.ConfigValue<String> WEBSOCKET_URI;
    public static final ModConfigSpec.ConfigValue<String> AUTH_TOKEN;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("general");
        WEBSOCKET_URI = builder
                .comment("WebSocket address of the Discord bot. Empty = bridge disabled. Restart the server after changing it.",
                        "Examples: wss://your-bot.koyeb.app (remote bot), ws://127.0.0.1:8765 (bot on this machine)")
                .define("websocket_uri", "");
        AUTH_TOKEN = builder
                .comment("Optional shared secret, sent to the bot as an 'Authorization: Bearer <token>' header.",
                        "Only protects the bot if the bot checks it. Use it with wss://, or with a bot on this machine.")
                .define("auth_token", "");
        builder.pop();
        SPEC = builder.build();
    }

    private Config() {
    }
}
