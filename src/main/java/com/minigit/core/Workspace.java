package com.minigit.core;

import com.minigit.MinigitException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Operations on the working tree: flattening trees, comparing snapshots and restoring files.
 */
public final class Workspace {

    private Workspace() {
    }

    public record Status(List<String> added, List<String> modified, List<String> deleted) {
        public boolean isClean() {
            return added.isEmpty() && modified.isEmpty() && deleted.isEmpty();
        }
    }

    /**
     * Flattens a tree recursively into a sorted map of relative path to blob hash.
     */
    public static Map<String, String> flatten(ObjectStore store, String treeHash) {
        Map<String, String> files = new TreeMap<>();
        if (treeHash != null) {
            flattenInto(store, treeHash, "", files, new HashSet<>());
        }
        return files;
    }

    private static void flattenInto(ObjectStore store,
                                    String treeHash,
                                    String prefix,
                                    Map<String, String> files,
                                    Set<String> ancestors) {
        if (!ancestors.add(treeHash)) {
            throw new MinigitException("cycle detected in tree " + treeHash);
        }
        ObjectStore.StoredObject object = store.read(treeHash);
        if (object.type() != ObjectType.TREE) {
            throw new MinigitException(treeHash + " is not a tree");
        }
        for (TreeEntry entry : Tree.parse(object.content())) {
            String path = prefix.isEmpty() ? entry.name() : prefix + "/" + entry.name();
            if (entry.type() == ObjectType.TREE) {
                flattenInto(store, entry.hash(), path, files, ancestors);
            } else {
                files.put(path, entry.hash());
            }
        }
        ancestors.remove(treeHash);
    }

    public static Status compare(Map<String, String> base, Map<String, String> current) {
        List<String> added = new ArrayList<>();
        List<String> modified = new ArrayList<>();
        List<String> deleted = new ArrayList<>();

        for (Map.Entry<String, String> entry : current.entrySet()) {
            if (!base.containsKey(entry.getKey())) {
                added.add(entry.getKey());
            } else if (!base.get(entry.getKey()).equals(entry.getValue())) {
                modified.add(entry.getKey());
            }
        }
        for (String path : base.keySet()) {
            if (!current.containsKey(path)) {
                deleted.add(path);
            }
        }
        return new Status(added, modified, deleted);
    }

    /**
     * Makes the working tree match {@code target}. Files tracked by {@code current} but missing
     * from {@code target} are deleted; untracked files are left alone.
     */
    public static void restore(Path workTree,
                               ObjectStore store,
                               Map<String, String> current,
                               Map<String, String> target) {
        for (Map.Entry<String, String> entry : target.entrySet()) {
            Path file = safeResolve(workTree, entry.getKey());
            ObjectStore.StoredObject blob = store.read(entry.getValue());
            if (blob.type() != ObjectType.BLOB) {
                throw new MinigitException(entry.getValue() + " is not a blob");
            }
            try {
                Files.createDirectories(file.getParent());
                Files.write(file, blob.content());
            } catch (IOException e) {
                throw new MinigitException("could not restore " + entry.getKey(), e);
            }
        }

        for (String path : current.keySet()) {
            if (target.containsKey(path)) {
                continue;
            }
            Path file = safeResolve(workTree, path);
            try {
                Files.deleteIfExists(file);
                Path parent = file.getParent();
                while (parent != null && !parent.equals(workTree) && isEmptyDirectory(parent)) {
                    Files.delete(parent);
                    parent = parent.getParent();
                }
            } catch (IOException e) {
                throw new MinigitException("could not remove " + path, e);
            }
        }
    }

    private static Path safeResolve(Path root, String relative) {
        Path file = root.resolve(relative).normalize();
        if (!file.startsWith(root)) {
            throw new MinigitException("unsafe path: " + relative);
        }
        return file;
    }

    private static boolean isEmptyDirectory(Path directory) {
        try (var stream = Files.list(directory)) {
            return stream.findAny().isEmpty();
        } catch (IOException e) {
            return false;
        }
    }
}
