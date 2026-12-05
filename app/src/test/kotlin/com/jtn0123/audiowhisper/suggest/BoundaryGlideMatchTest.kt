package com.jtn0123.audiowhisper.suggest

import com.jtn0123.audiowhisper.golden.GoldenTape
import java.io.File
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BoundaryGlideMatchTest {
    @Test fun closedDictionaryIsNotQueriedForEarlyReturnCohorts() {
        val file = File("src/main/assets/dicts/main_en-US.dict")
        val engine = checkNotNull(LatinDictionaryEngine.open(file.path, 0, file.length(), "en_US"))
        engine.close()
        val history = LearnedWords(null)
        val native = GlideRanker(history, engine)
        val guesses = listOf(GlideGuess("hello", 1f), GlideGuess("world", 2f))
        val previous = PreviousWords(listOf("hello"), false)
        GoldenTape.check("boundary-glide-closed") { tape ->
            for ((words, context) in listOf(emptyList<GlideGuess>() to previous,
                guesses.take(1) to previous, guesses to PreviousWords.NONE)) {
                tape.answer("rank", native.rank(words, context))
            }
            val actual = assertFailsWith<IllegalArgumentException> { native.rank(guesses, previous) }
            tape.answer("threw", actual.message)
        }
    }

    @Test fun nativeContextAndRankMatchFrozenPerGuessQueries() {
        GoldenTape.check("boundary-glide-ranks") { tape ->
            for (file in TestDictionaries.both) nativeContextAndRankMatch(file, tape)
        }
    }

    @Test fun anNgramTakesAQuarterAndAHundredthPerStepOffItsGuess() {
        // glide_ranker.rs: an n-gram takes 0.25 off its guess's cost, plus 0.01 for each step it
        // rises above the word alone, up to 0.6. A guess costing 1 with a rise of r lands at
        // 0.75 - 0.01r, so a rival with no context at 0.75 - 0.0105r comes ahead of it.
        val file = TestDictionaries.shipped
        checkNotNull(LatinDictionaryEngine.open(file.path, 0, file.length(), LOCALE)).use { engine ->
            val pairs = CANDIDATES.flatMap { before -> CANDIDATES.map { PreviousWords(listOf(before), false) to it } }
            val (previous, word) = pairs.first { (previous, word) -> rise(engine, previous, word) in 1..34 }
            val rival = CANDIDATES.first { engine.ngramProbability(previous, it) == NOT_A_PROBABILITY }
            val rise = rise(engine, previous, word)
            val guesses = listOf(GlideGuess(word, 1f), GlideGuess(rival, 0.75f - 0.0105f * rise))
            assertEquals(listOf(rival, word), GlideRanker(LearnedWords(null), engine).rank(guesses, previous))
        }
    }

    /** How far [word]'s n-gram after [previous] rises above its probability alone, or -1 for none. */
    private fun rise(engine: LatinDictionaryEngine, previous: PreviousWords, word: String): Int {
        val ngram = engine.ngramProbability(previous, word)
        return if (ngram == NOT_A_PROBABILITY) -1 else ngram - engine.probability(word).coerceAtLeast(0)
    }

    private fun nativeContextAndRankMatch(file: File, tape: GoldenTape) {
        checkNotNull(LatinDictionaryEngine.open(file.path, 0, file.length(), "en_US")).use { engine ->
            val random = Random(20261114L)
            val history = LearnedWords(null)
            val words = listOf("the", "The", "hello", "world", "you", "too", "to", "off", "", "\ud800")
            repeat(500) { history.add(words[random.nextInt(words.size)], words[random.nextInt(words.size)]) }
            repeat(10_000) {
                val previous = PreviousWords(List(random.nextInt(4)) { words[random.nextInt(words.size)] }, random.nextBoolean())
                val guesses = List(random.nextInt(48)) { GlideGuess(words[random.nextInt(words.size)],
                    when (random.nextInt(8)) {
                        0 -> Float.NaN
                        1 -> Float.POSITIVE_INFINITY
                        2 -> Float.NEGATIVE_INFINITY
                        3 -> -0f
                        else -> random.nextInt(10) / 4f
                    }) }
                val lookup = engine.takeIf { random.nextBoolean() }
                tape.answer("rank", GlideRanker(history, lookup).rank(guesses, previous))
            }
        }
    }

    private companion object {
        const val LOCALE = "en_US"
        val CANDIDATES = listOf("the", "of", "to", "and", "in", "is", "it", "you", "that", "was", "for", "on",
            "are", "with", "as", "he", "be", "at", "this", "have", "from", "or", "one", "had", "by", "not", "but",
            "what", "all", "were", "we", "when", "your", "can", "said", "there", "use", "an", "each", "which")
    }
}
