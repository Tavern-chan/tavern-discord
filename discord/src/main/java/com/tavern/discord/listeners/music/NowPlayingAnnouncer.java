package com.tavern.discord.listeners.music;

import com.tavern.domain.model.audio.PlaybackModes;
import com.tavern.domain.model.audio.SongStartEvent;
import com.tavern.domain.model.audio.song.SongMetadata;
import jakarta.annotation.Nullable;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import org.slf4j.ext.XLogger;
import org.slf4j.ext.XLoggerFactory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Posts the now-playing card (with the music buttons) whenever a new song starts, and removes the buttons from the
 * previously posted card so only the current song's card has them.
 * <p>
 * Runs on the audio player's thread, so all discord requests are queued and never awaited.
 */
final class NowPlayingAnnouncer implements Consumer<SongStartEvent> {
    private static final XLogger logger = XLoggerFactory.getXLogger(NowPlayingAnnouncer.class);

    private final JDA jda;
    private String channelId;
    private PlaybackModes playbackModes;
    private Card currentCard;
    private final Map<MessageKey, ManualCard> manualCards = new HashMap<>();

    NowPlayingAnnouncer(JDA jda, String channelId) {
        this.jda = Objects.requireNonNull(jda);
        this.channelId = Objects.requireNonNull(channelId);
    }

    /**
     * Post the following cards to this channel
     */
    synchronized void setChannel(String channelId) {
        this.channelId = Objects.requireNonNull(channelId);
    }

    synchronized void updatePlaybackModes(PlaybackModes modes) {
        updatePlaybackModes(modes, null);
    }

    synchronized void updatePlaybackModes(PlaybackModes modes, @Nullable Message sourceMessage) {
        rememberPlaybackModes(modes);
        if (null != currentCard) {
            updateComponents(currentCard, playbackModes);
        }
        if (null != sourceMessage && !isCurrentCard(sourceMessage)) {
            updateManualCard(sourceMessage, playbackModes);
        }
    }

    @Override
    public synchronized void accept(SongStartEvent event) {
        SongMetadata song = event.song();
        rememberPlaybackModes(event.modes());
        retire(currentCard);

        Card card = new Card(playbackModes);
        currentCard = card;

        GuildMessageChannel channel = jda.getChannelById(GuildMessageChannel.class, channelId);
        if (null == channel) {
            logger.warn("Can't announce '{}', channel {} not found", song.getTitle(), channelId);
            currentCard = null;
            return;
        }

        try {
            channel.sendMessageEmbeds(SongEmbedFactory.sendPlaying(song))
                .setComponents(SongEmbedFactory.getMusicButtons(card.renderedModes))
                .queue(
                    message -> onSent(card, message),
                    ex -> logger.warn("Failed to announce '{}' in channel {}", song.getTitle(), channel.getId(), ex)
                );
        } catch (RuntimeException ex) {
            // e.g. missing permissions are thrown before the request is queued
            logger.warn("Failed to announce '{}' in channel {}", song.getTitle(), channel.getId(), ex);
        }
    }

    private synchronized void onSent(Card card, Message message) {
        card.channelId = message.getChannelId();
        card.messageId = message.getId();
        if (card.retired || card != currentCard) {
            card.retired = true;
            removeButtons(card.channelId, card.messageId);
            return;
        }
        updateComponents(card, playbackModes);
    }

    private void rememberPlaybackModes(PlaybackModes modes) {
        Objects.requireNonNull(modes);
        if (null == playbackModes || modes.revision() > playbackModes.revision()) {
            playbackModes = modes;
        }
    }

    private void updateComponents(Card card, PlaybackModes modes) {
        if (null == card || card.retired || null == card.messageId || null == modes) {
            return;
        }
        if (null == card.requestedModes || modes.revision() > card.requestedModes.revision()) {
            card.requestedModes = modes;
        }
        sendNextComponentUpdate(card);
    }

    private void sendNextComponentUpdate(Card card) {
        if (card.retired || card.editInFlight || null == card.requestedModes
            || card.requestedModes.revision() <= card.renderedModes.revision()
            || card.requestedModes.revision() <= card.failedRevision) {
            return;
        }

        GuildMessageChannel channel = jda.getChannelById(GuildMessageChannel.class, card.channelId);
        if (null == channel) {
            card.failedRevision = card.requestedModes.revision();
            logger.debug("Can't update buttons on message {}, channel {} not found", card.messageId, card.channelId);
            return;
        }

        PlaybackModes modes = card.requestedModes;
        card.editInFlight = true;
        try {
            channel.editMessageComponentsById(
                card.messageId,
                List.of(SongEmbedFactory.getMusicButtons(modes))
            ).queue(
                ignored -> onComponentsUpdated(card, modes, null),
                ex -> onComponentsUpdated(card, modes, ex)
            );
        } catch (RuntimeException ex) {
            onComponentsUpdated(card, modes, ex);
        }
    }

