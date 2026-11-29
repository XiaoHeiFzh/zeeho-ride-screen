package io.github.shaonialife.carptocar.zeeho;

import org.junit.Test;
import java.util.List;

import static org.junit.Assert.*;

public class ZeehoP2pProfileTest {
    @Test public void oldProfileRemainsOrdinaryWifi() {
        ZeehoDashboardProfile old = new ZeehoDashboardProfile("AE5i Pro", "ZEEHO-123", null,
                "192.168.0.1", ZeehoDashboardProfile.Security.OPEN);
        assertEquals(ZeehoDashboardProfile.Transport.WIFI, old.transport);
    }

    @Test public void rememberedPeerGetsFullDiscoveryMinuteAfterColdStart() {
        assertEquals(60_000, ZeehoP2pPairingPolicy.discoveryMillis(true));
        assertEquals(60_000, ZeehoP2pPairingPolicy.discoveryMillis(false));
    }

    @Test public void savedAddressAloneDoesNotProvePeerIsDiscoverable() {
        assertNull(ZeehoP2pPeerPolicy.choose(List.of(), "ZEEHO-abc123", "12:34:56:78:9a:bc"));
    }

    @Test public void directProfileUsesPeerIdentityWithoutWifiPassword() {
        ZeehoDashboardProfile direct = new ZeehoDashboardProfile("AE5i Pro", "ZEEHO-abc123", null,
                "192.168.0.1", ZeehoDashboardProfile.Security.OPEN, 1024, 480, true,
                ZeehoDashboardProfile.Kind.AE5I_PRO, ZeehoDashboardProfile.Transport.P2P,
                "12:34:56:78:9a:bc");
        assertTrue(direct.valid());
        assertNull(direct.credentialKey());
        assertFalse(direct.canRequestNetwork(false));
    }

    @Test public void exactAddressWinsAndAmbiguousNameDoesNotAutoSelect() {
        List<ZeehoP2pPeerPolicy.Peer> peers = List.of(
                new ZeehoP2pPeerPolicy.Peer("ZEEHO-abc123", "12:34:56:78:9a:bc"),
                new ZeehoP2pPeerPolicy.Peer("ZEEHO-abc123", "22:34:56:78:9a:bc"));
        assertEquals("12:34:56:78:9a:bc",
                ZeehoP2pPeerPolicy.choose(peers, "ZEEHO-abc123", "12:34:56:78:9a:bc").address);
        assertNull(ZeehoP2pPeerPolicy.choose(peers, "ZEEHO-abc123", null));
    }

    @Test public void phoneGroupOwnerHasNoInferredTargetAddress() {
        assertNull(ZeehoP2pPeerPolicy.targetIp(true, "192.168.49.1"));
        assertEquals("192.168.49.1", ZeehoP2pPeerPolicy.targetIp(false, "192.168.49.1"));
    }

    @Test public void activeGroupMustContainTheSavedPeer() {
        List<ZeehoP2pPeerPolicy.Peer> group = List.of(
                new ZeehoP2pPeerPolicy.Peer("ZEEHO-abc123", "12:34:56:78:9a:bc"));
        assertTrue(ZeehoP2pPeerPolicy.contains(group, "ZEEHO-abc123", "12:34:56:78:9a:bc"));
        assertFalse(ZeehoP2pPeerPolicy.contains(group, "ZEEHO-abc123", "22:34:56:78:9a:bc"));
    }

    @Test public void connectedInstrumentAppearsOnceAlongsideScannedPeers() {
        var scanned = List.of(
            new ZeehoP2pPeerPolicy.Peer("ZEEHO-a", "12:34:56:78:9a:bc"),
            new ZeehoP2pPeerPolicy.Peer("DIRECT-other", "22:34:56:78:9a:bc"));
        var connected = new ZeehoP2pPeerPolicy.Peer("ZEEHO-a", "12:34:56:78:9a:bc");
        var result = ZeehoP2pPeerPolicy.merge(scanned, connected);
        assertEquals(2, result.size());
        assertEquals("12:34:56:78:9a:bc", result.get(0).address);
    }

    @Test public void existingGroupIsNotReadyUntilAddressAndRoleAreProven() {
        assertFalse(ZeehoP2pPeerPolicy.readyForPxc(true, true, null, false, "192.168.49.1"));
        assertFalse(ZeehoP2pPeerPolicy.readyForPxc(true, false, "192.168.49.2", false, "192.168.49.1"));
        assertFalse(ZeehoP2pPeerPolicy.readyForPxc(true, true, "192.168.49.1", true, "192.168.49.1"));
        assertTrue(ZeehoP2pPeerPolicy.readyForPxc(true, true, "192.168.49.2", false, "192.168.49.1"));
    }
}
