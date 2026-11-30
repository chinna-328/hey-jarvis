package com.screentalk.actions

import com.screentalk.actions.PhoneAction.Media.Command
import com.screentalk.actions.PhoneAction.SystemControl.Control
import com.screentalk.actions.PhoneAction.Volume.Direction

/**
 * Common commands understood instantly and offline, without the AI: "open YouTube and search
 * cricket", "call Mom", "text Ravi saying I'm late", "alarm 7 am", "torch on", "volume up"…
 * English plus romanized Hindi ("Mom ko call karo") and Telugu ("YouTube lo cricket pettu").
 * Anything else returns null and goes to the AI as before.
 */
object CommandRules {
    // Reusable pieces.
    private const val NUM_TIME = """\d{1,2}(?:[:.]\d{2}|\s\d{2})?"""
    private const val MERIDIEM = """am|pm|o'?clock|baje|morning|evening|night|in the morning|in the evening|at night|tonight"""
    private const val TIME = """$NUM_TIME(?:\s*(?:$MERIDIEM))?"""
    private const val UNIT = """seconds?|secs?|minutes?|mins?|hours?|hrs?"""
    private const val DURATION = """(?:\d+\s*(?:$UNIT)(?:\s+(?:and\s+)?\d+\s*(?:$UNIT))?|half an hour|an hour|a minute)"""
    private const val PART_AM = SpokenTime.PART_AM
    private const val PART_PM = SpokenTime.PART_PM
    private const val ON_WORDS = """on|jalao|chalu karo|veyyi|vey|on cheyyi|on karo"""
    internal const val OFF_WORDS = """off|band karo|bujhao|aapu|aapeyyi|off cheyyi|off karo"""
    private const val PERCENT_MAX = 100
    private const val MSG_KIND = """whatsapp|message|msg|sms|text"""

    private val PREFIXES = Regex(
        """^(?:(?:hey|hi|ok|okay)\s+)?jarvis\b[\s,]*|^(?:please|can you|could you|will you|would you|i want you to|kindly|ok|okay)\s+""",
        RegexOption.IGNORE_CASE
    )
    private val SUFFIXES = Regex("""\s*(?:please|for me|right now|now|jarvis)\s*$""", RegexOption.IGNORE_CASE)
    private val SPLIT = Regex("""\s+(?:and then|and|then|aur|tarvata|taruvatha)\s+""", RegexOption.IGNORE_CASE)
    private class Rule(pattern: String, val build: (MatchResult) -> List<PhoneAction>?) {
        val regex = Regex("^(?:$pattern)$", RegexOption.IGNORE_CASE)
    }

    private val rules: List<Rule> = with(CommandBuilders) { all() }

    private fun CommandBuilders.all(): List<Rule> = messageAndModeRules() + mediaRules() + contactRules() + timeRules() + controlRules()

