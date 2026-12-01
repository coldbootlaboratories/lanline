package com.lanline.app.domain.model

enum class RoutingMode {
    /**
     * Smart automatic routing:
     * - If the server has both a Tailscale address (primary) and a Home Wi-Fi address, uses
     *   fast direct Home Wi-Fi whenever reachable on local Wi-Fi, and seamlessly switches to
     *   Tailscale when away from home or on cellular.
     * - If the server has a single address, routes Tailscale IPs (`100.64.0.0/10`,
     *   `fd7a:115c:a1e0::/48`) and `*.ts.net` MagicDNS names through embedded Tailscale, and
     *   all other addresses directly over local Wi-Fi.
     */
    AUTO,

    /** Always connect directly over local Wi-Fi / LAN without using Tailscale. */
    DIRECT_LAN,

    /** Always route through LANline's embedded Tailscale tunnel, even while at home on Wi-Fi. */
    TAILSCALE,
}

/**
 * The concrete network path used for a live request to a server node.
 */
enum class ActiveRoute(val displayName: String) {
    DIRECT_WIFI("Home Wi-Fi"),
    TAILSCALE("Tailscale"),
}
