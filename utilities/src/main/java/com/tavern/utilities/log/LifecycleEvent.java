package com.tavern.utilities.log;

import org.slf4j.event.Level;

import java.time.Instant;
import java.util.Map;

/**
 * A lifecycle event logged through {@link LifecycleLogger}
 *
 * @param fields Key value pairs in logged order; values are numbers, booleans, strings or null
 */
public record LifecycleEvent(Instant time, Level level, String component, String action, Map<String, Object> fields) {

	/**
	 * @return {@code <component>.<action>}, e.g. {@code discord.connected}
	 */
	public String name() {
		return component + '.' + action;
	}
}