    private fun CommandBuilders.messageAndModeRules(): List<Rule> = listOf(
        // ---- read and reply to messages
        Rule(
            """(?:read|check|show)(?:\s+me)?\s+(?:my\s+)?(?:new\s+|unread\s+|latest\s+)?""" +
                """(?<app>whatsapp|telegram|instagram|sms|text)?\s*messages""" +
                """(?:\s+from\s+(?<who>.+))?"""
        ) { one(PhoneAction.ReadMessages(appName(it.g("app")), it.g("who"))) },
        Rule(
            """(?:any|do i have any)\s+(?:new\s+)?messages|""" +
                """(?:messages|msg)\s+(?:padho|sunao|padh ke sunao|chaduvu|chadivi vinipinchu|vinipinchu)"""
        ) {
            one(PhoneAction.ReadMessages(null, null))
        },
        Rule("""reply(?:\s+to\s+(?<who>.+?))?\s+(?:saying|with|that|:)\s+(?<msg>.+)""") { m ->
            m.g("msg")?.let { one(PhoneAction.Reply(m.g("who"), it)) }
        },

        // ---- modes
        Rule(
            """(?:i'?m|i am|main|nenu)\s+(?<mode>busy|driving|in a meeting|meeting mein|meeting lo|going to sleep|sleeping|""" +
                """drive kar raha|drive kar rahi|""" +
                """drive chestunna|so raha|so rahi|padukuntunna)(?:\s+(?:hoon|hu|unna|unnanu|ga unna|ga unnanu|right now|now))*"""
        ) { mode(it.g("mode")) },
        Rule(
            """(?:turn on|start|enable)\s+(?<mode>busy|driving|meeting|sleep)\s+mode|""" +
                """(?<mode2>busy|driving|meeting|sleep)\s+mode(?:\s+on)?"""
        ) {
            mode(it.g("mode") ?: it.g("mode2"))
        },
        Rule(
            """(?:i'?m|i am|main|nenu)\s+(?:free|back|available)(?:\s+(?:now|hoon|ga unna|ga unnanu))?|""" +
                """(?:turn off|stop|end|disable)\s+(?:the\s+)?(?:busy|driving|meeting|sleep)?\s*mode"""
        ) { one(PhoneAction.SetMode(com.screentalk.automation.Mode.OFF)) },

        // ---- time and calendar (offline)
        Rule(
            """what(?:'?s| is)\s+(?:the\s+)?(?:time|date|day)(?:\s+(?:now|today))?|what time is it|""" +
                """(?:time|samay)\s+(?:kya|kitna)\s+(?:hua|hai|ho gaya)|time\s+(?:entha|enta|ayyindi)"""
        ) { one(PhoneAction.TellTime) },
        Rule(
            """(?:read|check|what'?s on|show)\s+(?:me\s+)?(?:my\s+)?(?:calendar|schedule|agenda)(?:\s+(?:for\s+)?today)?|""" +
                """(?:what do i have|what'?s my schedule)\s+today|aaj\s+ka\s+schedule(?:\s+kya hai)?|eeroju\s+schedule(?:\s+enti)?"""
        ) { one(PhoneAction.ReadCalendar) },

        // ---- ringing / ongoing calls
        Rule("""(?:answer|pick up|accept)(?:\s+(?:the|this)\s+call)?|(?:call\s+)?(?:uthao|utha lo|ettu)""") {
            one(PhoneAction.CallControl(PhoneAction.CallControl.Command.ANSWER))
        },
        Rule("""(?:reject|decline)(?:\s+(?:the|this)\s+call)?""") { one(PhoneAction.CallControl(PhoneAction.CallControl.Command.REJECT)) },
        Rule("""hang up|end(?:\s+the)?\s+call|cut(?:\s+the)?\s+call|call\s+(?:kaato|kato|cut karo|cut cheyyi|katt karo|petteyyi)""") {
            one(PhoneAction.CallControl(PhoneAction.CallControl.Command.END))
        }
    )

