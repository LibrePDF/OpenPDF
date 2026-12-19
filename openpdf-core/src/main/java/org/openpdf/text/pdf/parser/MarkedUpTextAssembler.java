/**
 * Copyright 2014 by Tizra Inc. The contents of this file are subject to the Mozilla Public License Version 1.1 (the
 * "License"); you may not use this file except in compliance with the License. You may obtain a copy of the License at
 * http://www.mozilla.org/MPL/
 * <p>
 * Software distributed under the License is distributed on an "AS IS" basis, WITHOUT WARRANTY OF ANY KIND, either
 * express or implied. See the License for the specific language governing rights and limitations under the License.
 * <p>
 * The Original Code is 'iText, a free JAVA-PDF library'.
 * <p>
 * The Initial Developer of the Original Code is Bruno Lowagie. Portions created by the Initial Developer are Copyright
 * (C) 1999-2008 by Bruno Lowagie. All Rights Reserved. Co-Developer of the code is Paulo Soares. Portions created by
 * the Co-Developer are Copyright (C) 2000-2008 by Paulo Soares. All Rights Reserved.
 * <p>
 * Contributor(s): all the names of the contributors are added in the source code where applicable.
 * <p>
 * Alternatively, the contents of this file may be used under the terms of the LGPL license (the "GNU LIBRARY GENERAL
 * PUBLIC LICENSE"), in which case the provisions of LGPL are applicable instead of those above.  If you wish to allow
 * use of your version of this file only under the terms of the LGPL License and not to allow others to use your version
 * of this file under the MPL, indicate your decision by deleting the provisions above and replace them with the notice
 * and other provisions required by the LGPL. If you do not delete the provisions above, a recipient may use your
 * version of this file under either the MPL or the GNU LIBRARY GENERAL PUBLIC LICENSE.
 * <p>
 * This library is free software; you can redistribute it and/or modify it under the terms of the MPL as stated above or
 * under the terms of the GNU Library General Public License as published by the Free Software Foundation; either
 * version 2 of the License, or any later version.
 * <p>
 * This library is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied
 * warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Library general Public License for more
 * details.
 */
package org.openpdf.text.pdf.parser;

import org.openpdf.text.pdf.PdfReader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * We'll get called on a variety of marked section content (perhaps including the results of nested sections), and will
 * assemble it into an order as we can.
 *
 * @author dgd
 */
public class MarkedUpTextAssembler implements TextAssembler {

    /**
     * our result may be partially processed already, in which case we'll just add things to it, once ready.
     */
    List<FinalText> result = new ArrayList<>();
    private PdfReader reader;
    private ParsedTextImpl inProgress = null;
    // first and last word rendered in this context, also across nested contexts
    private ParsedTextImpl firstWord = null;
    private ParsedTextImpl lastWord = null;
    private int page;
    private int wordIdCounter = 1;
    private boolean usePdfMarkupElements = false;
    /**
     * as we get new content (final or not), we accumulate it until we reach the end of a parsing unit
     * <p>
     * Each parsing unit may have a tag name that should wrap its content
     */
    private List<TextAssemblyBuffer> partialWords = new ArrayList<>();

    MarkedUpTextAssembler(PdfReader reader) {
        this.reader = reader;
    }

    MarkedUpTextAssembler(PdfReader reader, boolean usePdfMarkupElements) {
        this.reader = reader;
        this.usePdfMarkupElements = usePdfMarkupElements;
    }

    /**
     * Remember an unassembled chunk until we hit the end of this element, or we hit an assembled chunk, and need to
     * pull things together.
     *
     * @param unassembled chunk of text rendering instruction to contribute to final text
     */
    @Override
    public void process(ParsedText unassembled, String contextName) {
        partialWords.addAll(unassembled.getAsPartialWords());
    }

    /**
     * Slot fully-assembled chunk into our result at the current location. If there are unassembled chunks waiting,
     * assemble them first.
     *
     * @param completed This is a chunk from a nested element
     */
    @Override
    public void process(FinalText completed, String contextName) {
        clearAccumulator();
        ParsedTextImpl first = completed.getFirstWord();
        if (first != null) {
            if (lastWord != null && startsNewLineBetweenContexts(lastWord, first)) {
                addHardReturn();
            }
            if (firstWord == null) {
                firstWord = first;
            }
            lastWord = completed.getLastWord();
        }
        result.add(completed);

    }

