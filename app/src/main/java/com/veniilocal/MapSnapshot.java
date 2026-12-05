package com.veniilocal;

import java.io.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Local, bounded snapshot of decoded raw grid bytes. Not a live robot map. */
public final class MapSnapshot {
    private static final int MAGIC = 0x4B4D5031; // KMP1
    private static final int MAX_CELLS = 4 * 1024 * 1024;
    public final int width, height;
    public final long savedAt;
    public final byte[] cells;

    public MapSnapshot(int width, int height, long savedAt, byte[] cells) {
        if (width < 1 || height < 1 || (long)width * height > MAX_CELLS
                || cells == null || cells.length != (long)width * height || savedAt < 0)
            throw new IllegalArgumentException("Dimensions ou données de grille invalides");
        this.width = width;
        this.height = height;
        this.savedAt = savedAt;
        this.cells = cells.clone();
    }

    private static byte[] digest(int width, int height, long savedAt, byte[] cells) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update(java.nio.ByteBuffer.allocate(16).putInt(width).putInt(height)
                    .putLong(savedAt).array());
            return sha.digest(cells);
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    public void write(OutputStream output) throws IOException {
        DataOutputStream out = new DataOutputStream(output);
        out.writeInt(MAGIC);
        out.writeInt(width);
        out.writeInt(height);
        out.writeLong(savedAt);
        out.write(cells);
        out.write(digest(width, height, savedAt, cells));
        out.flush();
    }

    public static MapSnapshot read(InputStream input) throws IOException {
        DataInputStream in = new DataInputStream(input);
        if (in.readInt() != MAGIC) throw new IOException("Format de sauvegarde inconnu");
        int width = in.readInt(), height = in.readInt();
        long savedAt = in.readLong();
        long count = (long)width * height;
        if (width <= 0 || height <= 0 || count > MAX_CELLS || savedAt < 0)
            throw new IOException("En-tête de grille invalide");
        byte[] cells = new byte[(int)count];
        in.readFully(cells);
        byte[] expected = new byte[32];
        in.readFully(expected);
        if (in.read() != -1 || !MessageDigest.isEqual(expected, digest(width, height, savedAt, cells)))
            throw new IOException("Sauvegarde altérée");
        return new MapSnapshot(width, height, savedAt, cells);
    }
}