    private fun CommandBuilders.mediaRules(): List<Rule> = listOf(
        // ---- YouTube / Spotify
        Rule("""(?:open\s+)?youtube\s+(?:and\s+)?(?:search|play|find|look up|show)(?:\s+for)?\s+(?<q>.+)""") { youtube(it.g("q")) },
        Rule("""(?:play|search(?:\s+for)?|find|look up|put on|show me)\s+(?<q>.+?)\s+(?:on|in)\s+youtube""") { youtube(it.g("q")) },
        Rule("""(?:search\s+)?youtube\s+for\s+(?<q>.+)""") { youtube(it.g("q")) },
        Rule("""youtube\s+(?:pe|par|me|mein)\s+(?<q>.+?)\s+(?:chalao|lagao|dikhao|bajao|search karo|play karo|dhundo)""") {
            youtube(it.g("q"))
        },
        Rule("""(?<q>.+?)\s+youtube\s+(?:pe|par)\s+(?:chalao|lagao|dikhao|bajao)""") { youtube(it.g("q")) },
        Rule("""youtube\s+lo\s+(?<q>.+?)\s+(?:pettu|vey|veyyi|choopinchu|chupinchu|play cheyyi|search cheyyi|vetuku)""") {
            youtube(it.g("q"))
        },
        Rule("""(?:play|put on)\s+(?<q>.+?)\s+(?:on|in)\s+spotify""") { spotify(it.g("q")) },
        Rule("""(?:open\s+)?spotify\s+(?:and\s+)?play\s+(?<q>.+)""") { spotify(it.g("q")) },
        Rule("""spotify\s+(?:pe|par|lo)\s+(?<q>.+?)\s+(?:chalao|lagao|bajao|pettu|vey)""") { spotify(it.g("q")) },

        // ---- media (before the generic "play X")
        Rule("""(?:pause|stop)(?:\s+(?:the\s+)?(?:music|song|video|playback|audio))?""") { one(PhoneAction.Media(Command.PAUSE)) },
        Rule("""(?:gaana|gana|music|song|video|paata)\s+(?:band karo|roko|rok do|pause karo|aapu|aapeyyi|pause cheyyi)""") {
            one(PhoneAction.Media(Command.PAUSE))
        },
        Rule("""(?:resume|continue|unpause)(?:\s+(?:the\s+)?(?:music|song|video|playback))?|play(?:\s+(?:the\s+)?(?:music|song))?""") {
            one(PhoneAction.Media(Command.PLAY))
        },
        Rule("""(?:gaana|gana|music|paata)\s+(?:chalao|chalu karo|bajao|play cheyyi)""") { one(PhoneAction.Media(Command.PLAY)) },
        Rule(
            """(?:next|skip)(?:\s+(?:the\s+)?(?:song|track|video|one))?|skip this(?:\s+song)?|""" +
                """play\s+(?:the\s+)?next(?:\s+song)?|(?:agla|vere)\s+(?:gaana|gana|song|paata)"""
        ) { one(PhoneAction.Media(Command.NEXT)) },
        Rule("""(?:previous|last)\s+(?:song|track|video)|play\s+(?:the\s+)?previous(?:\s+song)?|previous""") {
            one(PhoneAction.Media(Command.PREVIOUS))
        },
        Rule("""play\s+(?<q>.+)""") { youtube(it.g("q")) }
    )

    private fun CommandBuilders.contactRules(): List<Rule> = listOf(
        // ---- calls
        Rule("""(?:call|phone|ring|dial)\s+(?:up\s+)?(?<who>.+?)""") { call(it.g("who")) },
        Rule("""(?:make|place)\s+a\s+call\s+to\s+(?<who>.+)""") { call(it.g("who")) },
        Rule("""(?<who>.+?)\s+ko\s+(?:call|phone|fon)\s+(?:karo|kar do|kariye|lagao|laga do|milao|mila do|kar)""") { call(it.g("who")) },
        Rule("""(?<who>.+?)\s+(?:ki|ku)\s+(?:call|phone|fone)\s+(?:cheyyi|chey|cheyyandi|cheyu|kalupu)""") { call(it.g("who")) },

        // ---- messages (optionally scheduled: "text Mom at 9 pm saying happy birthday")
        Rule(
            """(?:send\s+(?:a\s+)?)?(?<kind>$MSG_KIND)(?:\s+message)?\s+(?:to\s+)?(?<who>.+?)(?:\s+on\s+(?<app>whatsapp|sms))?""" +
                """(?:\s+(?<prep>at|in)\s+(?<when>$DURATION|$TIME))?\s*(?:saying|that says|that|telling (?:him|her|them)|and say|and tell (?:him|her|them)|:|,)\s+(?<msg>.+)"""
        ) { message(it) },
        Rule("""(?<who>.+?)\s+ko\s+(?<kind>$MSG_KIND)\s+(?:karo|kar do|bhejo|bhej do)\s+(?:ki\s+|bolo\s+|:\s*)?(?<msg>.+)""") {
            message(it)
        },
        Rule("""(?<who>.+?)\s+(?:ki|ku)\s+(?<msg>.+?)\s+ani\s+(?<kind>$MSG_KIND)\s+(?:pampu|pampinchu|cheyyi|chey|pettu)""") {
            message(it)
        }
    )