    /**
     * {@inheritDoc}
     *
     * @see org.openpdf.text.pdf.parser.TextAssembler#process(Word, String)
     */
    @Override
    public void process(Word completed, String contextName) {
        partialWords.add(completed);
    }

    /**
     *
     */
    private void clearAccumulator() {
        for (TextAssemblyBuffer partialWord : fragmentsInReadingOrder(partialWords)) {
            // Visit each partialWord, calling renderText
            partialWord.assemble(this);
        }
        partialWords.clear();
        if (inProgress != null) {
            result.add(inProgress.getFinalText(reader, page, this, usePdfMarkupElements));
            inProgress = null;
        }
    }

    /**
     * Content streams may draw the words of a line in an order that differs from the order a reader sees
     * (for example, each styled run of a line drawn in its own BT/ET block, positioned absolutely). Within
     * one marked-content context, group the fragments into lines and reorder a line only when its stream
     * order contradicts every natural reading order: monotone sequences (left-to-right or right-to-left)
     * are kept as drawn, a jumbled sequence of a horizontal line is sorted by ascending x.
     *
     * @param partialWords fragments of one marked-content context, in content-stream order
     * @return the same fragments, with jumbled horizontal lines reordered by x position
     */
    private static List<TextAssemblyBuffer> fragmentsInReadingOrder(List<TextAssemblyBuffer> partialWords) {
        List<ParsedTextImpl> fragments = new ArrayList<>(partialWords.size());
        for (TextAssemblyBuffer buffer : partialWords) {
            if (!(buffer instanceof ParsedTextImpl)) {
                // unexpected fragment type: keep content-stream order
                return partialWords;
            }
            fragments.add((ParsedTextImpl) buffer);
        }
        List<TextAssemblyBuffer> ordered = new ArrayList<>(partialWords.size());
        int start = 0;
        while (start < fragments.size()) {
            int end = start + 1;
            while (end < fragments.size() && !startsNewLine(fragments.get(end - 1), fragments.get(end))) {
                end++;
            }
            ordered.addAll(lineInReadingOrder(fragments.subList(start, end)));
            start = end;
        }
        return ordered;
    }

    /**
     * Reorder one line of fragments when the content stream drew it out of visual order. Lines whose x
     * positions already form a monotone sequence (in stream order) are returned unchanged, whether they
     * run left-to-right or right-to-left. A small backward step is not a contradiction: combining marks
     * and kerned runs are drawn over, or just behind, the glyph they belong to, so a step is tolerated
     * when it stays within the width of the fragment it follows (or half a space width).
     *
     * @param line fragments on one baseline, in content-stream order
     * @return the fragments in x order if the line was jumbled, otherwise in stream order
     */
    private static List<? extends TextAssemblyBuffer> lineInReadingOrder(List<ParsedTextImpl> line) {
        if (!isHorizontalText(line)) {
            return line;
        }
        boolean ascending = true;
        boolean descending = true;
        float previousX = line.get(0).getStartPoint().get(0);
        float previousWidth = 0f;
        float previousSsw = 0f;
        for (int i = 1; i < line.size(); i++) {
            ParsedTextImpl fragment = line.get(i);
            float currentX = fragment.getStartPoint().get(0);
            float jitter = Math.max(previousWidth,
                    0.5f * Math.max(previousSsw, fragment.getSingleSpaceWidth()));
            if (currentX < previousX - jitter) {
                ascending = false;
            }
            if (currentX > previousX + jitter) {
                descending = false;
            }
            previousX = currentX;
            previousWidth = fragment.getEndPoint().get(0) - currentX;
            previousSsw = fragment.getSingleSpaceWidth();
        }
        if (ascending || descending) {
            return line;
        }
        List<ParsedTextImpl> sorted = new ArrayList<>(line);
        // a trailing space belongs to the word it follows: rank it with that word, so that the next run
        // starting inside the space advance is not ranked before the space
        sorted.sort(Comparator.comparingDouble(
                word -> word.getStartPoint().get(0) - (isWhitespaceOnly(word) ? word.getSingleSpaceWidth() : 0f)));
        return sorted;
    }

