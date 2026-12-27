package com.tavern.app.lifecycle;

import com.mongodb.connection.ClusterDescription;
import com.mongodb.connection.ServerConnectionState;
import com.mongodb.connection.ServerDescription;
import com.mongodb.event.ClusterClosedEvent;
import com.mongodb.event.ClusterDescriptionChangedEvent;
import com.mongodb.event.ClusterListener;
import com.mongodb.event.ClusterOpeningEvent;
import com.tavern.utilities.log.LifecycleLogger;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * Logs MongoDB connect / disconnect events through {@link LifecycleLogger} ({@code event=mongo.*}).
 * The cluster counts as connected while at least one server is connected; only transitions are logged.
 */
public final class MongoLifecycleListener implements ClusterListener {
	public static final LifecycleLogger lifecycle = LifecycleLogger.of("mongo");

	private final AtomicBoolean connected = new AtomicBoolean(false);

	@Override
	public void clusterOpening(ClusterOpeningEvent event) {
		lifecycle.info("connecting", "clusterId", event.getClusterId().getValue());
	}

	@Override
	public void clusterDescriptionChanged(ClusterDescriptionChangedEvent event) {
		ClusterDescription description = event.getNewDescription();
		boolean nowConnected = isConnected(description);
		if (connected.compareAndSet(!nowConnected, nowConnected)) {
			if (nowConnected) {
				lifecycle.info("connected",
					"servers", connectedServers(description),
					"clusterType", description.getType()
				);
			} else {
				lifecycle.warn("disconnected",
					"servers", allServers(description),
					"error", firstError(description)
				);
			}
		}
	}

	@Override
	public void clusterClosed(ClusterClosedEvent event) {
		connected.set(false);
		lifecycle.info("closed", "clusterId", event.getClusterId().getValue());
	}

	static boolean isConnected(ClusterDescription description) {
		return description.getServerDescriptions().stream()
			.anyMatch(server -> server.getState() == ServerConnectionState.CONNECTED);
	}

	private static String connectedServers(ClusterDescription description) {
		return description.getServerDescriptions().stream()
			.filter(server -> server.getState() == ServerConnectionState.CONNECTED)
			.map(server -> server.getAddress().toString())
			.collect(Collectors.joining(","));
	}

	private static String allServers(ClusterDescription description) {
		return description.getServerDescriptions().stream()
			.map(server -> server.getAddress().toString())
			.collect(Collectors.joining(","));
	}

	private static String firstError(ClusterDescription description) {
		return description.getServerDescriptions().stream()
			.map(ServerDescription::getException)
			.filter(Objects::nonNull)
			.map(Throwable::getMessage)
			.findFirst()
			.orElse(null);
	}
}
