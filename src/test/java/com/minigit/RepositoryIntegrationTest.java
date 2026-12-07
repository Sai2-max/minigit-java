package com.minigit;

import com.minigit.core.Commit;
import com.minigit.core.ObjectType;
import com.minigit.core.Repository;
import com.minigit.core.TreeBuilder;
import com.minigit.core.Workspace;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RepositoryIntegrationTest {

    @TempDir
    Path temp;

    private Repository init() {
        Repository repository = Repository.init(temp);
        repository.setConfig("user.name", "Test User");
        repository.setConfig("user.email", "test@example.com");
        return repository;
    }

    private String commit(Repository repository, String message) {
        TreeBuilder.Snapshot snapshot =
                TreeBuilder.build(repository.workTree(), repository.objectStore(), true);
        String parent = repository.headCommit();
        Commit commit = new Commit(snapshot.rootTree(),
                parent == null ? List.of() : List.of(parent),
                repository.author(), 1_000L, message);
        String hash = repository.objectStore().write(ObjectType.COMMIT, commit.serialize());
        repository.updateCurrentBranch(hash);
        return hash;
    }

    @Test
    void initCreatesTheExpectedLayout() {
        Repository repository = init();

        assertTrue(Files.isDirectory(temp.resolve(".minigit/objects")));
        assertTrue(Files.isDirectory(temp.resolve(".minigit/refs/heads")));
        assertNull(repository.headCommit());
        assertEquals("main", repository.currentBranch());
        assertEquals("Test User <test@example.com>", repository.author());
    }

    @Test
    void commitAndStatusWorkflow() throws Exception {
        Repository repository = init();
        Files.writeString(temp.resolve("hello.txt"), "hello\n");
        String first = commit(repository, "first commit");

        assertEquals(first, repository.headCommit());
        assertEquals("main", repository.currentBranch());
        Commit parsed = Commit.read(repository.objectStore(), first);
        assertEquals("first commit", parsed.message());
        assertEquals(List.of(), parsed.parents());

        Files.writeString(temp.resolve("hello.txt"), "hello world\n");
        Files.writeString(temp.resolve("new.txt"), "new\n");

        Map<String, String> headFiles =
                Workspace.flatten(repository.objectStore(), parsed.tree());
        TreeBuilder.Snapshot working =
                TreeBuilder.build(temp, repository.objectStore(), false);
        Workspace.Status status = Workspace.compare(headFiles, working.blobs());

        assertTrue(status.modified().contains("hello.txt"));
        assertTrue(status.added().contains("new.txt"));
        assertTrue(status.deleted().isEmpty());

        String second = commit(repository, "second commit");
        assertEquals(first, Commit.read(repository.objectStore(), second).parents().get(0));
    }

    @Test
    void branchCheckoutRestoresFiles() throws Exception {
        Repository repository = init();
        Files.writeString(temp.resolve("file.txt"), "main\n");
        commit(repository, "main commit");

        repository.writeRef("feature", repository.headCommit());
        assertEquals(List.of("feature", "main"), repository.branches());

        repository.setHeadToBranch("feature");
        Files.writeString(temp.resolve("file.txt"), "feature\n");
        String featureCommit = commit(repository, "feature commit");
        assertEquals("feature", repository.currentBranch());

        Commit mainCommit = Commit.read(repository.objectStore(), repository.readRef("main"));
        Map<String, String> current = Workspace.flatten(repository.objectStore(),
                Commit.read(repository.objectStore(), featureCommit).tree());
        Map<String, String> target =
                Workspace.flatten(repository.objectStore(), mainCommit.tree());
        Workspace.restore(temp, repository.objectStore(), current, target);
        repository.setHeadToBranch("main");

        assertEquals("main\n", Files.readString(temp.resolve("file.txt")));
        assertEquals(repository.readRef("main"), repository.headCommit());
    }
}