    private fun CommandBuilders.timeRules(): List<Rule> = listOf(
        // ---- alarms, timers, reminders
        Rule("""(?:set\s+(?:an?\s+)?)?alarm\s+(?:for\s+|at\s+)?(?<time>$TIME)(?:\s+(?:called|named|labell?ed|for)\s+(?<label>.+))?""") {
            alarm(it.g("time"), null, it.g("label"))
        },
        Rule("""wake me(?:\s+up)?\s+(?:at\s+)?(?<time>$TIME)""") { alarm(it.g("time"), null, null) },
        Rule(
            """(?:(?<part>$PART_AM|$PART_PM)\s+)?(?<time>$NUM_TIME)\s*(?:baje|gantalaki|ganta ki)?\s*(?:ka|ke liye|ki)?\s*""" +
                """alarm\s+(?:lagao|laga do|set karo|set kar do|pettu|set cheyyi|pettandi)"""
        ) { alarm(it.g("time"), it.g("part"), null) },
        Rule(
            """alarm\s+(?:(?<part>$PART_AM|$PART_PM)\s+)?(?<time>$NUM_TIME)\s*(?:baje|ki)?\s*(?:ka|ke liye)?\s*(?:lagao|set karo|pettu)"""
        ) {
            alarm(it.g("time"), it.g("part"), null)
        },
        Rule("""(?:set\s+(?:a\s+)?)?timer\s+(?:for\s+)?(?<dur>$DURATION)""") { timer(it.g("dur")) },
        Rule("""(?:set\s+(?:a\s+)?)?(?<dur>\d+\s*(?:$UNIT))\s+timer""") { timer(it.g("dur")) },
        Rule("""remind me\s+(?:to\s+)?(?<what>.+?)\s+(?<prep>in|at)\s+(?<when>$DURATION|$TIME)""") { remind(it) },
        Rule("""remind me\s+(?<prep>in|at)\s+(?<when>$DURATION|$TIME)\s+(?:to\s+)?(?<what>.+)""") { remind(it) },

        // ---- torch, navigation
        Rule("""(?:turn|switch)\s+(?<v>on|off)\s+(?:the\s+)?(?:flash\s?light|torch|flash)""") { torch(it.g("v")) },
        Rule("""(?:turn|switch)\s+(?:the\s+)?(?:flash\s?light|torch|flash)\s+(?<v>on|off)""") { torch(it.g("v")) },
        Rule("""(?:flash\s?light|torch)\s+(?<v>$ON_WORDS|$OFF_WORDS)""") { torch(it.g("v")) },
        Rule("""(?:navigate|take me|get directions|give me directions|directions|drive)\s+(?:to\s+)?(?<place>.+)""") {
            one(it.g("place")?.let(PhoneAction::Navigate))
        }
    )

