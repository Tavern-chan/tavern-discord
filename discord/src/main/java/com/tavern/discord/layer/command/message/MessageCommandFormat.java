package com.tavern.discord.layer.command.message;

import com.tavern.discord.layer.command.slash.annotations.MessageCommand;
import com.tavern.utilities.StringUtils;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compiled {@link MessageCommand#format()}. Placeholders ({@code {name}}) match any text (including whitespace),
 * whitespace in the format matches one or more whitespace characters, and everything else must match literally
 * (case-insensitive).
 * <example>
 *     {@code play {song}} matches {@code play https://www.youtube.com/watch?v=...} with song = {@code https://...}
 *     {@code roll {count}d{sides}} matches {@code roll 2d6} with count = 2, sides = 6
 * </example>
 */
public final class MessageCommandFormat {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^{}\\s]+)}");
    private static final Pattern WHITESPACE_OR_TEXT = Pattern.compile("\\s+|\\S+");

    private final String alias;
    private final String format;
    private final Pattern pattern;
    private final List<String> placeholders;

    private MessageCommandFormat(String alias, String format, Pattern pattern, List<String> placeholders) {
        this.alias = alias;
        this.format = format;
        this.pattern = pattern;
        this.placeholders = placeholders;
    }

    /**
     * @return Every format of the message command, in declaration order
     */
    public static List<MessageCommandFormat> of(MessageCommand messageCommand) {
        if (0 == messageCommand.format().length) {
            throw new IllegalArgumentException(String.format("Message command '%s' has no format", messageCommand.alias()));
        }
        List<MessageCommandFormat> formats = new ArrayList<>();
        for (String format: messageCommand.format()) {
            MessageCommandFormat parsed = parse(messageCommand.alias(), format);
            if (formats.stream().anyMatch(existing -> existing.getFormat().equalsIgnoreCase(parsed.getFormat()))) {
                throw new IllegalArgumentException(String.format("Message command '%s' has duplicate format '%s'", messageCommand.alias(), format));
            }
            formats.add(parsed);
        }
        return Collections.unmodifiableList(formats);
    }

    public static MessageCommandFormat parse(String alias, String format) {
        if (StringUtils.isNullOrBlank(alias) || alias.chars().anyMatch(Character::isWhitespace)) {
            throw new IllegalArgumentException(String.format("Message command alias '%s' must be a single word", alias));
        }
        if (StringUtils.isNullOrBlank(format)) {
            throw new IllegalArgumentException(String.format("Message command '%s' has an empty format", alias));
        }
        String trimmedFormat = format.strip();
        String firstWord = trimmedFormat.split("\\s+", 2)[0];
        if (!firstWord.equalsIgnoreCase(alias)) {
            throw new IllegalArgumentException(String.format("Message command format '%s' must start with its alias '%s'", format, alias));
        }

        StringBuilder regex = new StringBuilder("^");
        List<String> placeholders = new ArrayList<>();
        Matcher matcher = PLACEHOLDER.matcher(trimmedFormat);
        int literalStart = 0;
        while (matcher.find()) {
            if (matcher.start() == literalStart && !placeholders.isEmpty()) {
                throw new IllegalArgumentException(String.format("Message command format '%s' has adjacent placeholders, separate them with text", format));
            }
            appendLiteral(regex, trimmedFormat.substring(literalStart, matcher.start()));

            String name = matcher.group(1);
            if (placeholders.contains(name)) {
                throw new IllegalArgumentException(String.format("Message command format '%s' has duplicate placeholder '{%s}'", format, name));
            }
            placeholders.add(name);
            regex.append("(.+?)");
            literalStart = matcher.end();
        }
        appendLiteral(regex, trimmedFormat.substring(literalStart));
        regex.append("$");

        if (trimmedFormat.replaceAll(PLACEHOLDER.pattern(), "").matches(".*[{}].*")) {
            throw new IllegalArgumentException(String.format("Message command format '%s' has a malformed placeholder", format));
        }

        return new MessageCommandFormat(
            alias,
            trimmedFormat,
            Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE | Pattern.DOTALL),
            Collections.unmodifiableList(placeholders)
        );
    }

    private static void appendLiteral(StringBuilder regex, String literal) {
        Matcher matcher = WHITESPACE_OR_TEXT.matcher(literal);
        while (matcher.find()) {
            String part = matcher.group();
            regex.append(Character.isWhitespace(part.charAt(0)) ? "\\s+" : Pattern.quote(part));
        }
    }

    /**
     * @param content Message content without the command prefix
     * @return Placeholder name to (stripped) value, or empty if the content doesn't match this format
     */
    public Optional<Map<String, String>> match(String content) {
        Matcher matcher = pattern.matcher(content.strip());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i < placeholders.size(); i++) {
            values.put(placeholders.get(i), matcher.group(i + 1).strip());
        }
        return Optional.of(values);
    }

    public String getAlias() {
        return alias;
    }

    public String getFormat() {
        return format;
    }

    public List<String> getPlaceholders() {
        return placeholders;
    }

    @Override
    public String toString() {
        return format;
    }
}
