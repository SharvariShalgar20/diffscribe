package com.pragent.backend.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PromptTemplatesTest {

    @Test
    void theSingleAndSynthesisPromptsShareTheSameOutputRules() {
        for (String system : List.of(PromptTemplates.SINGLE_DIFF_SYSTEM, PromptTemplates.SYNTHESIS_SYSTEM)) {
            assertTrue(system.contains("EXACTLY these five labeled lines"));
            assertTrue(system.contains("TYPE definitions - choose exactly one:"));
            assertTrue(system.contains("Not evident from the diff."));
        }
    }

    @Test
    void theChunkSummaryPromptAsksForPlainTextOnly() {
        assertTrue(PromptTemplates.CHUNK_SUMMARY_SYSTEM.contains("plain text only"));
        assertFalse(PromptTemplates.CHUNK_SUMMARY_SYSTEM.contains("TYPE:"));
    }

    @Test
    void everyPromptNamesAllFiveLabelsWhereTheModelMustAnswer() {
        for (String label : List.of("TYPE:", "TITLE:", "WHAT:", "WHY:", "TEST:")) {
            assertTrue(PromptTemplates.SINGLE_DIFF_SYSTEM.contains(label), label);
        }
        assertTrue(PromptTemplates.REMINDER.contains("TYPE, TITLE, WHAT, WHY, TEST"));
        assertTrue(PromptTemplates.RETRY_HINT.contains("TYPE:, TITLE:, WHAT:, WHY:, TEST:"));
    }

    @Test
    void singleDiffUserPromptHasTheDiffThenTheReminder() {
        assertEquals("Here is the diff:\n\nDIFF" + PromptTemplates.REMINDER,
                PromptTemplates.singleDiffUser("DIFF"));
    }

    @Test
    void chunkSummaryUserPromptSaysWhichPartItIs() {
        assertEquals("This is part 2 of 3 of a single diff:\n\nCHUNK",
                PromptTemplates.chunkSummaryUser(2, 3, "CHUNK"));
    }

    @Test
    void synthesisUserPromptNumbersTheSummariesFromOne() {
        assertEquals("Here are the part summaries:\n\n"
                        + "Summary of part 1:\nfirst\n\n"
                        + "Summary of part 2:\nsecond\n\n"
                        + "Describe the change as one coherent whole." + PromptTemplates.REMINDER,
                PromptTemplates.synthesisUser(List.of("first", "second")));
    }

    @Test
    void retryHintIsAppendedToTheOriginalPrompt() {
        assertEquals("ORIGINAL" + PromptTemplates.RETRY_HINT, PromptTemplates.withRetryHint("ORIGINAL"));
    }
}