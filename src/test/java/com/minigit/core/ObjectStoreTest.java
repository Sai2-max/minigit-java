package com.minigit.core;

import com.minigit.MinigitException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ObjectStoreTest {

    @TempDir
    Path temp;

    @Test
    void hashMatchesAnIndependentSha256Computation() throws Exception {
        byte[] content = "hello minigit\n".getBytes(StandardCharsets.UTF_8);
        byte[] header = "blob 14\u0000".getBytes(StandardCharsets.US_ASCII);

        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update(header);
        digest.update(content);
        String expected = HexFormat.of().formatHex(digest.digest());

        assertEquals(expected, ObjectStore.hashObject(ObjectType.BLOB, content));
    }

    @Test
    void storesAndReadsAnObject() {
        ObjectStore store = new ObjectStore(temp.resolve("objects"));
        byte[] content = "first line\nsecond line\n".getBytes(StandardCharsets.UTF_8);

        String hash = store.write(ObjectType.BLOB, content);

        assertEquals(64, hash.length());
        assertTrue(store.exists(hash));
        ObjectStore.StoredObject object = store.read(hash);
        assertEquals(ObjectType.BLOB, object.type());
        assertArrayEquals(content, object.content());
    }

    @Test
    void sameContentProducesSameHashAndDifferentContentDoesNot() {
        ObjectStore store = new ObjectStore(temp.resolve("objects"));
        byte[] content = "stable\n".getBytes(StandardCharsets.UTF_8);

        String first = store.write(ObjectType.BLOB, content);
        String second = store.write(ObjectType.BLOB, content);
        String different = store.write(ObjectType.BLOB, "changed\n".getBytes(StandardCharsets.UTF_8));

        assertEquals(first, second);
        assertFalse(first.equals(different));
    }

    @Test
    void rejectsObjectIdsThatAreNotSha256Hex() {
        ObjectStore store = new ObjectStore(temp.resolve("objects"));

        assertThrows(MinigitException.class, () -> store.read("../../etc/passwd"));
        assertThrows(MinigitException.class, () -> store.read("abc123"));
        assertThrows(MinigitException.class, () -> store.read(null));
    }
}
