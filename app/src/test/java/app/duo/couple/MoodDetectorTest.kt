package app.duo.couple

import app.duo.couple.data.Mood
import app.duo.couple.data.MoodDetector
import org.junit.Assert.assertEquals
import org.junit.Test

class MoodDetectorTest {
    @Test fun loveWords() {
        assertEquals(Mood.LOVE, MoodDetector.detect("I miss you ❤️"))
        assertEquals(Mood.LOVE, MoodDetector.detect("Love you!!"))
        assertEquals(Mood.LOVE, MoodDetector.detect("so i MISS YOU"))
    }

    @Test fun sadWords() {
        assertEquals(Mood.SAD, MoodDetector.detect("rough day 😭"))
        assertEquals(Mood.SAD, MoodDetector.detect("I'm so sad"))
    }

    @Test fun excitedWords() {
        assertEquals(Mood.EXCITED, MoodDetector.detect("we got it 🎉"))
        assertEquals(Mood.EXCITED, MoodDetector.detect("Yay"))
        assertEquals(Mood.EXCITED, MoodDetector.detect("it's finally here!!!"))
    }

    @Test fun plainText() {
        assertEquals(Mood.NONE, MoodDetector.detect("what's for dinner?"))
        assertEquals(Mood.NONE, MoodDetector.detect(""))
    }

    @Test fun loveBeatsOtherMoods() {
        assertEquals(Mood.LOVE, MoodDetector.detect("sorry, love you 😭"))
    }

    @Test fun wireNamesRoundTrip() {
        for (m in Mood.entries) assertEquals(m, Mood.parse(m.wire))
        assertEquals(Mood.NONE, Mood.parse("unknown"))
        assertEquals(Mood.NONE, Mood.parse(null))
    }
}
