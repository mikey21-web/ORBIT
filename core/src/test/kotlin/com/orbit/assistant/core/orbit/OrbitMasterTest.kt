package com.orbit.assistant.core.orbit

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrbitMasterTest {
    @Test
    fun `knowledge graph twin and search work together`() {
        val graph = KnowledgeGraph()
        val ana = graph.add(OrbitEntity("p1", "person", "Ana", buildJsonObject { put("city", "Delhi") }))
        graph.add(OrbitEntity("e1", "event", "AI meetup", buildJsonObject { put("city", "Delhi") }))
        val relation = graph.relate("p1", "e1", "attended")
        val twin = DigitalTwin()
        twin.learn("hotel", "Taj")
        twin.learnFromText("Remember I prefer window seats")

        assertEquals("person:Ana", UniversalSearch(graph, twin).search("Ana").first())
        assertEquals("e1", graph.related(ana.id, "attended").single().id)
        assertEquals("Taj", twin.fact("hotel"))
        assertTrue(graph.snapshot().contains("entities=2"))
        assertTrue(relation.confidence == 1.0)
    }

    @Test
    fun `device registry and cross device handoff route events`() {
        val bus = OrbitEventBus()
        val registry = DeviceRegistry()
        val phone = MockDevicePort("phone", "phone")
        val laptop = MockDevicePort("laptop", "laptop")
        registry.register(phone)
        registry.register(laptop)
        val handoff = CrossDeviceHandoff(registry, bus)
        val events = mutableListOf<OrbitEvent>()
        bus.subscribe(filter = { it.type == "handoff.started" }) { events += it }

        handoff.start("t1", "glasses", "laptop", buildJsonObject { put("goal", "run tests") })

        assertEquals("laptop", handoff.location("t1"))
        assertEquals(1, laptop.received.size)
        assertEquals(1, events.size)
        handoff.complete("t1", "laptop")
        assertFalse(handoff.location("t1")?.equals("laptop") ?: false)
    }

    @Test
    fun `intelligence adapters respect consent and fallback`() {
        val audio = MockAudioIntelligence().analyze(AudioFrame("glasses", FloatArray(16), 16_000))
        assertTrue(audio.hasSpeech)
        assertEquals("hey diya", audio.wakeWord)

        val frame = VisualFrame("glasses", 640, 480, ByteArray(16))
        assertTrue(MockVisualIntelligence().analyze(frame, false).persons.isEmpty())
        assertTrue(MockVisualIntelligence().analyze(frame, true).persons.isNotEmpty())

        val spatial = SpatialIndex()
        spatial.add(SpatialPoint(1f, 2f, 3f, "phone"))
        assertEquals("phone", spatial.nearest(1f, 2f, 3f)?.label)

        assertEquals("result:weather", MockInternetResearch().search("weather").single())
        val docs = MockDocumentStore()
        docs.ingest("notes", "Hotel Taj in Delhi")
        assertEquals("notes", docs.retrieve("Taj").single())
    }

    @Test
    fun `operations provide review first learning recovery scheduling and ownership`() {
        val learn = OrbitLearn()
        val proposal = learn.inspect("https://github.com/example/repo")
        assertEquals("review-required", proposal.risk)
        assertEquals(1, learn.proposals().size)

        val monitor = SelfMonitor()
        monitor.check("voice", false, "mic denied")
        assertEquals(1, monitor.unhealthy().size)
        assertNotNull(monitor.recover("voice", "permission granted"))

        assertEquals("phone", WorkloadScheduler().choose(true, false, true))
        assertEquals("laptop", WorkloadScheduler().choose(false, false, true))

        val ownership = DataOwnership()
        ownership.consent("microphone", true)
        assertTrue(ownership.allowed("microphone"))
        ownership.delete("microphone")
        assertFalse(ownership.allowed("microphone"))
        assertTrue(ownership.auditLog().any { it.startsWith("delete:") })
        assertTrue(ownership.export().isEmpty())
    }
}
