package io.github.shaonialife.carptocar.zeeho;

import java.util.List;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;

/** Prevent accidental pairing to a neighbouring vehicle with the same display name. */
public final class ZeehoP2pPeerPolicy {
    private ZeehoP2pPeerPolicy() {}

    public static final class Peer {
        public final String name;
        public final String address;
        public Peer(String name, String address) {
            this.name = name;
            this.address = address;
        }
    }

    public static Peer choose(List<Peer> peers, String name, String address) {
        Peer found = null;
        for (Peer peer : peers) {
            boolean matches = address != null ? address.equalsIgnoreCase(peer.address)
                    : name != null && name.equals(peer.name);
            if (!matches) continue;
            if (found != null) return null;
            found = peer;
        }
        return found;
    }

    public static boolean contains(List<Peer> peers, String name, String address) {
        return choose(peers, name, address) != null;
    }

    /** Show the already connected instrument first, even if discovery omits it. */
    public static List<Peer> merge(List<Peer> scanned, Peer connected) {
        LinkedHashMap<String, Peer> unique = new LinkedHashMap<>();
        if (connected != null && connected.address != null)
            unique.put(connected.address.toLowerCase(Locale.ROOT), connected);
        for (Peer peer : scanned) if (peer != null && peer.address != null)
            unique.putIfAbsent(peer.address.toLowerCase(Locale.ROOT), peer);
        return new ArrayList<>(unique.values());
    }

    public static String targetIp(boolean phoneIsGroupOwner, String groupOwnerIp) {
        return phoneIsGroupOwner || !ZeehoDashboardProfile.validIpv4(groupOwnerIp) ? null : groupOwnerIp;
    }

    public static boolean readyForPxc(boolean samePeer, boolean groupFormed, String localIp,
                                       boolean phoneIsGroupOwner, String ownerIp) {
        return samePeer && groupFormed && ZeehoDashboardProfile.validIpv4(localIp)
                && targetIp(phoneIsGroupOwner, ownerIp) != null;
    }
}
