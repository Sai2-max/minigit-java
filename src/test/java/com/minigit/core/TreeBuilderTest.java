package com.minigit.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TreeBuilderTest {

    @TempDir
    Path temp;

    @Test
    void snapshotsNestedDirectoriesDeterministically() throws Exception {
        Files.writeString(temp.resolve("a.txt"), "alpha\n");
        Path source = Files.createDirectories(temp.resolve("src"));
        Files.writeString(source.resolve("b.txt"), "beta\n");

        ObjectStore store = new ObjectStore(temp.resolve(".minigit/objects"));
        TreeBuilder.Snapshot first = TreeBuilder.build(temp, store, true);
        TreeBuilder.Snapshot second = TreeBuilder.build(temp, store, true);

        assertEquals(first.rootTree(), second.rootTree());
        assertEquals(2, first.blobs().size());
        assertEquals("src/b.txt", first.blobs().keySet().stream()
                .filter(path -> path.endsWith("b.txt"))
                .findFirst()
                .orElseThrow());

        ObjectStore.StoredObject root = store.read(first.rootTree());
        assertEquals(ObjectType.TREE, root.type());
        List<TreeEntry> entries = Tree.parse(root.content());
        assertTrue(entries.stream().anyMatch(entry ->
                entry.name().equals("a.txt") && entry.type() == ObjectType.BLOB));
        assertTrue(entries.stream().anyMatch(entry ->
                entry.name().equals("src") && entry.type() == ObjectType.TREE));
    }

    @Test
    void changingAFileChangesTheRootTree() throws Exception {
        Files.writeString(temp.resolve("note.txt"), "one\n");
        ObjectStore store = new ObjectStore(temp.resolve(".minigit/objects"));
        String before = TreeBuilder.build(temp, store, false).rootTree();

        Files.writeString(temp.resolve("note.txt"), "two\n");
        String after = TreeBuilder.build(temp, store, false).rootTree();

        assertNotEquals(before, after);
    }

    @Test
    void ignoresRepositoryMetadataAndEmptyDirectories() throws Exception {
        Files.writeString(temp.resolve("keep.txt"), "keep\n");
        Files.createDirectories(temp.resolve("empty"));
        Path metadata = Files.createDirectories(temp.resolve(".minigit/objects"));
        Files.writeString(metadata.resolve("junk"), "not part of the snapshot");

        ObjectStore store = new ObjectStore(temp.resolve(".minigit/objects"));
        TreeBuilder.Snapshot snapshot = TreeBuilder.build(temp, store, true);
        Map<String, String> files = Workspace.flatten(store, snapshot.rootTree());

        assertTrue(files.containsKey("keep.txt"));
        assertFalse(files.containsKey(".minigit/objects/junk"));
        assertFalse(files.keySet().stream().anyMatch(path -> path.startsWith("empty")));
    }
}
