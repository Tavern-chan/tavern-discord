package com.tavern.utilities.log

import org.slf4j.event.Level
import spock.lang.Specification

class LifecycleLoggerSpecification extends Specification {

	def "Formats event without values"() {
		expect:
		LifecycleLogger.format("discord", "connected") == "event=discord.connected"
	}

	def "Formats key value pairs in order"() {
		expect:
		LifecycleLogger.format("discord", "disconnected", "closeCode", 1006, "closedByServer", true) ==
				"event=discord.disconnected closeCode=1006 closedByServer=true"
	}

	def "Quotes and escapes values"() {
		expect:
		LifecycleLogger.format("mongo", "disconnected", "error", value) == "event=mongo.disconnected error=" + expected

		where:
		value                  | expected
		"Connection refused"   | '"Connection refused"'
		'say "hi"'             | '"say \\"hi\\""'
		"a=b"                  | '"a=b"'
		"C:\\dir"              | '"C:\\\\dir"'
		"line1\nline2"         | '"line1\\nline2"'
		""                     | '""'
		null                   | 'null'
		"localhost:27017"      | 'localhost:27017'
	}

	def "Rejects odd number of key values"() {
		when:
		LifecycleLogger.format("process", "started", "durationMs")

		then:
		thrown(IllegalArgumentException)
	}

	def "Rejects invalid names"() {
		when:
		LifecycleLogger.format(component, action, key, "value")

		then:
		thrown(IllegalArgumentException)

		where:
		component | action      | key
		"dis cord"| "connected" | "key"
		"discord" | "con=nected"| "key"
		"discord" | "connected" | "bad key"
		"discord" | "connected" | null
		null      | "connected" | "key"
	}

	def "Passes events to listeners"() {
		given:
		List<LifecycleEvent> events = []
		LifecycleListener failing = { throw new IllegalStateException("broken listener") }
		LifecycleListener listener = { events << it }
		LifecycleLogger.addListener(failing)
		LifecycleLogger.addListener(listener)

		when:
		LifecycleLogger.of("discord").warn("disconnected", "closeCode", 1006, "closeReason", Level.WARN, "error", null)
		LifecycleLogger.of("process").error("start_failed", new RuntimeException("boom"), "error", "boom")

		then:
		events.size() == 2
		events[0].name() == "discord.disconnected"
		events[0].level() == Level.WARN
		events[0].fields() == [closeCode: 1006, closeReason: "WARN", error: null]
		events[0].fields().keySet() as List == ["closeCode", "closeReason", "error"]
		events[1].name() == "process.start_failed"
		events[1].level() == Level.ERROR

		cleanup:
		LifecycleLogger.removeListener(failing)
		LifecycleLogger.removeListener(listener)
	}
}
