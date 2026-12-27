package com.pragent.backend.service;

import com.pragent.backend.dto.ChangeType;
import com.pragent.backend.dto.PrDescription;
import com.pragent.backend.llm.LlmUnavailableException;
import com.pragent.backend.llm.ScriptedProvider;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PrDescriptionServiceTest {

    // A file that is not docs, test, build or source: no type rule and no reviewer note applies to it.
    private static final String PLAIN_FILE = "src/main/resources/messages.txt";

    private static String diffFor(String path) {
        return "diff --git a/" + path + " b/" + path + "\n--- a/" + path + "\n+++ b/" + path
                + "\n@@ -0,0 +1 @@\n+hello\n";
    }

    private static String answer(String type, String title) {
        return "TYPE: " + type + "\nTITLE: " + title
                + "\nWHAT: Changes things.\nWHY: Not evident from the diff.\nTEST: Run the tests.";
    }

    private static PrDescriptionService service(ScriptedProvider provider) {
        return new PrDescriptionService(provider, new ChunkSummarizer(provider));
    }

    // ---- one chunk ----

    @Test
    void buildsTitleAndDescriptionFromTheModelAnswer() {
        ScriptedProvider p = new ScriptedProvider().thenReturn(answer("feat", "Add caching layer"));

        PrDescription result = service(p).generate(List.of(diffFor(PLAIN_FILE)));

        assertEquals(ChangeType.FEAT, result.type());
        assertEquals("feat: add caching layer", result.title());
        assertEquals("## What changed\nChanges things.\n\n## Why\nNot evident from the diff.\n\n## How to test\nRun the tests.",
                result.description());
    }

    @Test
    void checksTheModelFirstAndSendsTheDiffInOneCall() {
        ScriptedProvider p = new ScriptedProvider().thenReturn(answer("feat", "Add x"));

        service(p).generate(List.of(diffFor(PLAIN_FILE)));

        assertEquals(1, p.checkCalls);
        assertEquals(1, p.generateCalls);
        assertTrue(p.systemPrompts.get(0).contains("TYPE definitions"));
        assertTrue(p.userPrompts.get(0).contains("+hello"));
    }

    @Test
    void doesNotCallTheModelWhenItIsUnavailable() {
        ScriptedProvider p = new ScriptedProvider();
        p.checkFailure = new LlmUnavailableException("down");

        assertThrows(LlmUnavailableException.class, () -> service(p).generate(List.of(diffFor(PLAIN_FILE))));
        assertEquals(0, p.generateCalls);
    }

    @Test
    void asksAgainOnceWhenTheFirstAnswerCannotBeRead() {
        ScriptedProvider p = new ScriptedProvider()
                .thenReturn("I think this is a great change!")
                .thenReturn(answer("feat", "Add x"));

        PrDescription result = service(p).generate(List.of(diffFor(PLAIN_FILE)));

        assertEquals("feat: add x", result.title());
        assertEquals(2, p.generateCalls);
        assertFalse(p.userPrompts.get(0).contains("could not be read"));
        assertTrue(p.userPrompts.get(1).contains("could not be read"));
    }

    @Test
    void givesUpAfterTwoUnreadableAnswers() {
        ScriptedProvider p = new ScriptedProvider().thenReturn("nope").thenReturn("still nope");

        assertThrows(ModelOutputException.class, () -> service(p).generate(List.of(diffFor(PLAIN_FILE))));
        assertEquals(2, p.generateCalls);
    }

    @Test
    void aMissingWhyBecomesTheFallbackSentence() {
        ScriptedProvider p = new ScriptedProvider()
                .thenReturn("TYPE: fix\nTITLE: stop crash\nWHAT: Fixes it.\nTEST: Run it.");

        PrDescription result = service(p).generate(List.of(diffFor(PLAIN_FILE)));

        assertTrue(result.description().contains("## Why\nNot evident from the diff."));
    }

    @Test
    void theTitleNeverExceeds72Characters() {
        String longTitle = "alpha bravo charlie delta echo foxtrot golf hotel india juliet kilo lima mike november oscar papa";
        ScriptedProvider p = new ScriptedProvider().thenReturn(answer("feat", longTitle));

        PrDescription result = service(p).generate(List.of(diffFor(PLAIN_FILE)));

        assertTrue(result.title().length() <= 72);
        assertTrue(result.title().startsWith("feat: "));
    }

    // ---- file rules beat the model ----

    @Test
    void docsOnlyChangesAreDocsWhateverTheModelSays() {
        ScriptedProvider p = new ScriptedProvider().thenReturn(answer("feat", "Rewrite readme"));

        PrDescription result = service(p).generate(List.of(diffFor("README.md")));

        assertEquals(ChangeType.DOCS, result.type());
        assertTrue(result.title().startsWith("docs: "));
    }

    @Test
    void testOnlyChangesAreTest() {
        ScriptedProvider p = new ScriptedProvider().thenReturn(answer("fix", "Cover the parser"));

        assertEquals(ChangeType.TEST,
                service(p).generate(List.of(diffFor("src/test/java/AParserTest.java"))).type());
    }

    @Test
    void buildOnlyChangesAreChore() {
        ScriptedProvider p = new ScriptedProvider().thenReturn(answer("feat", "Bump jackson"));

        assertEquals(ChangeType.CHORE, service(p).generate(List.of(diffFor("pom.xml"))).type());
    }

    @Test
    void mixedChangesKeepTheModelsType() {
        ScriptedProvider p = new ScriptedProvider().thenReturn(answer("fix", "Correct the bound"));

        PrDescription result = service(p).generate(List.of(diffFor("src/main/java/A.java") + diffFor("README.md")));

        assertEquals(ChangeType.FIX, result.type());
        assertTrue(result.title().startsWith("fix: "));
    }

    // ---- reviewer notes ----

    @Test
    void appendsReviewerNotesWhenSourceChangesHaveNoTests() {
        ScriptedProvider p = new ScriptedProvider().thenReturn(answer("feat", "Add x"));

        PrDescription result = service(p).generate(List.of(diffFor("src/main/java/A.java")));

        assertTrue(result.description().contains("**Reviewer notes (automated)**"));
        assertTrue(result.description().contains("No test files were changed"));
    }

    @Test
    void addsNoNotesWhenThereIsNothingToFlag() {
        ScriptedProvider p = new ScriptedProvider().thenReturn(answer("feat", "Add x"));

        PrDescription result = service(p).generate(
                List.of(diffFor("src/main/java/A.java") + diffFor("src/test/java/ATest.java")));

        assertFalse(result.description().contains("Reviewer notes"));
    }

    // ---- several chunks ----

    @Test
    void summarisesEachChunkThenCombinesThem() {
        ScriptedProvider p = new ScriptedProvider()
                .thenReturn("summary one")
                .thenReturn("summary two")
                .thenReturn(answer("feat", "Add x"));

        PrDescription result = service(p).generate(List.of(diffFor(PLAIN_FILE), diffFor("src/main/resources/b.txt")));

        assertEquals("feat: add x", result.title());
        assertEquals(3, p.generateCalls);
        assertTrue(p.systemPrompts.get(0).contains("summarizing ONE part"));
        assertTrue(p.userPrompts.get(1).contains("part 2 of 2"));
        assertTrue(p.systemPrompts.get(2).contains("ONE larger diff"));
        assertTrue(p.userPrompts.get(2).contains("Summary of part 1:\nsummary one"));
        assertTrue(p.userPrompts.get(2).contains("Summary of part 2:\nsummary two"));
    }

    @Test
    void fileRulesAndNotesLookAtEveryChunk() {
        ScriptedProvider p = new ScriptedProvider()
                .thenReturn("s1").thenReturn("s2").thenReturn(answer("feat", "Docs"));

        PrDescription result = service(p).generate(List.of(diffFor("README.md"), diffFor("docs/guide.md")));

        assertEquals(ChangeType.DOCS, result.type());
    }

    @Test
    void multiChunkDiffsUseTheInjectedSummarizer() {
        ChunkSummarizer summarizer = mock(ChunkSummarizer.class);
        List<String> chunks = List.of(diffFor(PLAIN_FILE), diffFor("src/main/resources/b.txt"));
        when(summarizer.summarize(chunks)).thenReturn(List.of("sum one", "sum two"));
        ScriptedProvider p = new ScriptedProvider().thenReturn(answer("feat", "Add x"));

        PrDescription result = new PrDescriptionService(p, summarizer).generate(chunks);

        verify(summarizer).summarize(chunks);
        assertEquals(1, p.generateCalls); // only the final combine call: summarizing is not done by the service
        assertTrue(p.userPrompts.get(0).contains("Summary of part 2:\nsum two"));
        assertEquals("feat: add x", result.title());
    }
}