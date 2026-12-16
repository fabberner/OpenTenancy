package org.opentenancy.templates;

import java.util.List;

/**
 * The letter layout of an organization (requirement 055, decision 154): the form fields, and own HTML or CSS of the
 * advanced view (null: generated from the fields). Pure data.
 */
public record LetterLayout(
        Long logoImageId,
        LogoPosition logoPosition,
        String senderLine,
        List<List<String>> footerColumns,
        String accentColor,
        boolean foldMarks,
        boolean pageNumbers,
        String letterheadHtml,
        String followHeaderHtml,
        String footerHtml,
        String css) {

    public enum LogoPosition {
        LEFT,
        RIGHT
    }

    /** Most footer columns; lines per column and characters per line. */
    static final int MAX_COLUMNS = 4;
    static final int MAX_LINES = 6;
    static final int MAX_LINE_LENGTH = 100;

    public LetterLayout {
        footerColumns = footerColumns == null ? List.of() : footerColumns.stream().map(List::copyOf).toList();
        logoPosition = logoPosition == null ? LogoPosition.RIGHT : logoPosition;
        accentColor = accentColor == null ? "#000000" : accentColor;
    }

    /** The shipped neutral layout: the organization's name as letterhead, page numbers, nothing else. */
    static LetterLayout shipped() {
        return new LetterLayout(null, LogoPosition.RIGHT, null, List.of(), "#000000", false, true, null, null, null,
                null);
    }

    @Override
    public String toString() {
        return "LetterLayout[logo=" + logoImageId + ", columns=" + footerColumns.size() + "]";
    }
}
