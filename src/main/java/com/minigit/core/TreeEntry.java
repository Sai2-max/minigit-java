package com.minigit.core;

/**
 * One line in a tree object. Mode is {@code 100644} for files and {@code 40000} for directories.
 */
public record TreeEntry(String mode, ObjectType type, String hash, String name) {
}
