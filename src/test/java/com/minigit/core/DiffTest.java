package com.minigit.core;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiffTest {

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void showsRemovedAndAddedLines() {
        String diff = Diff.render("a", "b",
                bytes("one\ntwo\nthree\n"),
                bytes("one\nthree\nfour\n"));

        assertTrue(diff.contains("--- a"));
        assertTrue(diff.contains("+++ b"));
        assertTrue(diff.contains("-two"));
        assertTrue(diff.contains("+four"));
        assertTrue(diff.contains(" one"));
        assertTrue(diff.contains(" three"));
        assertFalse(diff.contains("-one"));
    }

    @Test
    void identicalContentHasNoChangedLines() {
        String diff = Diff.render("a", "b", bytes("same\n"), bytes("same\n"));

        assertTrue(diff.lines().allMatch(line ->
                line.startsWith("---") || line.startsWith("+++") || line.startsWith(" ")));
    }

    @Test
    void detectsBinaryContent() {
        byte[] binary = new byte[]{0, 1, 2};

        assertTrue(Diff.isBinary(binary));
        assertTrue(Diff.render("a", "b", binary, binary).contains("Binary files"));
    }
}
