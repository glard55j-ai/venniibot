import com.veniilocal.RobotObservationHistory;
public final class RobotObservationHistorySelfTest {
    private static void check(boolean ok, String label) { if (!ok) throw new AssertionError(label); }
    public static void main(String[] args) {
        RobotObservationHistory h = new RobotObservationHistory();
        h.observe(100000, 1000, 3, 90);
        check(h.sessions().isEmpty(), "pause without cleaning");
        h.observe(110000, 11000, 2, 90);
        h.observe(125000, 26000, 2, 89);
        h.observe(140000, 41000, 3, 89);
        h.observe(155000, 56000, 3, 88);
        h.observe(170000, 71000, 2, 88);
        h.observe(185000, 86000, 2, 87);
        h.observe(200000, 101000, 4, 86);
        RobotObservationHistory.Session s = h.sessions().get(0);
        check(s.cleaningMs == 30000 && s.firstBattery == 90 && s.lastBattery == 87, "observed intervals only");
        check(s.end == RobotObservationHistory.EXIT_OBSERVED, "observed exit");
        h.observe(215000, 116000, 2, 86);
        h.observe(315000, 216000, 2, 83);
        check(h.sessions().size() == 3 && h.sessions().get(1).end == RobotObservationHistory.INTERRUPTED,
            "gap not bridged");
        check(h.sessions().get(0).cleaningMs == 0, "no duration invented");
        RobotObservationHistory restored = RobotObservationHistory.decode(h.encode());
        check(restored.sessions().size() == 3 && restored.sessions().get(0).end == RobotObservationHistory.INTERRUPTED,
            "restart closes open observation");
        check(restored.sessions().get(2).cleaningMs == 30000, "roundtrip");
        h.gap(320000);
        check(!h.gap(321000), "no repeated gaps");
        check(RobotObservationHistory.decode("bad").sessions().isEmpty(), "invalid store");
        for (int i=0;i<200;i++) {
            h.observe(400000L+i*2000,300000L+i*2000,2,60);
            h.gap(401000L+i*2000);
        }
        check(h.sessions().size()==60 && h.events().size()==120, "bounded");
        System.out.println("RobotObservationHistorySelfTest OK");
    }
}
