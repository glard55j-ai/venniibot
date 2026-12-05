package com.veniilocal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Local observations only. No inferred activity during unobserved intervals. */
public final class RobotObservationHistory {
    private static final int MAX_SESSIONS = 60, MAX_EVENTS = 120;
    private static final long MAX_GAP_MS = 60000;
    public static final int OPEN = 0, EXIT_OBSERVED = 1, INTERRUPTED = 2;

    public static final class Session {
        public final long start;
        public long last, cleaningMs;
        public int firstBattery, lastBattery, samples, end;
        private Session(long start, int battery) {
            this.start = this.last = start;
            this.firstBattery = battery;
            this.lastBattery = -1;
            this.samples = 1;
        }
    }

    public static final class Event {
        public final long time;
        public final int state, battery;
        private Event(long time, int state, int battery) {
            this.time = time; this.state = state; this.battery = battery;
        }
    }

    private final ArrayList<Session> sessions = new ArrayList<>();
    private final ArrayList<Event> events = new ArrayList<>();
    private Session active;
    private int previousState = -1;
    private long previousElapsed = -1, previousWall = -1;

    public List<Session> sessions() { return Collections.unmodifiableList(sessions); }
    public List<Event> events() { return Collections.unmodifiableList(events); }
    private static int battery(int value) { return value >= 0 && value <= 100 ? value : -1; }

    public boolean gap(long wall) {
        if (previousState < 0 && active == null) return false;
        if (active != null) {
            active.end = INTERRUPTED;
            active = null;
        }
        if (previousState >= 0) addEvent(wall, -1, -1);
        previousState = -1;
        previousElapsed = previousWall = -1;
        return true;
    }

    /** State values follow the existing KOOMA-I interpretation, pending hardware validation. */
    public void observe(long wall, long elapsed, int state, int battery) {
        if (wall < 0 || elapsed < 0 || state < 0 || state > 9999) return;
        battery = battery(battery);
        long dt = previousElapsed < 0 ? -1 : elapsed - previousElapsed;
        long wallDt = previousWall < 0 ? -1 : wall - previousWall;
        if (previousState >= 0 && (dt < 0 || dt > MAX_GAP_MS || wallDt < 0 ||
            Math.abs(wallDt - dt) > 5000)) {
            gap(wall);
            dt = -1;
        }
        if (state != previousState) addEvent(wall, state, battery);
        if (active != null && state != 2 && state != 3) {
            // A change away from cleaning/pause is observed, not proof of successful completion.
            active.end = (state == 4 || state == 11 || state == 12) ? EXIT_OBSERVED : INTERRUPTED;
            active = null;
        }
        if (active == null && state == 2) {
            active = new Session(wall, battery);
            sessions.add(0, active);
            if (sessions.size() > MAX_SESSIONS) sessions.remove(sessions.size()-1);
        } else if (active != null) {
            if (state == 2 && previousState == 2 && dt >= 0 && dt <= MAX_GAP_MS)
                active.cleaningMs += dt;
            active.last = wall;
            active.samples++;
            if (battery >= 0) {
                if (active.firstBattery < 0) active.firstBattery = battery;
                else active.lastBattery = battery;
            }
        }
        previousState = state;
        previousWall = wall;
        previousElapsed = elapsed;
    }

    private void addEvent(long wall, int state, int battery) {
        events.add(0, new Event(Math.max(0L, wall), state, battery));
        if (events.size() > MAX_EVENTS) events.remove(events.size()-1);
    }

    /** Bounded numeric-only format. Contains no network identifiers or maps. */
    public String encode() {
        StringBuilder b = new StringBuilder("KOH1\n");
        for (Session s : sessions) b.append("S,").append(s.start).append(',').append(s.last)
            .append(',').append(s.cleaningMs).append(',').append(s.firstBattery)
            .append(',').append(s.lastBattery).append(',').append(s.samples)
            .append(',').append(s.end).append('\n');
        for (Event e : events) b.append("E,").append(e.time).append(',').append(e.state)
            .append(',').append(e.battery).append('\n');
        return b.toString();
    }

    /** A restored process cannot prove continuity: previously open records are interrupted. */
    public static RobotObservationHistory decode(String raw) {
        RobotObservationHistory h = new RobotObservationHistory();
        if (raw == null || raw.length() > 65536 || !raw.startsWith("KOH1\n")) return h;
        for (String line : raw.split("\n")) {
            String[] p = line.split(",", -1);
            try {
                if (p.length == 8 && p[0].equals("S") && h.sessions.size() < MAX_SESSIONS) {
                    long start = Long.parseLong(p[1]), last = Long.parseLong(p[2]);
                    long ms = Long.parseLong(p[3]);
                    int first = Integer.parseInt(p[4]), endBattery = Integer.parseInt(p[5]);
                    int samples = Integer.parseInt(p[6]), end = Integer.parseInt(p[7]);
                    if (start < 0 || last < start || ms < 0 || samples < 1 ||
                        ms > (long)(samples-1)*MAX_GAP_MS || first < -1 || first > 100 ||
                        endBattery < -1 || endBattery > 100 || end < 0 || end > 2) continue;
                    Session s = new Session(start, first);
                    s.last = last; s.cleaningMs = ms; s.lastBattery = endBattery;
                    s.samples = samples; s.end = end == OPEN ? INTERRUPTED : end;
                    h.sessions.add(s);
                } else if (p.length == 4 && p[0].equals("E") && h.events.size() < MAX_EVENTS) {
                    long time = Long.parseLong(p[1]);
                    int state = Integer.parseInt(p[2]), battery = Integer.parseInt(p[3]);
                    if (time >= 0 && state >= -1 && state <= 9999 && battery >= -1 && battery <= 100)
                        h.events.add(new Event(time, state, battery));
                }
            } catch (NumberFormatException ignored) { }
        }
        return h;
    }
}
