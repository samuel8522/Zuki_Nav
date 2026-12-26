package com.th4rv4.zukinav.talk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TalkCoreTest {
    @Test fun normalizeAndValidate() {
        assertEquals("ABC123", TalkCodes.normalize(" ab-c123 "))
        assertEquals("ABCDEFGH", TalkCodes.normalize("abcdefghij"))
        assertTrue(TalkCodes.isValid("ABC123"))
        assertTrue(TalkCodes.isValid("AB12"))
        assertFalse(TalkCodes.isValid("AB1"))
        assertFalse(TalkCodes.isValid("abc123"))
    }

    @Test fun generateIsSixValidChars() {
        val c = TalkCodes.generate(Random(42))
        assertEquals(6, c.length)
        assertTrue(TalkCodes.isValid(c))
    }

    @Test fun deepLinkRoundTrip() {
        assertEquals("throttletrail://join?code=ABC123", TalkCodes.deepLink("abc123"))
        assertEquals("ABC123", TalkCodes.parseDeepLink("throttletrail://join?code=ABC123"))
        assertEquals("ABC123", TalkCodes.parseDeepLink("throttletrail://join?code=abc-123"))
        assertEquals("XYZ789", TalkCodes.parseDeepLink("throttletrail://join/XYZ789"))
        assertNull(TalkCodes.parseDeepLink("https://example.com/join?code=ABC123"))
        assertNull(TalkCodes.parseDeepLink("throttletrail://join?code=AB"))
        assertNull(TalkCodes.parseDeepLink(null))
    }

    @Test fun inviteTextHasCodeAndLink() {
        val t = TalkCodes.inviteText("ABC123", group = true)
        assertTrue(t.contains("ABC123"))
        assertTrue(t.contains("throttletrail://join?code=ABC123"))
    }

    @Test fun protocolV2TopicHidesCode() {
        val topic = TalkCodes.topic("ABC123")
        assertTrue(topic.startsWith("tt-talk/v2/"))
        assertFalse(topic.contains("ABC123"))
        assertEquals(64, topic.removePrefix("tt-talk/v2/").length)
        assertEquals(topic, TalkCodes.topic("abc-123"))
        assertFalse(TalkCodes.topicSeed("ABC123") == TalkCodes.keySeed("ABC123"))
    }

    @Test fun presetMessagesFullList() {
        assertEquals(26, PresetMessages.all.size)
        assertEquals(26, PresetMessages.all.toSet().size)
        assertEquals(
            listOf("Emergency", "Hazard", "Ride control", "Status"),
            PresetMessages.groups.map { it.first },
        )
        assertEquals(listOf(5, 6, 9, 6), PresetMessages.groups.map { it.second.size })
        assertEquals(
            listOf(
                "SOS – I fell", "Need help", "Breakdown", "Hazard ahead",
                "Slow down", "Pit stop", "Need fuel", "Need a break",
                "Wait for me", "Regroup here", "I'm OK", "Stopped",
            ),
            PresetMessages.top,
        )
        // Top 12 + grouped rest = the full list, nothing lost or duplicated.
        val more = PresetMessages.moreGroups.flatMap { it.second }
        assertEquals(14, more.size)
        assertEquals(PresetMessages.all.toSet(), (PresetMessages.top + more).toSet())
        assertTrue(PresetMessages.top.none { it in more })
    }

    @Test fun presetEmergencyPriority() {
        assertTrue(PresetMessages.isEmergency("SOS – I fell"))
        assertTrue(PresetMessages.isEmergency("Crash"))
        assertTrue(PresetMessages.isEmergency("Need help"))
        assertFalse(PresetMessages.isEmergency("Breakdown"))
        assertFalse(PresetMessages.isEmergency("I'm OK"))
        assertFalse(PresetMessages.isEmergency("Hazard ahead"))
        assertFalse(PresetMessages.isEmergency("Pit stop"))
    }

    @Test fun voiceParserCommands() {
        assertEquals(VoiceCommand.StartRide, VoiceParser.parse("Start ride"))
        assertEquals(VoiceCommand.StopRide, VoiceParser.parse("stop the ride"))
        assertEquals(VoiceCommand.CreateTalk, VoiceParser.parse("create talk channel"))
        assertEquals(VoiceCommand.JoinTalk("ABC123"), VoiceParser.parse("join talk ABC123"))
        assertEquals(VoiceCommand.JoinTalk("ABC123"), VoiceParser.parse("join channel a b c 1 2 3"))
        assertEquals(VoiceCommand.SosTest, VoiceParser.parse("SOS"))
        assertEquals(VoiceCommand.Navigate("Mysuru"), VoiceParser.parse("navigate to Mysuru"))
        assertEquals(VoiceCommand.Music("next"), VoiceParser.parse("next song"))
        assertTrue(VoiceParser.parse("fuel range") is VoiceCommand.Query)
        assertTrue(VoiceParser.parse("blah blah") is VoiceCommand.Unknown)
    }

    @Test fun assistantUsesRealData() {
        val s = RideSnapshot(
            odoKm = 26784, rangeKm = 180, rangeIsEstimate = false, fuelBars = 4,
            mileageAvg = 29.8, mileageLast = 30.1, costPerKm = 3.4,
            tripCount = 18, totalKm = 5200.0, lastTripKm = 142.0,
            serviceLines = listOf("Chain Maintenance: 120 km left"),
            expenseTotalRupees = 4500.0, refillCount = 9,
        )
        assertTrue(RideAssistant.answer("mileage?", s).contains("29.8"))
        assertTrue(RideAssistant.answer("range left?", s).contains("180 km"))
        assertTrue(RideAssistant.answer("service due?", s).contains("Chain"))
        assertTrue(RideAssistant.answer("last ride?", s).contains("142"))
        assertTrue(RideAssistant.answer("expenses?", s).contains("3.40"))
    }

    @Test fun assistantAdmitsUnknownData() {
        val s = RideSnapshot()
        assertTrue(RideAssistant.answer("mileage?", s).contains("not known yet"))
        assertTrue(RideAssistant.answer("range?", s).contains("not known yet"))
        assertTrue(RideAssistant.answer("service?", s).contains("No service reminders"))
    }
}
