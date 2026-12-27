package com.tavern.utilities.log;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.Marker;
import org.slf4j.MarkerFactory;
import org.slf4j.event.Level;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;

/**
 * Logs process lifecycle / health events (startup, shutdown, connections) as single searchable lines.
 * <p>
 * Every line is logged by the {@value #LOGGER_NAME} logger with the {@link #MARKER} marker and has the format
 * {@code event=<component>.<action> key=value key2="value with spaces"}, e.g.
 * {@code event=discord.disconnected closeCode=1006 closedByServer=true}. Search with e.g.
 * {@code grep LIFECYCLE}, {@code grep 'event=mongo\.'} or {@code grep 'event=discord.disconnected'}.
 * <p>
 * Every event is also passed to the registered {@link LifecycleListener}s (regardless of the log level),
 * e.g. to keep a machine-readable status file up to date.
 */
public final class LifecycleLogger {
	public static final String LOGGER_NAME = "tavern.lifecycle";
	public static final Marker MARKER = MarkerFactory.getMarker("LIFECYCLE");

	private static final Logger logger = LoggerFactory.getLogger(LOGGER_NAME);
	private static final Logger internalLogger = LoggerFactory.getLogger(LifecycleLogger.class);
	private static final List<LifecycleListener> listeners = new CopyOnWriteArrayList<>();
	private static final Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9_.-]+");
	private static final Pattern NEEDS_QUOTES = Pattern.compile("[\\s\"=\\\\]");

	private final String component;

	private LifecycleLogger(String component) {
		this.component = requireName("component", component);
	}

	/**
	 * @param component Component prefix of the event names, e.g. {@code discord} for {@code event=discord.connected}
	 */
	public static LifecycleLogger of(String component) {
		return new LifecycleLogger(component);
	}

	/**
	 * Registers a listener that receives every lifecycle event of every component
	 */
	public static void addListener(LifecycleListener listener) {
		listeners.add(Objects.requireNonNull(listener, "listener"));
	}

	public static void removeListener(LifecycleListener listener) {
		listeners.remove(listener);
	}

	public void info(String action, Object... keyValues) {
		log(Level.INFO, action, null, keyValues);
	}

	public void warn(String action, Object... keyValues) {
		log(Level.WARN, action, null, keyValues);
	}

	public void error(String action, Object... keyValues) {
		log(Level.ERROR, action, null, keyValues);
	}

	public void error(String action, Throwable cause, Object... keyValues) {
		log(Level.ERROR, action, cause, keyValues);
	}

	private void log(Level level, String action, Throwable cause, Object... keyValues) {
		String message = format(component, action, keyValues);
		if (logger.isEnabledForLevel(level)) {
			logger.atLevel(level).addMarker(MARKER).setCause(cause).log(message);
		}
		if (!listeners.isEmpty()) {
			LifecycleEvent event = new LifecycleEvent(Instant.now(), level, component, action, fields(keyValues));
			for (LifecycleListener listener : listeners) {
				try {
					listener.onLifecycleEvent(event);
				} catch (RuntimeException ex) {
					internalLogger.warn("Lifecycle listener {} failed for event {}", listener, event.name(), ex);
				}
			}
		}
	}

	/**
	 * Numbers, booleans and nulls are kept as they are, everything else is converted to a string
	 */
	private static Map<String, Object> fields(Object... keyValues) {
		Map<String, Object> fields = new LinkedHashMap<>();
		for (int i = 0; i < keyValues.length; i += 2) {
			Object value = keyValues[i + 1];
			fields.put(String.valueOf(keyValues[i]), value == null || value instanceof Number || value instanceof Boolean ? value : String.valueOf(value));
		}
		return Collections.unmodifiableMap(fields);
	}

	/**
	 * Formats {@code event=<component>.<action>} followed by the {@code key=value} pairs. Values containing whitespace,
	 * quotes, {@code =} or backslashes are quoted (with {@code "} and {@code \} escaped); empty values are {@code ""}.
	 *
	 * @param keyValues Alternating keys and values, keys must match {@code [A-Za-z0-9_.-]+}
	 */
	public static String format(String component, String action, Object... keyValues) {
		requireName("component", component);
		requireName("action", action);
		if (keyValues.length % 2 != 0) {
			throw new IllegalArgumentException("Expected alternating keys and values but got " + keyValues.length + " arguments");
		}

		StringBuilder builder = new StringBuilder("event=").append(component).append('.').append(action);
		for (int i = 0; i < keyValues.length; i += 2) {
			String key = requireName("key", Objects.toString(keyValues[i], null));
			builder.append(' ').append(key).append('=').append(formatValue(keyValues[i + 1]));
		}
		return builder.toString();
	}

	private static String formatValue(Object value) {
		String text = String.valueOf(value);
		if (text.isEmpty()) {
			return "\"\"";
		}
		if (!NEEDS_QUOTES.matcher(text).find()) {
			return text;
		}
		return '"' + text.replace("\\", "\\\\")
			.replace("\"", "\\\"")
			.replace("\r", "\\r")
			.replace("\n", "\\n") + '"';
	}

	private static String requireName(String type, String name) {
		if (name == null || !NAME_PATTERN.matcher(name).matches()) {
			throw new IllegalArgumentException(String.format("Invalid lifecycle %s '%s', expected %s", type, name, NAME_PATTERN.pattern()));
		}
		return name;
	}
}