    /**
     * Whether the fragment carries no visible characters, only spaces.
     *
     * @param fragment a word fragment
     * @return true if its text is only whitespace
     */
    private static boolean isWhitespaceOnly(ParsedTextImpl fragment) {
        String text = fragment.getText();
        return text != null && !text.isEmpty() && text.trim().isEmpty();
    }

    /**
     * Whether every fragment of the line advances horizontally (baseline parallel to the x axis), so that
     * x position is a safe ordering key. Rotated or vertical text keeps its content-stream order.
     *
     * @param line fragments on one baseline
     * @return true if the text direction is horizontal
     */
    private static boolean isHorizontalText(List<ParsedTextImpl> line) {
        for (ParsedTextImpl fragment : line) {
            Vector direction = fragment.getBaseline().subtract(fragment.getStartPoint());
            if (Math.abs(direction.get(1)) > Math.abs(direction.get(0)) * 0.01f) {
                return false;
            }
        }
        return true;
    }

    private FinalText concatenateResult(String containingElementName) {
        // null element means that this is a formatting artifact, not content.
        if (containingElementName == null) {
            // at some point, we may want to extract alternate text for some
            // artifacts.
            return null;
        }
        StringBuilder res = new StringBuilder();
        if (usePdfMarkupElements && !containingElementName.isEmpty()) {
            res.append('<').append(containingElementName).append('>');
        }
        for (FinalText item : result) {
            res.append(item.getText());
        }
        // important, as the stuff buffered in the result is now used up!
        result.clear();
        if (usePdfMarkupElements && !containingElementName.isEmpty()) {
            res.append("</");
            int spacePos = containingElementName.indexOf(' ');
            if (spacePos >= 0) {
                containingElementName = containingElementName.substring(0, spacePos);
            }
            res.append(containingElementName).append('>');
        }
        return new FinalText(res.toString());
    }

    /**
     * {@inheritDoc}
     *
     * @see org.openpdf.text.pdf.parser.TextAssembler#endParsingContext(String)
     */
    @Override
    public FinalText endParsingContext(String containingElementName) {
        clearAccumulator();
        FinalText text = concatenateResult(containingElementName);
        return text == null ? null : new FinalText(text.getText(), firstWord, lastWord);
    }

    /**
     * @see org.openpdf.text.pdf.parser.TextAssembler#reset()
     */
    @Override
    public void reset() {
        result.clear();
        partialWords.clear();
        inProgress = null;
        firstWord = null;
        lastWord = null;
    }

    @Override
    public void renderText(FinalText finalText) {
        result.add(finalText);
    }

    /**
     * Captures text using a simplified algorithm for inserting hard returns and spaces
     *
     * @see org.openpdf.text.pdf.parser.GraphicsState
     * @see org.openpdf.text.pdf.parser.Matrix
     */
    @Override
    public void renderText(ParsedTextImpl partialWord) {
        boolean firstRender = inProgress == null;
        if (firstRender) {
            // text before this word may have come from a nested element
            if (lastWord != null && startsNewLineBetweenContexts(lastWord, partialWord)) {
                addHardReturn();
            }
            if (firstWord == null) {
                firstWord = partialWord;
            }
            inProgress = partialWord;
            lastWord = partialWord;
            return;
        }
        lastWord = partialWord;
        Vector start = partialWord.getStartPoint();
        Vector lastStart = inProgress.getStartPoint();
        Vector lastEnd = inProgress.getEndPoint();

        boolean hardReturn = startsNewLine(inProgress, partialWord);
        /*
         * Note: Technically, we should check both the start and end positions,
         * in case the angle of the text changed without any displacement but
         * this sort of thing probably doesn't happen much in reality, so we'll
         * leave it alone for now
         */
        float spacing = lastEnd.subtract(start).length();
        if (hardReturn || partialWord.breakBefore()) {
            result.add(inProgress.getFinalText(reader, page, this, usePdfMarkupElements));
            if (hardReturn) {
                addHardReturn();
            }
            inProgress = partialWord;
            // System.out.println("<< Hard Return >>");
        } else if (spacing < partialWord.getSingleSpaceWidth() / 2.3) {
            inProgress = new Word(inProgress.getText() + partialWord.getText().trim(),
                    partialWord.getAscent(),
                    partialWord.getDescent(),
                    lastStart,
                    partialWord.getEndPoint(),
                    inProgress.getBaseline(),
                    partialWord.getSingleSpaceWidth(),
                    inProgress.shouldNotSplit(),
                    inProgress.breakBefore());
        } else if (inProgress.shouldNotSplit() && spacing <= partialWord.getSingleSpaceWidth() * 1.001f) {
            // a complete word may still absorb the next fragment of the same run, but the word boundary
            // recorded by the gap must not be lost: keep one space if neither side already has one.
            inProgress = new Word(joinWithWordBoundary(inProgress.getText(), partialWord.getText()),
                    partialWord.getAscent(),
                    partialWord.getDescent(),
                    lastStart,
                    partialWord.getEndPoint(),
                    inProgress.getBaseline(),
                    partialWord.getSingleSpaceWidth(),
                    inProgress.shouldNotSplit(),
                    inProgress.breakBefore());
        } else {
            result.add(inProgress.getFinalText(reader, page, this, usePdfMarkupElements));
            inProgress = partialWord;
        }
    }

