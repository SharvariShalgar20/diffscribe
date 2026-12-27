package com.pragent.backend.llm;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Test double: returns or throws the scripted outcomes in order, counts calls and records prompts. */
public class ScriptedProvider implements LlmProvider {

    private static final Object NULL_ANSWER = new Object();

    private final Deque<Object> outcomes = new ArrayDeque<>();
    public int generateCalls;
    public int checkCalls;
    public RuntimeException checkFailure;
    public final List<String> systemPrompts = new ArrayList<>();
    public final List<String> userPrompts = new ArrayList<>();

    public ScriptedProvider thenReturn(String answer) {
        outcomes.add(answer == null ? NULL_ANSWER : answer);
        return this;
    }

    public ScriptedProvider thenThrow(RuntimeException e) {
        outcomes.add(e);
        return this;
    }

    @Override
    public String generate(String systemPrompt, String userPrompt) {
        generateCalls++;
        systemPrompts.add(systemPrompt);
        userPrompts.add(userPrompt);
        Object next = outcomes.poll();
        if (next == null) {
            throw new IllegalStateException("ScriptedProvider has no more outcomes");
        }
        if (next == NULL_ANSWER) {
            return null;
        }
        if (next instanceof RuntimeException e) {
            throw e;
        }
        return (String) next;
    }

    @Override
    public void checkAvailableOrThrow() {
        checkCalls++;
        if (checkFailure != null) {
            throw checkFailure;
        }
    }
}