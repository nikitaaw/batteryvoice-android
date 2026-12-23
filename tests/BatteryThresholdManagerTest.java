import com.example.batteryvoice.model.BatteryThresholdManager;
import com.example.batteryvoice.model.SpeechAction;

/** Runnable checks mirroring the supplied Kotlin tests plus charging milestones. */
public class BatteryThresholdManagerTest {
    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        test21To20TriggersOnce();
        testRiseAbove20RearmsThreshold();
        test10TriggersIndependently();
        testChargingPreventsAlerts();
        testPowerConnectedAlwaysGivesIAmCharging();
        testInitialStateBelowThresholdDoesNotTriggerImmediately();
        testCharging35And95();
        testChargingStartedAbove35DoesNotAnnounce35();
        testJumpFrom100To95Charging();
        testCharging10SuppressedThenUnplugWarns();
        testPowerDisconnectAndReconnect();

        System.out.println("passed: " + passed + ", failed: " + failed);
        if (failed > 0) System.exit(1);
    }

    static void check(String name, SpeechAction expected, SpeechAction actual) {
        if (expected == actual) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL " + name + ": expected " + expected + ", got " + actual);
        }
    }

    static void test21To20TriggersOnce() {
        BatteryThresholdManager manager = new BatteryThresholdManager();
        manager.initialize(100, false);
        check("21->20: 21", SpeechAction.NONE, manager.updateState(21, false));
        check("21->20: 20", SpeechAction.CHARGE_ME_PLEASE, manager.updateState(20, false));
        check("21->20: 19 no repeat", SpeechAction.NONE, manager.updateState(19, false));
    }

    static void testRiseAbove20RearmsThreshold() {
        BatteryThresholdManager manager = new BatteryThresholdManager();
        manager.initialize(100, false);
        check("rearm: first 20", SpeechAction.CHARGE_ME_PLEASE, manager.updateState(20, false));
        check("rearm: 25 charging", SpeechAction.NONE, manager.updateState(25, true));
        check("rearm: 20 again", SpeechAction.CHARGE_ME_PLEASE, manager.updateState(20, false));
    }

    static void test10TriggersIndependently() {
        BatteryThresholdManager manager = new BatteryThresholdManager();
        manager.initialize(100, false);
        manager.updateState(20, false);
        check("10 independent", SpeechAction.CHARGE_10_PERCENT, manager.updateState(10, false));
    }

    static void testChargingPreventsAlerts() {
        BatteryThresholdManager manager = new BatteryThresholdManager();
        manager.initialize(100, false);
        check("charging 15", SpeechAction.NONE, manager.updateState(15, true));
        check("charging 5", SpeechAction.NONE, manager.updateState(5, true));
    }

    static void testPowerConnectedAlwaysGivesIAmCharging() {
        BatteryThresholdManager manager = new BatteryThresholdManager();
        manager.initialize(50, false);
        check("power connected 1", SpeechAction.I_AM_CHARGING, manager.onPowerConnected());
        check("power connected 2", SpeechAction.I_AM_CHARGING, manager.onPowerConnected());
    }

    static void testInitialStateBelowThresholdDoesNotTriggerImmediately() {
        BatteryThresholdManager manager = new BatteryThresholdManager();
        manager.initialize(15, false);
        check("init 15: same 15", SpeechAction.NONE, manager.updateState(15, false));
        check("init 15: drop 10", SpeechAction.CHARGE_10_PERCENT, manager.updateState(10, false));
    }

    static void testCharging35And95() {
        BatteryThresholdManager manager = new BatteryThresholdManager();
        manager.initialize(30, false);
        check("charge 30", SpeechAction.NONE, manager.updateState(30, true));
        check("charge 34", SpeechAction.NONE, manager.updateState(34, true));
        check("charge 35", SpeechAction.CHARGE_35_PERCENT, manager.updateState(35, true));
        check("charge 36 no repeat", SpeechAction.NONE, manager.updateState(36, true));
        check("charge 94", SpeechAction.NONE, manager.updateState(94, true));
        check("charge 95", SpeechAction.ALMOST_CHARGED, manager.updateState(95, true));
        check("charge 96 no repeat", SpeechAction.NONE, manager.updateState(96, true));
        check("charge 95 no repeat", SpeechAction.NONE, manager.updateState(95, true));
    }

    static void testChargingStartedAbove35DoesNotAnnounce35() {
        BatteryThresholdManager manager = new BatteryThresholdManager();
        manager.initialize(50, false);
        check("above35 connect", SpeechAction.I_AM_CHARGING, manager.onPowerConnected());
        check("above35 update50", SpeechAction.NONE, manager.updateState(50, true));
        check("above35 update95 later", SpeechAction.ALMOST_CHARGED, manager.updateState(95, true));
    }

    static void testJumpFrom100To95Charging() {
        BatteryThresholdManager manager = new BatteryThresholdManager();
        manager.initialize(100, false);
        check("100->35 charging", SpeechAction.CHARGE_35_PERCENT, manager.updateState(35, true));
        check("100->95 charging", SpeechAction.ALMOST_CHARGED, manager.updateState(95, true));
    }

    static void testCharging10SuppressedThenUnplugWarns() {
        BatteryThresholdManager manager = new BatteryThresholdManager();
        manager.initialize(100, false);
        check("charge10 suppressed", SpeechAction.NONE, manager.updateState(10, true));
        check("unplug10 warns", SpeechAction.CHARGE_10_PERCENT, manager.updateState(10, false));
    }

    static void testPowerDisconnectAndReconnect() {
        BatteryThresholdManager manager = new BatteryThresholdManager();
        manager.initialize(100, false);
        manager.updateState(20, false);
        manager.updateState(25, true);
        check("disconnect", SpeechAction.NONE, manager.onPowerDisconnected());
        check("disconnect->20", SpeechAction.CHARGE_ME_PLEASE, manager.updateState(20, false));
    }
}
