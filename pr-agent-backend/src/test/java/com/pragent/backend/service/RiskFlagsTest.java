package com.pragent.backend.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RiskFlagsTest {

    private static String diff(String path, String... bodyLines) {
        StringBuilder sb = new StringBuilder()
                .append("diff --git a/").append(path).append(" b/").append(path).append('\n')
                .append("--- a/").append(path).append('\n')
                .append("+++ b/").append(path).append('\n')
                .append("@@ -1 +1 @@\n");
        for (String line : bodyLines) {
            sb.append(line).append('\n');
        }
        return sb.toString();
    }

    private static List<String> notesFor(String... chunks) {
        return RiskFlags.notes(List.of(chunks));
    }

    private static boolean has(List<String> notes, String fragment) {
        return notes.stream().anyMatch(n -> n.contains(fragment));
    }

    // ---- parse ----

    @Test
    void countsAddedAndRemovedLinesButNotTheFileHeaders() {
        List<RiskFlags.FileDiff> files = RiskFlags.parse(List.of(diff("a.txt", "+one", "+two", "-gone")));

        assertEquals(1, files.size());
        assertEquals("a.txt", files.get(0).path());
        assertEquals(2, files.get(0).added());
        assertEquals(1, files.get(0).removed());
        assertEquals(List.of("one", "two"), files.get(0).addedLines());
    }

    @Test
    void splitsSeveralFilesInOneChunk() {
        List<RiskFlags.FileDiff> files = RiskFlags.parse(List.of(diff("A.java", "+x") + diff("B.java", "+y", "+z")));

        assertEquals(2, files.size());
        assertEquals(1, files.get(0).added());
        assertEquals(2, files.get(1).added());
    }

    @Test
    void readsFilesFromEveryChunk() {
        assertEquals(2, RiskFlags.parse(List.of(diff("A.java", "+x"), diff("B.java", "+y"))).size());
    }

    @Test
    void textWithoutDiffHeadersGivesNoFilesAndNoNotes() {
        assertTrue(RiskFlags.parse(List.of("not a diff")).isEmpty());
        assertTrue(notesFor("not a diff").isEmpty());
    }

    // ---- possible secrets ----

    @Test
    void flagsAGithubTokenByFileNameWithoutPrintingIt() {
        String fake = "ghp_" + "a".repeat(30);

        List<String> notes = notesFor(diff("src/main/resources/app.properties", "+token=" + fake));

        assertTrue(has(notes, "Possible secret"));
        assertTrue(has(notes, "`src/main/resources/app.properties`"));
        assertFalse(notes.toString().contains(fake));
    }

    @Test
    void flagsAnAwsKeyAndAPrivateKeyHeader() {
        assertTrue(has(notesFor(diff("x.txt", "+id=" + "AKIA" + "A".repeat(16))), "Possible secret"));
        assertTrue(has(notesFor(diff("x.txt", "+-----BEGIN RSA " + "PRIVATE KEY-----")), "Possible secret"));
    }

    @Test
    void flagsAHardcodedPasswordAssignment() {
        assertTrue(has(notesFor(diff("src/main/java/Config.java", "+String password = \"correcthorse\";")),
                "Possible secret"));
    }

    @Test
    void doesNotFlagShortOrEmptyAssignments() {
        assertFalse(has(notesFor(diff("src/main/java/Config.java", "+String password = \"abc\";")), "Possible secret"));
        assertFalse(has(notesFor(diff("src/main/java/Config.java", "+String password = \"\";")), "Possible secret"));
    }

    @Test
    void doesNotFlagAssignmentsInTestFiles() {
        assertFalse(has(notesFor(diff("src/test/java/ConfigTest.java", "+String password = \"correcthorse\";")),
                "Possible secret"));
    }

    @Test
    void aRealTokenPatternIsFlaggedEvenInATestFile() {
        String fake = "ghp_" + "b".repeat(30);

        assertTrue(has(notesFor(diff("src/test/java/ConfigTest.java", "+x=\"" + fake + "\"")), "Possible secret"));
    }

    // ---- security-related names ----

    @Test
    void flagsSecurityRelatedFileNames() {
        assertTrue(has(notesFor(diff("src/main/java/AuthService.java", "+x")), "security-related"));
        assertTrue(has(notesFor(diff("config/server.pem", "+x")), "security-related"));
    }

    @Test
    void doesNotFlagAuthorOrDocsOrTests() {
        assertFalse(has(notesFor(diff("src/main/java/Author.java", "+x")), "security-related"));
        assertFalse(has(notesFor(diff("docs/authentication.md", "+x")), "security-related"));
        assertFalse(has(notesFor(diff("src/test/java/LoginTest.java", "+x")), "security-related"));
    }

    @Test
    void listsAtMostFiveSecurityFilesAndCountsTheRest() {
        String[] chunks = new String[7];
        for (int i = 0; i < 7; i++) {
            chunks[i] = diff("src/main/java/Auth" + (i + 1) + ".java", "+x");
        }

        List<String> notes = notesFor(chunks);

        assertTrue(has(notes, "and 2 more"));
        assertFalse(has(notes, "`src/main/java/Auth6.java`"));
    }

    // ---- tests missing ----

    @Test
    void flagsSourceChangesWithoutTests() {
        assertTrue(has(notesFor(diff("src/main/java/A.java", "+x")), "No test files were changed"));
    }

    @Test
    void noNoteWhenATestChangedToo() {
        List<String> notes = notesFor(diff("src/main/java/A.java", "+x") + diff("src/test/java/ATest.java", "+x"));

        assertFalse(has(notes, "No test files"));
    }

    @Test
    void noNoteForDocsOnlyChanges() {
        assertTrue(notesFor(diff("README.md", "+x")).isEmpty());
    }

    // ---- build configuration ----

    @Test
    void flagsBuildChangesAlongsideOtherFiles() {
        List<String> notes = notesFor(diff("pom.xml", "+x") + diff("src/main/java/A.java", "+x"));

        assertTrue(has(notes, "Build or dependency configuration changed: `pom.xml`"));
    }

    @Test
    void noBuildNoteWhenOnlyBuildFilesChanged() {
        assertFalse(has(notesFor(diff("pom.xml", "+x")), "Build or dependency"));
    }

    // ---- large changes ----

    @Test
    void exactlyAtTheLimitIsNotLarge() {
        assertTrue(notesFor(diff("data.txt") + "+x\n".repeat(500)).isEmpty());
    }

    @Test
    void oneLineOverTheLimitIsLargeAndCountsAddedPlusRemoved() {
        List<String> notes = notesFor(diff("data.txt") + "+x\n".repeat(300) + "-y\n".repeat(201));

        assertEquals(1, notes.size());
        assertTrue(notes.get(0).contains("501 lines"));
    }

    // ---- render ----

    @Test
    void noNotesRenderAsNothing() {
        assertEquals("", RiskFlags.render(List.of()));
    }

    @Test
    void notesRenderAsABulletedBlock() {
        assertEquals("\n\n---\n**Reviewer notes (automated)**\n\n- first\n- second",
                RiskFlags.render(List.of("first", "second")));
    }
}