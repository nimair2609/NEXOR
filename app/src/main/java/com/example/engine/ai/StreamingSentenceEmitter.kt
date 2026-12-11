package com.example.engine.ai

/**
 * Incremental sentence boundary buffer for ultra-low-latency streaming TTS.
 *
 * Accumulates token deltas from an LLM stream and immediately dispatches each
 * complete sentence as soon as its terminal punctuation arrives, while holding back
 * any trailing `<<NEXOR_ACTION:...>>` or `<<NEXOR_PLAN:...>>` directive markers so
 * structured JSON is never spoken aloud.
 */
class StreamingSentenceEmitter(
    private val maxClauseLengthBeforeCommaSplit: Int = 170,
    private val onSentenceReady: (sentence: String, isFirstSentence: Boolean) -> Unit
) {
    private val buffer = StringBuilder()
    private val fullText = StringBuilder()
    private var emittedCount = 0
    private var directiveStarted = false

    val accumulatedText: String
        get() = fullText.toString()

    val emittedSentenceCount: Int
        get() = emittedCount

    fun onDelta(delta: String) {
        if (delta.isEmpty()) return
        fullText.append(delta)

        if (directiveStarted) return

        buffer.append(delta)
        val current = buffer.toString()
        val directiveIdx = current.indexOf("<<NEXOR_")
        if (directiveIdx >= 0) {
            val beforeDirective = current.substring(0, directiveIdx)
            directiveStarted = true
            buffer.clear()
            if (beforeDirective.isNotBlank()) {
                extractAndEmit(beforeDirective, flushRemaining = true)
            }
            return
        }

        // Hold back slightly if the tail looks like the start of a "<<NEXOR_" marker
        val partialMarkerIdx = current.lastIndexOf('<')
        val safeScanEnd = if (partialMarkerIdx >= 0 && current.length - partialMarkerIdx <= 14) {
            partialMarkerIdx
        } else {
            current.length
        }

        if (safeScanEnd > 0) {
            val safeSlice = current.substring(0, safeScanEnd)
            val tail = current.substring(safeScanEnd)
            val remainder = extractAndEmit(safeSlice, flushRemaining = false)
            buffer.clear()
            buffer.append(remainder)
            buffer.append(tail)
        }
    }

    fun onFullAccumulatedText(accumulated: String) {
        val prevLen = fullText.length
        if (accumulated.length > prevLen && accumulated.startsWith(fullText.toString())) {
            onDelta(accumulated.substring(prevLen))
        } else if (accumulated != fullText.toString()) {
            // Reset if a tool follow-up replaced the stream
            reset()
            onDelta(accumulated)
        }
    }

    fun flushRemaining() {
        if (directiveStarted) {
            buffer.clear()
            return
        }
        val rem = buffer.toString().trim()
        buffer.clear()
        val cleanIdx = rem.indexOf("<<NEXOR_")
        val finalSlice = if (cleanIdx >= 0) rem.substring(0, cleanIdx).trim() else rem
        if (finalSlice.isNotBlank()) {
            emitSentence(finalSlice)
        }
    }

    fun reset() {
        buffer.clear()
        fullText.clear()
        emittedCount = 0
        directiveStarted = false
    }

    private fun extractAndEmit(text: String, flushRemaining: Boolean): String {
        var remaining = text
        while (true) {
            val splitIndex = findSentenceBoundary(remaining)
            if (splitIndex >= 0) {
                val sentence = remaining.substring(0, splitIndex + 1).trim()
                remaining = remaining.substring(splitIndex + 1).trimStart()
                if (sentence.isNotBlank()) {
                    emitSentence(sentence)
                }
            } else {
                break
            }
        }
        if (flushRemaining && remaining.isNotBlank()) {
            emitSentence(remaining.trim())
            return ""
        }
        return remaining
    }

    private fun findSentenceBoundary(text: String): Int {
        for (i in text.indices) {
            val ch = text[i]
            if (ch == '.' || ch == '!' || ch == '?' || ch == '।' || ch == '\n') {
                // Require whitespace or end-of-chunk check for '.' to avoid splitting "3.14" or "e.g."
                val isDot = (ch == '.')
                if (isDot) {
                    val prevIsDigit = i > 0 && text[i - 1].isDigit()
                    val nextIsDigit = i + 1 < text.length && text[i + 1].isDigit()
                    if (prevIsDigit && nextIsDigit) continue
                    // Only split on '.' if followed by whitespace/newline (so we know the sentence ended)
                    if (i + 1 >= text.length || !text[i + 1].isWhitespace()) continue
                } else if (ch != '\n') {
                    // For ! ? । wait for following whitespace if available, or end of buffer if length > 2
                    if (i + 1 < text.length && !text[i + 1].isWhitespace() && text[i + 1] != '"' && text[i + 1] != '\'') {
                        continue
                    }
                    if (i + 1 >= text.length) continue
                }
                if (i >= 1) return i
            } else if ((ch == ',' || ch == ';') && i >= maxClauseLengthBeforeCommaSplit) {
                if (i + 1 < text.length && text[i + 1].isWhitespace()) {
                    return i
                }
            }
        }
        return -1
    }

    private fun emitSentence(sentence: String) {
        val clean = sentence.trim()
        if (clean.isBlank()) return
        val isFirst = (emittedCount == 0)
        emittedCount++
        onSentenceReady(clean, isFirst)
    }
}
