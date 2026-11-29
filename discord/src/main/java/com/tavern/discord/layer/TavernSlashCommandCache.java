package com.tavern.discord.layer;

import com.tavern.discord.layer.command.CommandId;
import com.tavern.discord.layer.command.message.MessageCommandAlias;
import com.tavern.discord.layer.command.message.MessageCommandFormat;
import com.tavern.discord.layer.command.message.MessageOptionConverter;
import com.tavern.discord.layer.command.slash.*;
import com.tavern.discord.layer.command.slash.annotations.*;
import jakarta.annotation.Nullable;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.interactions.commands.Command;
import org.slf4j.ext.XLogger;
import org.slf4j.ext.XLoggerFactory;

import java.lang.reflect.Parameter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

final class TavernSlashCommandCache {
    private static final XLogger logger = XLoggerFactory.getXLogger(TavernSlashCommandCache.class);
    /**
     * Built-in message command listing the usage of every message command
     */
    static final String HELP_ALIAS = "help";
    /**
     * Help header for message commands of top-level slash commands
     */
    static final String OTHER_HEADER = "other";
    
    private final Map<String, CachedCommandHandler> nameToSlashCommand;
    // Lower-case alias -> message commands, in declaration order
    private final Map<String, List<MessageCommandAlias>> aliasToMessageCommands;
    private final TavernSlashCommandFactory factory;

    TavernSlashCommandCache(TavernSlashCommandFactory factory, Collection<Class<? extends SlashCommandListener>> slashCommandListeners, MessageOptionConverter messageOptionConverter) {
        this.factory = factory;
        this.nameToSlashCommand = slashCommandListeners.stream()
            .map(command -> {
                TavernSlashCommand slashCommand;
                try {
                    slashCommand = command.getConstructor().newInstance().getCommand(factory);
                } catch (NoSuchMethodException ex) {
                    throw new IllegalArgumentException(String.format("SlashCommandListener '%s' must have a default constructor.", command.getSimpleName()), ex);
                } catch (Exception ex) {
                    throw new IllegalArgumentException(String.format("Failed to construct listener '%s'.", command.getSimpleName()), ex);
                }

                return new CachedCommandHandler(slashCommand, command);
            })
            .collect(Collectors.toMap(
                command -> command.command.getSlashCommand().getName(),
                Function.identity()
        ));
        this.aliasToMessageCommands = createMessageCommands(nameToSlashCommand.values(), messageOptionConverter);
    }

    private static Map<String, List<MessageCommandAlias>> createMessageCommands(Collection<CachedCommandHandler> commands, MessageOptionConverter messageOptionConverter) {
        Map<String, List<MessageCommandAlias>> aliasToMessageCommands = new HashMap<>();
        for (CachedCommandHandler handler: commands) {
            handler.command.getCommandClasses().forEach((commandId, commandClass) -> {
                SlashCommand slashCommand = commandClass.getAnnotation(SlashCommand.class);
                if (null == slashCommand) {
                    return;
                }
                for (MessageCommand messageCommand: slashCommand.aliases()) {
                    if (HELP_ALIAS.equalsIgnoreCase(messageCommand.alias())) {
                        throw new IllegalArgumentException(String.format("Message command alias '%s' of command '%s' is reserved", messageCommand.alias(), commandId));
                    }
                    List<MessageCommandAlias> aliases = new ArrayList<>();
                    try {
                        for (MessageCommandFormat format: MessageCommandFormat.of(messageCommand)) {
                            MessageCommandAlias alias = new MessageCommandAlias(commandId, commandClass, format);
                            validateOptions(alias, messageOptionConverter);
                            aliases.add(alias);
                        }
                    } catch (RuntimeException ex) {
                        throw new IllegalArgumentException(String.format("Invalid message command '%s' for command '%s'", messageCommand.alias(), commandId), ex);
                    }
                    List<MessageCommandAlias> registered = aliasToMessageCommands.computeIfAbsent(messageCommand.alias().toLowerCase(Locale.ROOT), __ -> new ArrayList<>());
                    for (MessageCommandAlias alias: aliases) {
                        registered.add(alias);
                        logger.debug("Registered message command '{}' for command '{}'", alias.format(), commandId);
                    }
                }
            });
        }
        return aliasToMessageCommands;
    }

    private static void validateOptions(MessageCommandAlias alias, MessageOptionConverter messageOptionConverter) {
        Map<String, Parameter> options = new HashMap<>();
        Arrays.stream(alias.commandClass().getConstructors())
            .filter(constructor -> null != constructor.getAnnotation(SlashCommandCreator.class))
            .findFirst()
            .ifPresent(constructor -> {
                for (Parameter parameter: constructor.getParameters()) {
                    SlashCommandOption option = parameter.getAnnotation(SlashCommandOption.class);
                    if (null != option) {
                        options.put(option.name(), parameter);
                    }
                }
            });

        List<String> placeholders = alias.format().getPlaceholders();
        for (String placeholder: placeholders) {
            Parameter parameter = options.get(placeholder);
            if (null == parameter) {
                throw new IllegalArgumentException(String.format("Placeholder '{%s}' doesn't match any option. Must be one of %s", placeholder, options.keySet()));
            }
            if (!messageOptionConverter.supports(parameter.getType())) {
                throw new IllegalArgumentException(String.format("Option '%s' of type '%s' can't be used in message commands", placeholder, parameter.getType().getSimpleName()));
            }
        }
        options.forEach((name, parameter) -> {
            if (parameter.getAnnotation(SlashCommandOption.class).required() && !placeholders.contains(name)) {
                throw new IllegalArgumentException(String.format("Required option '%s' is missing from format '%s'", name, alias.format()));
            }
            if (parameter.getType().isPrimitive() && !placeholders.contains(name)) {
                throw new IllegalArgumentException(String.format("Primitive option '%s' is missing from format '%s'", name, alias.format()));
            }
        });
    }

