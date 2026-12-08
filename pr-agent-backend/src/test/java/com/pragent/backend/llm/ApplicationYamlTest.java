package com.pragent.backend.llm;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

/** Loads the real application.yaml and checks that the documented environment variables are wired up. */
class ApplicationYamlTest {

    @Configuration
    @EnableConfigurationProperties({LlmProperties.class, LlmFallbackProperties.class})
    static class PropsConfig {}

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(PropsConfig.class);

    @Test
    void documentedModelVariablesReachTheirProperties() {
        runner.withPropertyValues(
                        "LLM_PROVIDER=custom", "LLM_API_KEY=k",
                        "LLM_BASE_URL=https://x.test/v1", "LLM_MODEL=m",
                        "LLM_FALLBACK_PROVIDER=groq", "LLM_FALLBACK_API_KEY=fk", "LLM_FALLBACK_MODEL=fm")
                .run(ctx -> {
                    LlmProperties primary = ctx.getBean(LlmProperties.class);
                    assertThat(primary.provider()).isEqualTo("custom");
                    assertThat(primary.apiKey()).isEqualTo("k");
                    assertThat(primary.baseUrl()).isEqualTo("https://x.test/v1");
                    assertThat(primary.model()).isEqualTo("m");

                    LlmFallbackProperties fallback = ctx.getBean(LlmFallbackProperties.class);
                    assertThat(fallback.provider()).isEqualTo("groq");
                    assertThat(fallback.apiKey()).isEqualTo("fk");
                    assertThat(fallback.model()).isEqualTo("fm");
                });
    }

    @Test
    void documentedRetryVariablesReachTheirProperties() {
        runner.withPropertyValues("LLM_RETRY_MAX_ATTEMPTS=5", "LLM_RETRY_MAX_WAIT_SECONDS=9")
                .run(ctx -> {
                    assertThat(ctx.getEnvironment().getProperty("pragent.llm.retry.max-attempts")).isEqualTo("5");
                    assertThat(ctx.getEnvironment().getProperty("pragent.llm.retry.max-wait-seconds")).isEqualTo("9");
                });
    }
}