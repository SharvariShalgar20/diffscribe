package com.pragent.backend.service;

import java.util.List;

/**
 * Every prompt the backend sends to the model, in one place, so prompt wording
 * can change without touching the orchestration code.
 */
final class PromptTemplates {

    private static final String OUTPUT_RULES = """
            Reply with EXACTLY these five labeled lines and nothing else. No JSON,
            no markdown, no headings, no code fences, no text before or after.

            TYPE: <one of: feat, fix, refactor, docs, test, chore>
            TITLE: <short summary, lowercase, imperative mood, no type prefix, max 60 characters>
            WHAT: <one to three sentences describing the concrete changes>
            WHY: <one to two sentences on the motivation, or exactly: Not evident from the diff.>
            TEST: <one to two sentences on how a reviewer could verify this>

            TYPE definitions - choose exactly one:
            - feat: adds new functionality or a capability that did not exist before
            - fix: corrects a bug in existing behavior
            - refactor: restructures existing code without changing its external behavior
            - docs: changes only documentation or comments
            - test: adds or changes tests only
            - chore: build config, tooling, or dependency changes with no source behavior impact

            A change that only adds new files or new methods is "feat", not "fix".
            Adding validation or guards for a case that was never handled before is
            "feat". "fix" needs evidence that existing behavior was wrong and is now
            corrected. Moving code around without changing what it does is "refactor".

            Do not write vague justifications like "improves functionality" in WHY.
            If the diff does not state a goal, write exactly: Not evident from the diff.

            Example 1 (structure only, do not copy the wording):
            TYPE: feat
            TITLE: enable caching for database queries
            WHAT: A new configuration file turns on caching for database queries.
            WHY: Not evident from the diff.
            TEST: Run the integration tests and confirm repeated identical queries get faster.

            Example 2:
            TYPE: chore
            TITLE: bump jackson-databind to 2.17.2
            WHAT: Updates the jackson-databind version in pom.xml.
            WHY: Not evident from the diff.
            TEST: Build the project and run the existing test suite.
            """;

    static final String SINGLE_DIFF_SYSTEM = """
            You are an assistant that writes pull request text from a git diff.
            Base everything strictly on the diff. Do not invent changes, reasons,
            or context that are not shown in the diff.

            """ + OUTPUT_RULES;

    static final String CHUNK_SUMMARY_SYSTEM = """
            You are summarizing ONE part of a larger git diff that was split into
            multiple pieces because of its size. Summarize only the concrete
            changes shown in THIS piece, in 2 to 4 plain-text sentences. Do not
            guess about content in parts you cannot see. Do not write a title,
            type, or any headings - plain text only.
            """;

    static final String SYNTHESIS_SYSTEM = """
            You are writing pull request text by combining summaries of different
            parts of ONE larger diff that was split into pieces due to size. Treat
            all summaries together as describing a single overall change - do not
            write "part 1 does X, part 2 does Y". Base everything strictly on the
            summaries.

            """ + OUTPUT_RULES;

    static final String REMINDER =
            "\n\nReply with the five labeled lines only: TYPE, TITLE, WHAT, WHY, TEST.";

    static final String RETRY_HINT =
            "\n\nYour previous reply could not be read. Answer again with ONLY the five lines "
                    + "TYPE:, TITLE:, WHAT:, WHY:, TEST: and nothing else.";

    private PromptTemplates() {}

    static String singleDiffUser(String diff) {
        return "Here is the diff:\n\n" + diff + REMINDER;
    }

    static String chunkSummaryUser(int partNumber, int totalParts, String chunk) {
        return "This is part " + partNumber + " of " + totalParts + " of a single diff:\n\n" + chunk;
    }

    static String synthesisUser(List<String> summaries) {
        StringBuilder combined = new StringBuilder("Here are the part summaries:\n\n");
        for (int i = 0; i < summaries.size(); i++) {
            combined.append("Summary of part ").append(i + 1).append(":\n")
                    .append(summaries.get(i)).append("\n\n");
        }
        return combined + "Describe the change as one coherent whole." + REMINDER;
    }

    static String withRetryHint(String userPrompt) {
        return userPrompt + RETRY_HINT;
    }
}