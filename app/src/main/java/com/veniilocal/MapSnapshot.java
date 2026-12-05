package com.veniilocal;

import java.io.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Bounded private grid snapshot. Geometry is retained as raw, uncalibrated metadata. */
public final class MapSnapshot {
    private static final int MAGIC_V1 = 0x4B4D5031;
    private static final int MAGIC_V2 = 0x4B4D5032;
    private static final int MAX_CELLS = 4 * 1024 * 1024;
    public final int width, height;
    public final long savedAt;
    public final byte[] cells;
    public final double resolution, xMin, yMin;

    public MapSnapshot(int width, int height, long savedAt, byte[] cells) {
        this(width, height, savedAt, cells, Double.NaN, Double.NaN, Double.NaN);
    }

    public MapSnapshot(int width, int height, long savedAt, byte[] cells,
                       double resolution, double xMin, double yMin) {
        if (width < 1 || height < 1 || (long)width * height > MAX_CELLS
                || cells == null || cells.length != (long)width * height || savedAt < 0)
            throw new IllegalArgumentException("Dimensions ou données de grille invalides");
        this.width = width;
        this.height = height;
        this.savedAt = savedAt;
        this.cells = cells.clone();
        this.resolution = finiteOrMissing(resolution);
        this.xMin = finiteOrMissing(xMin);
        this.yMin = finiteOrMissing(yMin);
    }

    private static double finiteOrMissing(double value) {
        return Double.isFinite(value) ? value : Double.NaN;
    }

    private static byte[] digest(int magic, int width, int height, long savedAt,
                                 byte[] cells, double resolution, double xMin, double yMin) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update(java.nio.ByteBuffer.allocate(16).putInt(width).putInt(height)
                    .putLong(savedAt).array());
            if (magic == MAGIC_V2) {
                sha.update(java.nio.ByteBuffer.allocate(28).putInt(magic)
                    .putLong(Double.doubleToLongBits(resolution))
                    .putLong(Double.doubleToLongBits(xMin))
                    .putLong(Double.doubleToLongBits(yMin)).array());
            }
            return sha.digest(cells);
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    public void write(OutputStream output) throws IOException {
        DataOutputStream out = new DataOutputStream(output);
        out.writeInt(MAGIC_V2);
        out.writeInt(width);
        out.writeInt(height);
        out.writeLong(savedAt);
        out.writeDouble(resolution);
        out.writeDouble(xMin);
        out.writeDouble(yMin);
        out.write(cells);
        out.write(digest(MAGIC_V2, width, height, savedAt, cells, resolution, xMin, yMin));
        out.flush();
    }

    public static MapSnapshot read(InputStream input) throws IOException {
        DataInputStream in = new DataInputStream(input);
        int magic = in.readInt();
        if (magic != MAGIC_V1 && magic != MAGIC_V2) throw new IOException("Format de sauvegarde inconnu");
        int width = in.readInt(), height = in.readInt();
        long savedAt = in.readLong();
        long count = (long)width * height;
        if (width <= 0 || height <= 0 || count > MAX_CELLS || savedAt < 0)
            throw new IOException("En-tête de grille invalide");
        double resolution = Double.NaN, xMin = Double.NaN, yMin = Double.NaN;
        if (magic == MAGIC_V2) {
            resolution = in.readDouble();
            xMin = in.readDouble();
            yMin = in.readDouble();
            if (Double.isInfinite(resolution) || Double.isInfinite(xMin) || Double.isInfinite(yMin))
                throw new IOException("Métadonnées invalides");
        }
        byte[] cells = new byte[(int)count];
        in.readFully(cells);
        byte[] expected = new byte[32];
        in.readFully(expected);
        if (in.read() != -1 || !MessageDigest.isEqual(expected,
                digest(magic, width, height, savedAt, cells, resolution, xMin, yMin)))
            throw new IOException("Sauvegarde altérée");
        return new MapSnapshot(width, height, savedAt, cells, resolution, xMin, yMin);
    }
}