    private synchronized void onComponentsUpdated(Card card, PlaybackModes modes, Throwable failure) {
        card.editInFlight = false;
        if (null == failure) {
            card.renderedModes = modes;
        } else {
            card.failedRevision = Math.max(card.failedRevision, modes.revision());
            logger.debug("Failed to update buttons on message {}", card.messageId, failure);
        }

        if (card.retired) {
            removeButtons(card.channelId, card.messageId);
        } else {
            sendNextComponentUpdate(card);
        }
    }

    private void retire(Card card) {
        if (null == card || card.retired) {
            return;
        }
        card.retired = true;
        if (!card.editInFlight) {
            removeButtons(card.channelId, card.messageId);
        }
    }

    private void removeButtons(String channelId, String messageId) {
        if (null == channelId || null == messageId) {
            return;
        }
        GuildMessageChannel channel = jda.getChannelById(GuildMessageChannel.class, channelId);
        if (null == channel) {
            logger.debug("Can't remove buttons from message {}, channel {} not found", messageId, channelId);
            return;
        }
        try {
            channel.editMessageComponentsById(messageId, List.of())
                .queue(null, ex -> logger.debug("Failed to remove buttons from message {}", messageId, ex));
        } catch (RuntimeException ex) {
            logger.debug("Failed to remove buttons from message {}", messageId, ex);
        }
    }

    private boolean isCurrentCard(Message message) {
        return null != currentCard
            && Objects.equals(currentCard.channelId, message.getChannelId())
            && Objects.equals(currentCard.messageId, message.getId());
    }

    private void updateManualCard(Message message, PlaybackModes modes) {
        MessageKey key = new MessageKey(message.getChannelId(), message.getId());
        ManualCard card = manualCards.computeIfAbsent(key, ignored -> new ManualCard());
        if (null == card.requestedModes || modes.revision() > card.requestedModes.revision()) {
            card.requestedModes = modes;
        }
        sendNextManualUpdate(key, card);
    }

    private void sendNextManualUpdate(MessageKey key, ManualCard card) {
        if (card.editInFlight || null == card.requestedModes
            || card.requestedModes.revision() <= card.renderedRevision
            || card.requestedModes.revision() <= card.failedRevision) {
            return;
        }

        GuildMessageChannel channel = jda.getChannelById(GuildMessageChannel.class, key.channelId());
        if (null == channel) {
            card.failedRevision = card.requestedModes.revision();
            manualCards.remove(key, card);
            logger.debug("Can't update buttons on manual card {}, channel {} not found", key.messageId(), key.channelId());
            return;
        }

        PlaybackModes modes = card.requestedModes;
        card.editInFlight = true;
        try {
            channel.editMessageComponentsById(
                key.messageId(),
                List.of(SongEmbedFactory.getMusicButtons(modes))
            ).queue(
                ignored -> onManualUpdate(key, card, modes, null),
                ex -> onManualUpdate(key, card, modes, ex)
            );
        } catch (RuntimeException ex) {
            onManualUpdate(key, card, modes, ex);
        }
    }

    private synchronized void onManualUpdate(
        MessageKey key,
        ManualCard card,
        PlaybackModes modes,
        Throwable failure
    ) {
        card.editInFlight = false;
        if (null == failure) {
            card.renderedRevision = modes.revision();
        } else {
            card.failedRevision = Math.max(card.failedRevision, modes.revision());
            logger.debug("Failed to update buttons on manual card {}", key.messageId(), failure);
        }

        if (card.requestedModes.revision() > card.renderedRevision
            && card.requestedModes.revision() > card.failedRevision) {
            sendNextManualUpdate(key, card);
        } else {
            manualCards.remove(key, card);
        }
    }

    private static final class Card {
        private PlaybackModes renderedModes;
        private PlaybackModes requestedModes;
        private String channelId;
        private String messageId;
        private long failedRevision = -1;
        private boolean editInFlight;
        private boolean retired;

        private Card(PlaybackModes modes) {
            this.renderedModes = modes;
        }
    }

    private record MessageKey(String channelId, String messageId) {}

    private static final class ManualCard {
        private PlaybackModes requestedModes;
        private long renderedRevision = -1;
        private long failedRevision = -1;
        private boolean editInFlight;
    }
}
