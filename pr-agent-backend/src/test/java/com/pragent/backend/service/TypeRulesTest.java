package com.pragent.backend.service;

import com.pragent.backend.dto.ChangeType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class TypeRulesTest {

    private static String header(String path) {
        return "diff --git a/" + path + " b/" + path + "\n--- a/" + path + "\n+++ b/" + path + "\n";
    }

    // ---- changedPaths ----

    @Test
    void readsPathsFromEveryChunk() {
        List<String> paths = TypeRules.changedPaths(List.of(
                header("src/A.java") + header("src/B.java"), header("docs/c.md")));

        assertEquals(List.of("src/A.java", "src/B.java", "docs/c.md"), paths);
    }

    @Test
    void aRenameReportsTheNewPath() {
        assertEquals(List.of("new/Name.java"),
                TypeRules.changedPaths(List.of("diff --git a/old/Name.java b/new/Name.java\n")));
    }

    @Test
    void noHeadersMeansNoPaths() {
        assertTrue(TypeRules.changedPaths(List.of("just some text")).isEmpty());
    }

    // ---- fromPaths ----

    @Test
    void emptyPathsDecideNothing() {
        assertEquals(Optional.empty(), TypeRules.fromPaths(List.of()));
    }

    @Test
    void onlyDocsIsDocs() {
        assertEquals(Optional.of(ChangeType.DOCS), TypeRules.fromPaths(List.of("README.md", "docs/guide.txt")));
    }

    @Test
    void onlyTestsIsTest() {
        assertEquals(Optional.of(ChangeType.TEST),
                TypeRules.fromPaths(List.of("src/test/java/FooTest.java", "web/app.spec.ts")));
    }

    @Test
    void onlyBuildFilesIsChore() {
        assertEquals(Optional.of(ChangeType.CHORE),
                TypeRules.fromPaths(List.of("pom.xml", ".github/workflows/ci.yml", "Dockerfile")));
    }

    @Test
    void sourceMixedWithDocsLeavesTheDecisionToTheModel() {
        assertEquals(Optional.empty(), TypeRules.fromPaths(List.of("README.md", "src/main/java/A.java")));
    }

    @Test
    void sourceMixedWithTestsLeavesTheDecisionToTheModel() {
        assertEquals(Optional.empty(),
                TypeRules.fromPaths(List.of("src/main/java/A.java", "src/test/java/ATest.java")));
    }

    // ---- the individual classifiers ----

    @ParameterizedTest
    @ValueSource(strings = {"README.md", "docs/anything.png", "CHANGELOG.rst", "LICENSE", "guide.adoc"})
    void recognisesDocs(String path) {
        assertTrue(TypeRules.isDocs(path), path);
    }

    @ParameterizedTest
    @ValueSource(strings = {"src/main/java/Doc.java", "src/main/java/Readme.java"})
    void doesNotMistakeSourceForDocs(String path) {
        assertFalse(TypeRules.isDocs(path), path);
    }

    @ParameterizedTest
    @ValueSource(strings = {"src/test/java/A.java", "FooTest.java", "FooTests.java", "test_foo.py",
            "foo_test.go", "web/a.test.js", "web/a.spec.ts", "web/__tests__/a.js"})
    void recognisesTests(String path) {
        assertTrue(TypeRules.isTest(path), path);
    }

    @ParameterizedTest
    @ValueSource(strings = {"src/main/java/Contest.java", "src/main/java/Latest.java", "src/Protest.kt"})
    void doesNotMistakeWordsEndingInTestForTests(String path) {
        assertFalse(TypeRules.isTest(path), path);
    }

    @ParameterizedTest
    @ValueSource(strings = {"pom.xml", "cli/pom.xml", "package-lock.json", ".gitignore", ".pragent.properties",
            "docker-compose.yml", "Dockerfile", ".github/workflows/release.yml",
            "cli/.mvn/wrapper/maven-wrapper.properties"})
    void recognisesBuildAndConfigFiles(String path) {
        assertTrue(TypeRules.isBuildOrConfig(path), path);
    }

    @ParameterizedTest
    @ValueSource(strings = {"src/main/java/App.java", "src/main/resources/application.yaml"})
    void doesNotMistakeSourceAndAppConfigForBuildFiles(String path) {
        assertFalse(TypeRules.isBuildOrConfig(path), path);
    }

    @Test
    void fileNameTakesTheLastPathSegment() {
        assertEquals("c.txt", TypeRules.fileName("a/b/c.txt"));
        assertEquals("c.txt", TypeRules.fileName("c.txt"));
    }
}