package com.tavern.discord.layer;

import com.tavern.utilities.log.LifecycleLogger;
import net.dv8tion.jda.api.events.session.*;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.requests.CloseCode;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Logs Discord gateway connect / disconnect events through {@link LifecycleLogger} ({@code event=discord.*})
 */
final class DiscordLifecycleListener extends ListenerAdapter {
    static final LifecycleLogger lifecycle = LifecycleLogger.of("discord");

    private final AtomicReference<OffsetDateTime> disconnectedAt = new AtomicReference<>();

    @Override
    public void onReady(ReadyEvent event) {
        lifecycle.info("connected",
            "user", event.getJDA().getSelfUser().getName(),
            "guilds", event.getGuildTotalCount(),
            "guildsAvailable", event.getGuildAvailableCount(),
            "gatewayPingMs", event.getJDA().getGatewayPing()
        );
    }

    @Override
    public void onSessionDisconnect(SessionDisconnectEvent event) {
        disconnectedAt.set(event.getTimeDisconnected());
        CloseCode closeCode = event.getCloseCode();
        lifecycle.warn("disconnected",
            "closeCode", closeCode == null ? null : closeCode.getCode(),
            "closeReason", closeCode == null ? null : closeCode.name(),
            "closedByServer", event.isClosedByServer()
        );
    }

    @Override
    public void onSessionResume(SessionResumeEvent event) {
        logReconnected("resume");
    }

    @Override
    public void onSessionRecreate(SessionRecreateEvent event) {
        logReconnected("recreate");
    }

    @Override
    public void onShutdown(ShutdownEvent event) {
        CloseCode closeCode = event.getCloseCode();
        lifecycle.info("shutdown",
            "closeCode", event.getCode(),
            "closeReason", closeCode == null ? null : closeCode.name()
        );
    }

    private void logReconnected(String type) {
        OffsetDateTime since = disconnectedAt.getAndSet(null);
        lifecycle.info("reconnected",
            "type", type,
            "downtimeMs", since == null ? null : Duration.between(since, OffsetDateTime.now()).toMillis()
        );
    }
}
