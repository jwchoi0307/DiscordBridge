package com.jwchoi0307.discordbridge;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Keeps a WebSocket to the bot open, reconnecting whenever it is lost. All non-volatile state belongs to the
 * single executor thread; the public methods may be called from any thread and never throw into the game.
 */
public final class BotConnection {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    private static final int MIN_RETRY_SECONDS = 5;
    private static final int MAX_RETRY_SECONDS = 60;
    private static final int PING_SECONDS = 20;
    private static final int SILENCE_LIMIT_SECONDS = 65;
    private static final int MAX_QUEUED_MESSAGES = 256;
    private static final int MAX_MESSAGE_CHARS = 64 * 1024;

    private final URI uri;
    private final String token;
    private final Consumer<String> messageHandler;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "DiscordBridge");
        thread.setDaemon(true);
        return thread;
    });
    private final CompletableFuture<Void> closed = new CompletableFuture<>();

    private volatile boolean connected;
    private Session session;
    private final Queue<String> outgoing = new ArrayDeque<>();
    private boolean sending;
    private boolean closing;
    private boolean closeSent;
    private int failures;

    public BotConnection(URI uri, String token, Consumer<String> messageHandler) {
        this.uri = uri;
        this.token = token;
        this.messageHandler = messageHandler;
    }

    public void start() {
        executor.scheduleWithFixedDelay(this::keepAlive, PING_SECONDS, PING_SECONDS, TimeUnit.SECONDS);
        submit(this::connect);
    }

    /** Messages sent while there is no connection are dropped: old chat should not show up in Discord later. */
    public void send(String message) {
        if (!connected) {
            return;
        }
        submit(() -> {
            if (!connected || closing) {
                return;
            }
            if (outgoing.size() >= MAX_QUEUED_MESSAGES) {
                LOGGER.debug("Discord bot is too slow, dropping a message");
                return;
            }
            outgoing.add(message);
            sendNext();
        });
    }

    /** Sends what is still queued, then closes the connection for good. Blocks for at most {@code timeout}. */
    public void close(Duration timeout) {
        submit(() -> {
            closing = true;
            if (connected) {
                sendNext();
            } else {
                closed.complete(null);
            }
        });
        try {
            closed.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            LOGGER.warn("Discord bot did not finish closing the connection in time");
        }
        connected = false;
        executor.shutdownNow();
        http.shutdownNow();
    }

    private void connect() {
        if (closing) {
            return;
        }
        Session attempt = new Session();
        session = attempt;
        try {
            WebSocket.Builder builder = http.newWebSocketBuilder().connectTimeout(CONNECT_TIMEOUT);
            if (!token.isEmpty()) {
                builder.header("Authorization", "Bearer " + token);
            }
            builder.buildAsync(uri, attempt).whenComplete((socket, error) -> {
                if (error != null) {
                    submit(() -> lost(attempt, describe(error)));
                }
            });
        } catch (RuntimeException e) {
            lost(attempt, describe(e));
        }
    }

    private void opened(Session current, WebSocket socket) {
        if (current != session || closing) {
            socket.abort();
            return;
        }
        current.socket = socket;
        connected = true;
        LOGGER.info("Connected to the Discord bot");
    }

    private void lost(Session current, String reason) {
        if (current != session) {
            return; // already replaced
        }
        boolean wasConnected = connected;
        connected = false;
        session = null;
        sending = false;
        outgoing.clear();
        if (current.socket != null) {
            current.socket.abort();
        }
        if (closing) {
            LOGGER.info("Disconnected from the Discord bot");
            closed.complete(null);
            return;
        }
        // A connection that survived at least one keep-alive counts as healthy and resets the back-off.
        failures = current.healthy ? 1 : failures + 1;
        long delay = Math.min(MAX_RETRY_SECONDS, (long) MIN_RETRY_SECONDS << Math.min(failures - 1, 10));
        if (wasConnected || failures == 1) {
            LOGGER.warn("No connection to the Discord bot ({}), retrying in {}s", reason, delay);
        } else {
            LOGGER.debug("No connection to the Discord bot ({}), retrying in {}s", reason, delay);
        }
        executor.schedule(this::connect, delay, TimeUnit.SECONDS);
    }

    /** A WebSocket accepts only one outgoing message at a time. */
    private void sendNext() {
        Session current = session;
        if (!connected || sending || closeSent) {
            return;
        }
        String next = outgoing.poll();
        if (next == null) {
            if (closing) {
                closeSent = true;
                current.socket.sendClose(WebSocket.NORMAL_CLOSURE, "server stopped");
            }
            return;
        }
        sending = true;
        current.socket.sendText(next, true).whenComplete((socket, error) -> submit(() -> {
            if (current != session) {
                return;
            }
            sending = false;
            if (error != null) {
                lost(current, describe(error));
            } else {
                sendNext();
            }
        }));
    }

    /** Notices connections that died without a close, e.g. when a proxy or the network dropped them. */
    private void keepAlive() {
        Session current = session;
        if (!connected || closing) {
            return;
        }
        if (System.nanoTime() - current.lastReceived > TimeUnit.SECONDS.toNanos(SILENCE_LIMIT_SECONDS)) {
            lost(current, "no response");
            return;
        }
        current.socket.sendPing(ByteBuffer.allocate(0));
    }

    private void submit(Runnable task) {
        try {
            executor.execute(task);
        } catch (RejectedExecutionException e) {
            // shut down, nothing left to do
        }
    }

    private static String describe(Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        if (cause instanceof WebSocketHandshakeException handshake) {
            return "HTTP " + handshake.getResponse().statusCode();
        }
        return cause.toString();
    }

    /** One connection attempt. Callbacks run on HTTP client threads. */
    private final class Session implements WebSocket.Listener {
        private final StringBuilder incoming = new StringBuilder();
        private WebSocket socket;
        private volatile long lastReceived = System.nanoTime();
        private volatile boolean healthy;

        @Override
        public void onOpen(WebSocket webSocket) {
            lastReceived = System.nanoTime();
            submit(() -> opened(this, webSocket));
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            lastReceived = System.nanoTime();
            if (incoming.length() + data.length() > MAX_MESSAGE_CHARS) {
                submit(() -> lost(this, "message too large"));
                return null;
            }
            incoming.append(data);
            if (last) {
                String message = incoming.toString();
                incoming.setLength(0);
                try {
                    messageHandler.accept(message);
                } catch (RuntimeException e) {
                    LOGGER.error("Failed to handle a message from the Discord bot", e);
                }
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onPing(WebSocket webSocket, ByteBuffer message) {
            lastReceived = System.nanoTime();
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onPong(WebSocket webSocket, ByteBuffer message) {
            lastReceived = System.nanoTime();
            healthy = true;
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            submit(() -> lost(this, "closed by the bot: " + statusCode + " " + reason));
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            submit(() -> lost(this, describe(error)));
        }
    }
}
