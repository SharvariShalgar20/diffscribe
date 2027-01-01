package com.pragent.backend.llm;

import com.pragent.backend.ollama.OllamaHealthChecker;
import com.pragent.backend.redaction.SecretRedactor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class LlmConfig {

    @Bean
    public LlmProvider llmProvider(LlmProperties primaryProps,
                                   LlmFallbackProperties fallbackProps,
                                   ObjectProvider<ChatClient> chatClient,
                                   ObjectProvider<OllamaHealthChecker> healthChecker,
                                   @Value("${pragent.llm.retry.max-attempts:3}") int maxAttempts,
                                   @Value("${pragent.llm.retry.max-wait-seconds:20}") long maxWaitSeconds,
                                   @Value("${pragent.llm.redact-secrets:true}") boolean redactSecrets) {
        LlmProvider primary = new RetryingLlmProvider(
                create(primaryProps, redactSecrets, chatClient, healthChecker),
                maxAttempts, Duration.ofSeconds(maxWaitSeconds));

        return fallbackProps.toLlmProperties()
                .<LlmProvider>map(fp -> new FallbackLlmProvider(primary,
                        create(fp, redactSecrets, chatClient, healthChecker)))
                .orElse(primary);
    }

    LlmProvider create(LlmProperties properties,
                       boolean redactSecrets,
                       ObjectProvider<ChatClient> chatClient,
                       ObjectProvider<OllamaHealthChecker> healthChecker) {
        if (properties.isOllama()) {
            // Local model: nothing leaves this machine, so nothing is masked.
            return new OllamaProvider(chatClient.getObject(), healthChecker.getObject());
        }
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(10_000);
        requestFactory.setReadTimeout(120_000);
        LlmProvider cloud = new OpenAiCompatibleProvider(properties, RestClient.builder().requestFactory(requestFactory));
        return redactSecrets ? new RedactingLlmProvider(cloud, new SecretRedactor()) : cloud;
    }
}