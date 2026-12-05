package dev.shizzi;

import android.os.ParcelFileDescriptor;

interface ITetherService {

    String start(boolean logging, String vpnMode, String wiredTethering, boolean isWifiHotspotOn, String dnsServers) = 0;

    void setLogging(boolean enabled) = 1;

    String stop() = 2;

    String releaseOrphanedDownstream(in String[] types) = 3;

    String getStatus() = 4;

    String runProbes(boolean attemptTethering, int availabilityTimeoutMs) = 5;

    void clearLog() = 6;

    String checkCompatibility() = 7;

    String installTetheringApex(in ParcelFileDescriptor apex) = 8;

    String rebootDevice() = 9;

    int getContractVersion() = 10;

    /**
     * Portal: mode 1 keeps guests on the sign-in page, mode 0 opens the
     * internet. Points the redirect at the hotspot's own address on port.
     * Returns JSON with the mode and target, or an error.
     */
    String setPortal(int mode, int port) = 11;

    /**
     * Portal: the names devices on the hotspot gave when they joined (their
     * DHCP host names), as a JSON object from IPv4 address to name, or
     * {"error": ...}. Read from the DHCP server's log in dumpsys network_stack.
     */
    String getGuestNames() = 12;

    /**
     * Portal: the devices on the Wi-Fi hotspot now, as JSON
     * {"guests": [{"address": "172.21.10.57", "name": "S10" or null}]}, or
     * {"error": ...}. Addresses come from the hotspot interface's neighbours
     * (ip neigh), names as in getGuestNames.
     */
    String getGuests() = 13;

    // Shizuku calls this on an old helper when a new version starts or the app unbinds with remove.
    void destroy() = 16777114;
}
