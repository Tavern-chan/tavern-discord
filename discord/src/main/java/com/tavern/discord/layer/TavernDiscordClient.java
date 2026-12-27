package com.tavern.discord.layer;

import club.minnced.discord.jdave.interop.JDaveSessionFactory;
import com.google.common.util.concurrent.ThreadFactoryBuilder;
import com.tavern.discord.layer.command.message.MessageOptionConverter;
import com.tavern.discord.layer.command.slash.SlashCommandListener;
import com.tavern.discord.layer.command.slash.TavernSlashCommandFactory;
import com.tavern.domain.model.discord.DiscordInterface;
import com.tavern.domain.model.guild.GuildId;
import com.tavern.domain.model.guild.config.GuildConfigRepository;
import com.tavern.utilities.StringUtils;
import com.tavern.utilities.convert.*;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.audio.AudioModuleConfig;
import net.dv8tion.jda.api.entities.*;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.entities.channel.unions.GuildChannelUnion;
import net.dv8tion.jda.api.events.GenericEvent;
import net.dv8tion.jda.api.events.session.SessionResumeEvent;
import net.dv8tion.jda.api.hooks.IEventManager;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.utils.cache.CacheFlag;
import org.slf4j.ext.XLogger;
import org.slf4j.ext.XLoggerFactory;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.function.Predicate;

import static net.dv8tion.jda.api.requests.GatewayIntent.*;

public final class TavernDiscordClient implements AutoCloseable {
    private static final XLogger logger = XLoggerFactory.getXLogger(TavernDiscordClient.class);

    private static final Duration SHUTDOWN_TIMEOUT = Duration.ofSeconds(10);

    private final JDA jda;
    private final DiscordInterfaceImpl discordInterface;
    private final String defaultCommandPrefix;
    private final Function<GuildId, Optional<String>> guildCommandPrefix;
    private final Injectables injectables;
    private final TavernSlashCommandCache slashCommandCache;
    private final TypeConverterRegistry typeConverter;

    private TavernDiscordClient(TavernDiscordClient.Builder builder) {
        this.discordInterface = builder.discordInterface;
        this.defaultCommandPrefix = builder.defaultCommandPrefix;
        this.guildCommandPrefix = builder.guildCommandPrefix;
        this.injectables = Objects.requireNonNullElseGet(builder.injectables, () -> new Injectables.Builder().build());

        // Internal type conversions
        TypeConverterRegistry typeConverter = TypeConverterRegistries.ofRegistries(
            TypeConverterRegistries.ofConvertersBuilder()
                .add(TypeConverter.of(OptionMapping.class, String.class, OptionMapping::getAsString))
                .add(TypeConverter.of(OptionMapping.class, Long.class, OptionMapping::getAsLong))
                .add(TypeConverter.of(OptionMapping.class, Long.TYPE, OptionMapping::getAsLong))
                .add(TypeConverter.of(OptionMapping.class, Integer.class, OptionMapping::getAsInt))
                .add(TypeConverter.of(OptionMapping.class, Integer.TYPE, OptionMapping::getAsInt))
                .add(TypeConverter.of(OptionMapping.class, Double.class, OptionMapping::getAsDouble))
                .add(TypeConverter.of(OptionMapping.class, Double.TYPE, OptionMapping::getAsDouble))
                .add(TypeConverter.of(OptionMapping.class, Boolean.class, OptionMapping::getAsBoolean))
                .add(TypeConverter.of(OptionMapping.class, Boolean.TYPE, OptionMapping::getAsBoolean))
                .add(TypeConverter.of(OptionMapping.class, Message.Attachment.class, OptionMapping::getAsAttachment))
                .add(TypeConverter.of(OptionMapping.class, GuildChannelUnion.class, OptionMapping::getAsChannel))
                .add(TypeConverter.of(OptionMapping.class, Member.class, OptionMapping::getAsMember))
                .add(TypeConverter.of(OptionMapping.class, IMentionable.class, OptionMapping::getAsMentionable))
                .add(TypeConverter.of(OptionMapping.class, Role.class, OptionMapping::getAsRole))
                .add(TypeConverter.of(OptionMapping.class, User.class, OptionMapping::getAsUser))
                .add(TypeConverter.of(OptionMapping.class, TextChannel.class, option -> {
                    if (option.getChannelType() != ChannelType.TEXT) {
                        throw new RuntimeException("Channel " + option.getAsChannel().getAsMention() + " is not a text channel");
                    }
                    return option.getAsChannel().asTextChannel();
                }))
                .add(TypeConverter.of(OptionMapping.class, VoiceChannel.class, option -> {
                    if (option.getChannelType() != ChannelType.VOICE) {
                        throw new RuntimeException("Channel " + option.getAsChannel().getAsMention() + " is not a voice channel");
                    }
                    return option.getAsChannel().asVoiceChannel();
                }))
                .build(),
            TypeConverterRegistries.defaultRegistry()
        );
        if (null != builder.typeConverter) {
            typeConverter = TypeConverterRegistries.ofRegistries(
                builder.typeConverter,
                typeConverter
            );
        }
        this.typeConverter = typeConverter;

        MessageOptionConverter messageOptionConverter = new MessageOptionConverter(typeConverter);
        this.slashCommandCache = new TavernSlashCommandCache(new TavernSlashCommandFactory(), builder.slashCommandListeners, messageOptionConverter);

        DiscordLifecycleListener.lifecycle.info("connecting");

        jda = JDABuilder
            .create(builder.token, Arrays.asList(
                SCHEDULED_EVENTS,
                MESSAGE_CONTENT,
                GUILD_MESSAGE_REACTIONS,
                GUILD_MESSAGES,
                GUILD_PRESENCES,
                GUILD_VOICE_STATES,
                GUILD_MEMBERS
            ))
            .setActivity(Activity.customStatus("At the BAR"))
            .setEventPool(Executors.newCachedThreadPool(new ThreadFactoryBuilder().setNameFormat("JDA Thread %d").build()))
            .setAudioModuleConfig(new AudioModuleConfig().withDaveSessionFactory(
                 new JDaveSessionFactory()
            ))
            .disableCache(CacheFlag.EMOJI, CacheFlag.STICKER)
            .addEventListeners(
                new DiscordLifecycleListener(),
                new SlashCommandListenerAdapter(defaultCommandPrefix, guildCommandPrefix, injectables, typeConverter, messageOptionConverter, slashCommandCache)
            )
            .addEventListeners(builder.eventListeners.toArray())
            .build();
        this.discordInterface.jda(jda);

        logger.info("Logged in as {}", jda.getSelfUser().getName());
    }

