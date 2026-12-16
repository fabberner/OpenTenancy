package org.opentenancy.documents;

import static org.opentenancy.jooq.Tables.DOCUMENT_TEXT;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.jooq.impl.SQLDataType;

/**
 * The full-text search over the text of documents (requirement 167, ADR-051), for the global search, the portal search
 * and the document list. The search text is split into words (letters and digits only, so the query can never be
 * malformed); all words must occur, the last one may be the start of a word (the search runs while typing). Words are
 * matched with German stems ({@code ot_german}) or as typed ({@code ot_simple}, for numbers and codes), both without
 * accents.
 */
public final class DocumentFullText {

    /** Marks the words found in a passage; removed from the text before, so they only mark hits. */
    public static final String MARK_START = "⟦";
    public static final String MARK_END = "⟧";

    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    private static final int MAX_WORDS = 8;
    private static final String HEADLINE_OPTIONS = "MaxFragments=1, MaxWords=26, MinWords=12, ShortWord=2, "
            + "StartSel=" + MARK_START + ", StopSel=" + MARK_END + ", FragmentDelimiter=\" … \"";

    private DocumentFullText() {
    }

    /** The query in {@code to_tsquery} syntax ("wasser & kell:*"), or empty if the text has no word. */
    static Optional<String> tsQuery(String text) {
        List<String> words = new ArrayList<>();
        Matcher matcher = WORD.matcher(text == null ? "" : text.toLowerCase(Locale.ROOT));
        while (matcher.find() && words.size() < MAX_WORDS) {
            words.add(matcher.group());
        }
        if (words.isEmpty()) {
            return Optional.empty();
        }
        int last = words.size() - 1;
        words.set(last, words.get(last) + ":*");
        return Optional.of(String.join(" & ", words));
    }

    /** True for documents whose text contains the search text; false if the text has no word. */
    public static Condition matches(Field<Long> documentId, String text) {
        return tsQuery(text).map(q -> DSL.exists(DSL.selectOne().from(DOCUMENT_TEXT)
                        .where(DOCUMENT_TEXT.DOCUMENT_ID.eq(documentId), DSL.condition("{0} @@ {1}",
                                DOCUMENT_TEXT.SEARCH, query(q)))))
                .orElse(DSL.falseCondition());
    }

    /** How well the text of the document matches (0 without a match), for ordering hits by their text. */
    public static Field<Float> rank(Field<Long> documentId, String text) {
        return tsQuery(text).map(q -> DSL.field(DSL.select(DSL.field("ts_rank({0}, {1})", SQLDataType.REAL,
                        DOCUMENT_TEXT.SEARCH, query(q))).from(DOCUMENT_TEXT)
                        .where(DOCUMENT_TEXT.DOCUMENT_ID.eq(documentId))))
                .orElse(DSL.inline(0f));
    }

    /**
     * The passage of each document's text around the words found, with the words between {@link #MARK_START} and
     * {@link #MARK_END}; only documents whose text matches. Computed only for the hits shown (it reads the whole text).
     */
    public static Map<Long, String> passages(DSLContext dsl, Collection<Long> documentIds, String text) {
        Optional<String> q = tsQuery(text);
        if (q.isEmpty() || documentIds.isEmpty()) {
            return Map.of();
        }
        Field<String> headline = DSL.field("ts_headline('ot_german'::regconfig, translate({0}, {1}, ''), {2}, {3})",
                SQLDataType.CLOB, DOCUMENT_TEXT.CONTENT, DSL.val(MARK_START + MARK_END), query(q.get()),
                DSL.val(HEADLINE_OPTIONS));
        return dsl.select(DOCUMENT_TEXT.DOCUMENT_ID, headline)
                .from(DOCUMENT_TEXT)
                .where(DOCUMENT_TEXT.DOCUMENT_ID.in(documentIds), DSL.condition("{0} @@ {1}", DOCUMENT_TEXT.SEARCH,
                        query(q.get())))
                .fetchMap(DOCUMENT_TEXT.DOCUMENT_ID, r -> clean(r.value2()));
    }

    private static Field<Object> query(String tsQuery) {
        return DSL.field("(to_tsquery('ot_german'::regconfig, {0}) || to_tsquery('ot_simple'::regconfig, {0}))",
                Object.class, DSL.val(tsQuery));
    }

    /** One line: line breaks and runs of spaces of the text become single spaces. */
    private static String clean(String passage) {
        return passage == null ? null : passage.replaceAll("\\s+", " ").strip();
    }
}
