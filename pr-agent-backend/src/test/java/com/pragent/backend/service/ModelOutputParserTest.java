package com.pragent.backend.service;

import com.pragent.backend.dto.ChangeType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class ModelOutputParserTest {

    private static final String GOOD = """
            TYPE: feat
            TITLE: add caching layer
            WHAT: Adds a cache for queries.
            WHY: Queries were slow.
            TEST: Run the integration tests.
            """;

    // ---- parse: the happy path and messy-but-readable answers ----

    @Test
    void parsesAWellFormedAnswer() {
        ModelOutputParser.Parsed p = ModelOutputParser.parse(GOOD);

        assertEquals(ChangeType.FEAT, p.type());
        assertEquals("add caching layer", p.summary());
        assertEquals("Adds a cache for queries.", p.what());
        assertEquals("Queries were slow.", p.why());
        assertEquals("Run the integration tests.", p.howToTest());
    }

    @ParameterizedTest
    @CsvSource({"feat,FEAT", "feature,FEAT", "FIX,FIX", "refactor,REFACTOR", "docs,DOCS", "doc,DOCS",
            "test,TEST", "tests,TEST", "chore,CHORE", "'fix (bug)',FIX"})
    void understandsTypeWords(String written, ChangeType expected) {
        assertEquals(expected, ModelOutputParser.parse(GOOD.replace("TYPE: feat", "TYPE: " + written)).type());
    }

    @Test
    void toleratesMarkdownAroundLabels() {
        String raw = """
                **TYPE**: fix
                **TITLE**: correct off by one
                **WHAT:** Fixes the loop bound.
                **WHY:** Not evident from the diff.
                **TEST:** Run the unit tests.
                """;

        ModelOutputParser.Parsed p = ModelOutputParser.parse(raw);

        assertEquals(ChangeType.FIX, p.type());
        assertEquals("Fixes the loop bound.", p.what());
        assertEquals("Run the unit tests.", p.howToTest());
    }

    @Test
    void ignoresTextBeforeTheFirstLabelAndCodeFences() {
        String raw = "Sure! Here you go:\n```\n" + GOOD + "```\n";

        assertEquals(ChangeType.FEAT, ModelOutputParser.parse(raw).type());
    }

    @Test
    void labelsAreCaseInsensitiveAndAcceptLongForms() {
        String raw = """
                type: docs
                title: update readme
                WHAT CHANGED: Rewrites the intro.
                why: Clearer.
                HOW TO TEST: Read it.
                """;

        ModelOutputParser.Parsed p = ModelOutputParser.parse(raw);

        assertEquals(ChangeType.DOCS, p.type());
        assertEquals("Rewrites the intro.", p.what());
        assertEquals("Read it.", p.howToTest());
    }

    @Test
    void keepsContinuationLinesOfAField() {
        String raw = GOOD.replace("WHAT: Adds a cache for queries.", "WHAT: First line.\nSecond line.");

        assertEquals("First line.\nSecond line.", ModelOutputParser.parse(raw).what());
    }

    @Test
    void dropsHeadingsTheModelAddedInsideABody() {
        String raw = GOOD.replace("WHAT: Adds a cache for queries.", "WHAT: Adds a cache.\n## Notes\nMore detail.");

        assertEquals("Adds a cache.\nMore detail.", ModelOutputParser.parse(raw).what());
    }

    @Test
    void cleansTheTitle() {
        String raw = GOOD.replace("TITLE: add caching layer", "TITLE: \"fix: Correct the bound.\"");

        assertEquals("Correct the bound", ModelOutputParser.parse(raw).summary());
    }

    @Test
    void missingWhyFallsBack() {
        String raw = remove(GOOD, "WHY");

        assertEquals(ModelOutputParser.WHY_FALLBACK, ModelOutputParser.parse(raw).why());
    }

    // ---- parse: unusable answers ----

    @ParameterizedTest
    @CsvSource({"TYPE,no TYPE line", "TITLE,no TITLE line", "WHAT,no WHAT line", "TEST,no TEST line"})
    void aMissingRequiredLineIsRejected(String label, String expectedMessage) {
        ModelOutputException e = assertThrows(ModelOutputException.class,
                () -> ModelOutputParser.parse(remove(GOOD, label)));

        assertTrue(e.getMessage().contains(expectedMessage), e.getMessage());
    }

    @Test
    void anUnknownTypeIsRejected() {
        ModelOutputException e = assertThrows(ModelOutputException.class,
                () -> ModelOutputParser.parse(GOOD.replace("TYPE: feat", "TYPE: banana")));

        assertTrue(e.getMessage().contains("TYPE is not one of"));
    }

    @Test
    void nullAndBlankAnswersAreRejected() {
        assertThrows(ModelOutputException.class, () -> ModelOutputParser.parse(null));
        assertThrows(ModelOutputException.class, () -> ModelOutputParser.parse("   \n "));
    }

    @Test
    void plainProseIsRejected() {
        assertThrows(ModelOutputException.class,
                () -> ModelOutputParser.parse("I think this change looks great and improves things."));
    }

    // ---- formatTitle ----

    @Test
    void titleAlwaysStartsWithTheType() {
        assertEquals("fix: stop crash", ModelOutputParser.formatTitle(ChangeType.FIX, "stop crash"));
    }

    @Test
    void lowercasesTheFirstLetterOfAnOrdinaryWordButNotAnAcronym() {
        assertEquals("feat: add caching", ModelOutputParser.formatTitle(ChangeType.FEAT, "Add caching"));
        assertEquals("feat: API change", ModelOutputParser.formatTitle(ChangeType.FEAT, "API change"));
    }

    @Test
    void aSummaryExactlyAtTheLimitIsNotShortened() {
        String summary = "x".repeat(66); // 72 minus the 6 characters of "feat: "

        String title = ModelOutputParser.formatTitle(ChangeType.FEAT, summary);

        assertEquals(72, title.length());
        assertEquals("feat: " + summary, title);
    }

    @Test
    void aLongSummaryIsCutAtAWordBoundaryWithinTheLimit() {
        String summary = "alpha bravo charlie delta echo foxtrot golf hotel india juliet kilo lima mike november oscar papa";

        String title = ModelOutputParser.formatTitle(ChangeType.FEAT, summary);

        assertTrue(title.length() <= ModelOutputParser.MAX_TITLE_LENGTH);
        String body = title.substring("feat: ".length());
        assertTrue(summary.startsWith(body));
        assertEquals(' ', summary.charAt(body.length())); // cut between words, not inside one
    }

    @Test
    void aLongSingleWordIsCutHard() {
        String title = ModelOutputParser.formatTitle(ChangeType.FIX, "y".repeat(200));

        assertEquals(ModelOutputParser.MAX_TITLE_LENGTH, title.length());
    }

    @Test
    void aOneCharacterSummaryDoesNotCrash() {
        assertEquals("fix: A", ModelOutputParser.formatTitle(ChangeType.FIX, "A"));
    }

    // ---- formatDescription ----

    @Test
    void descriptionHasExactlyTheThreeHeadingsInOrder() {
        ModelOutputParser.Parsed p = new ModelOutputParser.Parsed(ChangeType.FEAT, "s", "W", "Y", "T");

        assertEquals("## What changed\nW\n\n## Why\nY\n\n## How to test\nT",
                ModelOutputParser.formatDescription(p));
    }

    private static String remove(String text, String label) {
        return text.lines().filter(l -> !l.startsWith(label + ":")).collect(Collectors.joining("\n"));
    }
}