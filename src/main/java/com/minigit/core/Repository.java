package com.minigit.core;

import com.minigit.MinigitException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * A MiniGit repository rooted at a working directory that contains a {@code .minigit} folder.
 */
public final class Repository {

    private static final Pattern BRANCH_NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]*");
    private static final String HEAD_PREFIX = "ref: refs/heads/";

    private final Path workTree;
    private final Path minigitDir;
    private final ObjectStore objectStore;
    private final Properties config = new Properties();

    private Repository(Path workTree) {
        this.workTree = workTree;
        this.minigitDir = workTree.resolve(".minigit");
        this.objectStore = new ObjectStore(minigitDir.resolve("objects"));
        loadConfig();
    }

    public static Repository init(Path directory) {
        Path work = directory.toAbsolutePath().normalize();
        Path minigit = work.resolve(".minigit");
        if (Files.exists(minigit)) {
            throw new MinigitException("repository already exists at " + work);
        }
        try {
            Files.createDirectories(minigit.resolve("objects"));
            Files.createDirectories(minigit.resolve("refs").resolve("heads"));
            Files.writeString(minigit.resolve("HEAD"), HEAD_PREFIX + "main\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new MinigitException("could not initialize repository in " + work, e);
        }

        Repository repository = new Repository(work);
        String user = System.getProperty("user.name", "unknown");
        repository.config.setProperty("user.name", user);
        repository.config.setProperty("user.email", user + "@localhost");
        repository.saveConfig();
        return repository;
    }

    public static Repository open(Path start) {
        Path current = start.toAbsolutePath().normalize();
        while (current != null) {
            if (Files.isDirectory(current.resolve(".minigit"))) {
                return new Repository(current);
            }
            current = current.getParent();
        }
        throw new MinigitException("not a minigit repository (or any parent up to root)");
    }

    private void loadConfig() {
        Path file = minigitDir.resolve("config");
        if (!Files.isRegularFile(file)) {
            return;
        }
        try (InputStream in = Files.newInputStream(file)) {
            config.load(in);
        } catch (IOException e) {
            throw new MinigitException("could not read repository config", e);
        }
    }

    public void saveConfig() {
        Path file = minigitDir.resolve("config");
        try (OutputStream out = Files.newOutputStream(file)) {
            config.store(out, "MiniGit repository configuration");
        } catch (IOException e) {
            throw new MinigitException("could not save repository config", e);
        }
    }

    public String author() {
        return config.getProperty("user.name") + " <" + config.getProperty("user.email") + ">";
    }

    public String config(String key) {
        return config.getProperty(key);
    }

    public void setConfig(String key, String value) {
        config.setProperty(key, value);
        saveConfig();
    }

    /**
     * Returns the commit that HEAD points to, or {@code null} on an unborn branch.
     */
    public String headCommit() {
        String head = readHead();
        if (head.startsWith(HEAD_PREFIX)) {
            String branch = head.substring(HEAD_PREFIX.length());
            return readRef(branch);
        }
        return head.isEmpty() ? null : head;
    }

    public String currentBranch() {
        String head = readHead();
        if (head.startsWith(HEAD_PREFIX)) {
            return head.substring(HEAD_PREFIX.length());
        }
        return null;
    }

    private String readHead() {
        try {
            return Files.readString(minigitDir.resolve("HEAD"), StandardCharsets.UTF_8).trim();
        } catch (IOException e) {
            throw new MinigitException("could not read HEAD", e);
        }
    }

    public void setHeadToBranch(String branch) {
        validateBranchName(branch);
        try {
            Files.writeString(minigitDir.resolve("HEAD"), HEAD_PREFIX + branch + "\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new MinigitException("could not update HEAD", e);
        }
    }

    public void updateCurrentBranch(String commitHash) {
        String branch = currentBranch();
        if (branch == null) {
            throw new MinigitException("HEAD is detached");
        }
        writeRef(branch, commitHash);
    }

    public String readRef(String branch) {
        validateBranchName(branch);
        Path ref = minigitDir.resolve("refs/heads").resolve(branch);
        if (!Files.isRegularFile(ref)) {
            return null;
        }
        try {
            String value = Files.readString(ref, StandardCharsets.UTF_8).trim();
            return value.isEmpty() ? null : value;
        } catch (IOException e) {
            throw new MinigitException("could not read branch " + branch, e);
        }
    }

    public void writeRef(String branch, String commitHash) {
        validateBranchName(branch);
        try {
            Path heads = minigitDir.resolve("refs/heads");
            Files.createDirectories(heads);
            Files.writeString(heads.resolve(branch), commitHash + "\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new MinigitException("could not write branch " + branch, e);
        }
    }

    public boolean branchExists(String branch) {
        validateBranchName(branch);
        return Files.isRegularFile(minigitDir.resolve("refs/heads").resolve(branch));
    }

    public List<String> branches() {
        Path heads = minigitDir.resolve("refs/heads");
        if (!Files.isDirectory(heads)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.list(heads)) {
            return stream
                    .filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new MinigitException("could not list branches", e);
        }
    }

    private void validateBranchName(String branch) {
        if (branch == null || branch.contains("..") || !BRANCH_NAME.matcher(branch).matches()) {
            throw new MinigitException("invalid branch name: " + branch);
        }
    }

    public Path workTree() {
        return workTree;
    }

    public Path minigitDir() {
        return minigitDir;
    }

    public ObjectStore objectStore() {
        return objectStore;
    }
}
