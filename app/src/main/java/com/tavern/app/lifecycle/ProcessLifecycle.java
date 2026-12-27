package com.tavern.app.lifecycle;

import com.tavern.utilities.log.LifecycleLogger;
import org.apache.logging.log4j.LogManager;

import java.lang.management.ManagementFactory;
import java.util.Deque;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Logs process lifecycle events through {@link LifecycleLogger} ({@code event=process.*}) and closes registered
 * resources from a single shutdown hook, in reverse registration order, before flushing the logs.
 * <p>
 * Log4j's own shutdown hook is disabled in {@code log4j2.xml} so that events logged while shutting down are not lost.
 */
public final class ProcessLifecycle {
	public static final LifecycleLogger lifecycle = LifecycleLogger.of("process");

	private final Deque<Resource> resources = new ConcurrentLinkedDeque<>();

	private ProcessLifecycle() {
	}

	public static ProcessLifecycle start(String version) {
		lifecycle.info("starting",
			"version", version,
			"pid", ProcessHandle.current().pid(),
			"java", Runtime.version()
		);

		ProcessLifecycle processLifecycle = new ProcessLifecycle();
		Thread.setDefaultUncaughtExceptionHandler((thread, ex) ->
			lifecycle.error("uncaught_exception", ex, "thread", thread.getName(), "error", ex.toString())
		);
		Runtime.getRuntime().addShutdownHook(new Thread(processLifecycle::shutdown, "Tavern Shutdown"));
		return processLifecycle;
	}

	public void started() {
		lifecycle.info("started", "startupMs", uptimeMs());
	}

	public void startFailed(Throwable cause) {
		lifecycle.error("start_failed", cause, "error", cause.toString());
	}

	/**
	 * Closes the resource on shutdown. Resources are closed in reverse registration order
	 */
	public <T extends AutoCloseable> T closeOnShutdown(String name, T resource) {
		resources.push(new Resource(name, resource));
		return resource;
	}

	private void shutdown() {
		lifecycle.info("stopping", "uptimeMs", uptimeMs());
		Resource resource;
		while ((resource = resources.poll()) != null) {
			try {
				resource.closeable().close();
			} catch (Exception ex) {
				lifecycle.error("close_failed", ex, "resource", resource.name(), "error", ex.toString());
			}
		}
		lifecycle.info("stopped", "uptimeMs", uptimeMs());
		LogManager.shutdown();
	}

	private static long uptimeMs() {
		return ManagementFactory.getRuntimeMXBean().getUptime();
	}

	private record Resource(String name, AutoCloseable closeable) {
	}
}
