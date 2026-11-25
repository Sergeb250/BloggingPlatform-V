package com.blogPlatform.III.blog.service;

import com.blogPlatform.III.blog.exception.ContentRejectedException;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Locale;
import java.util.Set;

// Phase IV scanned the whole text once per banned word (text.contains(word)): O(text length x banned words), and it
// also matched inside other words ("scampi" was refused for "scam"). Phase V matches whole words only and picks the
// algorithm by the size of the list, from measurements (AlgorithmBenchmarkTest, 10 KB text):
// - a short list: one indexOf scan per word, plus a word-boundary check. The JIT turns indexOf into vectorized code,
//   so for a few words this is the fastest way.
// - a long list (SCAN_LIMIT words or more): walk the text once and look each word up in a HashSet, O(text length)
//   whatever the number of words. Measured break-even: about 100 words; at 1,000 words the walk is about 5x faster.
@Component
public class ContentModerator {

    static final int SCAN_LIMIT = 100;

    private static final WordList BANNED_WORDS = WordList.of(Set.of("spam", "scam", "casino"));

    public void check(String title, String content) throws ContentRejectedException {
        String word = findBannedWord(title + " " + content, BANNED_WORDS);
        if (word != null) {
            throw new ContentRejectedException("Post rejected: it contains the banned word '" + word + "'");
        }
    }

    public void checkComment(String content) throws ContentRejectedException {
        String word = findBannedWord(content, BANNED_WORDS);
        if (word != null) {
            throw new ContentRejectedException("Comment rejected: it contains the banned word '" + word + "'");
        }
    }

    // banned words in a HashSet, with the shortest and longest length to skip words that can't match
    public record WordList(Set<String> words, int shortest, int longest) {
        public static WordList of(Collection<String> words) {
            int shortest = words.stream().mapToInt(String::length).min().orElse(0);
            int longest = words.stream().mapToInt(String::length).max().orElse(0);
            return new WordList(Set.copyOf(words), shortest, longest);
        }
    }

    // the banned word found, or null; whole words only, and a plural ("casinos") counts as the word
    public static String findBannedWord(String text, WordList banned) {
        String lower = text.toLowerCase(Locale.ROOT);
        return banned.words().size() < SCAN_LIMIT ? scanWholeWords(lower, banned) : walkWords(lower, banned);
    }

    // short list: indexOf per banned word, accepted only between word boundaries (or followed by a plural "s")
    static String scanWholeWords(String lower, WordList banned) {
        int length = lower.length();
        for (String word : banned.words()) {
            int from = lower.indexOf(word);
            while (from >= 0) {
                int end = from + word.length();
                boolean startsAWord = from == 0 || !Character.isLetterOrDigit(lower.charAt(from - 1));
                if (startsAWord && (isBoundary(lower, end)
                        || (end < length && lower.charAt(end) == 's' && isBoundary(lower, end + 1)))) {
                    return word;
                }
                from = lower.indexOf(word, from + 1);
            }
        }
        return null;
    }

    private static boolean isBoundary(String text, int index) {
        return index >= text.length() || !Character.isLetterOrDigit(text.charAt(index));
    }

    // long list: one pass over the text, one HashSet lookup per word of a possible length
    static String walkWords(String lower, WordList banned) {
        int length = lower.length();
        int i = 0;
        while (i < length) {
            while (i < length && !Character.isLetterOrDigit(lower.charAt(i))) {
                i++;
            }
            int start = i;
            while (i < length && Character.isLetterOrDigit(lower.charAt(i))) {
                i++;
            }
            int wordLength = i - start;
            if (wordLength >= banned.shortest() && wordLength <= banned.longest() + 1) {
                String word = lower.substring(start, i);
                if (banned.words().contains(word)) {
                    return word;
                }
                if (wordLength > 1 && word.charAt(wordLength - 1) == 's') {
                    String singular = word.substring(0, wordLength - 1);
                    if (banned.words().contains(singular)) {
                        return singular;
                    }
                }
            }
        }
        return null;
    }

    // the HashSet walk whatever the list size, for the benchmark's scan-versus-walk curve
    public static String findBannedWordByWalking(String text, WordList banned) {
        return walkWords(text.toLowerCase(Locale.ROOT), banned);
    }

    // the Phase IV algorithm, kept for the before/after benchmark
    public static String findBannedWordByScanning(String text, Iterable<String> banned) {
        String lower = text.toLowerCase(Locale.ROOT);
        for (String word : banned) {
            if (lower.contains(word)) {
                return word;
            }
        }
        return null;
    }
}