    private fun CommandBuilders.controlRules(): List<Rule> = listOf(
        // ---- volume, do not disturb
        Rule(
            """volume\s+up|turn\s+(?:the\s+)?volume\s+up|(?:increase|raise)\s+(?:the\s+)?volume|louder|turn it up|""" +
                """(?:awaaz|awaz|volume|sound|saundu)\s+(?:badhao|tez karo|zyada karo|up karo|penchu|pencheyyi|ekkuva cheyyi)"""
        ) { one(PhoneAction.Volume(Direction.UP, null)) },
        Rule(
            """volume\s+down|turn\s+(?:the\s+)?volume\s+down|(?:decrease|lower|reduce)\s+(?:the\s+)?volume|quieter|softer|""" +
                """turn it down|(?:awaaz|awaz|volume|sound|saundu)\s+(?:kam karo|dheere karo|ghatao|down karo|tagginchu|thagginchu|takkuva cheyyi)"""
        ) { one(PhoneAction.Volume(Direction.DOWN, null)) },
        Rule("""mute(?:\s+(?:the\s+)?(?:phone|volume|sound|media))?""") { one(PhoneAction.Volume(Direction.MUTE, null)) },
        Rule("""unmute(?:\s+(?:the\s+)?(?:phone|volume|sound|media))?""") { one(PhoneAction.Volume(Direction.UNMUTE, null)) },
        Rule("""(?:set\s+)?(?:the\s+)?volume\s+(?:to\s+)?(?<p>\d{1,3})(?:\s*(?:%|percent))?""") { m ->
            m.g("p")?.toIntOrNull()?.takeIf { it in 0..PERCENT_MAX }?.let { one(PhoneAction.Volume(null, it)) }
        },
        Rule("""(?:turn|switch)\s+(?<v>on|off)\s+(?:do not disturb|dnd)|(?:do not disturb|dnd)\s+(?<v2>on|off)""") { m ->
            one(PhoneAction.DoNotDisturb((m.g("v") ?: m.g("v2")).equals("on", ignoreCase = true)))
        },
        Rule("""(?:enable|start)\s+(?:do not disturb|dnd)""") { one(PhoneAction.DoNotDisturb(true)) },
        Rule("""(?:disable|stop|end)\s+(?:do not disturb|dnd)""") { one(PhoneAction.DoNotDisturb(false)) },

        // ---- screen controls
        Rule("""(?:go\s+)?back""") { one(PhoneAction.SystemControl(Control.BACK)) },
        Rule("""(?:go\s+)?(?:to\s+)?(?:the\s+)?home(?:\s+screen)?""") { one(PhoneAction.SystemControl(Control.HOME)) },
        Rule("""(?:show\s+|open\s+)?recent(?:s|\s+apps)""") { one(PhoneAction.SystemControl(Control.RECENTS)) },
        Rule("""lock\s+(?:the\s+|my\s+)?(?:screen|phone)""") { one(PhoneAction.SystemControl(Control.LOCK)) },
        Rule("""(?:take\s+(?:a\s+)?)?screen\s?shot|capture\s+(?:the\s+)?screen""") { one(PhoneAction.SystemControl(Control.SCREENSHOT)) },
        Rule("""(?:show|open|pull down)\s+(?:the\s+|my\s+)?notifications""") { one(PhoneAction.SystemControl(Control.NOTIFICATIONS)) },
        Rule("""(?:open|show)\s+quick\s+settings""") { one(PhoneAction.SystemControl(Control.QUICK_SETTINGS)) },

        // ---- settings pages (apps can't switch Wi-Fi etc. themselves, so open the panel)
        Rule("""(?:open\s+)?(?:the\s+)?(?<page>wi-?fi|bluetooth|display|sound|battery|location|mobile data|internet)\s+settings""") {
            settings(it.g("page"))
        },
        Rule("""(?:turn|switch)\s+(?:on|off)\s+(?:the\s+)?(?<page>wi-?fi|bluetooth|mobile data|location)""") { settings(it.g("page")) },

        // ---- open an app (last: the most general)
        Rule("""(?:open|launch|start)\s+(?:the\s+)?(?<app>.+?)(?:\s+app)?""") { openApp(it.g("app")) },
        Rule("""(?<app>.+?)\s+(?:kholo|khol do|open karo|chalu karo|open cheyyi|open chey|teruvu|tereyyi)""") { openApp(it.g("app")) }
    )

    /** The actions for [said], or null if it isn't a command these rules know. */
    fun match(said: String): List<PhoneAction>? {
        // Message text keeps every word ("…saying come now"); otherwise trailing fillers are
        // dropped ("open WhatsApp please" → WhatsApp).
        val full = matchText(clean(said, stripFillers = false))
        val isMessage = full?.any { it is PhoneAction.Message || it is PhoneAction.ScheduleMessage } == true
        return if (isMessage) full else matchText(clean(said)) ?: full
    }

    /** "open YouTube and set an alarm for 7": every part must be a command. */
    private fun matchText(text: String): List<PhoneAction>? {
        if (text.isEmpty()) return null
        return matchOne(text) ?: text.split(SPLIT).takeIf { it.size > 1 }?.map { matchOne(clean(it)) ?: return null }?.flatten()
    }

    private fun matchOne(text: String): List<PhoneAction>? {
        for (r in rules) {
            val m = r.regex.matchEntire(text) ?: continue
            r.build(m)?.let { return it }
        }
        return null
    }

    /** Drops "hey Jarvis", "can you"… (and trailing "please", "now"… if [stripFillers]), normalizes "7 a.m." and punctuation. */
    fun clean(said: String, stripFillers: Boolean = true): String {
        var t = said.trim().replace(Regex("""\b([ap])\.\s?m\.?""", RegexOption.IGNORE_CASE)) { it.groupValues[1].lowercase() + "m" }
        t = t.trimEnd('.', '!', '?', ',', ' ')
        var prev: String
        do {
            prev = t
            t = t.replace(PREFIXES, "").let { if (stripFillers) it.replace(SUFFIXES, "") else it }.trim()
        } while (t != prev)
        return t.replace(Regex("""\s+"""), " ")
    }
}
