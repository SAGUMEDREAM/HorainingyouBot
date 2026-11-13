package cc.thonly.horainingyoubot.dashboard;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DashboardSettingsTest {

    @Test
    void matchesExactIp() {
        assertTrue(DashboardSettings.matchesIp("127.0.0.1", "127.0.0.1"));
        assertFalse(DashboardSettings.matchesIp("127.0.0.1", "127.0.0.2"));
    }

    @Test
    void matchesWildcardPrefix() {
        assertTrue(DashboardSettings.matchesIp("192.168.*", "192.168.1.10"));
        assertFalse(DashboardSettings.matchesIp("192.168.*", "10.0.0.1"));
    }

    @Test
    void matchesCidr() {
        assertTrue(DashboardSettings.matchesIp("10.0.0.0/8", "10.12.34.56"));
        assertFalse(DashboardSettings.matchesIp("10.0.0.0/8", "11.12.34.56"));
        assertFalse(DashboardSettings.matchesIp("10.0.0.0/33", "10.0.0.1"));
    }

    @Test
    void matchesIpv4MappedAddress() {
        assertTrue(DashboardSettings.matchesIp("127.0.0.1", "::ffff:127.0.0.1"));
    }

    @Test
    void rejectsInvalidRule() {
        assertFalse(DashboardSettings.matchesIp("", "127.0.0.1"));
        assertFalse(DashboardSettings.matchesIp("10.0.0.0/8", ""));
    }
}
