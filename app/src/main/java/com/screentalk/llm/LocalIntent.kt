package com.screentalk.llm

import com.screentalk.actions.ActionParser
import com.screentalk.actions.PhoneAction

/** Checks that an action can really run before it's trusted (the contact or app exists). */
interface ActionChecks {
    fun contactExists(name: String): Boolean

    fun appExists(name: String): Boolean
}

/**
 * The offline model's only job: turn a request in any phrasing ("can you ring my brother",
 * "bhai ko phone lagao") into ONE phone action. It never answers questions. The action runs only if
 * it parses, is a kind the model may propose, and names a contact or app that exists; anything
 * else returns null and the request goes to the cloud AI, so a wrong guess never runs.
 */
class LocalIntent(private val model: IntentModel, private val checks: ActionChecks) {
    suspend fun resolve(said: String): PhoneAction? {
        if (!looksLikeCommand(said)) return null
        val reply = model.complete(PROMPT, said.trim()) ?: return null
        val action = ActionParser.parse(reply).singleOrNull() ?: return null
        return action.takeIf { allowed(it) && checksOut(it) }
    }

    private fun allowed(a: PhoneAction) = when (a) {
        is PhoneAction.Call, is PhoneAction.Message, is PhoneAction.OpenApp, is PhoneAction.Play, is PhoneAction.Navigate,
        is PhoneAction.SetAlarm, is PhoneAction.SetTimer, is PhoneAction.Flashlight, is PhoneAction.Media,
        is PhoneAction.Volume, is PhoneAction.DoNotDisturb, is PhoneAction.SetMode, is PhoneAction.ReadMessages -> true

        else -> false // reminders, memory, replies, tasks and the rest stay with the cloud AI
    }

    private fun checksOut(a: PhoneAction): Boolean = when (a) {
        is PhoneAction.Call -> checks.contactExists(a.contact)
        is PhoneAction.Message -> a.text.isNotBlank() && checks.contactExists(a.contact)
        is PhoneAction.OpenApp -> checks.appExists(a.name)
        is PhoneAction.Play -> a.query.isNotBlank()
        is PhoneAction.Navigate -> a.place.isNotBlank()
        else -> true
    }

    companion object {
        private val VERBS = Regex(
            """\b(call|ring|phone|dial|text|message|msg|sms|whatsapp|send|open|launch|start|play|put on|navigate|directions|""" +
                """take me|alarm|wake me|timer|torch|flash ?light|volume|louder|quieter|mute|pause|resume|skip|next song|""" +
                """do not disturb|dnd|silent|driving|meeting|busy|read|karo|kar do|lagao|bhejo|kholo|chalao|bajao|band|""" +
                """cheyyi|chey|pettu|pampu|teruvu|aapu|vey)\b""",
            RegexOption.IGNORE_CASE
        )

        /** Only requests with an action word go to the model; questions go straight to the cloud. */
        fun looksLikeCommand(said: String): Boolean = said.length <= MAX_CHARS && VERBS.containsMatchIn(said)

        private const val MAX_CHARS = 160

        val PROMPT = """
            Turn the user's request into exactly one phone action, or say none.
            Reply with only one line: <action>{json}</action>, or <none/> if the request is a question, chat, or not clearly one of these actions.
            Actions:
            {"type":"call","contact":"Mom"}
            {"type":"message","contact":"Ravi","text":"running late","app":"sms"}   (app: sms or whatsapp)
            {"type":"open_app","name":"WhatsApp"}
            {"type":"play","query":"lofi songs","app":"youtube"}   (app: youtube or spotify)
            {"type":"navigate","place":"Charminar"}
            {"type":"set_alarm","hour":7,"minute":0}   (24-hour)
            {"type":"set_timer","seconds":300}
            {"type":"flashlight","on":true}
            {"type":"media","command":"pause"}   (play, pause, next, previous)
            {"type":"volume","direction":"up"}   (up, down, mute, unmute)
            {"type":"dnd","on":true}
            {"type":"mode","mode":"driving"}   (busy, driving, meeting, sleep, off)
            {"type":"read_messages"}
            Copy names exactly as the user said them. Never invent a contact, app or message text.
            Examples:
            can you ring my brother -> <action>{"type":"call","contact":"brother"}</action>
            bhai ko phone lagao -> <action>{"type":"call","contact":"bhai"}</action>
            put on some old kishore kumar songs -> <action>{"type":"play","query":"old kishore kumar songs","app":"youtube"}</action>
            wake me up at six thirty -> <action>{"type":"set_alarm","hour":6,"minute":30}</action>
            what is the capital of france -> <none/>
        """.trimIndent()
    }
}