    public void initializeGuilds(GuildConfigRepository repository, Set<GuildId> knownGuilds) {
        jda.getGuilds().stream()
            .map(Guild::getId)
            .map(GuildId::new)
            .filter(Predicate.not(knownGuilds::contains))
            .forEach(guild -> repository.save(discordInterface.newGuild(guild)));
    }

    public boolean awaitReady() throws InterruptedException {
        JDA.Status[] failOn = { JDA.Status.FAILED_TO_LOGIN, JDA.Status.SHUTTING_DOWN, JDA.Status.DISCONNECTED };
        jda.awaitStatus(JDA.Status.CONNECTED,
            failOn
        );

        JDA.Status status = jda.getStatus();
        if (JDA.Status.CONNECTED == status) {
            this.slashCommandCache.postCommands(jda);
            return true;
        } else {
            logger.error("Failed to connect to Discord API. Status: {}", status);
            DiscordLifecycleListener.lifecycle.error("connect_failed", "status", status);
            return false;
        }
    }

    public DiscordInterface getInterface() {
        return discordInterface;
    }

    @Override
    public void close() {
        DiscordLifecycleListener.lifecycle.info("disconnecting", "status", jda.getStatus());
        jda.shutdown();
        try {
            if (!jda.awaitShutdown(SHUTDOWN_TIMEOUT)) {
                DiscordLifecycleListener.lifecycle.warn("shutdown_timeout", "timeoutMs", SHUTDOWN_TIMEOUT.toMillis());
                jda.shutdownNow();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            jda.shutdownNow();
        }
    }

    public static Builder builder(DiscordInterfaceImpl discordInterface, String token) {
        return new Builder(discordInterface, token);
    }

    public static class Builder {
        private static final String DEFAULT_COMMAND_PREFIX = "$";

        private final DiscordInterfaceImpl discordInterface;
        private final String token;
        private final List<Class<? extends SlashCommandListener>> slashCommandListeners = new ArrayList<>();
        private final List<Object> eventListeners = new ArrayList<>();
        private String defaultCommandPrefix = DEFAULT_COMMAND_PREFIX;
        private Function<GuildId, Optional<String>> guildCommandPrefix = __ -> Optional.empty();
        private Injectables injectables = null;
        private TypeConverterRegistry typeConverter = null;

        public Builder(DiscordInterfaceImpl discordInterface, String token) {
            this.discordInterface = discordInterface;
            this.token = token;
        }

        /**
         * Prefix of message commands, e.g. {@code $play ...}. Defaults to {@value DEFAULT_COMMAND_PREFIX} when null or blank
         */
        public Builder commandPrefix(String prefix) {
            this.defaultCommandPrefix = StringUtils.isNullOrBlank(prefix) ? DEFAULT_COMMAND_PREFIX : prefix.strip();
            return this;
        }

        /**
         * Looks up a guild's own message command prefix, empty to use the {@link #commandPrefix default}. Called for
         * every guild message, so it should be fast
         */
        public Builder guildCommandPrefix(Function<GuildId, Optional<String>> guildCommandPrefix) {
            this.guildCommandPrefix = Objects.requireNonNull(guildCommandPrefix);
            return this;
        }

        public Builder listener(Class<? extends SlashCommandListener> listener) {
            slashCommandListeners.add(listener);
            return this;
        }

        public Builder listeners(List<Class<? extends SlashCommandListener>> listeners) {
            slashCommandListeners.addAll(listeners);
            return this;
        }

        /**
         * Additional JDA event listeners ({@link ListenerAdapter}s), e.g. for voice state updates
         */
        public Builder eventListener(Object listener) {
            eventListeners.add(Objects.requireNonNull(listener, "listener"));
            return this;
        }

        public Builder injectables(Injectables injectables) {
            this.injectables = injectables;
            return this;
        }

        public Builder typeConverter(TypeConverterRegistry typeConverter) {
            this.typeConverter = typeConverter;
            return this;
        }

        public TavernDiscordClient build() {
            return new TavernDiscordClient(this);
        }

    }
}
