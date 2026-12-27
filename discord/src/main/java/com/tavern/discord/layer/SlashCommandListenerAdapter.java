package com.tavern.discord.layer;

import com.tavern.discord.layer.annotations.*;
import com.tavern.discord.layer.command.CommandContext;
import com.tavern.discord.layer.command.CommandId;
import com.tavern.discord.layer.command.message.MessageCommandAlias;
import com.tavern.discord.layer.command.message.MessageOptionConverter;
import com.tavern.discord.layer.command.slash.SlashCommandListener;
import com.tavern.discord.layer.command.slash.TavernSlashCommand;
import com.tavern.discord.layer.command.slash.annotations.*;
import com.tavern.domain.model.discord.UserId;
import com.tavern.domain.model.guild.GuildId;
import com.tavern.utilities.StringUtils;
import com.tavern.utilities.convert.*;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.utils.FileUpload;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import net.dv8tion.jda.api.utils.messages.MessageEditData;
import org.slf4j.ext.XLogger;
import org.slf4j.ext.XLoggerFactory;

import java.lang.reflect.*;
import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Routes slash commands, messages starting with the command prefix (message commands), and clicks on buttons whose ID
 * is a {@link CommandId} (e.g. {@code music:pause}), to their listeners
 */
class SlashCommandListenerAdapter extends ListenerAdapter {
    private static final XLogger logger = XLoggerFactory.getXLogger(SlashCommandListenerAdapter.class);
    private static final String GUILD_ONLY = "Tavern only accepts commands from a guild";

    private final String defaultPrefix;
    private final Function<GuildId, Optional<String>> guildPrefix;
    private final Injectables injectables;
    private final TypeConverterRegistry optionTypeConverter;
    private final MessageOptionConverter messageOptionConverter;
    private final TavernSlashCommandCache commandCache;
    private final TypeConverterRegistry returnTypeConverter;

    /**
     * @param defaultPrefix Message command prefix of guilds without their own
     * @param guildPrefix Looks up a guild's own message command prefix. Called for every guild message, so it should be fast
     */
    public SlashCommandListenerAdapter(
        String defaultPrefix,
        Function<GuildId, Optional<String>> guildPrefix,
        Injectables injectables,
        TypeConverterRegistry optionTypeConverter,
        MessageOptionConverter messageOptionConverter,
        TavernSlashCommandCache commandCache
    ) {
        this.defaultPrefix = defaultPrefix;
        this.guildPrefix = guildPrefix;
        this.injectables = injectables;
        this.optionTypeConverter = optionTypeConverter;
        this.messageOptionConverter = messageOptionConverter;
        this.commandCache = commandCache;

        this.returnTypeConverter = TypeConverterRegistries.ofConvertersBuilder()
            .add(TypeConverter.of(MessageCreateData.class, MessageCreateData.class, Function.identity()))
            .add(TypeConverter.of(String.class, MessageCreateData.class, MessageCreateData::fromContent))
            .add(TypeConverter.of(MessageEditData.class, MessageCreateData.class, MessageCreateData::fromEditData))
            .add(TypeConverter.of(MessageEmbed.class, MessageCreateData.class, MessageCreateData::fromEmbeds))
            .add(TypeConverter.of(FileUpload.class, MessageCreateData.class, MessageCreateData::fromFiles))
            .build();
    }

    @Override
    public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
        if (null == event.getGuild()) {
            // Ignore attempted non-guild interactions
            logger.trace("Ignoring non-guild slash command interaction: {}", event);
            event.reply(GUILD_ONLY)
                .setEphemeral(true)
                .queue();
            return;
        }

        CommandId commandId = new CommandId(event.getName(), event.getSubcommandGroup(), event.getSubcommandName());

        TavernSlashCommand command = commandCache.getCommand(commandId.command());
        if (null == command) {
            logger.trace("Ignoring unknown slash command: {}", commandId.command());
            event.reply(String.format("Unknown command '%s'", commandId.command()))
                .setEphemeral(true)
                .queue();
            return;
        }

        if (!command.isValid(commandId)) {
            logger.trace("No command class for command: {}", commandId);
            event.reply(String.format("Unknown command '%s'", commandId))
                .setEphemeral(true)
                .queue();
            return;
        }

