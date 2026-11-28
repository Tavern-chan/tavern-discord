package com.tavern.discord.layer.command.message;

import com.tavern.utilities.convert.TypeConverter;
import com.tavern.utilities.convert.TypeConverterRegistry;

import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Converts message command placeholder values (text) to command option types
 */
public final class MessageOptionConverter {
    private static final Map<Class<?>, Function<String, ?>> CONVERTERS = Map.ofEntries(
        Map.entry(String.class, Function.identity()),
        Map.entry(Integer.class, Integer::valueOf),
        Map.entry(Integer.TYPE, Integer::valueOf),
        Map.entry(Long.class, Long::valueOf),
        Map.entry(Long.TYPE, Long::valueOf),
        Map.entry(Short.class, Short::valueOf),
        Map.entry(Short.TYPE, Short::valueOf),
        Map.entry(Double.class, Double::valueOf),
        Map.entry(Double.TYPE, Double::valueOf),
        Map.entry(Float.class, Float::valueOf),
        Map.entry(Float.TYPE, Float::valueOf),
        Map.entry(Boolean.class, MessageOptionConverter::parseBoolean),
        Map.entry(Boolean.TYPE, MessageOptionConverter::parseBoolean)
    );

    private final TypeConverterRegistry fallback;

    /**
     * @param fallback Used for types without a built-in conversion
     */
    public MessageOptionConverter(TypeConverterRegistry fallback) {
        this.fallback = fallback;
    }

    public boolean supports(Class<?> type) {
        return CONVERTERS.containsKey(type) || null != fallback.get(String.class, type);
    }

    /**
     * @throws IllegalArgumentException If the value can't be converted
     */
    public Object convert(String value, Class<?> type) {
        Function<String, ?> converter = CONVERTERS.get(type);
        try {
            if (null != converter) {
                return converter.apply(value);
            }
            TypeConverter<String, ?> fallbackConverter = fallback.get(String.class, type);
            if (null != fallbackConverter) {
                return fallbackConverter.convert(value);
            }
        } catch (IllegalArgumentException ex) {
            // Includes NumberFormatException
            throw new IllegalArgumentException(String.format("'%s' is not a valid %s", value, describe(type)), ex);
        }
        throw new IllegalArgumentException(String.format("Options of type '%s' can't be used in message commands", type.getSimpleName()));
    }

    private static Boolean parseBoolean(String value) {
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "true", "yes", "y", "on" -> true;
            case "false", "no", "n", "off" -> false;
            default -> throw new IllegalArgumentException("Not a boolean: " + value);
        };
    }

    private static String describe(Class<?> type) {
        if (Boolean.class.equals(type) || Boolean.TYPE.equals(type)) {
            return "true/false value";
        } else if (Double.class.equals(type) || Double.TYPE.equals(type) || Float.class.equals(type) || Float.TYPE.equals(type)) {
            return "number";
        } else if (Number.class.isAssignableFrom(type) || type.isPrimitive()) {
            return "whole number";
        }
        return type.getSimpleName();
    }
}
