package com.th4rv4.zukinav.talk

import kotlin.random.Random

/** Channel / group codes shared by Talk, Group rides and deep links. Pure logic, unit-tested. */
object TalkCodes {
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    /** Uppercase alphanumerics only, max 8. " ab-c123 " -> "ABC123". */
    fun normalize(raw: String?): String =
        (raw ?: "").uppercase().filter { it.isLetterOrDigit() }.take(8)

    fun isValid(code: String): Boolean =
        code.length in 4..8 && code.all { it in 'A'..'Z' || it in '0'..'9' }

    fun generate(random: Random = Random.Default): String =
        (1..6).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")

    fun deepLink(code: String): String = "throttletrail://join?code=${normalize(code)}"

    /** Parses throttletrail://join?code=XXXXXX (also .../join/XXXXXX). Null if not a join link. */
    fun parseDeepLink(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val u = url.trim()
        if (!u.startsWith("throttletrail://", ignoreCase = true)) return null
        val rest = u.substringAfter("://")
        if (!rest.startsWith("join", ignoreCase = true)) return null
        val query = rest.substringAfter('?', "")
        val fromQuery = query.split('&').firstNotNullOfOrNull { part ->
            val kv = part.split('=', limit = 2)
            if (kv.size == 2 && kv[0].equals("code", ignoreCase = true)) kv[1] else null
        }
        val fromPath = rest.substringAfter("join", "").trim('/').substringBefore('?')
            .takeIf { it.isNotBlank() }
        val code = normalize(fromQuery ?: fromPath)
        return code.takeIf { isValid(it) }
    }

    /** Protocol v2: code never on the wire. Topic/key domain-separated hashes. */
    const val PROTOCOL_VERSION = 2
    fun topicSeed(code: String): String = "tt-talk-topic-v2:${normalize(code)}"
    fun keySeed(code: String): String = "tt-talk-key-v2:${normalize(code)}"
    fun topic(code: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(topicSeed(code).toByteArray(Charsets.UTF_8))
        return "tt-talk/v2/" + digest.joinToString("") { "%02x".format(it) }
    }

    fun inviteText(code: String, group: Boolean): String {
        val c = normalize(code)
        val what = if (group) "group ride" else "Talk channel"
        val where = if (group) "Group" else "Talk"
        return "Join my ThrottleTrail $what — code $c\n" +
            "Open: ${deepLink(c)}\n" +
            "Or open ThrottleTrail → $where and enter $c"
    }
}

/**
 * Sammy's approved preset short messages (26), shared by the floating-PTT
 * dialog and Talk. Top 12 are big glove-friendly buttons; the rest sit under
 * "More messages", grouped. Emergency presets broadcast at emergency
 * priority. Pure logic, unit-tested. Keep in sync with assets/talk.html.
 */
object PresetMessages {
    val groups: List<Pair<String, List<String>>> = listOf(
        "Emergency" to listOf(
            "SOS – I fell", "Crash", "Breakdown", "Need help", "I'm OK",
        ),
        "Hazard" to listOf(
            "Hazard ahead", "Bad road / pothole", "Animal on road",
            "Gravel / diesel", "Accident ahead", "Slow down",
        ),
        "Ride control" to listOf(
            "Pit stop", "Need fuel", "Need food / coffee", "Need a break",
            "Wait for me", "Regroup here", "Follow me",
            "Wrong route / U-turn", "Single file",
        ),
        "Status" to listOf(
            "I'm behind", "Stopped", "Rolling again", "Reached",
            "Low battery", "No network",
        ),
    )

    val all: List<String> = groups.flatMap { it.second }

    /** First screen: big buttons, in this order. */
    val top: List<String> = listOf(
        "SOS – I fell", "Need help", "Breakdown", "Hazard ahead",
        "Slow down", "Pit stop", "Need fuel", "Need a break",
        "Wait for me", "Regroup here", "I'm OK", "Stopped",
    )

    /** "More messages": the remaining presets, still grouped. */
    val moreGroups: List<Pair<String, List<String>>> =
        groups.map { (name, items) -> name to items.filter { it !in top } }
            .filter { it.second.isNotEmpty() }

    private val emergency = setOf("SOS – I fell", "Crash", "Need help")

    fun isEmergency(text: String): Boolean = text in emergency
}

