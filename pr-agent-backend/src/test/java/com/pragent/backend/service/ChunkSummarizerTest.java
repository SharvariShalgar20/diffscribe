package com.pragent.backend.service;

import com.pragent.backend.llm.LlmUnavailableException;
import com.pragent.backend.llm.ScriptedProvider;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ChunkSummarizerTest {

    @Test
    void makesOneCallPerChunkInOrderAndReturnsTheSummaries() {
        ScriptedProvider p = new ScriptedProvider().thenReturn("sum A").thenReturn("sum B");

        List<String> result = new ChunkSummarizer(p).summarize(List.of("chunk A", "chunk B"));

        assertEquals(List.of("sum A", "sum B"), result);
        assertEquals(2, p.generateCalls);
    }

    @Test
    void usesTheSummaryPromptAndTellsTheModelWhichPartItIs() {
        ScriptedProvider p = new ScriptedProvider().thenReturn("a").thenReturn("b");

        new ChunkSummarizer(p).summarize(List.of("chunk A", "chunk B"));

        assertEquals(PromptTemplates.CHUNK_SUMMARY_SYSTEM, p.systemPrompts.get(0));
        assertTrue(p.userPrompts.get(0).contains("part 1 of 2"));
        assertTrue(p.userPrompts.get(0).contains("chunk A"));
        assertTrue(p.userPrompts.get(1).contains("part 2 of 2"));
        assertTrue(p.userPrompts.get(1).contains("chunk B"));
    }

    @Test
    void aNullAnswerBecomesAnEmptySummary() {
        ScriptedProvider p = new ScriptedProvider().thenReturn(null);

        assertEquals(List.of(""), new ChunkSummarizer(p).summarize(List.of("chunk")));
    }

    @Test
    void aModelFailureReachesTheCallerAndStopsFurtherCalls() {
        ScriptedProvider p = new ScriptedProvider()
                .thenReturn("ok")
                .thenThrow(new LlmUnavailableException("down"))
                .thenReturn("never reached");

        assertThrows(LlmUnavailableException.class,
                () -> new ChunkSummarizer(p).summarize(List.of("1", "2", "3")));
        assertEquals(2, p.generateCalls);
    }

    @Test
    void noChunksMeansNoCalls() {
        ScriptedProvider p = new ScriptedProvider();

        assertTrue(new ChunkSummarizer(p).summarize(List.of()).isEmpty());
        assertEquals(0, p.generateCalls);
    }
}