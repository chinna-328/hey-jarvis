package com.screentalk.llm

/** What was on screen when the user called Jarvis. */
class ScreenSnapshot(
    val appName: String,
    val text: String,
    /** JPEG screenshot, or null if the app blocks screenshots. */
    val jpeg: ByteArray?,
    /** Package of the app that was in front, if known. */
    val packageName: String = ""
) {
    /** False for chats started inside Jarvis or resumed from history (no screen to show). */
    val hasScreen get() = text.isNotBlank() || jpeg != null

    companion object {
        val NONE = ScreenSnapshot("", "", null)
    }
}

enum class Role { USER, ASSISTANT }

/** One message in the conversation. User turns may carry JPEG images (screenshot and/or photo). */
class Turn(val role: Role, val text: String, val images: List<ByteArray> = emptyList())

/** A reply; [usedWeb] is true when it was grounded with a web search, [refused] when the model declined. */
class Answer(val text: String, val usedWeb: Boolean = false, val refused: Boolean = false)

/** Per-request context: system prompt with memory/language. */
class RequestContext(val system: String)

interface LlmProvider {
    /**
     * Stream a reply to [question] (with an optional attached [photo]). [onText] gets the full
     * text so far, as it grows. [history] holds earlier turns (oldest first).
     */
    suspend fun stream(
        screen: ScreenSnapshot,
        history: List<Turn>,
        question: String,
        photo: ByteArray?,
        ctx: RequestContext,
        onText: (String) -> Unit
    ): Answer

    /** Non-streaming convenience (used by the connection test). */
    suspend fun answer(screen: ScreenSnapshot, history: List<Turn>, question: String): Answer =
        stream(screen, history, question, null, RequestContext(Prompts.SYSTEM)) {}
}

/**
 * Earlier turns + the new question. The screen (text + screenshot) goes on the first user turn;
 * an attached photo goes on the new question.
 */
internal fun conversation(screen: ScreenSnapshot, history: List<Turn>, question: String, photo: ByteArray?): List<Turn> {
    val turns = history + Turn(Role.USER, question, listOfNotNull(photo))
    // The screenshot goes only with the first question: re-uploading it on every follow-up is slow,
    // and the model keeps the screen text either way.
    val shot = screen.jpeg.takeIf { history.isEmpty() }
    return turns.mapIndexed { i, t ->
        if (i == 0 && screen.hasScreen) {
            Turn(
                Role.USER,
                Prompts.screenBlock(screen, shotAttached = shot != null) + "\n\nQuestion: " + t.text,
                listOfNotNull(shot) + t.images
            )
        } else {
            t
        }
    }
}
