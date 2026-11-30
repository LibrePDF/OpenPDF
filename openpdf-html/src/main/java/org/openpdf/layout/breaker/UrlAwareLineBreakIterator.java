package org.openpdf.layout.breaker;

import org.jspecify.annotations.Nullable;

import java.text.BreakIterator;
import java.text.CharacterIterator;

/**
 * BreakIterator implementation that improves line breaking for URLs. Break points are supported
 * before path fragments.
 */
public class UrlAwareLineBreakIterator extends BreakIterator {

    private static final String BREAKING_CHARS = ".,:;!?- \n\r\t/";

    private final BreakIterator delegate = BreakIterator.getLineInstance();
    @Nullable
    private String text;
    @Nullable
    private Range currentRange;

    public UrlAwareLineBreakIterator(String text) {
        setText(text);
    }

    @Override
    public int preceding(int offset) {
        throw new UnsupportedOperationException("Not yet implemented");
    }

    @Override
    public int last() {
        throw new UnsupportedOperationException("Not yet implemented");
    }

    @Override
    public int previous() {
        throw new UnsupportedOperationException("Not yet implemented");
    }

    @Override
    public int next() {
        checkNotAheadOfDelegate();

        Range searchRange = currentRange; // the range in which we search for slashes

        if (isDelegateInSync()) {
            boolean reachedEnd = advanceDelegate();
            if (reachedEnd) {
                return BreakIterator.DONE;
            }

            if ("://".equals(substring(new Range(currentRange.stop(), -1, 2)))) {
                searchRange = searchRange.withStart(currentRange.stop() + 2);
                advanceDelegate(); // no reached-end check needed here, because there are at least two slashes ahead
            }
        }
        searchRange = searchRange.withStop(currentRange.stop());

        searchRange = trimSearchRange(searchRange);
        int nextSlash = findSlashInRange(searchRange);
        currentRange = currentRange.withStart(nextSlash > -1 ? nextSlash : delegate.current());

        return currentRange.start();
    }

    private Range trimSearchRange(Range searchRange) {
        // Exclude leading breaking characters (should really only be a slash).
        while (searchRange.start() < currentRange.stop() && BREAKING_CHARS.indexOf(text.charAt(searchRange.start())) > -1) {
            searchRange = searchRange.incrementStart();
        }

        // Exclude trailing breaking characters.
        while (searchRange.stop() > searchRange.start() && BREAKING_CHARS.indexOf(text.charAt(searchRange.stop() - 1)) > -1) {
            searchRange = searchRange.decrementStop();
        }

        return searchRange;
    }

    private int findSlashInRange(Range searchRange) {
        int nextSlash = text.indexOf('/', searchRange.start());
        return nextSlash < searchRange.stop() ? nextSlash : -1;
    }

    private String substring(Range range) {
        return text.substring(Math.max(0, range.start()), Math.min(text.length(), range.stop()));
    }

    private void checkNotAheadOfDelegate() {
        // This is a sanity check. We should never be in this state.
        if (currentRange.start() > delegate.current()) {
            throw new IllegalStateException("Iterator ahead of delegate.");
        }
    }

    private boolean isDelegateInSync() {
        return currentRange.start() == delegate.current();
    }

    private boolean advanceDelegate() {
        int next = delegate.next();
        currentRange = currentRange.withStop(next);
        return next == BreakIterator.DONE;
    }

    @Override
    public int next(int n) {
        throw new UnsupportedOperationException("Not yet implemented");
    }

    @Override
    public boolean isBoundary(int offset) {
        throw new UnsupportedOperationException("Not yet implemented");
    }

    @Override
    public int following(int offset) {
        throw new UnsupportedOperationException("Not yet implemented");
    }

    @Override
    public int first() {
        throw new UnsupportedOperationException("Not yet implemented");
    }

    @Override
    public void setText(CharacterIterator newText) {
        throw new UnsupportedOperationException("Not yet implemented");
    }

    @Override
    public int current() {
        throw new UnsupportedOperationException("Not yet implemented");
    }

    @Override
    public CharacterIterator getText() {
        return delegate.getText();
    }

    @Override
    public final void setText(String newText) {
        delegate.setText(newText);
        text = newText;
        currentRange = new Range(delegate.current(), delegate.current());
    }

    private record Range(int start, int stop) {

        Range {
            stop = Math.max(start, stop);
        }

        public Range(int referencePoint, int startOffset, int stopOffset) {
            this(referencePoint + startOffset, referencePoint + stopOffset);
        }

        public Range withStart(int start) {
            return new Range(start, stop);
        }

        public Range withStop(int stop) {
            return new Range(start, stop);
        }

        public Range incrementStart() {
            int newStart = start + 1;
            return new Range(newStart, Math.max(newStart, stop));
        }

        public Range decrementStop() {
            int newStop = stop - 1;
            return new Range(Math.min(start, newStop), newStop);
        }

        @Override
        public String toString() {
            return "[" + start + ", " + stop + ")";
        }
    }
}
