package com.pragent.backend.service;

import com.pragent.backend.dto.ChangeType;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class TypeLabelsTest {

    @Test
    void everyTypeHasItsOwnWellFormedLabel() {
        for (ChangeType type : ChangeType.values()) {
            TypeLabels.Label label = TypeLabels.of(type);

            assertEquals("type: " + type.toValue(), label.name());
            assertTrue(label.color().matches("[0-9a-f]{6}"), label.color());
            assertFalse(label.description().isBlank());
        }
        assertEquals(ChangeType.values().length,
                Arrays.stream(ChangeType.values()).map(t -> TypeLabels.of(t).name()).collect(Collectors.toSet()).size());
    }

    @Test
    void onlyOurOwnLabelsAreManaged() {
        assertTrue(TypeLabels.isManaged("type: fix"));
        assertFalse(TypeLabels.isManaged("bug"));
        assertFalse(TypeLabels.isManaged("type: unknown"));
    }

    @Test
    void upToDateOnlyWithExactlyTheRightManagedLabel() {
        assertTrue(TypeLabels.isUpToDate(List.of("type: feat"), ChangeType.FEAT));
        assertTrue(TypeLabels.isUpToDate(List.of("bug", "type: feat"), ChangeType.FEAT));
        assertFalse(TypeLabels.isUpToDate(List.of("type: fix"), ChangeType.FEAT));
        assertFalse(TypeLabels.isUpToDate(List.of(), ChangeType.FEAT));
        assertFalse(TypeLabels.isUpToDate(List.of("type: feat", "type: fix"), ChangeType.FEAT));
    }

    @Test
    void swapsTheTypeLabelAndKeepsEveryOtherLabel() {
        assertEquals(List.of("bug", "help wanted", "type: feat"),
                TypeLabels.withTypeLabel(List.of("bug", "type: fix", "help wanted"), ChangeType.FEAT));
    }

    @Test
    void addsTheLabelWhenThePrHasNone() {
        assertEquals(List.of("type: docs"), TypeLabels.withTypeLabel(List.of(), ChangeType.DOCS));
    }
}