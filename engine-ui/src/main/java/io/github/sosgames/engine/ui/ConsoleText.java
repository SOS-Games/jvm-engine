package io.github.sosgames.engine.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Console completion and history find, ported from Console
 * (console.cpp @ f4bec41). {@link #complete} mirrors
 * Console::complete (:636-779); {@link Finder} mirrors the
 * findOccurrence state (:469-602) over plain history text. Case
 * folding uses Locale.ROOT where OpenMW lowercases UTF-8.
 */
public final class ConsoleText {
    /** Completion result: rewritten input plus every match (console.cpp:636 @ f4bec41). */
    public record Completion(String output, List<String> matches) {
    }

    private ConsoleText() {
    }

    // console.cpp:636-779 @ f4bec41 (complete). The completion tail
    // is the last word fragment after any explicit-reference arrow
    // and quote handling; matching is a case-insensitive prefix test.
    public static Completion complete(String input, List<String> names) {
        String safeInput = input == null ? "" : input;
        List<String> safeNames = names == null ? List.of() : names;
        String output = safeInput;
        String tmp = safeInput;
        boolean hasFrontQuote = false;

        int explicitPos = tmp.indexOf("->");
        if (explicitPos >= 0) {
            tmp = tmp.substring(explicitPos + 2);
        }

        if (tmp.indexOf('"') >= 0) {
            int numQuotes = 0;
            for (int i = 0; i < tmp.length(); i++) {
                if (tmp.charAt(i) == '"') {
                    numQuotes++;
                }
            }
            if (numQuotes % 2 != 0) {
                tmp = tmp.substring(tmp.lastIndexOf('"') + 1);
                hasFrontQuote = true;
            } else {
                int pos = tmp.lastIndexOf(' ');
                if (pos >= 0 && pos > tmp.lastIndexOf('"')) {
                    tmp = tmp.substring(pos + 1);
                } else {
                    tmp = "";
                }
                hasFrontQuote = false;
            }
        } else {
            int rpos = tmp.lastIndexOf(' ');
            if (rpos >= 0) {
                if (rpos == 0) {
                    tmp = "";
                } else {
                    tmp = tmp.substring(rpos + 1);
                }
            }
        }

        if (tmp.length() <= output.length()) {
            output = output.substring(0, output.length() - tmp.length());
        } else {
            output = "";
        }

        if (tmp.isEmpty()) {
            return new Completion(safeInput, new ArrayList<>(safeNames));
        }

        List<String> matches = new ArrayList<>();
        for (String name : safeNames) {
            if (name == null || name.length() < tmp.length()) {
                continue;
            }
            boolean different = false;
            for (int i = 0; i < tmp.length(); i++) {
                if (lower(tmp.charAt(i)) != lower(name.charAt(i))) {
                    different = true;
                    break;
                }
            }
            if (!different) {
                matches.add(name);
            }
        }

        if (matches.isEmpty()) {
            return new Completion(safeInput, matches);
        }
        if (matches.size() == 1) {
            String match = matches.get(0);
            if (match.indexOf(' ') >= 0) {
                if (!hasFrontQuote) {
                    output += '"';
                }
                return new Completion(output + match + "\" ", matches);
            } else if (hasFrontQuote) {
                return new Completion(output + match + "\" ", matches);
            } else {
                return new Completion(output + match + " ", matches);
            }
        }

        // console.cpp:761-778 @ f4bec41: extend by the common prefix.
        // A match shorter than the scan index counts as a mismatch
        // (C++ would read out of bounds there).
        String first = matches.get(0);
        for (int i = tmp.length(); i < first.length(); i++) {
            char wanted = first.charAt(i);
            for (String match : matches) {
                if (i >= match.length() || lower(match.charAt(i)) != lower(wanted)) {
                    return new Completion(output + first.substring(0, i), matches);
                }
            }
        }
        return new Completion(output + first, matches);
    }

    private static char lower(char c) {
        return Character.toLowerCase(c);
    }

    /**
     * Stateful history search mirroring Console fields
     * (console.cpp:441-448, 469-511 @ f4bec41). Occurrence indexes
     * are -1 when nothing matched, where C++ holds npos.
     */
    public static final class Finder {
        private String currentSearchTerm = "";
        private int currentOccurrenceIndex = -1;
        private int currentOccurrenceLength;
        private boolean caseSensitive = true;
        private boolean regex;

        // console.cpp:441-448 @ f4bec41: the term is folded once when
        // set; a changed term resets the occurrence.
        public void setSearchTerm(String term, boolean caseSensitive, boolean regex) {
            this.caseSensitive = caseSensitive;
            this.regex = regex;
            String folded = (term == null ? "" : term);
            if (!caseSensitive) {
                folded = folded.toLowerCase(Locale.ROOT);
            }
            if (!folded.equals(currentSearchTerm)) {
                currentSearchTerm = folded;
                currentOccurrenceIndex = -1;
            }
        }

        public String searchTerm() {
            return currentSearchTerm;
        }

        public int occurrenceIndex() {
            return currentOccurrenceIndex;
        }

        public int occurrenceLength() {
            return currentOccurrenceLength;
        }

        /** console.cpp:459-462 @ f4bec41. Returns {index, length}; {-1, 0} on a miss. */
        public int[] findNext(String historyText) {
            return findOccurrence(true, historyText);
        }

        /** console.cpp:464-467 @ f4bec41. Returns {index, length}; {-1, 0} on a miss. */
        public int[] findPrevious(String historyText) {
            return findOccurrence(false, historyText);
        }

        // console.cpp:469-522 @ f4bec41 (findOccurrence). An empty
        // term leaves the occurrence untouched.
        private int[] findOccurrence(boolean forward, String historyText) {
            if (currentSearchTerm.isEmpty()) {
                return new int[] {currentOccurrenceIndex, currentOccurrenceLength};
            }
            String text = historyText == null ? "" : historyText;
            if (!caseSensitive) {
                text = text.toLowerCase(Locale.ROOT);
            }
            int firstIndex = 0;
            int lastIndex = text.length();
            if (currentOccurrenceIndex != -1) {
                if (forward) {
                    firstIndex = currentOccurrenceIndex + currentOccurrenceLength;
                } else {
                    lastIndex = currentOccurrenceIndex;
                }
            }
            findInHistoryText(text, forward, firstIndex, lastIndex);
            if (currentOccurrenceIndex == -1) {
                if (forward && firstIndex != 0) {
                    findInHistoryText(text, forward, 0, firstIndex);
                } else if (!forward && lastIndex != text.length()) {
                    findInHistoryText(text, forward, lastIndex, text.length());
                }
            }
            return new int[] {currentOccurrenceIndex, currentOccurrenceLength};
        }

        // console.cpp:524-542 @ f4bec41 (findInHistoryText).
        private void findInHistoryText(String historyText, boolean forward, int firstIndex, int lastIndex) {
            if (lastIndex <= firstIndex) {
                currentOccurrenceIndex = -1;
                currentOccurrenceLength = 0;
                return;
            }
            if (regex) {
                findWithRegex(historyText, forward, firstIndex, lastIndex);
            } else {
                findWithStringSearch(historyText, forward, firstIndex, lastIndex);
            }
        }

        // console.cpp:544-575 @ f4bec41 (findWithRegex). Reverse takes
        // the last match in range. An invalid pattern counts as a
        // miss (C++ throws std::regex_error there).
        private void findWithRegex(String historyText, boolean forward, int firstIndex, int lastIndex) {
            Pattern pattern;
            try {
                pattern = Pattern.compile(currentSearchTerm);
            } catch (PatternSyntaxException invalid) {
                currentOccurrenceIndex = -1;
                currentOccurrenceLength = 0;
                return;
            }
            Matcher matcher = pattern.matcher(historyText.substring(firstIndex, lastIndex));
            int foundStart = -1;
            int foundLength = 0;
            while (matcher.find()) {
                foundStart = matcher.start();
                foundLength = matcher.end() - matcher.start();
                if (forward) {
                    break;
                }
            }
            if (foundStart >= 0) {
                currentOccurrenceIndex = foundStart + firstIndex;
                currentOccurrenceLength = foundLength;
            } else {
                currentOccurrenceIndex = -1;
                currentOccurrenceLength = 0;
            }
        }

        // console.cpp:577-602 @ f4bec41 (findWithStringSearch).
        private void findWithStringSearch(String historyText, boolean forward, int firstIndex, int lastIndex) {
            String view = historyText.substring(firstIndex, lastIndex);
            int index = forward ? view.indexOf(currentSearchTerm) : view.lastIndexOf(currentSearchTerm);
            if (index >= 0) {
                currentOccurrenceIndex = index + firstIndex;
                currentOccurrenceLength = currentSearchTerm.length();
            } else {
                currentOccurrenceIndex = -1;
                currentOccurrenceLength = 0;
            }
        }
    }
}