    /**
     * Concatenates a fragment that follows within one space width of a complete word. If neither the kept
     * text nor the new fragment carries the space recorded by the gap between them, insert one, so that
     * "one" and "three" drawn as separate runs do not become "onethree".
     *
     * @param left  text kept so far
     * @param right text of the following fragment, possibly starting with the space that preceded it
     * @return the joined text, with a single word boundary
     */
    private static String joinWithWordBoundary(String left, String right) {
        String trimmedRight = right.trim();
        if (trimmedRight.isEmpty()) {
            return left;
        }
        boolean boundaryPresent = !left.isEmpty() && (Character.isWhitespace(left.charAt(left.length() - 1))
                || Character.isWhitespace(right.charAt(0)));
        return boundaryPresent ? left + trimmedRight : left + ' ' + trimmedRight;
    }

    /**
     * Whether next starts off the line of previous.
     */
    private static boolean startsNewLine(ParsedTextImpl previous, ParsedTextImpl next) {
        Vector start = next.getStartPoint();
        Vector lastStart = previous.getStartPoint();
        // see
        // http://mathworld.wolfram.com/Point-LineDistance2-Dimensional.html
        float dist = previous.getBaseline()
                .subtract(lastStart)
                .cross(lastStart.subtract(start))
                .lengthSquared() / previous.getBaseline().subtract(lastStart).lengthSquared();

        float sameLineThreshold = next.getAscent() * 0.5f;
        // let's try using 25% of current leading for vertical slop.
        return dist > sameLineThreshold || Float.isNaN(dist);
    }

    /**
     * Same check across marked-content sequences, comparing the squared distance with a squared threshold, so that a
     * superscript or footnote reference in its own sequence stays on the line.
     */
    private static boolean startsNewLineBetweenContexts(ParsedTextImpl previous, ParsedTextImpl next) {
        Vector start = next.getStartPoint();
        Vector lastStart = previous.getStartPoint();
        float distSquared = previous.getBaseline()
                .subtract(lastStart)
                .cross(lastStart.subtract(start))
                .lengthSquared() / previous.getBaseline().subtract(lastStart).lengthSquared();
        float threshold = 0.5f * Math.max(previous.getAscent(), next.getAscent());
        return distSquared > threshold * threshold || Float.isNaN(distSquared);
    }

    private void addHardReturn() {
        result.add(new FinalText("\n"));
        if (usePdfMarkupElements) {
            result.add(new FinalText("<br class='t-pdf' />"));
        }
    }

    /**
     * Getter.
     *
     * @return reader
     */
    protected PdfReader getReader() {
        return reader;
    }

    /**
     * {@inheritDoc}
     *
     * @see org.openpdf.text.pdf.parser.TextAssembler#setPage(int)
     */
    @Override
    public void setPage(int page) {
        this.page = page;
    }

    /**
     * {@inheritDoc}
     *
     * @see org.openpdf.text.pdf.parser.TextAssembler#getWordId()
     */
    @Override
    public String getWordId() {
        return "word" + wordIdCounter++;
    }

}
