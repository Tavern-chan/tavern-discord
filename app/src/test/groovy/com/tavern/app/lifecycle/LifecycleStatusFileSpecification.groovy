package com.tavern.app.lifecycle

import com.fasterxml.jackson.databind.ObjectMapper
import com.tavern.utilities.log.LifecycleEvent
import org.slf4j.event.Level
import spock.lang.Specification
import spock.lang.TempDir

import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

class LifecycleStatusFileSpecification extends Specification {

	@TempDir
	Path directory

	Path file
	LifecycleStatusFile statusFile

	def setup() {
		file = directory.resolve("logs/lifecycle.json")
		statusFile = new LifecycleStatusFile(file, Duration.ofSeconds(15), Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC))
	}

	def "Writes unhealthy initial file"() {
		when:
		statusFile.write()
		def json = read()

		then:
		!json.healthy
		json.status == "unknown"
		json.updatedAt == "2026-01-01T00:00:00Z"
		json.heartbeatSeconds == 15
		json.components.keySet() as List == ["process", "discord", "mongo"]
		json.components.discord.state == "unknown"
		json.recentEvents == []
	}

	def "Healthy once running with Discord and MongoDB connected"() {
		when:
		events.each { statusFile.onLifecycleEvent(event(it)) }

		then:
		statusFile.healthy == healthy
		read().healthy == healthy

		where:
		events                                                                                   | healthy
		["process.starting", "mongo.connected", "discord.connected"]                             | false
		["process.started", "mongo.connected", "discord.connected"]                              | true
		["process.started", "mongo.connected", "discord.connected", "discord.disconnected"]      | false
		["process.started", "mongo.connected", "discord.disconnected", "discord.reconnected"]    | true
		["process.started", "mongo.connected", "discord.connected", "mongo.disconnected"]        | false
		["process.started", "mongo.connected", "discord.connected", "process.stopping"]          | false
		["process.started", "mongo.connected", "discord.connected", "process.uncaught_exception"] | true
	}

	def "Writes component state, last event and fields"() {
		given:
		statusFile.onLifecycleEvent(event("discord.disconnected", "2026-01-01T00:00:01Z", Level.WARN, [closeCode: 1006, closeReason: null, closedByServer: true]))
		statusFile.onLifecycleEvent(event("discord.disconnected", "2026-01-01T00:00:02Z", Level.WARN, [closeCode: 4000]))

		when:
		def json = read()

		then:
		json.components.discord.state == "disconnected"
		json.components.discord.since == "2026-01-01T00:00:01Z"
		json.components.discord.lastEvent == [
				time  : "2026-01-01T00:00:02Z",
				level : "WARN",
				event : "discord.disconnected",
				fields: [closeCode: 4000]
		]
		json.recentEvents[0].fields == [closeCode: 1006, closeReason: null, closedByServer: true]
	}

	def "Keeps only the most recent events"() {
		when:
		(1..LifecycleStatusFile.RECENT_EVENTS + 5).each { statusFile.onLifecycleEvent(event("discord.connected", "2026-01-01T00:00:00Z", Level.INFO, [n: it])) }
		def events = read().recentEvents

		then:
		events.size() == LifecycleStatusFile.RECENT_EVENTS
		events[0].fields.n == 6
		events[-1].fields.n == LifecycleStatusFile.RECENT_EVENTS + 5
	}

	def "Writes a single line so it can be grepped"() {
		when:
		statusFile.onLifecycleEvent(event("process.started"))

		then:
		Files.readAllLines(file).size() == 1
		Files.readString(file).contains('"healthy":false')
	}

	private Map read() {
		return new ObjectMapper().readValue(file.toFile(), Map)
	}

	private static LifecycleEvent event(String name, String time = "2026-01-01T00:00:00Z", Level level = Level.INFO, Map<String, Object> fields = [:]) {
		def (component, action) = name.split("\\.", 2)
		return new LifecycleEvent(Instant.parse(time), level, component, action, fields)
	}
}
