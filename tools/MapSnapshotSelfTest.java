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
        MapSnapshot map = new MapSnapshot(3, 2, 123456L, cells);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        map.write(out);
        byte[] data = out.toByteArray();
        MapSnapshot decoded = MapSnapshot.read(new ByteArrayInputStream(data));
        check(decoded.width == 3 && decoded.height == 2 && decoded.savedAt == 123456L, "header");
        check(Arrays.equals(cells, decoded.cells), "cells");
        byte[] corrupt = data.clone(); corrupt[20] ^= 1; rejects(corrupt);
        corrupt = data.clone(); corrupt[4] = 127; rejects(corrupt);
        rejects(Arrays.copyOf(data, data.length - 1));
        rejects(Arrays.copyOf(data, data.length + 1));
        try { new MapSnapshot(Integer.MAX_VALUE, Integer.MAX_VALUE, 0, cells);
            throw new AssertionError("oversize accepted");
        } catch (IllegalArgumentException expected) {}
        System.out.println("MapSnapshotSelfTest OK");
    }
}
