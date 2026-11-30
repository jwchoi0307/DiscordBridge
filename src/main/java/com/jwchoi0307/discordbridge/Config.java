package com.jwchoi0307.discordbridge;


import net.minecraftforge.common.ForgeConfigSpec;

public class Config {
    public static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.ConfigValue<String> WEBSOCKET_URI;

    static {
        BUILDER.push("general");
        WEBSOCKET_URI = BUILDER
                .comment("The WebSocket URI of the Python Discord bot (e.g., ws://127.0.0.1:8080)")
                .define("websocket_uri", "ws://localhost:8080");
        BUILDER.pop();
        SPEC = BUILDER.build();
    }
}