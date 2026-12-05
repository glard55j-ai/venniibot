import com.veniilocal.MapSnapshot;
import java.io.*;
import java.util.Arrays;

public final class MapSnapshotSelfTest {
    private static void check(boolean pass, String label) {
        if (!pass) throw new AssertionError(label);
    }
    private static void rejects(byte[] bytes) throws Exception {
        try { MapSnapshot.read(new ByteArrayInputStream(bytes)); }
        catch (IOException expected) { return; }
        throw new AssertionError("Corrupt snapshot accepted");
    }
    public static void main(String[] args) throws Exception {
        byte[] cells = {0, 1, 127, (byte)255, 7, 12};
        MapSnapshot map = new MapSnapshot(3, 2, 123456L, cells, 0.05, -2.5, 1.25);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        map.write(out);
        byte[] data = out.toByteArray();
        MapSnapshot decoded = MapSnapshot.read(new ByteArrayInputStream(data));
        check(decoded.width == 3 && decoded.height == 2 && decoded.savedAt == 123456L, "header");
        check(Arrays.equals(cells, decoded.cells), "cells");
        check(decoded.resolution == 0.05 && decoded.xMin == -2.5 && decoded.yMin == 1.25, "raw geometry");
        ByteArrayOutputStream legacy = new ByteArrayOutputStream();
        DataOutputStream old = new DataOutputStream(legacy);
        old.writeInt(0x4B4D5031);
        old.writeInt(3); old.writeInt(2); old.writeLong(123456L);
        old.write(cells);
        java.security.MessageDigest sha = java.security.MessageDigest.getInstance("SHA-256");
        sha.update(java.nio.ByteBuffer.allocate(16).putInt(3).putInt(2).putLong(123456L).array());
        old.write(sha.digest(cells));
        MapSnapshot previous = MapSnapshot.read(new ByteArrayInputStream(legacy.toByteArray()));
        check(Arrays.equals(cells, previous.cells) && Double.isNaN(previous.resolution)
            && Double.isNaN(previous.xMin) && Double.isNaN(previous.yMin), "KMP1 migration");
        byte[] corrupt = data.clone(); corrupt[44] ^= 1; rejects(corrupt);
        corrupt = data.clone(); corrupt[20] ^= 1; rejects(corrupt);
        corrupt = data.clone(); corrupt[4] = 127; rejects(corrupt);
        rejects(Arrays.copyOf(data, data.length - 1));
        rejects(Arrays.copyOf(data, data.length + 1));
        try { new MapSnapshot(Integer.MAX_VALUE, Integer.MAX_VALUE, 0, cells);
            throw new AssertionError("oversize accepted");
        } catch (IllegalArgumentException expected) {}
        System.out.println("MapSnapshotSelfTest OK");
    }
}
