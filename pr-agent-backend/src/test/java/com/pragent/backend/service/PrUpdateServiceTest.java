package com.pragent.backend.service;

import com.pragent.backend.dto.ChangeType;
import com.pragent.backend.dto.CreatePrRequest;
import com.pragent.backend.dto.CreatePrResponse;
import com.pragent.backend.dto.PrDescription;
import com.pragent.backend.dto.UpdatePrRequest;
import com.pragent.backend.dto.UpdatePrResponse;
import com.pragent.backend.github.GitHubClient;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PrUpdateServiceTest {

    private final PrDescriptionService descriptions = mock(PrDescriptionService.class);
    private final GitHubClient github = mock(GitHubClient.class);
    private final PrLabeler labeler = mock(PrLabeler.class);
    private final PrUpdateService service = new PrUpdateService(descriptions, github, labeler);

    private final List<String> chunks = List.of("diff");
    private final PrDescription generated = new PrDescription("feat: add x", "body", ChangeType.FEAT);

    @Test
    void updatesTheExistingPrAndSetsTheLabel() {
        when(github.findOpenPrNumber("o", "r", "b")).thenReturn(7);
        when(descriptions.generate(chunks)).thenReturn(generated);
        when(github.updatePr("o", "r", 7, "feat: add x", "body")).thenReturn("https://github.test/7");

        UpdatePrResponse response = service.updateExistingPr(new UpdatePrRequest("o", "r", "b", chunks));

        assertEquals(7, response.prNumber());
        assertEquals("https://github.test/7", response.prUrl());
        assertSame(generated, response.generated());
        verify(labeler).applyTypeLabel("o", "r", 7, ChangeType.FEAT);
    }

    @Test
    void failsBeforeSpendingModelTimeWhenThereIsNoPr() {
        when(github.findOpenPrNumber("o", "r", "b")).thenThrow(new NoSuchElementException("no PR"));

        assertThrows(NoSuchElementException.class,
                () -> service.updateExistingPr(new UpdatePrRequest("o", "r", "b", chunks)));

        verifyNoInteractions(descriptions);
        verifyNoInteractions(labeler);
    }

    @Test
    void createOrUpdateUpdatesWhenAPrExists() {
        when(github.findOpenPr("o", "r", "b")).thenReturn(Optional.of(7));
        when(descriptions.generate(chunks)).thenReturn(generated);
        when(github.updatePr("o", "r", 7, "feat: add x", "body")).thenReturn("https://github.test/7");

        CreatePrResponse response = service.createOrUpdatePr(new CreatePrRequest("o", "r", "b", "main", chunks));

        assertFalse(response.created());
        assertEquals(7, response.prNumber());
        verify(github, never()).createPr(any(), any(), any(), any(), any(), any());
        verify(labeler).applyTypeLabel("o", "r", 7, ChangeType.FEAT);
    }

    @Test
    void createOrUpdateCreatesWhenThereIsNoPr() {
        when(github.findOpenPr("o", "r", "b")).thenReturn(Optional.empty());
        when(descriptions.generate(chunks)).thenReturn(generated);
        when(github.createPr("o", "r", "b", "main", "feat: add x", "body"))
                .thenReturn(new GitHubClient.PullRequestRef(9, "https://github.test/9"));

        CreatePrResponse response = service.createOrUpdatePr(new CreatePrRequest("o", "r", "b", "main", chunks));

        assertTrue(response.created());
        assertEquals(9, response.prNumber());
        assertEquals("https://github.test/9", response.prUrl());
        verify(github, never()).updatePr(any(), any(), anyInt(), any(), any());
        verify(labeler).applyTypeLabel("o", "r", 9, ChangeType.FEAT);
    }
}