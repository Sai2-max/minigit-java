package com.minigit.core;

import com.minigit.MinigitException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Turns a working directory into a Merkle tree of blobs and tree objects.
 */
public final class TreeBuilder {

    private static final Set<String> EXCLUDED = Set.of(".minigit", ".git", "target");

    private TreeBuilder() {
    }

    /**
     * A snapshot has the root tree hash and every file path mapped to its blob hash.
     */
    public record Snapshot(String rootTree, Map<String, String> blobs) {
    }

    /**
     * Builds a snapshot. When {@code writeObjects} is true, blobs and trees are persisted in the
     * object store; otherwise the hashes are only computed (useful for status).
     */
    public static Snapshot build(Path workTree, ObjectStore store, boolean writeObjects) {
        Map<String, String> blobs = new TreeMap<>();
        String root = buildDirectory(workTree, workTree, store, writeObjects, blobs);
        return new Snapshot(root, Collections.unmodifiableMap(blobs));
    }

    private static String buildDirectory(Path root,
                                         Path directory,
                                         ObjectStore store,
                                         boolean writeObjects,
                                         Map<String, String> blobs) {
        List<Path> children;
        try (Stream<Path> stream = Files.list(directory)) {
            children = stream
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .toList();
        } catch (IOException e) {
            throw new MinigitException("could not read directory " + directory, e);
        }

        List<TreeEntry> entries = new ArrayList<>();
        for (Path child : children) {
            String name = child.getFileName().toString();
            if (EXCLUDED.contains(name) || Files.isSymbolicLink(child)) {
                continue;
            }
            if (Files.isDirectory(child)) {
                String childHash = buildDirectory(root, child, store, writeObjects, blobs);
                if (childHash != null) {
                    entries.add(new TreeEntry("40000", ObjectType.TREE, childHash, name));
                }
            } else if (Files.isRegularFile(child)) {
                byte[] content;
                try {
                    content = Files.readAllBytes(child);
                } catch (IOException e) {
                    throw new MinigitException("could not read file " + child, e);
                }
                String hash = ObjectStore.hashObject(ObjectType.BLOB, content);
                if (writeObjects) {
                    store.write(ObjectType.BLOB, content);
                }
                String relative = root.relativize(child).toString().replace('\\', '/');
                blobs.put(relative, hash);
                entries.add(new TreeEntry("100644", ObjectType.BLOB, hash, name));
            }
        }

        if (entries.isEmpty() && !directory.equals(root)) {
            return null;
        }
        byte[] treeContent = Tree.serialize(entries);
        String treeHash = ObjectStore.hashObject(ObjectType.TREE, treeContent);
        if (writeObjects) {
            store.write(ObjectType.TREE, treeContent);
        }
        return treeHash;
    }
}
