package com.minigit.core;

import com.minigit.MinigitException;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * A commit node in the history DAG.
 *
 * <p>Serialized form:</p>
 * <pre>
 * tree &lt;hash&gt;
 * parent &lt;hash&gt;      (zero or more lines)
 * author Name &lt;email&gt; &lt;epoch-seconds&gt;
 *
 * commit message
 * </pre>
 */
public record Commit(String tree, List<String> parents, String author, long timestamp, String message) {

    public Commit {
        parents = List.copyOf(parents);
    }

    public static Commit read(ObjectStore store, String hash) {
        ObjectStore.StoredObject object = store.read(hash);
        if (object.type() != ObjectType.COMMIT) {
            throw new MinigitException(hash + " is not a commit");
        }
        return parse(object.content());
    }

    public static Commit parse(byte[] content) {
        String text = new String(content, StandardCharsets.UTF_8);
        int separator = text.indexOf("\n\n");
        String headerPart = separator < 0 ? text : text.substring(0, separator);
        String message = separator < 0 ? "" : text.substring(separator + 2);

        String tree = null;
        String author = null;
        long timestamp = 0;
        List<String> parents = new ArrayList<>();

        for (String line : headerPart.split("\n")) {
            if (line.startsWith("tree ")) {
                tree = line.substring("tree ".length()).trim();
            } else if (line.startsWith("parent ")) {
                parents.add(line.substring("parent ".length()).trim());
            } else if (line.startsWith("author ")) {
                String value = line.substring("author ".length());
                int lastSpace = value.lastIndexOf(' ');
                if (lastSpace < 0) {
                    throw new MinigitException("corrupt commit: bad author line");
                }
                author = value.substring(0, lastSpace);
                try {
                    timestamp = Long.parseLong(value.substring(lastSpace + 1));
                } catch (NumberFormatException e) {
                    throw new MinigitException("corrupt commit: bad timestamp", e);
                }
            }
        }

        if (tree == null || author == null) {
            throw new MinigitException("corrupt commit: missing tree or author");
        }
        return new Commit(tree, parents, author, timestamp, message);
    }

    public byte[] serialize() {
        StringBuilder text = new StringBuilder();
        text.append("tree ").append(tree).append('\n');
        for (String parent : parents) {
            text.append("parent ").append(parent).append('\n');
        }
        text.append("author ").append(author).append(' ').append(timestamp).append('\n');
        text.append('\n').append(message);
        return text.toString().getBytes(StandardCharsets.UTF_8);
    }
}
