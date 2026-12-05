package com.veniilocal;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/** Manual rectangles in raw grid cell coordinates; never robot commands. */
public final class MapZones {
    public static final int LIMIT = 12;
    public static final class Zone {
        public final String name;
        public final int left, top, right, bottom; // exclusive right/bottom
        public Zone(String name, int x1, int y1, int x2, int y2, int w, int h) {
            if (name == null || name.trim().isEmpty() || name.trim().length() > 40 ||
                w < 1 || h < 1 || x1 < 0 || x2 < 0 || y1 < 0 || y2 < 0 ||
                x1 >= w || x2 >= w || y1 >= h || y2 >= h)
                throw new IllegalArgumentException("Nom ou coordonnées invalides");
            this.name = name.trim();
            left = Math.min(x1,x2); top = Math.min(y1,y2);
            right = Math.max(x1,x2)+1; bottom = Math.max(y1,y2)+1;
        }
        /** Normalized displayed rectangle after rotation, using exact original cell edges. */
        public float[] display(int w, int h, int turns) {
            switch (turns) {
                case 1: return new float[]{1f-bottom/(float)h,left/(float)w,1f-top/(float)h,right/(float)w};
                case 2: return new float[]{1f-right/(float)w,1f-bottom/(float)h,1f-left/(float)w,1f-top/(float)h};
                case 3: return new float[]{top/(float)h,1f-right/(float)w,bottom/(float)h,1f-left/(float)w};
                default: return new float[]{left/(float)w,top/(float)h,right/(float)w,bottom/(float)h};
            }
        }
    }
    public static String fingerprint(byte[] cells, int w, int h, double resolution, double x, double y) {
        if (cells == null || w < 1 || h < 1 || (long)w*h != cells.length)
            throw new IllegalArgumentException("Grille invalide");
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(ByteBuffer.allocate(32).putInt(w).putInt(h)
                .putLong(Double.doubleToLongBits(resolution)).putLong(Double.doubleToLongBits(x))
                .putLong(Double.doubleToLongBits(y)).array());
            return Base64.getUrlEncoder().withoutPadding().encodeToString(md.digest(cells));
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
    public static String encode(List<Zone> zones) {
        StringBuilder b = new StringBuilder();
        for (Zone z : zones) {
            b.append(Base64.getEncoder().encodeToString(z.name.getBytes(StandardCharsets.UTF_8)))
                .append(',').append(z.left).append(',').append(z.top).append(',')
                .append(z.right-1).append(',').append(z.bottom-1).append('\n');
        }
        return b.toString();
    }
    public static List<Zone> decode(String data, int w, int h) {
        List<Zone> out = new ArrayList<>();
        if (data == null || data.length() > 16384) return out;
        for (String line : data.split("\n")) {
            if (out.size() >= LIMIT) break;
            String[] p = line.split(",",-1);
            if (p.length != 5) continue;
            try {
                out.add(new Zone(new String(Base64.getDecoder().decode(p[0]),StandardCharsets.UTF_8),
                    Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]),
                    Integer.parseInt(p[4]),w,h));
            } catch (IllegalArgumentException ignored) {}
        }
        return out;
    }
}
