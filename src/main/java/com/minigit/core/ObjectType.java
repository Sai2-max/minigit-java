package com.minigit.core;

/**
 * The three object kinds stored by MiniGit.
 */
public enum ObjectType {
    BLOB("blob"),
    TREE("tree"),
    COMMIT("commit");

    private final String id;

    ObjectType(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static ObjectType fromId(String id) {
        for (ObjectType type : values()) {
            if (type.id.equals(id)) {
                return type;
            }
        }
        throw new IllegalArgumentException("unknown object type: " + id);
    }
}
