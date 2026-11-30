package com.mcm;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * Publishes a finished championship to the results website (config {@code results.auto-publish}, default on): commits
 * only the results files ({@code mcc<N>.json}, {@code index.html}, {@code next.txt}) and pushes them to
 * {@code origin/main}. The GitHub Action then deploys the site.
 *
 * <ul>
 *   <li>Uses the git install and saved sign-in already on this PC; never prompts (a missing sign-in just fails and is logged).</li>
 *   <li>Never touches any other file: no stash, no rebase, no world files.</li>
 *   <li>If this PC is exactly one commit (the results) ahead of {@code origin/main}, that commit is pushed. Otherwise the
 *       same files are committed on top of {@code origin/main} with a private index and that commit is pushed, so the
 *       next normal {@code git pull} merges cleanly (both sides hold identical results files).</li>
 * </ul>
 * Runs on the results I/O thread, after the files are written.
 */
final class ResultsPublisher {
    private static final long TIMEOUT_S = 90;

    private ResultsPublisher() { }

    static void publish(Logger log, File resultsDir, List<String> fileNames, String message) {
        try {
            File root = repoRoot(resultsDir.getCanonicalFile());
            if (root == null) { log.info("Results website: not published (the server folder is not a git checkout)."); return; }
            List<String> paths = new ArrayList<>();
            for (String n : fileNames) {
                File f = new File(resultsDir, n).getCanonicalFile();
                if (f.isFile()) paths.add(root.toPath().relativize(f.toPath()).toString().replace('\\', '/'));
            }
            if (paths.isEmpty()) return;
            List<String> id = identity(root);

            // 1. local commit of just these paths (keeps the working tree clean for them, so later pulls work)
            run(root, null, cmd(paths, "git", "add", "--"));
            if (run(root, null, cmd(paths, "git", "diff", "--cached", "--quiet", "--")).code != 0) {
                List<String> c = new ArrayList<>(id);
                c.addAll(List.of("commit", "-q", "--only", "-m", message, "--"));
                c.addAll(paths);
                R r = run(root, null, c);
                if (r.code != 0) { log.warning("Results website: local commit failed: " + r.out); return; }
            }

            // 2. push
            R fetch = run(root, null, List.of("git", "fetch", "-q", "origin", "main"));
            if (fetch.code != 0) { log.warning("Results website: could not reach GitHub (" + fetch.out.trim() + "). Run tools/mcc_results/publish.bat later."); return; }
            String remote = run(root, null, List.of("git", "rev-parse", "origin/main")).out.trim();
            String headParent = run(root, null, List.of("git", "rev-parse", "HEAD^")).out.trim();
            String toPush;
            if (remote.equals(run(root, null, List.of("git", "rev-parse", "HEAD")).out.trim())) {
                log.info("Results website: already up to date.");
                return;
            } else if (remote.equals(headParent)) {
                toPush = "HEAD";
            } else {
                toPush = commitOnRemote(root, paths, message, id, remote);
                if (toPush == null) { log.warning("Results website: could not build the results commit. Run tools/mcc_results/publish.bat later."); return; }
            }
            R push = run(root, null, List.of("git", "push", "-q", "origin", toPush + ":refs/heads/main"));
            if (push.code != 0) {
                log.warning("Results website: push failed (" + push.out.trim() + "). Run tools/mcc_results/publish.bat later.");
                return;
            }
            log.info("Results website: published " + String.join(", ", paths) + ". The site updates in about a minute.");
        } catch (Throwable t) {
            log.warning("Results website: publish failed: " + t + ". Run tools/mcc_results/publish.bat later.");
        }
    }

    /** Builds origin/main + these files as a new commit using a private index (the real index and working tree are untouched). */
    private static String commitOnRemote(File root, List<String> paths, String message, List<String> id, String remote) throws Exception {
        Path idx = Files.createTempFile("mcc-results-index", "");
        Files.delete(idx); // git creates it; an empty file is not a valid index
        try {
            Map<String, String> env = Map.of("GIT_INDEX_FILE", idx.toString());
            if (run(root, env, List.of("git", "read-tree", remote)).code != 0) return null;
            for (String p : paths) {
                String blob = run(root, null, List.of("git", "hash-object", "-w", "--", p)).out.trim();
                if (blob.isEmpty() || run(root, env, List.of("git", "update-index", "--add", "--cacheinfo", "100644," + blob + "," + p)).code != 0) return null;
            }
            String tree = run(root, env, List.of("git", "write-tree")).out.trim();
            if (tree.equals(run(root, null, List.of("git", "rev-parse", remote + "^{tree}")).out.trim())) return remote; // nothing new
            List<String> c = new ArrayList<>(id);
            c.addAll(List.of("commit-tree", tree, "-p", remote, "-m", message));
            R r = run(root, null, c);
            return r.code == 0 ? r.out.trim() : null;
        } finally {
            Files.deleteIfExists(idx);
        }
    }

    /** "git" plus a fallback author when this PC has no git identity set. */
    private static List<String> identity(File root) throws Exception {
        List<String> g = new ArrayList<>(List.of("git"));
        if (run(root, null, List.of("git", "config", "user.name")).out.isBlank()) g.addAll(List.of("-c", "user.name=MCC Results"));
        if (run(root, null, List.of("git", "config", "user.email")).out.isBlank()) g.addAll(List.of("-c", "user.email=mcc-results@localhost"));
        return g;
    }

    private static File repoRoot(File start) {
        for (File f = start.getAbsoluteFile(); f != null; f = f.getParentFile()) {
            if (new File(f, ".git").exists()) return f;
        }
        return null;
    }

    private static List<String> cmd(List<String> rest, String... head) {
        List<String> l = new ArrayList<>(List.of(head));
        l.addAll(rest);
        return l;
    }

    private record R(int code, String out) { }

    private static R run(File dir, Map<String, String> env, List<String> command) throws IOException, InterruptedException {
        Path out = Files.createTempFile("mcc-results-git", ".out");
        Path err = Files.createTempFile("mcc-results-git", ".err");
        try {
            ProcessBuilder pb = new ProcessBuilder(command).directory(dir)
                    .redirectOutput(out.toFile()).redirectError(err.toFile())
                    .redirectInput(ProcessBuilder.Redirect.from(new File(System.getProperty("os.name", "").startsWith("Windows") ? "NUL" : "/dev/null")));
            Map<String, String> e = pb.environment();
            e.put("GIT_TERMINAL_PROMPT", "0");      // never wait for a username/password
            e.put("GCM_INTERACTIVE", "never");      // Git Credential Manager: no sign-in window
            if (env != null) e.putAll(env);
            Process p = pb.start();
            if (!p.waitFor(TIMEOUT_S, TimeUnit.SECONDS)) { p.destroyForcibly(); return new R(-1, "timed out"); }
            String o = new String(Files.readAllBytes(out), StandardCharsets.UTF_8);
            // stdout is the value (hashes etc.); stderr (warnings) only matters when the command failed
            if (p.exitValue() != 0) o = o + new String(Files.readAllBytes(err), StandardCharsets.UTF_8);
            return new R(p.exitValue(), o);
        } finally {
            Files.deleteIfExists(out);
            Files.deleteIfExists(err);
        }
    }
}
