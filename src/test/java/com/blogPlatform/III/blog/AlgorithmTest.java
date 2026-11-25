package com.blogPlatform.III.blog;

import com.blogPlatform.III.blog.activity.TopK;
import com.blogPlatform.III.blog.exception.ContentRejectedException;
import com.blogPlatform.III.blog.service.ContentModerator;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

// Phase V, story 4.1: the new algorithms give the same answers as the simple ones (speed: AlgorithmBenchmarkTest)
class AlgorithmTest {

    final ContentModerator moderator = new ContentModerator();

    @Test
    void topK_equalsTheFirstKOfAFullSort_forRandomData() {
        Random random = new Random(42);
        for (int round = 0; round < 50; round++) {
            List<Integer> values = new ArrayList<>();
            int n = random.nextInt(2_000);
            for (int i = 0; i < n; i++) {
                values.add(random.nextInt(500));
            }
            int k = 1 + random.nextInt(20);

            assertEquals(TopK.largestBySorting(values, k, Comparator.naturalOrder()),
                    TopK.largest(values, k, Comparator.naturalOrder()));
        }
    }

    @Test
    void topK_handlesFewerItemsThanK_andZero() {
        assertEquals(List.of(3, 2, 1), TopK.largest(List.of(1, 3, 2), 10, Comparator.naturalOrder()));
        assertEquals(List.of(), TopK.largest(List.of(1, 2), 0, Comparator.naturalOrder()));
    }

    @Test
    void moderator_findsBannedWords_asWholeWords_inAnyCase_andPlural() {
        assertRejected("Post rejected: it contains the banned word 'casino'", "Free money", "Best CASINO in town");
        assertRejected("Post rejected: it contains the banned word 'spam'", "Spam!", "text");
        assertRejected("Post rejected: it contains the banned word 'scam'", "Tips", "two scams, explained");
    }

    @Test
    void moderator_noLongerRejectsWordsThatOnlyContainABannedWord() throws Exception {
        moderator.check("Scampi recipe", "Garlic scampi for two");   // Phase IV refused it: "scampi" contains "scam"
        moderator.checkComment("Great recipe, no spammers here");
    }

    @Test
    void moderator_checksComments_withTheirOwnMessage() {
        ContentRejectedException e = assertThrows(ContentRejectedException.class,
                () -> moderator.checkComment("Visit my casino"));
        assertEquals("Comment rejected: it contains the banned word 'casino'", e.getMessage());
    }

    private void assertRejected(String message, String title, String content) {
        ContentRejectedException e = assertThrows(ContentRejectedException.class,
                () -> moderator.check(title, content));
        assertEquals(message, e.getMessage());
    }
}
