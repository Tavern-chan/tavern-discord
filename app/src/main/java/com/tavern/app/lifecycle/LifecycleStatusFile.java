package com.tavern.app.lifecycle;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.common.util.concurrent.ThreadFactoryBuilder;
import com.tavern.utilities.log.LifecycleEvent;
import com.tavern.utilities.log.LifecycleListener;
import com.tavern.utilities.log.LifecycleLogger;
import org.slf4j.ext.XLogger;
import org.slf4j.ext.XLoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Keeps a JSON status file with the current process / Discord / MongoDB state up to date from the
 * {@link LifecycleLogger} events, e.g. for the docker compose health check:
 * <pre>{@code
 * {"healthy":true,"status":"running","updatedAt":"...","heartbeatSeconds":15,
 *  "components":{"process":{"state":"running","since":"...","lastEvent":{...}},"discord":{...},"mongo":{...}},
 *  "recentEvents":[{"time":"...","level":"INFO","event":"discord.connected","fields":{...}}, ...]}
 * }</pre>
 * The file is written in one line, atomically replaced on every event and rewritten every heartbeat, so a file that
 * hasn't been modified for longer than the heartbeat means the process is gone or hung. {@code healthy} is true while
 * the process is running and both Discord and MongoDB are connected.
 */
public final class LifecycleStatusFile implements LifecycleListener, AutoCloseable {
	private static final XLogger logger = XLoggerFactory.getXLogger(LifecycleStatusFile.class);

	public static final Path DEFAULT_PATH = Path.of("logs", "lifecycle.json");
	public static final Duration DEFAULT_HEARTBEAT = Duration.ofSeconds(15);
	static final int RECENT_EVENTS = 20;

	static final String PROCESS = "process";
	static final String DISCORD = "discord";
	static final String MONGO = "mongo";

	/** State of a component after each of its events; events not listed (e.g. close_failed) keep the current state */
	private static final Map<String, String> STATES = Map.ofEntries(
		Map.entry("process.starting", "starting"),
		Map.entry("process.started", "running"),
		Map.entry("process.start_failed", "failed"),
		Map.entry("process.stopping", "stopping"),
		Map.entry("process.stopped", "stopped"),
		Map.entry("discord.connecting", "connecting"),
		Map.entry("discord.connected", "connected"),
		Map.entry("discord.reconnected", "connected"),
		Map.entry("discord.disconnected", "disconnected"),
		Map.entry("discord.connect_failed", "failed"),
		Map.entry("discord.disconnecting", "stopping"),
		Map.entry("discord.shutdown", "stopped"),
		Map.entry("mongo.connecting", "connecting"),
		Map.entry("mongo.connected", "connected"),
		Map.entry("mongo.disconnected", "disconnected"),
		Map.entry("mongo.connect_failed", "failed"),
		Map.entry("mongo.closed", "stopped")
	);

	private final ObjectMapper mapper = new ObjectMapper();
	private final Path file;
	private final Duration heartbeat;
	private final Clock clock;
	private final Map<String, Component> components = new LinkedHashMap<>();
	private final Deque<LifecycleEvent> recentEvents = new ArrayDeque<>();
	private ScheduledExecutorService scheduler;

	LifecycleStatusFile(Path file, Duration heartbeat, Clock clock) {
		this.file = file.toAbsolutePath();
		this.heartbeat = heartbeat;
		this.clock = clock;
		for (String name : new String[] { PROCESS, DISCORD, MONGO }) {
			components.put(name, new Component("unknown", null, null));
		}
	}

	/**
	 * Writes the initial file, registers with {@link LifecycleLogger} and starts the heartbeat
	 */
	public static LifecycleStatusFile start(Path file, Duration heartbeat) {
		LifecycleStatusFile statusFile = new LifecycleStatusFile(file, heartbeat, Clock.systemUTC());
		statusFile.write();
		LifecycleLogger.addListener(statusFile);
		statusFile.scheduler = Executors.newSingleThreadScheduledExecutor(new ThreadFactoryBuilder()
			.setNameFormat("Lifecycle Status File")
			.setDaemon(true)
			.build());
		statusFile.scheduler.scheduleAtFixedRate(statusFile::write, heartbeat.toMillis(), heartbeat.toMillis(), TimeUnit.MILLISECONDS);
		return statusFile;
	}

	@Override
	public synchronized void onLifecycleEvent(LifecycleEvent event) {
		recentEvents.addLast(event);
		while (recentEvents.size() > RECENT_EVENTS) {
			recentEvents.removeFirst();
		}
		Component current = components.get(event.component());
		String state = STATES.get(event.name());
		if (current != null || state != null) {
			String newState = state != null ? state : current.state();
			Instant since = current != null && newState.equals(current.state()) && current.since() != null ? current.since() : event.time();
			components.put(event.component(), new Component(newState, since, event));
		}
		write();
		if ("process.stopped".equals(event.name())) {
			// Nothing is logged after this; the file goes stale so health checks fail
			close();
		}
	}

	public synchronized boolean isHealthy() {
		return "running".equals(components.get(PROCESS).state())
			&& "connected".equals(components.get(DISCORD).state())
			&& "connected".equals(components.get(MONGO).state());
	}

	@Override
	public void close() {
		LifecycleLogger.removeListener(this);
		if (scheduler != null) {
			scheduler.shutdown();
		}
	}

	synchronized ObjectNode toJson() {
		ObjectNode root = mapper.createObjectNode();
		root.put("healthy", isHealthy());
		root.put("status", components.get(PROCESS).state());
		root.put("updatedAt", clock.instant().toString());
		root.put("heartbeatSeconds", heartbeat.toSeconds());
		ObjectNode componentsNode = root.putObject("components");
		components.forEach((name, component) -> {
			ObjectNode node = componentsNode.putObject(name);
			node.put("state", component.state());
			node.put("since", component.since() == null ? null : component.since().toString());
			if (component.lastEvent() == null) {
				node.putNull("lastEvent");
			} else {
				node.set("lastEvent", eventJson(component.lastEvent()));
			}
		});
		ArrayNode events = root.putArray("recentEvents");
		recentEvents.forEach(event -> events.add(eventJson(event)));
		return root;
	}

	private ObjectNode eventJson(LifecycleEvent event) {
		ObjectNode node = mapper.createObjectNode();
		node.put("time", event.time().toString());
		node.put("level", event.level().name());
		node.put("event", event.name());
		node.set("fields", mapper.valueToTree(event.fields()));
		return node;
	}

	synchronized void write() {
		try {
			Path directory = file.getParent();
			Files.createDirectories(directory);
			Path temp = Files.createTempFile(directory, file.getFileName().toString(), ".tmp");
			try {
				Files.writeString(temp, mapper.writeValueAsString(toJson()) + System.lineSeparator(), StandardCharsets.UTF_8);
				try {
					Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
				} catch (AtomicMoveNotSupportedException ex) {
					Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
				}
			} finally {
				Files.deleteIfExists(temp);
			}
		} catch (IOException | RuntimeException ex) {
			// Not logged through LifecycleLogger, that would call back into this listener
			logger.warn("Failed to write lifecycle status file {}", file, ex);
		}
	}

	private record Component(String state, Instant since, LifecycleEvent lastEvent) {
	}
}