/** What the helmet-voice parser understood. */
sealed class VoiceCommand {
    object StartRide : VoiceCommand()
    object StopRide : VoiceCommand()
    object CreateTalk : VoiceCommand()
    data class JoinTalk(val code: String?) : VoiceCommand()
    object OpenGroup : VoiceCommand()
    object SosTest : VoiceCommand()
    data class Query(val question: String) : VoiceCommand()
    data class Navigate(val place: String) : VoiceCommand()
    data class Music(val action: String) : VoiceCommand() // play|pause|next|previous
    object Help : VoiceCommand()
    data class Unknown(val heard: String) : VoiceCommand()
}

object VoiceParser {
    fun parse(raw: String?): VoiceCommand {
        val heard = (raw ?: "").trim()
        val s = heard.lowercase().replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ").trim()
        if (s.isBlank()) return VoiceCommand.Unknown(heard)

        // Navigate: "navigate to Mysuru", "take me to Coorg", "directions to ..."
        for (prefix in listOf("navigate to ", "take me to ", "directions to ", "go to ", "route to ")) {
            if (s.startsWith(prefix)) {
                val place = heard.substring(prefix.length).trim().trimEnd('.', '!')
                if (place.isNotBlank()) return VoiceCommand.Navigate(place)
            }
        }
        // Join with spoken code: "join talk ABC123" / "join channel a b c 1 2 3"
        if (s.startsWith("join")) {
            val tail = s.removePrefix("join").trim()
                .removePrefix("talk").trim().removePrefix("channel").trim()
                .removePrefix("group").trim().removePrefix("code").trim()
            val code = TalkCodes.normalize(tail.replace(" ", ""))
            return VoiceCommand.JoinTalk(code.takeIf { TalkCodes.isValid(it) })
        }
        return when {
            s.contains("sos") || s.contains("emergency") -> VoiceCommand.SosTest
            s.contains("create") && (s.contains("talk") || s.contains("channel") || s.contains("group")) ->
                VoiceCommand.CreateTalk
            s.contains("group") -> VoiceCommand.OpenGroup
            s.contains("start") && (s.contains("ride") || s.contains("trip")) -> VoiceCommand.StartRide
            (s.contains("stop") || s.contains("end") || s.contains("finish")) &&
                (s.contains("ride") || s.contains("trip")) -> VoiceCommand.StopRide
            s.contains("music") || s.contains("song") || s.contains("spotify") -> VoiceCommand.Music(
                when {
                    s.contains("pause") || s.contains("stop") -> "pause"
                    s.contains("next") -> "next"
                    s.contains("previous") || s.contains("back") -> "previous"
                    else -> "play"
                }
            )
            s == "help" || s.contains("what can you do") -> VoiceCommand.Help
            listOf(
                "fuel", "range", "mileage", "petrol", "service", "chain", "odo",
                "how far", "last ride", "total", "expense", "cost", "check", "advice",
            ).any { s.contains(it) } -> VoiceCommand.Query(heard)
            s.contains("talk") -> VoiceCommand.JoinTalk(null)
            else -> VoiceCommand.Unknown(heard)
        }
    }
}

/** Real numbers the on-device assistant answers from. Null = not known yet, said honestly. */
data class RideSnapshot(
    val odoKm: Int? = null,
    val rangeKm: Int? = null,
    val rangeIsEstimate: Boolean = true,
    val fuelBars: Int? = null,
    val mileageAvg: Double? = null,
    val mileageLast: Double? = null,
    val costPerKm: Double? = null,
    val tripCount: Int = 0,
    val totalKm: Double = 0.0,
    val lastTripKm: Double? = null,
    val lastTripLabel: String? = null,
    val topSpeedKmh: Int? = null,
    val serviceLines: List<String> = emptyList(),
    val expenseTotalRupees: Double? = null,
    val refillCount: Int = 0,
)

/**
 * On-device ride assistant: answers from the rider's actual trip/fuel/ODO data.
 * No network, no API key, no invented figures — unknown data is stated as unknown.
 */
object RideAssistant {
    private fun fmt(v: Double, digits: Int = 1): String =
        String.format(java.util.Locale.US, "%,.${digits}f", v)

