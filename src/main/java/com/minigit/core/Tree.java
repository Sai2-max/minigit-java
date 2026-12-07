package com.minigit.core;

import com.minigit.MinigitException;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Serializes and parses Merkle tree objects.
 *
 * <p>Each line is {@code <mode> <type> <hash>\t<name>}. Entries are sorted by name so that
 * the same directory contents always produce the same tree hash.</p>
 */
public final class Tree {

    private Tree() {
    }

    public static byte[] serialize(List<TreeEntry> entries) {
        List<TreeEntry> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparing(TreeEntry::name));
        StringBuilder text = new StringBuilder();
        for (TreeEntry entry : sorted) {
            text.append(entry.mode())
                    .append(' ')
                    .append(entry.type().id())
                    .append(' ')
                    .append(entry.hash())
                    .append('\t')
                    .append(entry.name())
                    .append('\n');
        }
        return text.toString().getBytes(StandardCharsets.UTF_8);
    }

    public static List<TreeEntry> parse(byte[] content) {
        String text = new String(content, StandardCharsets.UTF_8);
        List<TreeEntry> entries = new ArrayList<>();
        for (String line : text.split("\n")) {
            if (line.isEmpty()) {
                continue;
            }
            int firstSpace = line.indexOf(' ');
            int secondSpace = firstSpace < 0 ? -1 : line.indexOf(' ', firstSpace + 1);
            int tab = line.indexOf('\t');
            if (firstSpace < 0 || secondSpace < 0 || tab < 0 || tab < secondSpace) {
                throw new MinigitException("corrupt tree entry: " + line);
            }
            String mode = line.substring(0, firstSpace);
            String typeId = line.substring(firstSpace + 1, secondSpace);
            String hash = line.substring(secondSpace + 1, tab);
            String name = line.substring(tab + 1);
            if (name.isEmpty() || name.equals(".") || name.equals("..")
                    || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) {
                throw new MinigitException("unsafe tree entry name: " + name);
            }
            ObjectType type;
            try {
                type = ObjectType.fromId(typeId);
            } catch (IllegalArgumentException e) {
                throw new MinigitException("corrupt tree entry: " + line, e);
            }
            entries.add(new TreeEntry(mode, type, hash, name));
        }
        return entries;
    }
}
