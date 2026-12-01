package lanlinetsnet

import (
	"encoding/json"
	"net"
	"strings"
	"sync"

	"tailscale.com/net/netmon"
)

type androidInterfaceDto struct {
	Name         string   `json:"name"`
	Index        int      `json:"index"`
	MTU          int      `json:"mtu"`
	Up           bool     `json:"up"`
	Loopback     bool     `json:"loopback"`
	PointToPoint bool     `json:"pointToPoint"`
	Multicast    bool     `json:"multicast"`
	Addrs        []string `json:"addrs"`
}

var (
	netmonMu          sync.RWMutex
	cachedInterfaces  []netmon.Interface
	hasNetworkSnap    bool
	lastNetworkSig    string
	netmonOnce        sync.Once
)

// installAndroidNetmon registers a custom netmon interface getter backed by Android's
// ConnectivityManager snapshot so Tailscale never invokes net.Interfaces() / RTM_GETLINK,
// which Android 11+ (API 30+) blocks with "netlinkrib: permission denied".
func installAndroidNetmon() {
	netmonOnce.Do(func() {
		netmon.RegisterInterfaceGetter(getAndroidInterfaces)
	})
}

// UpdateNetworkState pushes the latest Android ConnectivityManager snapshot into the Go bridge:
// active DNS servers, default route interface name, default gateway IP, and interface list JSON.
// When the active interface or address snapshot changes while Tailscale is running, it triggers
// a debounced socket rebind + re-STUN so Wi-Fi <-> cellular transitions recover immediately
// instead of waiting for Android's 10-minute pollingMon interval.
func UpdateNetworkState(
	dnsServersCsv string,
	defaultInterface string,
	defaultGateway string,
	interfacesJson string,
) {
	defer func() { _ = recover() }()

	cleanIf := strings.TrimSpace(defaultInterface)
	cleanGw := strings.TrimSpace(defaultGateway)
	cleanJson := strings.TrimSpace(interfacesJson)
	sig := cleanIf + "|" + cleanGw + "|" + cleanJson

	UpdateDnsServers(dnsServersCsv)
	parsed := parseAndroidInterfacesJson(cleanJson)

	netmonMu.Lock()
	changed := hasNetworkSnap && sig != lastNetworkSig
	cachedInterfaces = parsed
	lastNetworkSig = sig
	hasNetworkSnap = true
	netmonMu.Unlock()

	updateAndroidDefaultRoute(cleanIf, cleanGw)

	if changed {
		scheduleTailscaleNetworkRebind()
	}
}

func getAndroidInterfaces() ([]netmon.Interface, error) {
	netmonMu.RLock()
	defer netmonMu.RUnlock()

	if len(cachedInterfaces) == 0 {
		return defaultLoopbackInterfaces(), nil
	}

	out := make([]netmon.Interface, len(cachedInterfaces))
	copy(out, cachedInterfaces)
	return out, nil
}

func parseAndroidInterfacesJson(rawJson string) []netmon.Interface {
	trimmed := strings.TrimSpace(rawJson)
	if trimmed == "" {
		return defaultLoopbackInterfaces()
	}

	var dtos []androidInterfaceDto
	if err := json.Unmarshal([]byte(trimmed), &dtos); err != nil || len(dtos) == 0 {
		return defaultLoopbackInterfaces()
	}

	result := make([]netmon.Interface, 0, len(dtos))
	nextIndex := 1
	hasLoopback := false

	for _, dto := range dtos {
		name := strings.TrimSpace(dto.Name)
		if name == "" {
			continue
		}

		idx := dto.Index
		if idx <= 0 {
			idx = nextIndex
		}
		nextIndex = idx + 1

		mtu := dto.MTU
		if mtu <= 0 {
			mtu = 1500
		}

		var flags net.Flags
		if dto.Up {
			flags |= net.FlagUp | net.FlagRunning
		}
		if dto.Loopback {
			flags |= net.FlagLoopback
			hasLoopback = true
		}
		if dto.PointToPoint {
			flags |= net.FlagPointToPoint
		}
		if dto.Multicast {
			flags |= net.FlagMulticast
		}
		if !dto.Loopback && !dto.PointToPoint {
			flags |= net.FlagBroadcast
		}

		// Always allocate a non-nil slice so netmon.Interface.Addrs() NEVER falls
		// back to stdlib Interface.Addrs() (which triggers netlinkrib on Android).
		altAddrs := make([]net.Addr, 0, len(dto.Addrs))
		for _, cidr := range dto.Addrs {
			if ipNet := parseAddrToIPNet(cidr); ipNet != nil {
				altAddrs = append(altAddrs, ipNet)
			}
		}

		result = append(result, netmon.Interface{
			Interface: &net.Interface{
				Index: idx,
				MTU:   mtu,
				Name:  name,
				Flags: flags,
			},
			AltAddrs: altAddrs,
		})
	}

	if !hasLoopback {
		result = append(result, defaultLoopbackInterfaces()...)
	}
	if len(result) == 0 {
		return defaultLoopbackInterfaces()
	}
	return result
}

func parseAddrToIPNet(raw string) *net.IPNet {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return nil
	}
	// Strip IPv6 zone identifier if present (e.g. fe80::1%wlan0/64)
	if pct := strings.IndexByte(trimmed, '%'); pct >= 0 {
		if slash := strings.IndexByte(trimmed[pct:], '/'); slash >= 0 {
			trimmed = trimmed[:pct] + trimmed[pct+slash:]
		} else {
			trimmed = trimmed[:pct]
		}
	}

	if strings.Contains(trimmed, "/") {
		ip, ipNet, err := net.ParseCIDR(trimmed)
		if err != nil {
			return nil
		}
		return &net.IPNet{IP: ip, Mask: ipNet.Mask}
	}

	ip := net.ParseIP(trimmed)
	if ip == nil {
		return nil
	}
	if v4 := ip.To4(); v4 != nil {
		return &net.IPNet{IP: v4, Mask: net.CIDRMask(32, 32)}
	}
	return &net.IPNet{IP: ip, Mask: net.CIDRMask(128, 128)}
}

func defaultLoopbackInterfaces() []netmon.Interface {
	loV4 := &net.IPNet{IP: net.IPv4(127, 0, 0, 1), Mask: net.CIDRMask(8, 32)}
	loV6 := &net.IPNet{IP: net.IPv6loopback, Mask: net.CIDRMask(128, 128)}
	return []netmon.Interface{
		{
			Interface: &net.Interface{
				Index: 1,
				MTU:   65536,
				Name:  "lo",
				Flags: net.FlagUp | net.FlagRunning | net.FlagLoopback,
			},
			AltAddrs: []net.Addr{loV4, loV6},
		},
	}
}
