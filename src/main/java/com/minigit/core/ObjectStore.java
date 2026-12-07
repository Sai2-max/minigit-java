package com.minigit.core;

import com.minigit.MinigitException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.regex.Pattern;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Content-addressable object storage.
 *
 * <p>Every object is stored as {@code <type> <size>\0<content>}, compressed with zlib and
 * named by the SHA-256 of the uncompressed header plus content. This is the same idea as
 * Git, just with SHA-256 instead of SHA-1.</p>
 */
public final class ObjectStore {

    private static final Pattern OBJECT_ID = Pattern.compile("[0-9a-f]{64}");

    private final Path objectsDir;

    public ObjectStore(Path objectsDir) {
        this.objectsDir = objectsDir;
    }

    public record StoredObject(ObjectType type, byte[] content) {
    }

    /**
     * Hashes an object exactly the way {@link #write(ObjectType, byte[])} stores it.
     */
    public static String hashObject(ObjectType type, byte[] content) {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
        digest.update(header(type, content.length));
        digest.update(content);
        return HexFormat.of().formatHex(digest.digest());
    }

    private static byte[] header(ObjectType type, int size) {
        return (type.id() + " " + size + "\u0000").getBytes(StandardCharsets.US_ASCII);
    }

    /**
     * Writes an object and returns its content hash. Writing the same content twice is a no-op.
     */
    public String write(ObjectType type, byte[] content) {
        String hash = hashObject(type, content);
        Path target = pathFor(hash);
        if (Files.exists(target)) {
            return hash;
        }
        try {
            Files.createDirectories(target.getParent());
            Path temp = Files.createTempFile(target.getParent(), "obj-", ".tmp");
            try (OutputStream out = new DeflaterOutputStream(Files.newOutputStream(temp))) {
                out.write(header(type, content.length));
                out.write(content);
            }
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new MinigitException("could not write object " + hash, e);
        }
        return hash;
    }

    public StoredObject read(String hash) {
        Path path = pathFor(hash);
        if (!Files.isRegularFile(path)) {
            throw new MinigitException("object not found: " + hash);
        }
        try (InputStream in = new InflaterInputStream(Files.newInputStream(path))) {
            byte[] all = in.readAllBytes();
            int nul = 0;
            while (nul < all.length && all[nul] != 0) {
                nul++;
            }
            if (nul == all.length) {
                throw new MinigitException("corrupt object " + hash + ": missing header");
            }
            String header = new String(all, 0, nul, StandardCharsets.US_ASCII);
            String[] parts = header.split(" ", 2);
            if (parts.length != 2) {
                throw new MinigitException("corrupt object " + hash + ": bad header");
            }
            ObjectType type;
            int size;
            try {
                type = ObjectType.fromId(parts[0]);
                size = Integer.parseInt(parts[1]);
            } catch (RuntimeException e) {
                throw new MinigitException("corrupt object " + hash + ": bad header", e);
            }
            int start = nul + 1;
            int length = all.length - start;
            if (length != size) {
                throw new MinigitException("corrupt object " + hash + ": size mismatch");
            }
            return new StoredObject(type, Arrays.copyOfRange(all, start, all.length));
        } catch (IOException e) {
            throw new MinigitException("could not read object " + hash, e);
        }
    }

    public boolean exists(String hash) {
        return Files.isRegularFile(pathFor(hash));
    }

    /**
     * Resolves an object id to its sharded path, rejecting anything that is not a 64-char hex id.
     */
    public Path pathFor(String hash) {
        if (hash == null || !OBJECT_ID.matcher(hash).matches()) {
            throw new MinigitException("invalid object id: " + hash);
        }
        return objectsDir.resolve(hash.substring(0, 2)).resolve(hash.substring(2));
    }
}
