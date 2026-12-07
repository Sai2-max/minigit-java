package com.minigit.core;

import com.minigit.MinigitException;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Line-by-line diff using the classic longest-common-subsequence dynamic program.
 */
public final class Diff {

    private static final int MAX_LINES = 2_000;

    private Diff() {
    }

    public static boolean isBinary(byte[] content) {
        int limit = Math.min(content.length, 8_000);
        for (int i = 0; i < limit; i++) {
            if (content[i] == 0) {
                return true;
            }
        }
        return false;
    }

    public static String render(String oldLabel, String newLabel, byte[] oldContent, byte[] newContent) {
        if (isBinary(oldContent) || isBinary(newContent)) {
            return "Binary files " + oldLabel + " and " + newLabel + " differ\n";
        }

        List<String> a = lines(oldContent);
        List<String> b = lines(newContent);
        if (a.size() > MAX_LINES || b.size() > MAX_LINES) {
            throw new MinigitException("files are too large to diff (limit " + MAX_LINES + " lines)");
        }

        int n = a.size();
        int m = b.size();
        int[][] lcs = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                if (a.get(i).equals(b.get(j))) {
                    lcs[i][j] = lcs[i + 1][j + 1] + 1;
                } else {
                    lcs[i][j] = Math.max(lcs[i + 1][j], lcs[i][j + 1]);
                }
            }
        }

        List<String> output = new ArrayList<>();
        output.add("--- " + oldLabel);
        output.add("+++ " + newLabel);

        int i = 0;
        int j = 0;
        while (i < n && j < m) {
            if (a.get(i).equals(b.get(j))) {
                output.add(" " + a.get(i));
                i++;
                j++;
            } else if (lcs[i + 1][j] >= lcs[i][j + 1]) {
                output.add("-" + a.get(i));
                i++;
            } else {
                output.add("+" + b.get(j));
                j++;
            }
        }
        while (i < n) {
            output.add("-" + a.get(i));
            i++;
        }
        while (j < m) {
            output.add("+" + b.get(j));
            j++;
        }

        return String.join("\n", output) + "\n";
    }

    public static List<String> lines(byte[] content) {
        String text = new String(content, StandardCharsets.UTF_8);
        List<String> lines = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                lines.add(text.substring(start, i));
                start = i + 1;
            }
        }
        if (start < text.length()) {
            lines.add(text.substring(start));
        }
        return lines;
    }
}
