package com.tavern.utilities.log;

/**
 * Receives every event logged through {@link LifecycleLogger}. Called synchronously on the logging thread, so
 * implementations must be thread safe and fast
 */
@FunctionalInterface
public interface LifecycleListener {
	void onLifecycleEvent(LifecycleEvent event);
}
