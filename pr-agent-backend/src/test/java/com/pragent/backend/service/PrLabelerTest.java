package com.pragent.backend.service;

import com.pragent.backend.dto.ChangeType;
import com.pragent.backend.github.GitHubClient;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

class PrLabelerTest {

    private final GitHubClient github = mock(GitHubClient.class);

    @Test
    void doesNothingWhenDisabled() {
        new PrLabeler(github, false).applyTypeLabel("o", "r", 5, ChangeType.FEAT);

        verifyNoInteractions(github);
    }

    @Test
    void makesNoWritesWhenTheLabelIsAlreadyRight() {
        when(github.getLabelNames("o", "r", 5)).thenReturn(List.of("bug", "type: feat"));

        new PrLabeler(github, true).applyTypeLabel("o", "r", 5, ChangeType.FEAT);

        verify(github, never()).ensureLabelExists(any(), any(), any(), any(), any());
        verify(github, never()).setLabels(any(), any(), anyInt(), any());
    }

    @Test
    void swapsTheOldTypeLabelAndKeepsTheUsersLabels() {
        when(github.getLabelNames("o", "r", 5)).thenReturn(List.of("bug", "type: fix"));

        new PrLabeler(github, true).applyTypeLabel("o", "r", 5, ChangeType.FEAT);

        verify(github).ensureLabelExists("o", "r", "type: feat", "a2eeef", "New functionality");
        verify(github).setLabels("o", "r", 5, List.of("bug", "type: feat"));
    }

    @Test
    void aFailureReadingLabelsNeverFailsTheRequest() {
        when(github.getLabelNames("o", "r", 5)).thenThrow(new RuntimeException("boom"));

        assertDoesNotThrow(() -> new PrLabeler(github, true).applyTypeLabel("o", "r", 5, ChangeType.FEAT));
    }

    @Test
    void aFailureWritingLabelsNeverFailsTheRequest() {
        when(github.getLabelNames("o", "r", 5)).thenReturn(List.of());
        doThrow(new RuntimeException("boom")).when(github).setLabels(any(), any(), anyInt(), any());

        assertDoesNotThrow(() -> new PrLabeler(github, true).applyTypeLabel("o", "r", 5, ChangeType.FEAT));
    }
}