    @Nullable
    public TavernSlashCommand getCommand(String name) {
        if (!nameToSlashCommand.containsKey(name)) {
            return null;
        }
        return nameToSlashCommand.get(name).command;
    }

    /**
     * @param alias Message command alias (case-insensitive)
     * @return Message commands with this alias in declaration order, or an empty list
     */
    public List<MessageCommandAlias> getMessageCommands(String alias) {
        return aliasToMessageCommands.getOrDefault(alias.toLowerCase(Locale.ROOT), List.of());
    }

    /**
     * @return Every message command, sorted by alias, then in declaration order
     */
    public List<MessageCommandAlias> getAllMessageCommands() {
        return aliasToMessageCommands.entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .flatMap(entry -> entry.getValue().stream())
            .toList();
    }

    /**
     * Message commands for subcommands are grouped under a header naming their parent command (and subcommand group),
     * sorted by header; the ones for top-level slash commands, and help, are grouped under an "other" header at the end.
     * Commands in each group are sorted by alias, then in declaration order
     *
     * @param prefix Message command prefix
     * @return Usage of every message command as {@code command: description}, with the description of the slash command it runs
     */
    public String messageCommandHelp(String prefix) {
        List<MessageCommandAlias> topLevel = new ArrayList<>();
        Map<String, List<MessageCommandAlias>> headerToCommands = new TreeMap<>();
        for (MessageCommandAlias messageCommand: getAllMessageCommands()) {
            CommandId commandId = messageCommand.commandId();
            if (null == commandId.subCommandGroup() && null == commandId.subCommand()) {
                topLevel.add(messageCommand);
            } else {
                headerToCommands.computeIfAbsent(slashCommandParent(commandId), header -> new ArrayList<>()).add(messageCommand);
            }
        }

        StringBuilder help = new StringBuilder("# Message Commands\n");
        for (Map.Entry<String, List<MessageCommandAlias>> group: headerToCommands.entrySet()) {
            help.append("\n## ").append(group.getKey());
            for (MessageCommandAlias messageCommand: group.getValue()) {
                appendHelpLine(help, prefix, messageCommand);
            }
        }
        help.append("\n## ").append(OTHER_HEADER);
        boolean helpListed = false;
        for (MessageCommandAlias messageCommand: topLevel) {
            if (!helpListed && HELP_ALIAS.compareTo(messageCommand.format().getAlias().toLowerCase(Locale.ROOT)) < 0) {
                appendHelpLine(help, prefix, HELP_ALIAS, "Show this message");
                helpListed = true;
            }
            appendHelpLine(help, prefix, messageCommand);
        }
        if (!helpListed) {
            appendHelpLine(help, prefix, HELP_ALIAS, "Show this message");
        }
        return help.toString();
    }

    private static String slashCommandParent(CommandId commandId) {
        return null == commandId.subCommandGroup()
            ? commandId.command()
            : commandId.command() + ' ' + commandId.subCommandGroup();
    }

    private static void appendHelpLine(StringBuilder help, String prefix, MessageCommandAlias messageCommand) {
        // Message commands are only registered for classes annotated with SlashCommand
        String description = messageCommand.commandClass().getAnnotation(SlashCommand.class).description();
        appendHelpLine(help, prefix, messageCommand.format().getFormat(), description);
    }

    private static void appendHelpLine(StringBuilder help, String prefix, String format, String description) {
        help.append("\n`").append(prefix).append(format).append("`: ").append(description);
    }

    @Nullable
    public SlashCommandListener createListener(CommandId commandId) {
        if (!nameToSlashCommand.containsKey(commandId.command())) {
            return null;
        }
        return nameToSlashCommand.get(commandId.command()).createListener();
    }

    void postCommands(JDA jda) {
        jda.updateCommands().addCommands(
            nameToSlashCommand.values().stream()
                .map(c -> c.command.getSlashCommand())
                .collect(Collectors.toList())
        ).queue(
            commands -> logger.info("Updated discord slash commands: {}", commands.stream().map(Command::getName).collect(Collectors.joining(", "))),
            ex -> logger.error("Failed to update discord slash commands", ex)
        );
    }

    static class CachedCommandHandler {
        private final TavernSlashCommand command;
        private final Class<? extends SlashCommandListener> listenerClass;

        public CachedCommandHandler(TavernSlashCommand command, Class<? extends SlashCommandListener> listenerClass) {
            this.command = command;
            this.listenerClass = listenerClass;
        }

        public SlashCommandListener createListener() {
            try {
                return listenerClass.getConstructor().newInstance();
            } catch (Exception ex) {
                throw new IllegalStateException(String.format("Failed to create listener instance for command '%s'", command.getSlashCommand().getName()), ex);
            }
        }
    }
}