        execute(
            commandId,
            command,
            new SlashCommandContext(event),
            context -> context.add(SlashCommandInteractionEvent.class, () -> event),
            (option, parameter) -> event.getOption(option.name(), optionTypeConverter.get(OptionMapping.class, parameter.getType()).function())
        );
    }

    @Override
    public void onButtonInteraction(ButtonInteractionEvent event) {
        String componentId = event.getComponentId();
        CommandId commandId;
        try {
            commandId = CommandId.parse(componentId);
        } catch (IllegalArgumentException ex) {
            logger.trace("Ignoring button with unknown id: {}", componentId);
            return;
        }

        TavernSlashCommand command = commandCache.getCommand(commandId.command());
        if (null == command || !command.isValid(commandId)) {
            // Could be a button handled elsewhere, so don't reply
            logger.trace("Ignoring button for unknown command: {}", componentId);
            return;
        }

        ButtonCommandContext commandContext = new ButtonCommandContext(event);
        if (null == event.getGuild()) {
            logger.trace("Ignoring non-guild button interaction: {}", componentId);
            commandContext.reply(GUILD_ONLY);
            return;
        }

        try {
            execute(
                commandId,
                command,
                commandContext,
                context -> context.add(ButtonInteractionEvent.class, () -> event),
                // Buttons carry no options, so commands get their defaults
                (option, parameter) -> null
            );
        } finally {
            commandContext.acknowledgeIfUnanswered();
        }
    }

    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        if (event.getAuthor().isBot() || event.isWebhookMessage()) {
            return;
        }

        String content = event.getMessage().getContentRaw();
        String prefix = prefix(event);
        if (!content.startsWith(prefix)) {
            return;
        }
        String body = content.substring(prefix.length()).strip();
        if (body.isEmpty()) {
            return;
        }

        String alias = body.split("\\s+", 2)[0];
        if (TavernSlashCommandCache.HELP_ALIAS.equalsIgnoreCase(alias)) {
            new MessageCommandContext(event).reply(commandCache.messageCommandHelp(prefix));
            return;
        }
        List<MessageCommandAlias> messageCommands = commandCache.getMessageCommands(alias);
        if (messageCommands.isEmpty()) {
            // Could be meant for another bot sharing the prefix, so don't reply
            logger.trace("Ignoring unknown message command: {}", alias);
            return;
        }

        CommandContext commandContext = new MessageCommandContext(event);
        if (!event.isFromGuild()) {
            logger.trace("Ignoring non-guild message command: {}", alias);
            commandContext.reply(GUILD_ONLY);
            return;
        }

        // First format that matches and whose values convert wins, e.g. 'roll 2 6' doesn't match 'roll {count}d{sides}'
        // but does match 'roll {count} {sides}'
        IllegalArgumentException conversionError = null;
        for (MessageCommandAlias messageCommand: messageCommands) {
            Optional<Map<String, String>> values = messageCommand.format().match(body);
            if (values.isEmpty()) {
                continue;
            }

            Map<String, Object> options;
            try {
                options = convertMessageOptions(messageCommand, values.get());
            } catch (IllegalArgumentException ex) {
                logger.trace("Invalid message command options for format '{}': {}", messageCommand.format(), body, ex);
                if (null == conversionError) {
                    conversionError = ex;
                }
                continue;
            }

            TavernSlashCommand command = commandCache.getCommand(messageCommand.commandId().command());
            if (null == command) {
                throw new IllegalStateException("No command for message command " + messageCommand.commandId());
            }
            execute(
                messageCommand.commandId(),
                command,
                commandContext,
                context -> context.add(MessageReceivedEvent.class, () -> event),
                (option, parameter) -> options.get(option.name())
            );
            return;
        }

        if (null != conversionError) {
            commandContext.reply(conversionError.getMessage() + "\n" + usage(prefix, messageCommands));
            return;
        }
        logger.trace("Message command '{}' doesn't match any format", body);
        commandContext.reply(usage(prefix, messageCommands));
    }

    private String prefix(MessageReceivedEvent event) {
        if (!event.isFromGuild()) {
            return defaultPrefix;
        }
        try {
            return guildPrefix.apply(new GuildId(event.getGuild().getId())).orElse(defaultPrefix);
        } catch (RuntimeException ex) {
            logger.warn("Failed to look up the command prefix of guild {}, using the default", event.getGuild().getId(), ex);
            return defaultPrefix;
        }
    }

    private Map<String, Object> convertMessageOptions(MessageCommandAlias messageCommand, Map<String, String> values) {
        Map<String, Object> options = new HashMap<>();
        Constructor<?> constructor = getCommandCreator(messageCommand.commandClass());
        for (Parameter parameter: constructor.getParameters()) {
            SlashCommandOption option = parameter.getAnnotation(SlashCommandOption.class);
            if (null != option && values.containsKey(option.name())) {
                options.put(option.name(), messageOptionConverter.convert(values.get(option.name()), parameter.getType()));
            }
        }
        return options;
    }

    private static String usage(String prefix, List<MessageCommandAlias> messageCommands) {
        return messageCommands.stream()
            .map(messageCommand -> "`" + prefix + messageCommand.format().getFormat() + "`")
            .collect(Collectors.joining("\n", "Usage:\n", ""));
    }

    /**
     * @param configureContext Add source specific contextuals (the original event)
     * @param optionResolver Resolves the value of a command class constructor parameter
     */
    private void execute(
        CommandId commandId,
        TavernSlashCommand command,
        CommandContext commandContext,
        Consumer<Injectables.Builder> configureContext,
        BiFunction<SlashCommandOption, Parameter, Object> optionResolver
    ) {
        // Locate listener method
        SlashCommandListener listener = commandCache.createListener(commandId);
        if (null == listener) {
            logger.trace("No listener for command: {}", commandId);
            commandContext.replyEphemeral(String.format("Unknown command '%s'", commandId));
            return;
        }

        Injectables contextuals = createContext(commandContext, configureContext);

        // Inject into class fields
        for (Field field: listener.getClass().getDeclaredFields()) {
            Inject inject = field.getAnnotation(Inject.class);
            Context context = field.getAnnotation(Context.class);

            if (null != inject) {
                try {
                    if (field.canAccess(listener) || field.trySetAccessible()) {
                        field.set(listener, injectables.get(field.getType()));
                    }
                } catch (IllegalAccessException ex) {
                    throw new IllegalStateException("Failed to inject field " + field.getName(), ex);
                }
            } else if (null != context) {
                try {
                    if (field.canAccess(listener) || field.trySetAccessible()) {
                        field.set(listener, contextuals.get(field.getType()));
                    }
                } catch (IllegalAccessException ex) {
                    throw new IllegalStateException("Failed to inject context field " + field.getName(), ex);
                }
            }
        }

        final Class<?> commandClass = command.getCommandClass(commandId);
        final Object commandInstance = null != commandClass ? createCommandInstance(commandClass, optionResolver) : null;

        // First look for command specifiers, then matching command class
        Method commandMethod = Arrays.stream(listener.getClass().getMethods())
            .filter(method -> {
                SlashCommandHandler handler = method.getAnnotation(SlashCommandHandler.class);
                return null != handler
                    && commandId.equals(new CommandId(
                    handler.command(),
                    handler.subCommandGroup().isBlank() ? null : handler.subCommandGroup(),
                    handler.subCommand().isBlank() ? null : handler.subCommand()
                ));
            }).findFirst().orElse(null);
        // If still null, attempt to match by command class
        if (null == commandMethod) {
            commandMethod = Arrays.stream(listener.getClass().getMethods())
                .filter(method -> {
                    SlashCommandHandler handler = method.getAnnotation(SlashCommandHandler.class);
                    return null != handler
                        && Arrays.asList(method.getParameterTypes()).contains(commandClass);
                }).findFirst().orElseThrow(() -> new IllegalStateException("Failed to locate command method for " + commandId));
        }
        SlashCommandHandler commandHandler = commandMethod.getAnnotation(SlashCommandHandler.class);

        // Build method parameters
        Object[] commandParameters = Arrays.stream(commandMethod.getParameters())
            .map(parameter -> {
                Inject inject = parameter.getAnnotation(Inject.class);
                Context context = parameter.getAnnotation(Context.class);

                if (null != inject) {
                    return injectables.get(parameter.getType());
                } else if (null != context) {
                    return contextuals.get(parameter.getType());
                } else if (Objects.equals(commandClass, parameter.getType())) {
                    return commandInstance;
                } else {
                    logger.trace("Unknown mapping for parameter type '{}'", parameter.getType().getSimpleName());
                    return null;
                }
            }).toArray();

        try {
            Object ret = commandMethod.invoke(listener, commandParameters);

            if (!void.class.equals(commandMethod.getReturnType()) && null != ret) {
                // Attempt to convert non-collection types with the type converter
                TypeConverter<?, MessageCreateData> converter = returnTypeConverter.get(commandMethod.getReturnType(), MessageCreateData.class);
                if (null != converter) {
                    MessageCreateData replyData = unsafeConvert(converter, ret);
                    if (null != replyData) {
                        commandContext.reply(replyData);
                    }
                }
            }
        } catch (IllegalAccessException ex) {
            throw new IllegalStateException("Failed to invoke command method", ex);
        } catch (InvocationTargetException ex) {
            Throwable cause = ex.getCause();
            for (ErrorResponse errorResponse: commandHandler.errorResponses()) {
                if (errorResponse.value().isAssignableFrom(cause.getClass())) {
                    if (StringUtils.isNullOrBlank(errorResponse.message())) {
                        commandContext.replyEphemeral(cause.getMessage());
                    } else {
                        commandContext.replyEphemeral(errorResponse.message());
                    }
                    return;
                }
            }
            logger.error("Failed to execute command", ex);
        }
    }

    @SuppressWarnings("unchecked")
    private <F, T> T unsafeConvert(TypeConverter<F, T> converter, Object value) {
        return converter.convert((F) value);
    }

    private Injectables createContext(CommandContext commandContext, Consumer<Injectables.Builder> configure) {
        Injectables.Builder context = Injectables.builder()
            .add(CommandContext.class, () -> commandContext)
            .add(JDA.class, commandContext::getJDA)
            .add(MessageChannel.class, commandContext::getChannel)
            .add(UserId.class, () -> new UserId(commandContext.getUser().getId()));

        if (commandContext.getMember() != null) {
            context.add(Member.class, commandContext::getMember);
        }
        if (commandContext.getGuild() != null) {
            final String guildId = commandContext.getGuild().getId();
            context.add(Guild.class, commandContext::getGuild)
                .add(GuildId.class, () -> new GuildId(guildId));
        }
        configure.accept(context);

        return context.build();
    }

    @SuppressWarnings("unchecked")
    private <T> Constructor<T> getCommandCreator(Class<T> commandClass) {
        return (Constructor<T>) Arrays.stream(commandClass.getConstructors())
            .filter(constructor -> null != constructor.getAnnotation(SlashCommandCreator.class))
            .findFirst().orElseThrow(() -> new IllegalArgumentException(String.format("Command type '%s' has no constructor annotated with @SlashCommandCreator", commandClass.getSimpleName())));
    }

    private <T> T createCommandInstance(Class<T> commandClass, BiFunction<SlashCommandOption, Parameter, Object> optionResolver) {
        // Locate command class constructor
        Constructor<T> commandConstructor = getCommandCreator(commandClass);
        Object[] parameters = Arrays.stream(commandConstructor.getParameters())
            .map(parameter -> {
                SlashCommandOption option = parameter.getAnnotation(SlashCommandOption.class);
                if (null == option) {
                    logger.debug("Unknown mapping for command creator parameter type '{}'", parameter.getType().getSimpleName());
                    return null;
                }
                return optionResolver.apply(option, parameter);
            }).toArray();

        try {
            return commandConstructor.newInstance(parameters);
        } catch (InvocationTargetException | InstantiationException | IllegalAccessException ex) {
            throw new IllegalArgumentException(String.format("Unable to construct instances of command '%s'", commandClass.getSimpleName()), ex);
        }
    }
}
