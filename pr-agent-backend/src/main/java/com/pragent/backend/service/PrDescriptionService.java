package com.pragent.backend.service;

import com.pragent.backend.dto.ChangeType;
import com.pragent.backend.dto.PrDescription;
import com.pragent.backend.llm.LlmProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class PrDescriptionService {

    private static final Logger log = LoggerFactory.getLogger(PrDescriptionService.class);

    private static final int MAX_ATTEMPTS = 2;

    private final LlmProvider llmProvider;
    private final ChunkSummarizer chunkSummarizer;

    public PrDescriptionService(LlmProvider llmProvider, ChunkSummarizer chunkSummarizer) {
        this.llmProvider = llmProvider;
        this.chunkSummarizer = chunkSummarizer;
    }

    public PrDescription generate(List<String> diffChunks) {
        llmProvider.checkAvailableOrThrow();

        ModelOutputParser.Parsed parsed;
        if (diffChunks.size() == 1) {
            parsed = askModel(PromptTemplates.SINGLE_DIFF_SYSTEM,
                    PromptTemplates.singleDiffUser(diffChunks.get(0)));
        } else {
            parsed = askModel(PromptTemplates.SYNTHESIS_SYSTEM,
                    PromptTemplates.synthesisUser(chunkSummarizer.summarize(diffChunks)));
        }

        ChangeType type = parsed.type();
        Optional<ChangeType> ruled = TypeRules.fromPaths(TypeRules.changedPaths(diffChunks));
        if (ruled.isPresent() && ruled.get() != type) {
            log.info("Type rule overrides the model: {} -> {}", type, ruled.get());
            type = ruled.get();
        }

        String description = ModelOutputParser.formatDescription(parsed)
                + RiskFlags.render(RiskFlags.notes(diffChunks));

        return new PrDescription(
                ModelOutputParser.formatTitle(type, parsed.summary()),
                description,
                type);
    }

    private ModelOutputParser.Parsed askModel(String systemPrompt, String userPrompt) {
        ModelOutputException last = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            String prompt = attempt == 1 ? userPrompt : PromptTemplates.withRetryHint(userPrompt);
            String raw = llmProvider.generate(systemPrompt, prompt);
            try {
                return ModelOutputParser.parse(raw);
            } catch (ModelOutputException e) {
                last = e;
                log.warn("Model answer unusable (attempt {}/{}): {}", attempt, MAX_ATTEMPTS, e.getMessage());
            }
        }
        throw last;
    }
}