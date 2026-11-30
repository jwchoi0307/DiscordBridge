package com.jwchoi0307.discordbridge;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.json.JSONException;
import org.json.JSONObject;

public class PlayerEventHandler {

    @SubscribeEvent
    public void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        JSONObject json = new JSONObject();
        try {
            json.put("type", "join");
            json.put("player", event.getEntity().getGameProfile().getName());
            json.put("uuid", event.getEntity().getGameProfile().getId().toString());
            DiscordBridge.getWebSocketClient().sendMessage(json.toString());
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }

    @SubscribeEvent
    public void onPlayerLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        JSONObject json = new JSONObject();
        try {
            json.put("type", "leave");
            json.put("player", event.getEntity().getGameProfile().getName());
            json.put("uuid", event.getEntity().getGameProfile().getId().toString());
            DiscordBridge.getWebSocketClient().sendMessage(json.toString());
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }

    @SubscribeEvent
    public void onPlayerChat(ServerChatEvent event) {
        JSONObject json = new JSONObject();
        try {
            json.put("type", "chat");
            json.put("player", event.getPlayer().getGameProfile().getName());
            json.put("uuid", event.getPlayer().getGameProfile().getId().toString());
            json.put("message", event.getRawText());
            DiscordBridge.getWebSocketClient().sendMessage(json.toString());
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }

    @SubscribeEvent
    public void onPlayerDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer) {
            ServerPlayer player = (ServerPlayer) event.getEntity();
            JSONObject json = new JSONObject();
            try {
                json.put("type", "death");
                json.put("uuid", player.getGameProfile().getId().toString());
                json.put("message", event.getSource().getLocalizedDeathMessage(event.getEntity()).getString());

                DiscordBridge.getWebSocketClient().sendMessage(json.toString());
            } catch (JSONException e) {
                e.printStackTrace();
            }
        }
    }
}