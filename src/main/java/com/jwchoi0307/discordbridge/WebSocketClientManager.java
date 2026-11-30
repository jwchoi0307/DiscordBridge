package com.jwchoi0307.discordbridge;


import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.stream.Collectors;

public class WebSocketClientManager extends WebSocketClient {

    public WebSocketClientManager(String uriString) {
        super(createURI(uriString));
    }

    private static URI createURI(String uriString) {
        try {
            return new URI(uriString);
        } catch (URISyntaxException e) {
            throw new RuntimeException("Invalid WebSocket URI in config", e);
        }
    }

    @Override
    public void onOpen(ServerHandshake handshakedata) {
        System.out.println("Connected to Discord bot WebSocket");
    }

    @Override
    public void onMessage(String message) {
        // 여기는 외부 스레드입니다.
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;

        // server.execute()를 사용하여 모든 마인크래프트 관련 작업을
        // 메인 서버 스레드에서 안전하게 실행하도록 스케줄링합니다.
        server.execute(() -> {
            // 이 블록 안의 코드는 이제 안전합니다.
            try {
                JSONObject json = new JSONObject(message);
                String type = json.getString("type");

                switch (type) {
                    case "discord_chat":
                        String author = json.getString("author");
                        String content = json.getString("message");
                        server.getPlayerList().broadcastSystemMessage(
                                Component.literal("§9[Discord] §r<" + author + "> " + content), false);
                        break;
                    case "get_list":
                        // 요청 ID를 다시 보내주어 어떤 요청에 대한 응답인지 알려줍니다.
                        sendPlayerList(json.optString("request_id", null));
                        break;
                    case "get_tps":
                        sendTps(json.optString("request_id", null));
                        break;
                }
            } catch (JSONException e) {
                // System.out.println 대신 로거를 사용하는 것이 좋습니다.
                // e.g., DiscordBridge.getLogger().error("Failed to process message", e);
                e.printStackTrace();
            }
        });
    }

    @Override
    public void onClose(int code, String reason, boolean remote) {
        System.out.println("Disconnected from Discord bot WebSocket: " + reason);
    }

    @Override
    public void onError(Exception ex) {
        ex.printStackTrace();
    }

    public void sendMessage(String message) {
        if (isOpen()) {
            send(message);
        }
    }

    private void sendPlayerList(String requestId) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;

        JSONObject response = new JSONObject();
        try {
            response.put("type", "list_response");
            if (requestId != null) {
                response.put("request_id", requestId); // 받은 ID를 다시 포함
            }
            response.put("count", server.getPlayerCount());
            response.put("max", server.getMaxPlayers());
            response.put("players", server.getPlayerList().getPlayers().stream()
                    .map(player -> player.getGameProfile().getName())
                    .collect(Collectors.toList()));
            sendMessage(response.toString());
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }

    private void sendTps(String requestId) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;

        JSONObject response = new JSONObject();
        JSONObject dimensions = new JSONObject();
        try {
            response.put("type", "tps_response");
            if (requestId != null) {
                response.put("request_id", requestId); // 받은 ID를 다시 포함
            }
            for (ServerLevel level : server.getAllLevels()) {
                // ... (TPS 계산 로직은 동일)
                double meanTickTime = 0;
                long[] tickTimes = server.getTickTime(level.dimension());
                if (tickTimes != null && tickTimes.length > 0) {
                    long totalTickTime = 0;
                    for (long time : tickTimes) {
                        totalTickTime += time;
                    }
                    meanTickTime = (double) totalTickTime / tickTimes.length;
                }
                double meanMspt = meanTickTime / 1_000_000.0;
                double tps = Math.min(20.0, 1000.0 / meanMspt);
                dimensions.put(level.dimension().location().toString(), tps);
            }
            response.put("dimensions", dimensions);
            sendMessage(response.toString());
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }
}
