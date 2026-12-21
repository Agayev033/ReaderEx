package com.example

import com.example.data.audio.TtsManager
import com.example.data.db.VocabEntity
import com.example.data.repository.VocabDeckSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpenReaderVocabAndTtsTest {

  @Test
  fun vocabSerializer_tsvRoundTrip_sanitizesTabsAndDeduplicates() {
    val cards = listOf(
      VocabEntity(
        id = "v1",
        word = "serendipity",
        translation = "xoş təsadüf\nşans",
        context = "Pure\tfortune",
        sourceLang = "en",
        targetLang = "az",
      ),
      VocabEntity(
        id = "v2",
        word = "Serendipity",
        translation = "duplicate entry",
        sourceLang = "en",
        targetLang = "az",
      ),
    )

    val tsv = VocabDeckSerializer.exportAsTsv(cards)
    assertTrue(tsv.startsWith("word\ttranslation\tcontext\tsource_lang\ttarget_lang"))
    assertFalse(tsv.lines()[1].contains("\n"))

    val imported = VocabDeckSerializer.importFromRaw(tsv).getOrThrow()
    assertEquals(1, imported.size)
    assertEquals("serendipity", imported[0].word)
    assertEquals("xoş təsadüf şans", imported[0].translation)
    assertEquals("Pure fortune", imported[0].context)
    assertEquals("az", imported[0].targetLang)
  }

  @Test
  fun vocabSerializer_jsonRoundTrip_preservesSm2StatsAndRejectsBadFormat() {
    val cards = listOf(
      VocabEntity(
        id = "v1",
        word = "ephemeral",
        translation = "müvəqqəti",
        context = "Life is ephemeral.",
        sourceLang = "en",
        targetLang = "az",
        intervalDays = 14,
        easeFactor = 2.7f,
        repetitions = 4,
      ),
    )

    val json = VocabDeckSerializer.exportAsJson(cards)
    val imported = VocabDeckSerializer.importFromRaw(json).getOrThrow()
    assertEquals(1, imported.size)
    assertEquals("ephemeral", imported[0].word)
    assertEquals(14, imported[0].intervalDays)
    assertEquals(2.7f, imported[0].easeFactor, 0.01f)
    assertEquals(4, imported[0].repetitions)

    val bad = VocabDeckSerializer.importFromRaw("""{"format":"unknown_v99","cards":[]}""")
    assertTrue(bad.isFailure)
  }

  @Test
  fun ttsSplitSentences_breaksOnPunctuationAndNewlines() {
    val input = "Hello world! How are you?\nThis is the third sentence. A"
    val parts = TtsManager.splitSentences(input)
    assertEquals(3, parts.size)
    assertEquals("Hello world!", parts[0])
    assertEquals("How are you?", parts[1])
    assertEquals("This is the third sentence.", parts[2])
  }
}
