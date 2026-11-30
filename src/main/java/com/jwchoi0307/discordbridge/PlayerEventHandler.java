package com.jwchoi0307.discordbridge;

import com.google.gson.JsonObject;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Game events -> bot. LOWEST priority: every other mod has had its chance to cancel the event, and cancelled
 * events are not delivered to us.
 */
public class PlayerEventHandler {
    private static final Pattern MENTION = Pattern.compile("@(?=everyone|here)|(?<=<)@");

    private final Consumer<JsonObject> sender;

    public PlayerEventHandler(Consumer<JsonObject> sender) {
        this.sender = sender;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        sendPlayerEvent("join", event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onPlayerLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        sendPlayerEvent("leave", event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onPlayerChat(ServerChatEvent event) {
        if (!isRealPlayer(event.getPlayer())) {
            return;
        }
        JsonObject json = playerEvent("chat", event.getPlayer());
        // getMessage() and not getRawText(): chat filters replace the former.
        json.addProperty("message", escapeMentions(event.getMessage().getString()));
        sender.accept(json);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onPlayerDeath(LivingDeathEvent event) {
        if (!isRealPlayer(event.getEntity())) {
            return;
        }
        ServerPlayer player = (ServerPlayer) event.getEntity();
        if (!player.level().getGameRules().getBoolean(GameRules.RULE_SHOWDEATHMESSAGES)) {
            return;
        }
        JsonObject json = playerEvent("death", player);
        json.addProperty("message", player.getCombatTracker().getDeathMessage().getString());
        sender.accept(json);
    }

    private void sendPlayerEvent(String type, Entity entity) {
        if (isRealPlayer(entity)) {
            sender.accept(playerEvent(type, (ServerPlayer) entity));
        }
    }

    private static boolean isRealPlayer(Entity entity) {
        return entity instanceof ServerPlayer && !(entity instanceof FakePlayer);
    }

    private static JsonObject playerEvent(String type, ServerPlayer player) {
        JsonObject json = new JsonObject();
        json.addProperty("type", type);
        json.addProperty("player", player.getGameProfile().getName());
        json.addProperty("uuid", player.getUUID().toString());
        return json;
    }

    /** The bot posts chat through a webhook, where @everyone and {@code <@id>} would really ping people. */
    private static String escapeMentions(String text) {
        return MENTION.matcher(text).replaceAll("@​");
    }
}
