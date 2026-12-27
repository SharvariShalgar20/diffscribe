package com.pragent.backend.service;

import com.pragent.backend.llm.LlmProvider;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The "map" step for large diffs: one short plain-text summary per diff chunk.
 * Failures from the model are not caught here, so they reach the caller unchanged.
 */
@Component
public class ChunkSummarizer {

    private final LlmProvider llmProvider;

    public ChunkSummarizer(LlmProvider llmProvider) {
        this.llmProvider = llmProvider;
    }

    public List<String> summarize(List<String> diffChunks) {
        List<String> summaries = new ArrayList<>();
        int total = diffChunks.size();
        for (int i = 0; i < total; i++) {
            String summary = llmProvider.generate(
                    PromptTemplates.CHUNK_SUMMARY_SYSTEM,
                    PromptTemplates.chunkSummaryUser(i + 1, total, diffChunks.get(i)));
            summaries.add(summary == null ? "" : summary);
        }
        return summaries;
    }
}