    fun answer(questionRaw: String, s: RideSnapshot): String {
        val q = questionRaw.lowercase()
        fun has(vararg words: String) = words.any { q.contains(it) }
        return when {
            has("mileage", "km per litre", "kmpl", "average") -> when {
                s.mileageAvg == null ->
                    "Mileage not known yet. Log full-tank refills in Garage → Fuel and I will work it out from your own fills (${s.refillCount} refill(s) logged so far)."
                s.mileageLast != null ->
                    "Your mileage is ${fmt(s.mileageAvg)} km/L overall, ${fmt(s.mileageLast)} km/L on the last full tank."
                else -> "Your mileage is ${fmt(s.mileageAvg)} km/L overall."
            }
            has("range", "how far", "fuel left", "petrol left", "tank") -> when {
                s.rangeKm == null ->
                    "Range not known yet — connect the dash so I can read fuel bars and ODO, or log a refill in Garage."
                else -> "About ${s.rangeKm} km of range left" +
                    (s.fuelBars?.let { " on $it of 6 fuel bars" } ?: "") +
                    (if (s.rangeIsEstimate) " (estimate — it sharpens as the gauge is learned)." else ".") +
                    if (s.rangeKm < 60) " Plan a fuel stop soon." else ""
            }
            has("service", "chain", "maintenance", "due") ->
                if (s.serviceLines.isEmpty())
                    "No service reminders are switched on. Turn them on in Garage → Service and I will track chain and general service by ODO."
                else "Service status: " + s.serviceLines.joinToString("; ") + "."
            has("last ride", "previous ride", "yesterday") ->
                if (s.lastTripKm == null) "No rides saved yet. Start a ride from the Live tab."
                else "Your last ride was ${fmt(s.lastTripKm)} km" +
                    (s.lastTripLabel?.let { " ($it)" } ?: "") + "."
            has("total", "how many rides", "how much have i ridden") ->
                "You have ${s.tripCount} saved ride(s), ${fmt(s.totalKm, 0)} km in total" +
                    (s.topSpeedKmh?.let { ", top speed $it km/h" } ?: "") + "."
            has("expense", "spent", "cost per km", "petrol cost", "rupees per") -> {
                val parts = ArrayList<String>()
                s.costPerKm?.let { parts += "petrol costs you about ₹${fmt(it, 2)} per km" }
                s.expenseTotalRupees?.let { parts += "logged trip expenses total ₹${fmt(it, 0)}" }
                if (parts.isEmpty()) "No cost data yet — log refills with amounts and trip expenses, then ask again."
                else parts.joinToString("; ").replaceFirstChar { it.uppercase() } + "."
            }
            has("odo", "odometer", "reading") ->
                s.odoKm?.let { "ODO is ${"%,d".format(it)} km." }
                    ?: "ODO not read yet — connect the dash."
            has("check", "before", "advice", "ready", "long ride", "tip") -> preRideCheck(s)
            has("hello", "hi", "hey") ->
                "Hello. Ask me about mileage, range, service due, last ride, expenses — or say \"pre-ride check\"."
            else ->
                "I answer from your own ride data, offline. Try: \"mileage\", \"range left\", \"service due\", \"last ride\", \"total km\", \"expenses\", or \"pre-ride check\"." +
                    (s.rangeKm?.let { " Right now: about $it km range" } ?: "") +
                    (s.mileageAvg?.let { ", ${fmt(it)} km/L mileage." } ?: ".")
        }
    }

    fun preRideCheck(s: RideSnapshot): String {
        val lines = ArrayList<String>()
        lines += when {
            s.rangeKm == null -> "Fuel range unknown — connect dash / check bars before leaving."
            s.rangeKm < 60 -> "Fuel low: about ${s.rangeKm} km left — fill up first."
            else -> "Fuel OK: about ${s.rangeKm} km range."
        }
        if (s.serviceLines.isEmpty()) lines += "Service reminders are off — check chain lube and oil yourself."
        else lines += "Service: " + s.serviceLines.joinToString("; ") + "."
        s.mileageAvg?.let { lines += "Mileage ${fmt(it)} km/L — budget petrol at " +
            (s.costPerKm?.let { c -> "₹${fmt(c, 2)}/km." } ?: "your usual rate.") }
        lines += "Tyres (V-Strom SX): 22 PSI front / 29 PSI rear. Helmet Bluetooth on, Talk code shared, SOS stays in test mode."
        return lines.joinToString(" ")
    }
}
