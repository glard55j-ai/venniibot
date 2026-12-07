package com.veniilocal;

import android.net.Network;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HashMap;
import java.util.Map;

/** Local protocol: UDP discovery, TCP auth(67), status(888), start(1020). */
public final class VeniiClient {
    private static final String HOST = "192.168.78.1";
    private static final int PORT = 9000;
    private static final int AUTH = 67, STATUS = 888, START = 1020;
    private static final int PAUSE = 1060, RESUME = 1070, DOCK = 1050;
    private static final String[] DISCOVERY = {"n1_find", "veniibot_find"};

    private VeniiClient() {}

    private static final class Discovery {
        final String auth, mac;
        Discovery(String auth, String mac) { this.auth = auth; this.mac = mac; }
    }

    /** Credentials exist in-memory only; no logs, on-disk storage or UI exposure. */
    private static Discovery discover(Network network) throws Exception {
        InetAddress target = InetAddress.getByName(HOST);
        DatagramSocket udp;
        try { udp = new DatagramSocket(PORT); }
        catch (IOException busy) { udp = new DatagramSocket(); }
        try {
            if (network != null) network.bindSocket(udp);
            udp.setSoTimeout(500);
            for (String probe : DISCOVERY) {
                byte[] data = probe.getBytes(StandardCharsets.UTF_8);
                udp.send(new DatagramPacket(data, data.length, target, PORT));
            }
            byte[] buff = new byte[4096];
            long until = System.nanoTime() + 8_000_000_000L;
            while (System.nanoTime() < until) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Découverte interrompue");
                DatagramPacket rx = new DatagramPacket(buff, buff.length);
                try { udp.receive(rx); }
                catch (SocketTimeoutException timeout) { continue; }
                if (!target.equals(rx.getAddress())) continue;
                try {
                    JSONObject reply = new JSONObject(new String(rx.getData(), rx.getOffset(), rx.getLength(), StandardCharsets.UTF_8));
                    String auth = reply.optString("auth", "");
                    String mac = reply.optString("mac", "");
                    if (!auth.isEmpty() && !mac.isEmpty()) return new Discovery(auth, mac);
                } catch (Exception ignored) { /* Discovery packet not meant for us. */ }
            }
        } finally { udp.close(); }
        throw new IOException("Robot non détecté : connectez le téléphone au Wi-Fi VENII.");
    }

    private static void send(Socket socket, String json) throws Exception {
        socket.getOutputStream().write(VeniiFrameCodec.encode(json));
        socket.getOutputStream().flush();
    }

    private static Object receive(Socket socket, int timeoutMs) throws Exception {
        socket.setSoTimeout(timeoutMs);
        return new JSONTokener(VeniiFrameCodec.decodeFrame(socket.getInputStream())).nextValue();
    }

    private static Map<Integer, Object> extract(Object obj) {
        Map<Integer, Object> data = new HashMap<>();
        if (obj instanceof JSONArray) {
            JSONArray array = (JSONArray) obj;
            for (int i = 0; i < array.length(); ++i) addIfCode(array.optJSONObject(i), data);
        } else if (obj instanceof JSONObject) addIfCode((JSONObject) obj, data);
        return data;
    }

    private static void addIfCode(JSONObject obj, Map<Integer, Object> data) {
        if (obj != null && obj.opt("id") instanceof Number) {
            int id = obj.optInt("id", -1);
            if (id >= 0) data.put(id, obj.opt("content"));
        }
    }

    private static String envelope(int code, String mac) throws Exception {
        JSONObject item = new JSONObject();
        item.put("from", "android");
        item.put("to_name", mac);
        item.put("from_name", "local");
        item.put("type", "cmd");
        item.put("id", code);
        JSONArray array = new JSONArray();
        array.put(item);
        return array.toString();
    }

    private static final class Session implements AutoCloseable {
        final Socket socket;
        final String mac;
        Session(Socket socket, String mac) { this.socket = socket; this.mac = mac; }
        @Override public void close() throws IOException { socket.close(); }
    }

    private static Session openSession() throws Exception { return openSession(null); }

    private static Session openSession(LidarReport report) throws Exception {
        return openSession(null, report);
    }

    private static Session openSession(Network network, LidarReport report) throws Exception {
        Discovery discovery = discover(network);
        Socket socket = network == null ? new Socket() : network.getSocketFactory().createSocket();
        try {
            socket.connect(new InetSocketAddress(HOST, PORT), 5000);
            JSONObject authMessage = new JSONObject();
            authMessage.put("id", AUTH);
            authMessage.put("content", discovery.auth);
            send(socket, authMessage.toString());
            for (int i = 0; i < 3; i++) {
                Object reply = receive(socket, 8000);
                if (report != null) report.observe(reply);
                if (extract(reply).containsKey(AUTH)) return new Session(socket, discovery.mac);
            }
            throw new IOException("Aucune réponse d'authentification reconnue (67).");
        } catch (Exception err) {
            socket.close();
            throw err;
        }
    }

    private static Map<Integer, Object> requestStatus(Session session) throws Exception {
        send(session.socket, envelope(STATUS, session.mac));
        for (int i = 0; i < 3; i++) {
            Map<Integer, Object> items = extract(receive(session.socket, 9000));
            if (items.containsKey(STATUS)) return items;
        }
        throw new IOException("Aucune réponse d'état reconnue (888).");
    }

    /** Read-only diagnostic: discovery, auth 67 and known status 888, then listen.
     * Caller chooses a strictly bounded 15 or 45-second observation, never any robot motion.
     */
    public static LidarReport listenForLidar() { return listenForLidar(15); }

    public static LidarReport listenForLidar(int seconds) {
        return listenForLidar(null, seconds, null);
    }

    public interface LidarProgress {
        void update(String observation);
    }

    public static LidarReport listenForLidar(Network network, int seconds, LidarProgress progress) {
        if (seconds != 15 && seconds != 45)
            throw new IllegalArgumentException("Durée de diagnostic invalide");
        LidarReport report = new LidarReport();
        try (Session session = openSession(network, report)) {
            send(session.socket, envelope(STATUS, session.mac));
            long deadline = System.nanoTime() + seconds * 1_000_000_000L;
            java.io.InputStream input = new java.io.FilterInputStream(session.socket.getInputStream()) {
                @Override public int read(byte[] b, int off, int len) throws IOException {
                    long remaining = deadline - System.nanoTime();
                    if (remaining <= 0) throw new SocketTimeoutException();
                    session.socket.setSoTimeout((int)Math.max(1L, (remaining + 999999L) / 1000000L));
                    return super.read(b, off, len);
                }
            };
            long nextUpdate = 0L;
            for (int i = 0; i < 120; i++) {
                if (Thread.currentThread().isInterrupted()) { report.end = "Interrompu"; return report; }
                try {
                    Object reply = new JSONTokener(VeniiFrameCodec.decodeFrame(input, 1048576)).nextValue();
                    report.observe(reply);
                    long now = System.nanoTime();
                    if (progress != null && now >= nextUpdate) {
                        progress.update(report.trackingSummary());
                        nextUpdate = now + 1_000_000_000L;
                    }
                } catch (SocketTimeoutException timeout) {
                    report.end = "Fenêtre d’écoute de " + seconds + " s terminée (trame partielle éventuelle non comptée).";
                    return report;
                } catch (java.io.EOFException eof) {
                    report.end = "Connexion fermée par le robot.";
                    return report;
                }
            }
            report.end = "Limite de 120 trames atteinte.";
        } catch (Exception failure) {
            report.end = "Écoute interrompue : " + failure.getClass().getSimpleName() + " (connexion, format ou limite de taille).";
        } finally {
            report.position.discardRaw();
            report.trajectory.discardRaw();
        }
        return report;
    }

    /** Explicit diagnostic: continuous receive between at most six known status requests.
     * No motion or settings messages. A timeout after starting a frame ends the session;
     * an idle timeout before its first byte does not lose any frame data.
     */
    public static LidarReport pollPositions(Network network, LidarProgress progress,
                                           java.util.function.BooleanSupplier cancelled) {
        LidarReport report = new LidarReport();
        report.polling = true;
        try (Session session = openSession(network, report)) {
            long deadline = System.nanoTime() + 90_000_000_000L;
            long nextRequest = System.nanoTime(), responseEnd = 0L;
            boolean waiting = false;
            java.io.InputStream raw = session.socket.getInputStream();
            int frames = 0;
            long nextProgress = 0L;
            while (System.nanoTime() < deadline && frames < 240) {
                if (cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) {
                    report.end = "Suivi interrompu par l'utilisateur."; return report;
                }
                long now = System.nanoTime();
                if (waiting && now >= responseEnd) {
                    report.end = "Réponse 888 absente dans le délai. Aucun renvoi automatique.";
                    return report;
                }
                if (!waiting && report.pollRequests < 6 && now >= nextRequest) {
                    send(session.socket, envelope(STATUS, session.mac));
                    report.pollRequests++;
                    waiting = true;
                    responseEnd = Math.min(deadline, System.nanoTime() + 9_000_000_000L);
                }
                // Wait for the first byte only. At this point a timeout is safe:
                // no bytes of a frame have been consumed.
                long idleEnd = Math.min(deadline, System.nanoTime() + 500_000_000L);
                if (waiting) idleEnd = Math.min(idleEnd, responseEnd);
                else if (report.pollRequests < 6) idleEnd = Math.min(idleEnd, nextRequest);
                session.socket.setSoTimeout((int)Math.max(1L, (idleEnd-System.nanoTime()+999999L)/1000000L));
                int first;
                try { first = raw.read(); }
                catch (SocketTimeoutException idle) { continue; }
                if (first < 0) { report.end = "Connexion fermée par le robot."; return report; }
                final long frameEnd = Math.min(waiting ? responseEnd : deadline,
                    System.nanoTime() + 9_000_000_000L);
                // The first byte is already read; include it in the decoder's input.
                java.io.InputStream bounded = new java.io.FilterInputStream(raw) {
                    private int prefix = first;
                    @Override public int read(byte[] b, int off, int len) throws IOException {
                        if (len == 0) return 0;
                        if (cancelled.getAsBoolean() || Thread.currentThread().isInterrupted())
                            throw new java.io.InterruptedIOException("Suivi interrompu");
                        long remaining = frameEnd - System.nanoTime();
                        if (remaining <= 0) throw new SocketTimeoutException("Trame incomplète");
                        if (prefix >= 0) { b[off] = (byte)prefix; prefix = -1; return 1; }
                        session.socket.setSoTimeout((int)Math.max(1L, (remaining+999999L)/1000000L));
                        return super.read(b, off, len);
                    }
                };
                Object reply = new JSONTokener(VeniiFrameCodec.decodeFrame(bounded, 1048576)).nextValue();
                frames++;
                report.observe(reply);
                if (waiting && extract(reply).containsKey(STATUS)) {
                    waiting = false;
                    report.pollResponses++;
                    nextRequest = System.nanoTime() + 5_000_000_000L;
                }
                long progressTime = System.nanoTime();
                if (progress != null && progressTime >= nextProgress) {
                    progress.update(report.trackingSummary());
                    nextProgress = progressTime + 1_000_000_000L;
                }
            }
            report.end = frames >= 240 ? "Limite de 240 trames atteinte."
                : "Fenêtre continue de 90 s terminée.";
        } catch (Exception failure) {
            report.end = "Suivi arrêté : " + failure.getClass().getSimpleName()
                + ". Aucun renvoi automatique après erreur ou trame incomplète.";
        } finally {
            report.position.discardRaw();
            report.trajectory.discardRaw();
        }
        return report;
    }

    public static final class PositionPoint {
        public final double x, y;
        PositionPoint(double x, double y) { this.x = x; this.y = y; }
    }

    public static final class LidarReport {
        private final java.util.TreeMap<Integer, Integer> counts = new java.util.TreeMap<>();
        private final java.util.TreeMap<Integer, Integer> sizes = new java.util.TreeMap<>();
        private final java.util.TreeMap<Integer, String> kinds = new java.util.TreeMap<>();
        private final java.util.TreeMap<Integer, String> payloads = new java.util.TreeMap<>();
        private final java.util.TreeMap<Integer, Integer> payloadRanks = new java.util.TreeMap<>();
        private int mapEntityMessages, validMapMessages, binaryMapMessages, lastBinarySize, oversizedCandidates;
        private int frames, items, omitted;
        private boolean polling;
        private int pollRequests, pollResponses;
        private final java.util.ArrayList<PositionPoint> points = new java.util.ArrayList<>();
        private String otherField = "non identifié";
        private Boolean collectValue;
        private Integer reportType;
        private int mapWithUrl, mapUrlWithoutGrid, mapWithLengths, mapWithAreas;
        private int mapWithChargePos, mapObjects, mapWithoutKnownFields;

        /** Local-only values; deliberately excluded from the copied report. */
        public String localMapSettings() {
            String type = "non reçu ou non reconnu";
            if (reportType != null) {
                switch (reportType) {
                    case 0: type = "0 — NULL"; break;
                    case 1: type = "1 — AUTO"; break;
                    case 2: type = "2 — RECT"; break;
                    case 3: type = "3 — LOCATION"; break;
                    case 4: type = "4 — SITU"; break;
                }
            }
            return "1707 (isOpenMapUpload dans Venii) : "
                + (collectValue == null ? "non reçu ou non reconnu" : collectValue.toString())
                + "\n889 (type de rapport selon Venii) : " + type
                + "\nValeurs observées, jamais modifiées. Un envoi de carte vers le réseau local n'est pas garanti.";
        }

        private static Boolean reportedBoolean(Object value) {
            if (value instanceof Boolean) return (Boolean)value;
            if (value instanceof String) {
                String v = ((String)value).trim();
                if ("true".equalsIgnoreCase(v)) return true;
                if ("false".equalsIgnoreCase(v)) return false;
            }
            return null;
        }

        private static Integer reportedType(Object value) {
            if (!(value instanceof Number) && !(value instanceof String)) return null;
            String v = String.valueOf(value).trim();
            return v.matches("[0-4]") ? Integer.valueOf(v) : null;
        }

        private static boolean nonemptyString(JSONObject obj, String key) {
            Object v = obj.opt(key);
            return v instanceof String && !((String)v).trim().isEmpty();
        }

        private void observeMapMetadata(String raw) {
            try {
                Object value = new JSONTokener(raw).nextValue();
                if (!(value instanceof JSONObject)) return;
                JSONObject obj = (JSONObject)value;
                mapObjects++;
                boolean url = nonemptyString(obj, "url");
                boolean grid = nonemptyString(obj, "map");
                if (url) mapWithUrl++;
                if (url && !grid) mapUrlWithoutGrid++;
                boolean lengths = obj.opt("base64_len") instanceof Number || obj.opt("lz4_len") instanceof Number;
                boolean areas = obj.opt("area") instanceof JSONArray;
                boolean charge = obj.opt("chargeHandlePos") instanceof JSONArray;
                if (lengths) mapWithLengths++;
                if (areas) mapWithAreas++;
                if (charge) mapWithChargePos++;
                if (!url && !grid && !lengths && !areas && !charge &&
                    !obj.has("width") && !obj.has("height") && !obj.has("pathId"))
                    mapWithoutKnownFields++;
            } catch (Exception malformed) { /* No guess about non-JSON content. */ }
        }
        public java.util.List<PositionPoint> localPoints() {
            return new java.util.ArrayList<>(points);
        }
        public String localPositionDetails() {
            String last = "Aucune coordonnée numérique reçue.";
            if (!points.isEmpty()) {
                PositionPoint p = points.get(points.size()-1);
                last = "Dernier point brut : x = " + p.x + " ; y = " + p.y;
            }
            return last + "\nAutre champ : " + otherField
                + "\n1707 (valeur reçue, non modifiée) : "
                + (collectValue == null ? "non reçu" : collectValue.toString());
        }

        private void observeLocalPosition(Object content, String raw) {
            if (raw.length() > 65536) return;
            Object object = content;
            try {
                if (object instanceof String) object = new JSONTokener(raw).nextValue();
                if (!(object instanceof JSONObject)) return;
                JSONObject obj = (JSONObject)object;
                Object x = obj.opt("x"), y = obj.opt("y");
                if (!(x instanceof Number) || !(y instanceof Number)) return;
                double px = ((Number)x).doubleValue(), py = ((Number)y).doubleValue();
                if (!Double.isFinite(px) || !Double.isFinite(py)) return;
                if (points.size() < 128) points.add(new PositionPoint(px, py));
                otherField = "aucun autre champ unique";
                if (obj.length() == 3) {
                    java.util.Iterator<String> keys = obj.keys();
                    while (keys.hasNext()) {
                        String key = keys.next();
                        if ("x".equals(key) || "y".equals(key)) continue;
                        Object value = obj.opt(key);
                        if (key.matches("[A-Za-z_][A-Za-z0-9_]{0,31}")) {
                            otherField = key + " ("
                                + (value instanceof Number ? "numérique" : value instanceof Boolean ? "booléen" : "autre type")
                                + ")";
                        } else otherField = "nom non affiché";
                    }
                }
            } catch (Exception ignored) { }
        }
        // Only bounded temporary samples; no coordinates, raw values or hashes are exported.
        private final TrackingSignal position = new TrackingSignal();
        private final TrackingSignal trajectory = new TrackingSignal();

        private static final class TrackingSignal {
            private String previous;
            private int samples, changed, comparable, xyObjects;
            private long firstNs, lastNs;

            void observe(Object content, String raw) {
                long now = System.nanoTime();
                if (samples++ == 0) firstNs = now;
                lastNs = now;
                if (raw.length() <= 65536 && !raw.isEmpty()) {
                    if (previous != null) {
                        comparable++;
                        if (!previous.equals(raw)) changed++;
                    }
                    previous = raw;
                } else {
                    // Do not count changes across unavailable or oversized samples.
                    previous = null;
                }
                Object object = content;
                if (object instanceof String && raw.length() <= 65536) {
                    try { object = new JSONTokener(raw).nextValue(); }
                    catch (Exception malformed) { return; }
                }
                if (object instanceof JSONObject) {
                    JSONObject obj = (JSONObject)object;
                    Object x = obj.opt("x"), y = obj.opt("y");
                    if (x instanceof Number && y instanceof Number &&
                        Double.isFinite(((Number)x).doubleValue()) &&
                        Double.isFinite(((Number)y).doubleValue())) xyObjects++;
                }
            }

            String description() {
                long span = samples > 1 ? (lastNs - firstNs) / 1_000_000L : 0L;
                return samples + " message(s) • " + changed + "/" + comparable
                    + " contenus différents entre échantillons comparables • "
                    + xyObjects + " objet(s) avec x/y numériques • intervalle observé : " + span + " ms";
            }

            void discardRaw() { previous = null; }
        }

        public String trackingSummary() {
            return (polling ? "Lectures 888 : " + pollResponses + "/" + pollRequests
                + " • points numériques retenus : " + points.size() + "\n" : "")
                + "Position candidate (1600) : " + position.description()
                + "\nTrajectoire candidate (1599) : " + trajectory.description()
                + "\nGrilles 1219 décodables : " + validMapMessages
                + "\nCes signaux ne prouvent ni déplacement ni coordonnées physiques validées.";
        }
        private String end = "En cours";
        private static boolean candidate(int id) {
            return id == 1219 || id == 1220 || id == 800062 || id == 800063 || id == 800064 || id == 800065;
        }
        private static boolean mapPayload(int id) { return id == 1219 || id == 1220 || id == 800064; }

        private static boolean profiled(int id) {
            return candidate(id) || id == 889 || id == 1599 || id == 1600 || id == 1702 || id == 1703 || id == 1707;
        }

        /** Safe shape output: no content values, coordinates, SSIDs, auth data or arbitrary keys. */
        private static String safeShape(Object data) {
            if (data == null || data == JSONObject.NULL) return "absent";
            if (data instanceof JSONObject)
                return "objet JSON (" + ((JSONObject)data).length() + " champ(s))";
            if (data instanceof JSONArray)
                return "tableau JSON (" + ((JSONArray)data).length() + " élément(s))";
            if (data instanceof Number) return "nombre";
            if (data instanceof Boolean) return "booléen";
            if (data instanceof String) {
                String value = ((String)data).trim();
                return value.startsWith("{") || value.startsWith("[")
                    ? "texte JSON possible" : "texte";
            }
            return "type inconnu";
        }
        private void observe(Object value) {
            frames++;
            if (value instanceof JSONArray) {
                JSONArray arr = (JSONArray)value;
                for (int i=0; i<arr.length(); i++) observeItem(arr.optJSONObject(i));
            } else if (value instanceof JSONObject) observeItem((JSONObject)value);
        }
        private void observeItem(JSONObject value) {
            if (value == null || !(value.opt("id") instanceof Number)) return;
            int id = value.optInt("id", -1);
            if (id < 0 || id == AUTH) return; // Never retain auth payload.
            items++;
            if (!counts.containsKey(id) && counts.size() >= 256) { omitted++; return; }
            counts.put(id, counts.getOrDefault(id,0)+1);
            if (!profiled(id)) return;
            Object content = value.opt("content");
            String raw = content == null || content == JSONObject.NULL ? "" : String.valueOf(content);
            kinds.put(id, safeShape(content));
            sizes.put(id, raw.getBytes(StandardCharsets.UTF_8).length);
            if (id == 1600) {
                position.observe(content, raw);
                if (polling) observeLocalPosition(content, raw);
            } else if (id == 1599) trajectory.observe(content, raw);
            else if (id == 1707) collectValue = reportedBoolean(content);
            else if (id == 889) reportType = reportedType(content);
            if (id == 1219 && !raw.isEmpty() && raw.length() <= 500000) observeMapMetadata(raw);
            // Venii 1.2.9 receives 1219 as MapEntity JSON and 1220 as Base64 binary
            // on both TCP and MQTT. These are incoming reports, NOT known query commands.
            if (mapPayload(id) && raw.length() > 500000) oversizedCandidates++;
            if (mapPayload(id) && !raw.isEmpty() && raw.length() <= 500000) {
                int rank = 0;
                if (id == 1219) {
                    try {
                        JSONObject map = MapDocumentParser.find(raw);
                        if (map != null) {
                            mapEntityMessages++;
                            rank = 2;
                            try {
                                double w = map.optDouble("width", -1), h = map.optDouble("height", -1);
                                if (!Double.isFinite(w) || !Double.isFinite(h) ||
                                    w < 1 || h < 1 || w != Math.rint(w) || h != Math.rint(h) ||
                                    w * h > 4 * 1024 * 1024)
                                    throw new IllegalArgumentException("Dimensions invalides");
                                MapGridDecoder.decodeBase64Lz4(map.getString("map"), (int)w, (int)h);
                                validMapMessages++;
                                rank = 3;
                            } catch (Exception incompatible) { /* structure only; never replace a valid grid */ }
                        }
                    } catch (Exception malformed) { /* incomplete or incompatible JSON */ }
                } else if (id == 1220) {
                    try {
                        // Android Base64 supports the wrapped form seen in Venii's decoder.
                        byte[] decoded = android.util.Base64.decode(raw.trim(), android.util.Base64.DEFAULT);
                        if (decoded.length > 0) {
                            binaryMapMessages++;
                            lastBinarySize = decoded.length;
                            rank = 1;
                        }
                    } catch (IllegalArgumentException malformed) { /* not Base64 */ }
                }
                // Preserve an earlier structured map when a later empty/incomplete report arrives.
                if (rank >= payloadRanks.getOrDefault(id, -1)) {
                    payloadRanks.put(id, rank);
                    payloads.put(id, raw);
                }
            }
        }
        public boolean hasPayload() { return !payloads.isEmpty(); }
        public String rawPayloads() {
            StringBuilder b = new StringBuilder("KOOMA-I • données candidates non décodées\n");
            for (Map.Entry<Integer,String> entry : payloads.entrySet())
                b.append("Code ").append(entry.getKey()).append("\n").append(entry.getValue()).append("\n\n");
            return b.toString();
        }
        public String summary() {
            StringBuilder b = new StringBuilder();
            b.append(end).append("\nTrames JSON : ").append(frames).append(" • éléments hors auth : ").append(items).append("\n");
            b.append("État 888 reçu : ").append(counts.containsKey(STATUS) ? "oui" : "non").append("\n");
            boolean found = false;
            for (int id : new int[]{1219,1220,800062,800063,800064,800065}) {
                int count = counts.getOrDefault(id,0);
                found |= count > 0;
                b.append("Code ").append(id).append(" : ").append(count);
                if (sizes.containsKey(id)) b.append(" • ").append(kinds.get(id))
                        .append(" • dernier contenu : ").append(sizes.get(id)).append(" octets");
                b.append("\n");
            }
            b.append(found ? "Codes candidats reçus, interprétation à vérifier." : "Aucun code candidat reçu pendant cet essai. Cela ne prouve pas leur indisponibilité.").append("\n");
            b.append("Signaux auxiliaires observés (valeurs masquées) :\n");
            for (int id : new int[]{889, 1599, 1600, 1702, 1703, 1707}) {
                b.append(id).append(" : ").append(counts.getOrDefault(id, 0));
                if (kinds.containsKey(id))
                    b.append(" • ").append(kinds.get(id))
                     .append(" • ").append(sizes.get(id)).append(" octets");
                b.append("\n");
            }
            b.append("1600/1707 ne prouvent pas qu'une carte soit disponible.\n");
            b.append(trackingSummary()).append("\n");
            b.append("Formats identifiés dans l'APK Venii 1.2.9 :\n");
            b.append("1219 : ").append(mapEntityMessages)
                .append(" objet(s) avec largeur, hauteur et champ map ; ")
                .append(validMapMessages).append(" grille(s) Base64/LZ4 effectivement décodable(s).\n");
            b.append("1219, métadonnées des objets JSON directs (valeurs masquées) : ")
                .append(mapObjects).append(" objet(s), ")
                .append(mapWithUrl).append(" avec URL, ")
                .append(mapUrlWithoutGrid).append(" avec URL mais sans champ map non vide, ")
                .append(mapWithLengths).append(" avec tailles Base64/LZ4, ")
                .append(mapWithAreas).append(" avec tableau area, ")
                .append(mapWithChargePos).append(" avec tableau chargeHandlePos, ")
                .append(mapWithoutKnownFields).append(" sans champ cartographique reconnu.\n");
            b.append("Aucune URL n'est ouverte. Les valeurs 1707/889 restent visibles uniquement sur le téléphone.\n");
            b.append("1220 : ").append(binaryMapMessages)
                .append(" contenu(s) Base64 décodable(s) en octets ; dernier bloc : ")
                .append(lastBinarySize).append(" octets. Format interne non identifié.\n");
            b.append("Dans Venii 1.2.9, le callback 1220 de l'écran de nettoyage ne rend pas de carte ; priorité au 1219.\n");
            b.append("Ces codes sont traités en réception par Venii ; aucune requête de carte inconnue n'est envoyée.\n");
            b.append("Autres codes : ");
            for (Map.Entry<Integer,Integer> entry : counts.entrySet())
                if (!profiled(entry.getKey())) b.append(entry.getKey()).append("×").append(entry.getValue()).append(" ");
            if (omitted>0) b.append(" • éléments non listés : ").append(omitted);
            b.append("\nContenus carte conservés en mémoire : ").append(payloads.size()).append(" (contenu borné le mieux reconnu par code).");
            b.append("\nCandidats ignorés (plus de 500 000 caractères) : ").append(oversizedCandidates).append(".");
            return b.toString();
        }
    }

    public static Status readStatus() throws Exception { return readStatus(null); }

    /** Network-scoped sockets avoid changing the entire Android process route. */
    public static Status readStatus(Network network) throws Exception {
        try (Session session = openSession(network, null)) {
            return new Status(requestStatus(session));
        }
    }

    /** Caller must require physical checks and user confirmation BEFORE invoking. */
    public static StartResult startOnce() throws Exception {
        return commandOnce(START);
    }

    /** Send exactly one movement command after a status check; no auto-retries. */
    public static StartResult commandOnce(int code) throws Exception {
        return commandOnce(null, code);
    }

    public static StartResult commandOnce(Network network, int code) throws Exception {
        if (code != START && code != PAUSE && code != RESUME && code != DOCK)
            throw new IllegalArgumentException("Commande non autorisée.");
        try (Session session = openSession(network, null)) {
            Status before = new Status(requestStatus(session));
            if (before.generalState == null || !before.generalState.matches("[0-9]{1,4}"))
                throw new IOException("État 888 non interprétable avant commande.");
            if (Thread.currentThread().isInterrupted())
                throw new InterruptedException("Commande interrompue avant envoi.");
            send(session.socket, envelope(code, session.mac));
            // The device may act without a separate ACK. Never claim physical success from send alone.
            Status after = null;
            try {
                Thread.sleep(1600);
                after = new Status(requestStatus(session));
            } catch (InterruptedException exc) {
                Thread.currentThread().interrupt();
            } catch (Exception ignored) { /* command may close socket or produce no subsequent state */ }
            return new StartResult(before, after);
        }
    }

    public static final class StartResult {
        public final Status before, after;
        StartResult(Status before, Status after) { this.before = before; this.after = after; }
    }

    public static final class Status {
        public final String generalState, powerReport, suction, volume, error;
        public final int messageCount;
        Status(Map<Integer, Object> payload) {
            messageCount = payload.size();
            generalState = format(payload.get(888));
            powerReport = format(payload.get(60));
            suction = format(payload.get(1300));
            volume = format(payload.get(1502));
            error = format(payload.get(70));
        }
        private static String format(Object value) {
            if (value instanceof Number || value instanceof Boolean) return String.valueOf(value);
            return "—"; // Deliberately never expose raw auth/MAC/other payloads.
        }
    }
}
