package lanlinetsnet

import (
	"context"
	"net"
	"runtime"
	"strings"
	"sync"
	"time"
)

var (
	dnsMu         sync.RWMutex
	activeServers = []string{"1.1.1.1:53", "8.8.8.8:53"}
	dnsOnce       sync.Once
)

// installAndroidDnsResolver configures Go's net.DefaultResolver when running without cgo.
// On Android gomobile builds (GOOS=android with CGO_ENABLED=1), Go's standard cgo resolver
// already delegates to bionic getaddrinfo -> Android dnsproxyd, which natively supports
// Private DNS (DoT/DoH), Wi-Fi DNS, and IPv6-only cellular DNS64/NAT64 without needing raw
// UDP/53 sockets. Leaving net.DefaultResolver untouched on Android cgo avoids breaking on
// networks that block outbound port 53.
func installAndroidDnsResolver() {
	if runtime.GOOS == "android" {
		return
	}
	dnsOnce.Do(func() {
		net.DefaultResolver = &net.Resolver{
			PreferGo: true,
			Dial: func(ctx context.Context, network, _ string) (net.Conn, error) {
				servers := snapshotDnsServers()
				dialer := &net.Dialer{Timeout: 4 * time.Second}
				var lastErr error
				for _, server := range servers {
					conn, err := dialer.DialContext(ctx, network, server)
					if err == nil {
						return conn, nil
					}
					lastErr = err
				}
				return nil, lastErr
			},
		}
	})
}

// UpdateDnsServers updates the active DNS server list supplied by Android's ConnectivityManager.
// Servers should be passed as a comma-separated list of IP addresses (IPv4 or IPv6), with or
// without ports. Safe public fallbacks are always appended at the end.
func UpdateDnsServers(dnsServersCsv string) {
	parsed := parseDnsServerList(dnsServersCsv)
	dnsMu.Lock()
	activeServers = parsed
	dnsMu.Unlock()
}

func snapshotDnsServers() []string {
	dnsMu.RLock()
	defer dnsMu.RUnlock()
	out := make([]string, len(activeServers))
	copy(out, activeServers)
	return out
}

func parseDnsServerList(csv string) []string {
	seen := make(map[string]struct{})
	result := make([]string, 0, 6)

	addServer := func(raw string) {
		trimmed := strings.TrimSpace(raw)
		if trimmed == "" {
			return
		}
		// Strip IPv6 zone identifier if present (e.g. fe80::1%wlan0)
		if pct := strings.IndexByte(trimmed, '%'); pct >= 0 {
			trimmed = trimmed[:pct]
		}
		var hostPort string
		if _, _, err := net.SplitHostPort(trimmed); err == nil {
			hostPort = trimmed
		} else if ip := net.ParseIP(trimmed); ip != nil {
			hostPort = net.JoinHostPort(ip.String(), "53")
		} else {
			return
		}
		if _, exists := seen[hostPort]; !exists {
			seen[hostPort] = struct{}{}
			result = append(result, hostPort)
		}
	}

	for _, part := range strings.Split(csv, ",") {
		addServer(part)
	}
	// Always keep reliable fallback resolvers in case Android reports empty or unreachable DNS.
	addServer("1.1.1.1")
	addServer("8.8.8.8")
	return result
}
