package com.pragent.backend.llm;

import com.pragent.backend.redaction.SecretRedactor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Masks secrets in every prompt before it reaches the wrapped (cloud) provider. */
public class RedactingLlmProvider implements LlmProvider {

    private static final Logger log = LoggerFactory.getLogger(RedactingLlmProvider.class);

    private final LlmProvider delegate;
    private final SecretRedactor redactor;

    public RedactingLlmProvider(LlmProvider delegate, SecretRedactor redactor) {
        this.delegate = delegate;
        this.redactor = redactor;
    }

    @Override
    public String generate(String systemPrompt, String userPrompt) {
        SecretRedactor.Result safe = redactor.redact(userPrompt);
        if (safe.count() > 0) {
            // Only the number is logged, never the values.
            log.info("Masked {} possible secret(s) before sending the diff to the model.", safe.count());
        }
        // The system prompt is our own text and never holds user data.
        return delegate.generate(systemPrompt, safe.text());
    }

    @Override
    public void checkAvailableOrThrow() {
        delegate.checkAvailableOrThrow();
    }
}