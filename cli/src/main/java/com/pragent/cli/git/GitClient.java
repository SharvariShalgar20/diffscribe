package com.pragent.cli.git;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Thin wrapper around shelling out to the system `git` binary.
 *
 * We shell out rather than use a pure-Java git library (e.g. JGit) so that
 * the diff we extract is exactly what your actual git config would produce -
 * same diff algorithm, same .gitattributes handling. The tradeoff is this
 * requires `git` to be installed and on PATH, which is a safe assumption for
 * a developer tool.
 */
public class GitClient {

    private final Path repoDir;

    public GitClient(Path repoDir) {
        this.repoDir = repoDir;
    }

    /**
     * Resolves the actual top-level directory of the git repo containing
     * {@code startDir}, and returns a GitClient rooted there.
     *
     * This matters because `git diff --numstat` always reports paths
     * relative to the repo root, regardless of cwd - but a later
     * `git diff -- <path>` interprets pathspecs relative to cwd. If we ran
     * commands from an arbitrary subdirectory (e.g. this CLI invoked from
     * cli/ inside a larger repo), root-relative paths from numstat wouldn't
     * match anything from that subdirectory, and the diff would silently
     * come back empty. Always operating from the resolved root avoids that
     * mismatch entirely.
     */
    public static GitClient forRepoContaining(Path startDir) throws IOException, InterruptedException {
        GitClient probe = new GitClient(startDir);
        String topLevel = probe.run(List.of("rev-parse", "--show-toplevel")).strip();
        return new GitClient(Path.of(topLevel));
    }

    private static final Duration GIT_TIMEOUT = Duration.ofSeconds(30);

    public String run(List<String> args) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>();
        command.add("git");
        // Print non-ASCII file names as they are. By default git quotes them as octal
        // escapes ("caf\303\251.txt"), which then match nothing when used as a pathspec.
        command.add("-c");
        command.add("core.quotepath=false");
        command.addAll(args);
        return execute(command, repoDir, GIT_TIMEOUT);
    }

    /**
     * Runs a command and returns its stdout as UTF-8. Both streams are drained at the
     * same time, so a chatty stderr can no longer block us, and the timeout really applies.
     */
    static String execute(List<String> command, Path dir, Duration timeout)
            throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.directory(dir.toFile());
        Process process = pb.start();
        process.getOutputStream().close(); // git never needs input; don't leave stdin open

        CompletableFuture<String> stdout = readAsync(process.getInputStream());
        CompletableFuture<String> stderr = readAsync(process.getErrorStream());

        boolean finished;
        try {
            finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            process.destroyForcibly();
            throw e;
        }
        if (!finished) {
            process.destroyForcibly();
            throw new IOException("git command timed out: " + String.join(" ", command));
        }

        String out = await(stdout);
        String err = await(stderr);
        if (process.exitValue() != 0) {
            throw new IOException("git command failed (" + process.exitValue() + "): "
                    + String.join(" ", command) + "\n" + err);
        }
        return out;
    }

    private static CompletableFuture<String> readAsync(InputStream in) {
        return CompletableFuture.supplyAsync(() -> {
            try (in) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }, task -> {
            Thread t = new Thread(task, "git-output-reader");
            t.setDaemon(true); // never keeps the JVM alive
            t.start();
        });
    }

    private static String await(CompletableFuture<String> future) throws IOException {
        try {
            return future.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof UncheckedIOException io) {
                throw io.getCause();
            }
            throw e;
        }
    }

    public String getCurrentBranch() throws IOException, InterruptedException {
        return run(List.of("rev-parse", "--abbrev-ref", "HEAD")).strip();
    }

    /**
     * Parses the owner and repo name out of the 'origin' remote URL.
     * Handles both SSH (git@github.com:owner/repo.git) and HTTPS
     * (https://github.com/owner/repo.git) remote URL formats.
     */
    public String[] getRemoteOwnerAndRepo() throws IOException, InterruptedException {
        return parseOwnerAndRepo(run(List.of("remote", "get-url", "origin")).strip());
    }

    static String[] parseOwnerAndRepo(String remoteUrl) {
        String cleaned = remoteUrl;
        if (cleaned.endsWith(".git")) {
            cleaned = cleaned.substring(0, cleaned.length() - 4);
        }

        String path;
        if (cleaned.startsWith("git@")) {
            int colonIndex = cleaned.indexOf(':');
            path = cleaned.substring(colonIndex + 1);
        } else {
            int hostIndex = cleaned.indexOf("github.com/");
            if (hostIndex == -1) {
                throw new IllegalStateException("Remote URL doesn't look like a GitHub URL: " + remoteUrl);
            }
            path = cleaned.substring(hostIndex + "github.com/".length());
        }

        String[] parts = path.split("/", 2);
        if (parts.length != 2) {
            throw new IllegalStateException("Could not parse owner/repo from remote URL: " + remoteUrl);
        }
        return parts; // [owner, repo]
    }

    public java.nio.file.Path getRepoRoot() {
        return repoDir;
    }

    /** True if the branch exists on the 'origin' remote (needs network access). */
    public boolean remoteBranchExists(String branch) throws IOException, InterruptedException {
        return !run(List.of("ls-remote", "--heads", "origin", "refs/heads/" + branch)).isBlank();
    }

    /** "origin/main" or "refs/heads/main" becomes "main". GitHub's API wants a plain branch name. */
    public static String toBranchName(String ref) {
        String r = ref.strip();
        if (r.startsWith("refs/heads/")) {
            r = r.substring("refs/heads/".length());
        }
        if (r.startsWith("origin/")) {
            r = r.substring("origin/".length());
        }
        return r;
    }
}
