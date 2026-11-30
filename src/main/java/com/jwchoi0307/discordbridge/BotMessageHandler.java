package com.jwchoi0307.discordbridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/** Bot -> game: Discord chat and the /list and /tps requests. */
public class BotMessageHandler {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_AUTHOR_LENGTH = 64;
    private static final int MAX_MESSAGE_LENGTH = 500;
    // The bot shows one embed field per entry and Discord allows 25: the overall value plus 24 dimensions.
    private static final int MAX_DIMENSIONS = 24;

    private final MinecraftServer server;
    private final Consumer<JsonObject> sender;

    public BotMessageHandler(MinecraftServer server, Consumer<JsonObject> sender) {
        this.server = server;
        this.sender = sender;
    }

    /** Called on a network thread. Only the actual game access is moved to the server thread. */
    public void handle(String message) {
        String type;
        String author;
        String text;
        JsonElement requestId;
        try {
            JsonObject json = JsonParser.parseString(message).getAsJsonObject();
            type = json.get("type").getAsString();
            requestId = json.get("request_id");
            boolean chat = type.equals("discord_chat");
            author = chat ? clean(json.get("author").getAsString(), MAX_AUTHOR_LENGTH) : "";
            text = chat ? clean(json.get("message").getAsString(), MAX_MESSAGE_LENGTH) : "";
        } catch (RuntimeException e) {
            // Not the exception text: it can repeat large parts of the message.
            LOGGER.warn("Ignoring malformed message from the Discord bot ({})", e.getClass().getSimpleName());
            return;
        }
        switch (type) {
            case "discord_chat" -> {
                if (!text.isEmpty()) { // attachment-only and Discord system messages have no text
                    server.execute(() -> broadcast(author, text));
                }
            }
            case "get_list" -> server.execute(() -> reply(playerList(), requestId));
            case "get_tps" -> server.execute(() -> reply(tps(), requestId));
            default -> LOGGER.debug("Ignoring unknown message type from the Discord bot: {}", type);
        }
    }

    private void broadcast(String author, String text) {
        server.getPlayerList().broadcastSystemMessage(Component.empty()
                .append(Component.literal("[Discord] ").withStyle(ChatFormatting.BLUE))
                .append(Component.literal("<" + author + "> " + text)), false);
    }

    private void reply(JsonObject response, JsonElement requestId) {
        if (requestId != null) {
            response.add("request_id", requestId);
        }
        sender.accept(response);
    }

    private JsonObject playerList() {
        JsonArray names = new JsonArray();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            names.add(player.getGameProfile().getName());
        }
        JsonObject response = new JsonObject();
        response.addProperty("type", "list_response");
        response.addProperty("count", names.size());
        response.addProperty("max", server.getMaxPlayers());
        response.add("players", names);
        return response;
    }

    /**
     * "전체" is the real TPS, from the length of whole server ticks. The per-dimension values follow
     * /neoforge tps: what the TPS would be if only that dimension had to be ticked.
     */
    private JsonObject tps() {
        record DimensionTime(String name, double millis) {
        }
        List<DimensionTime> times = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            long[] samples = server.getTickTime(level.dimension());
            if (samples != null) {
                double millis = Arrays.stream(samples).average().orElse(0) / 1.0e6;
                times.add(new DimensionTime(level.dimension().location().toString(), millis));
            }
        }
        times.sort(Comparator.comparingDouble(DimensionTime::millis).reversed());

        double mspt = server.getAverageTickTimeNanos() / 1.0e6;
        JsonObject dimensions = new JsonObject();
        dimensions.addProperty("전체", toTps(mspt));
        times.stream().limit(MAX_DIMENSIONS).forEach(time -> dimensions.addProperty(time.name(), toTps(time.millis())));

        JsonObject response = new JsonObject();
        response.addProperty("type", "tps_response");
        response.addProperty("tps", toTps(mspt));
        response.addProperty("mspt", mspt);
        response.add("dimensions", dimensions);
        return response;
    }

    private double toTps(double millisPerTick) {
        double target = server.tickRateManager().tickrate();
        return millisPerTick <= 0 ? target : Math.min(target, 1000.0 / millisPerTick);
    }

    /** Single line, no formatting codes, limited length. */
    private static String clean(String text, int maxLength) {
        String stripped = text.replace("§", "").replaceAll("[\\p{Cntrl}\\s]+", " ").strip();
        if (stripped.codePointCount(0, stripped.length()) <= maxLength) {
            return stripped;
        }
        return stripped.substring(0, stripped.offsetByCodePoints(0, maxLength)) + "…";
    }
}
