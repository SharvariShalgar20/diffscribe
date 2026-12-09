package com.pragent.cli.git;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GitClientTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "https://github.com/SharvariShalgar20/diffscribe.git",
            "https://github.com/SharvariShalgar20/diffscribe",
            "git@github.com:SharvariShalgar20/diffscribe.git",
            "https://someuser:sometoken@github.com/SharvariShalgar20/diffscribe.git"
    })
    void parsesOwnerAndRepoFromCommonRemoteFormats(String url) {
        assertArrayEquals(new String[]{"SharvariShalgar20", "diffscribe"},
                GitClient.parseOwnerAndRepo(url));
    }

    @Test
    void rejectsNonGitHubUrls() {
        assertThrows(IllegalStateException.class,
                () -> GitClient.parseOwnerAndRepo("https://gitlab.com/owner/repo.git"));
    }

    @Test
    void rejectsUrlsMissingTheRepoPart() {
        assertThrows(IllegalStateException.class,
                () -> GitClient.parseOwnerAndRepo("https://github.com/onlyowner"));
    }

    @Test
    void toBranchNameStripsRemoteAndRefPrefixes() {
        assertEquals("main", GitClient.toBranchName("main"));
        assertEquals("main", GitClient.toBranchName("origin/main"));
        assertEquals("develop", GitClient.toBranchName("refs/heads/develop"));
        assertEquals("feature/x", GitClient.toBranchName("origin/feature/x"));
        assertEquals("feature/x", GitClient.toBranchName("feature/x"));
    }

    // ---- process handling (the run/execute fix) ----

    private static List<String> javaSource(Path dir, String fileName, String source) throws IOException {
        Files.writeString(dir.resolve(fileName), source);
        String exe = System.getProperty("os.name").toLowerCase().contains("win") ? "java.exe" : "java";
        return List.of(Path.of(System.getProperty("java.home"), "bin", exe).toString(), fileName);
    }

    @Test
    void largeOutputOnBothStreamsDoesNotDeadlock(@TempDir Path dir) throws Exception {
        List<String> cmd = javaSource(dir, "Big.java", """
                public class Big {
                    public static void main(String[] args) {
                        String line = "x".repeat(1023) + "\\n";
                        for (int i = 0; i < 2048; i++) {
                            System.err.print(line);
                            System.out.print(line);
                        }
                    }
                }
                """);

        // The old implementation hangs here forever, so fail after 60s instead of hanging the build.
        String out = assertTimeoutPreemptively(Duration.ofSeconds(60),
                () -> GitClient.execute(cmd, dir, Duration.ofSeconds(50)));

        assertEquals(2048 * 1024, out.length());
    }

    @Test
    void aCommandThatNeverFinishesIsKilledAfterTheTimeout(@TempDir Path dir) throws Exception {
        List<String> cmd = javaSource(dir, "Sleep.java", """
                public class Sleep {
                    public static void main(String[] args) throws Exception {
                        Thread.sleep(120000);
                    }
                }
                """);

        IOException e = assertTimeoutPreemptively(Duration.ofSeconds(30),
                () -> assertThrows(IOException.class,
                        () -> GitClient.execute(cmd, dir, Duration.ofSeconds(2))));

        assertTrue(e.getMessage().contains("timed out"));
    }

    @Test
    void failureReportsTheExitCodeAndStderr(@TempDir Path dir) throws Exception {
        List<String> cmd = javaSource(dir, "Fail.java", """
                public class Fail {
                    public static void main(String[] args) {
                        System.err.println("boom");
                        System.exit(3);
                    }
                }
                """);

        IOException e = assertThrows(IOException.class,
                () -> GitClient.execute(cmd, dir, Duration.ofSeconds(50)));

        assertTrue(e.getMessage().contains("(3)"), e.getMessage());
        assertTrue(e.getMessage().contains("boom"), e.getMessage());
    }

    @Test
    void outputIsDecodedAsUtf8NoMatterThePlatformDefault(@TempDir Path dir) throws Exception {
        // Writes the two UTF-8 bytes of the letter e-acute directly, bypassing any console encoding.
        List<String> cmd = javaSource(dir, "Utf8.java", """
                public class Utf8 {
                    public static void main(String[] args) throws Exception {
                        System.out.write(new byte[] {(byte) 0xC3, (byte) 0xA9});
                        System.out.flush();
                    }
                }
                """);

        assertEquals("\u00e9", GitClient.execute(cmd, dir, Duration.ofSeconds(50)));
    }

    // ---- real git ----

    private static boolean gitAvailable() {
        try {
            return new ProcessBuilder("git", "--version").start().waitFor() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    @Test
    void nonAsciiFileNamesComeBackReadable(@TempDir Path dir) throws Exception {
        Assumptions.assumeTrue(gitAvailable(), "git is not installed");
        Path file;
        try {
            file = dir.resolve("caf\u00e9.txt");
        } catch (InvalidPathException e) {
            Assumptions.abort("this file system cannot hold non-ASCII names");
            return;
        }

        GitClient git = new GitClient(dir);
        git.run(List.of("init"));
        git.run(List.of("config", "user.email", "test@example.com"));
        git.run(List.of("config", "user.name", "test"));
        git.run(List.of("config", "commit.gpgsign", "false"));
        Files.writeString(file, "h\u00e9llo\n");
        git.run(List.of("add", "."));
        git.run(List.of("commit", "-m", "add"));

        String numstat = git.run(List.of("show", "--numstat", "--format="));

        assertTrue(numstat.contains("caf\u00e9.txt"), numstat);
    }
}