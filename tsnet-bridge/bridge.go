package lanlinetsnet

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"runtime"
	"sort"
	"strings"
	"sync"
	"time"

	"tailscale.com/ipn"
	"tailscale.com/paths"
	"tailscale.com/tsnet"
)

const (
	StateDisconnected = "DISCONNECTED"
	StateStarting     = "STARTING"
	StateNeedsLogin   = "NEEDS_LOGIN"
	StateConnected    = "CONNECTED"
	StateError        = "ERROR"
)

// StatusCallback is implemented on the Kotlin side to receive live Tailscale status updates.
type StatusCallback interface {
	OnStateChanged(state string, authUrl string, tailscaleIp string, deviceName string, errorMsg string)
}

type peerDto struct {
	ID          string `json:"id"`
	HostName    string `json:"hostName"`
	DNSName     string `json:"dnsName"`
	TailscaleIP string `json:"tailscaleIp"`
	OS          string `json:"os"`
	Online      bool   `json:"online"`
}

var (
	bridgeMu         sync.Mutex
	activeServer     *tsnet.Server
	activeProxy      *loopbackProxy
	activeCancel     context.CancelFunc
	activeStateDir   string
	activeHostname   string
	activeCallback   StatusCallback
	lastState        = StateDisconnected
	lastAuthURL      = ""
	lastTailscaleIP  = ""
	lastDeviceName   = ""
	lastErrorMessage = ""

	logMu      sync.Mutex
	recentLogs []string

	rebindMu    sync.Mutex
	rebindTimer *time.Timer

	nudgeMu     sync.Mutex
	lastNudgeAt time.Time
)

const minNudgeInterval = 20 * time.Second

// NudgeNetwork asks the active tsnet LocalBackend to rebind its UDP/DERP sockets and refresh
// STUN endpoints after an idle timeout or Android Doze wake, rate-limited to avoid churn.
func NudgeNetwork() {
	defer func() { _ = recover() }()

	bridgeMu.Lock()
	hasServer := activeServer != nil
	bridgeMu.Unlock()
	if !hasServer {
		return
	}

	now := time.Now()
	nudgeMu.Lock()
	if !lastNudgeAt.IsZero() && now.Sub(lastNudgeAt) < minNudgeInterval {
		nudgeMu.Unlock()
		return
	}
	lastNudgeAt = now
	nudgeMu.Unlock()

	go performTailscaleNetworkRebind()
}

// scheduleTailscaleNetworkRebind coalesces rapid Android ConnectivityManager callbacks and asks
// the active tsnet LocalBackend to rebind its UDP/DERP sockets and refresh STUN endpoints so
// Wi-Fi <-> cellular transitions take effect immediately instead of waiting on pollingMon.
func scheduleTailscaleNetworkRebind() {
	bridgeMu.Lock()
	hasServer := activeServer != nil
	bridgeMu.Unlock()
	if !hasServer {
		return
	}

	rebindMu.Lock()
	if rebindTimer != nil {
		rebindTimer.Stop()
	}
	rebindTimer = time.AfterFunc(300*time.Millisecond, performTailscaleNetworkRebind)
	rebindMu.Unlock()
}

func cancelPendingNetworkRebind() {
	rebindMu.Lock()
	if rebindTimer != nil {
		rebindTimer.Stop()
		rebindTimer = nil
	}
	rebindMu.Unlock()
}

func performTailscaleNetworkRebind() {
	defer func() { _ = recover() }()

	bridgeMu.Lock()
	srv := activeServer
	bridgeMu.Unlock()
	if srv == nil {
		return
	}

	lc, err := srv.LocalClient()
	if err != nil {
		appendRecentLog("network rebind: local client unavailable: %v", err)
		return
	}

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	if err := lc.DebugAction(ctx, "rebind"); err != nil {
		appendRecentLog("network rebind action error: %v", err)
	}
	if err := lc.DebugAction(ctx, "restun"); err != nil {
		appendRecentLog("network restun action error: %v", err)
	}
}

const maxRecentLogs = 60

func appendRecentLog(format string, args ...any) {
	line := strings.TrimSpace(fmt.Sprintf(format, args...))
	if line == "" {
		return
	}
	logMu.Lock()
	recentLogs = append(recentLogs, line)
	if len(recentLogs) > maxRecentLogs {
		recentLogs = recentLogs[len(recentLogs)-maxRecentLogs:]
	}
	logMu.Unlock()
}

// GetRecentLogs returns recent local tsnet diagnostic lines kept in memory (never uploaded).
func GetRecentLogs() string {
	logMu.Lock()
	defer logMu.Unlock()
	return strings.Join(recentLogs, "\n")
}

// configureAndroidSandboxEnv ensures all directories consulted by Go stdlib and Tailscale
// (TS_LOGS_DIR, HOME, XDG_CACHE_HOME, XDG_CONFIG_HOME, TMPDIR, paths.AppSharedDir, and
// Android 14+ Conscrypt CA roots) resolve to valid writable/readable locations inside the
// Android app sandbox. Without this, Tailscale's logpolicy.LogsDir() panics with
// "no safe place found to store log state" because Android apps have no /tmp or $HOME.
func configureAndroidSandboxEnv(stateDir string) error {
	logsDir := filepath.Join(stateDir, "logs")
	cacheDir := filepath.Join(stateDir, "cache")
	configDir := filepath.Join(stateDir, "config")
	tmpDir := filepath.Join(stateDir, "tmp")

	for _, dir := range []string{stateDir, logsDir, cacheDir, configDir, tmpDir} {
		if err := os.MkdirAll(dir, 0o700); err != nil {
			return fmt.Errorf("create sandbox dir %s: %w", dir, err)
		}
	}

	_ = os.Setenv("TS_LOGS_DIR", logsDir)
	_ = os.Setenv("HOME", stateDir)
	_ = os.Setenv("XDG_CACHE_HOME", cacheDir)
	_ = os.Setenv("XDG_CONFIG_HOME", configDir)
	_ = os.Setenv("TMPDIR", tmpDir)
	paths.AppSharedDir.Store(stateDir)

	// Android 14+ (API 34+) moved system root CAs into the Conscrypt APEX module.
	// If present and SSL_CERT_DIR isn't already customized, expose both APEX and legacy dirs.
	if runtime.GOOS == "android" && os.Getenv("SSL_CERT_DIR") == "" {
		const apexCerts = "/apex/com.android.conscrypt/cacerts"
		if fi, err := os.Stat(apexCerts); err == nil && fi.IsDir() {
			_ = os.Setenv(
				"SSL_CERT_DIR",
				apexCerts+":/system/etc/security/cacerts:/data/misc/keychain/certs-added",
			)
		}
	}
	return nil
}

// Start boots the embedded Tailscale node and authenticated local loopback proxy.
// It returns immediately after starting background initialization and streams live
// state transitions to callback.
func Start(
	stateDir string,
	hostname string,
	authKey string,
	dnsServersCsv string,
	callback StatusCallback,
) (retErr error) {
	defer func() {
		if r := recover(); r != nil {
			retErr = fmt.Errorf("embedded Tailscale crashed during startup: %v", r)
		}
	}()

	cleanDir := strings.TrimSpace(stateDir)
	if cleanDir == "" {
		return errors.New("stateDir is required")
	}
	if err := configureAndroidSandboxEnv(cleanDir); err != nil {
		return err
	}

	cleanHost := sanitizeHostname(hostname)
	UpdateDnsServers(dnsServersCsv)
	installAndroidDnsResolver()
	installAndroidNetmon()

	// Ensure any previous instance is cleanly shut down first without flashing Disconnected.
	stopInternal(false)

	srv := &tsnet.Server{
		Dir:      cleanDir,
		Hostname: cleanHost,
		AuthKey:  strings.TrimSpace(authKey),
		Logf:     appendRecentLog,
		UserLogf: appendRecentLog,
	}

	if err := srv.Start(); err != nil {
		_ = srv.Close()
		return fmt.Errorf("start tsnet server: %w", err)
	}

	proxy, err := startLoopbackProxy(srv.Dial)
	if err != nil {
		_ = srv.Close()
		return fmt.Errorf("start loopback proxy: %w", err)
	}

	ctx, cancel := context.WithCancel(context.Background())

	bridgeMu.Lock()
	activeServer = srv
	activeProxy = proxy
	activeCancel = cancel
	activeStateDir = cleanDir
	activeHostname = cleanHost
	activeCallback = callback
	bridgeMu.Unlock()

	publishState(StateStarting, "", "", cleanHost, "")

	go watchTailscaleState(ctx, srv, cleanHost)
	return nil
}

// Stop cleanly shuts down the embedded Tailscale node and local loopback proxy
// while preserving persisted login state on disk for future launches.
func Stop() {
	defer func() { _ = recover() }()
	stopInternal(true)
}

func stopInternal(emitDisconnected bool) {
	cancelPendingNetworkRebind()

	nudgeMu.Lock()
	lastNudgeAt = time.Time{}
	nudgeMu.Unlock()

	bridgeMu.Lock()
	cancel := activeCancel
	proxy := activeProxy
	srv := activeServer
	host := activeHostname

	activeCancel = nil
	activeProxy = nil
	activeServer = nil
	bridgeMu.Unlock()

	if cancel != nil {
		cancel()
	}
	if proxy != nil {
		proxy.close()
	}
	if srv != nil {
		_ = srv.Close()
	}

	if emitDisconnected {
		publishState(StateDisconnected, "", "", host, "")
	}
}

// Logout signs this device out of Tailscale, shuts down the node, and deletes
// persisted tsnet credentials inside stateDir.
func Logout(stateDir string) (retErr error) {
	defer func() {
		if r := recover(); r != nil {
			retErr = fmt.Errorf("logout failed: %v", r)
		}
	}()

	bridgeMu.Lock()
	srv := activeServer
	dir := activeStateDir
	bridgeMu.Unlock()

	if dir == "" {
		dir = strings.TrimSpace(stateDir)
	}

	if srv != nil {
		if lc, err := srv.LocalClient(); err == nil {
			ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
			_ = lc.Logout(ctx)
			cancel()
		}
	}

	stopInternal(true)

	if dir != "" {
		if err := os.RemoveAll(dir); err != nil {
			return fmt.Errorf("clear tsnet state: %w", err)
		}
	}
	return nil
}

// GetProxyPort returns the ephemeral localhost port of the active loopback proxy,
// or 0 if not running.
func GetProxyPort() int {
	bridgeMu.Lock()
	defer bridgeMu.Unlock()
	if activeProxy == nil {
		return 0
	}
	return activeProxy.port
}

// GetProxyToken returns the per-launch secret required in X-LANline-Proxy-Token,
// or an empty string if the proxy is not running.
func GetProxyToken() string {
	bridgeMu.Lock()
	defer bridgeMu.Unlock()
	if activeProxy == nil {
		return ""
	}
	return activeProxy.token
}

// GetState returns the latest connection state string.
func GetState() string {
	bridgeMu.Lock()
	defer bridgeMu.Unlock()
	return lastState
}

// GetTailscaleIP returns the device's assigned Tailscale IPv4/IPv6 address if connected.
func GetTailscaleIP() string {
	bridgeMu.Lock()
	defer bridgeMu.Unlock()
	return lastTailscaleIP
}

// ListPeersJson returns a JSON array of other machines on the user's tailnet,
// sorted with online devices first and then alphabetically by hostname.
func ListPeersJson() (resultJson string, retErr error) {
	defer func() {
		if r := recover(); r != nil {
			resultJson = "[]"
			retErr = fmt.Errorf("list peers failed: %v", r)
		}
	}()

	bridgeMu.Lock()
	srv := activeServer
	bridgeMu.Unlock()

	if srv == nil {
		return "[]", errors.New("Tailscale is not connected")
	}

	lc, err := srv.LocalClient()
	if err != nil {
		return "[]", fmt.Errorf("local client unavailable: %w", err)
	}

	ctx, cancel := context.WithTimeout(context.Background(), 6*time.Second)
	defer cancel()

	st, err := lc.Status(ctx)
	if err != nil {
		return "[]", fmt.Errorf("fetch tailnet status: %w", err)
	}

	peers := make([]peerDto, 0, len(st.Peer))
	for _, p := range st.Peer {
		if p == nil || len(p.TailscaleIPs) == 0 {
			continue
		}
		primaryIP := p.TailscaleIPs[0].String()
		for _, addr := range p.TailscaleIPs {
			if addr.Is4() {
				primaryIP = addr.String()
				break
			}
		}
		dnsName := strings.TrimSuffix(p.DNSName, ".")
		hostName := strings.TrimSpace(p.HostName)
		if hostName == "" {
			hostName = dnsName
		}
		if hostName == "" {
			hostName = primaryIP
		}

		peers = append(peers, peerDto{
			ID:          string(p.ID),
			HostName:    hostName,
			DNSName:     dnsName,
			TailscaleIP: primaryIP,
			OS:          p.OS,
			Online:      p.Online,
		})
	}

	sort.Slice(peers, func(i, j int) bool {
		if peers[i].Online != peers[j].Online {
			return peers[i].Online
		}
		return strings.ToLower(peers[i].HostName) < strings.ToLower(peers[j].HostName)
	})

	encoded, err := json.Marshal(peers)
	if err != nil {
		return "[]", err
	}
	return string(encoded), nil
}

func watchTailscaleState(ctx context.Context, srv *tsnet.Server, fallbackHostname string) {
	defer func() {
		if r := recover(); r != nil {
			publishState(StateError, "", "", fallbackHostname, fmt.Sprintf("Tailscale watcher error: %v", r))
		}
	}()

	lc, err := srv.LocalClient()
	if err != nil {
		publishState(StateError, "", "", fallbackHostname, fmt.Sprintf("Failed to open Tailscale client: %v", err))
		return
	}

	watcher, err := lc.WatchIPNBus(ctx, ipn.NotifyInitialState)
	if err != nil {
		if ctx.Err() != nil {
			return
		}
		publishState(StateError, "", "", fallbackHostname, fmt.Sprintf("Failed to watch Tailscale state: %v", err))
		return
	}
	defer watcher.Close()

	var authMu sync.Mutex
	seenAuthURL := ""
	authPollStarted := false

	recordAuthURL := func(raw string) {
		trimmed := strings.TrimSpace(raw)
		if trimmed == "" {
			return
		}
		authMu.Lock()
		seenAuthURL = trimmed
		authMu.Unlock()
		publishState(StateNeedsLogin, trimmed, "", fallbackHostname, "")
	}

	startAuthURLFallbackPoll := func() {
		authMu.Lock()
		if authPollStarted || seenAuthURL != "" {
			authMu.Unlock()
			return
		}
		authPollStarted = true
		authMu.Unlock()

		go func() {
			defer func() { _ = recover() }()
			retriggered := false
			ticker := time.NewTicker(500 * time.Millisecond)
			defer ticker.Stop()

			for attempt := 0; attempt < 30; attempt++ {
				select {
				case <-ctx.Done():
					return
				case <-ticker.C:
				}

				authMu.Lock()
				alreadyHave := seenAuthURL != ""
				authMu.Unlock()
				if alreadyHave {
					return
				}

				statusCtx, cancel := context.WithTimeout(ctx, 3*time.Second)
				st, stErr := lc.StatusWithoutPeers(statusCtx)
				cancel()
				if stErr == nil && st != nil {
					if st.BackendState == "Running" {
						return
					}
					if url := strings.TrimSpace(st.AuthURL); url != "" {
						recordAuthURL(url)
						return
					}
				}

				// tsnet.Server.Start() already triggers StartLoginInteractive on NeedsLogin.
				// Only nudge it once after ~2.5s if no AuthURL has appeared yet.
				if attempt == 5 && !retriggered {
					retriggered = true
					loginCtx, loginCancel := context.WithTimeout(ctx, 15*time.Second)
					loginErr := lc.StartLoginInteractive(loginCtx)
					loginCancel()
					if loginErr != nil && ctx.Err() == nil {
						appendRecentLog("fallback StartLoginInteractive error: %v", loginErr)
					}
				}
			}
		}()
	}

	for {
		n, err := watcher.Next()
		if err != nil {
			if ctx.Err() != nil {
				return
			}
			publishState(StateError, "", "", fallbackHostname, fmt.Sprintf("Tailscale connection interrupted: %v", err))
			return
		}

		if n.ErrMessage != nil && strings.TrimSpace(*n.ErrMessage) != "" {
			publishState(StateError, "", "", fallbackHostname, strings.TrimSpace(*n.ErrMessage))
		}

		if n.BrowseToURL != nil && strings.TrimSpace(*n.BrowseToURL) != "" {
			recordAuthURL(*n.BrowseToURL)
		}

		if n.State == nil {
			continue
		}

		switch *n.State {
		case ipn.NeedsLogin:
			authMu.Lock()
			authURL := seenAuthURL
			authMu.Unlock()

			if authURL == "" {
				if st, stErr := lc.StatusWithoutPeers(ctx); stErr == nil && st != nil && strings.TrimSpace(st.AuthURL) != "" {
					authURL = strings.TrimSpace(st.AuthURL)
				}
			}
			if authURL != "" {
				recordAuthURL(authURL)
			} else {
				publishState(StateStarting, "", "", fallbackHostname, "")
				startAuthURLFallbackPoll()
			}

		case ipn.Running:
			authMu.Lock()
			seenAuthURL = ""
			authPollStarted = false
			authMu.Unlock()

			ipStr := ""
			deviceName := fallbackHostname
			if st, stErr := lc.StatusWithoutPeers(ctx); stErr == nil && st != nil && st.Self != nil {
				if len(st.Self.TailscaleIPs) > 0 {
					ipStr = st.Self.TailscaleIPs[0].String()
					for _, addr := range st.Self.TailscaleIPs {
						if addr.Is4() {
							ipStr = addr.String()
							break
						}
					}
				}
				if name := strings.TrimSpace(st.Self.HostName); name != "" {
					deviceName = name
				}
			}
			publishState(StateConnected, "", ipStr, deviceName, "")

		case ipn.Starting, ipn.NeedsMachineAuth:
			publishState(StateStarting, "", "", fallbackHostname, "")

		case ipn.Stopped:
			publishState(StateDisconnected, "", "", fallbackHostname, "")
		}
	}
}

func publishState(state, authURL, tailscaleIP, deviceName, errorMsg string) {
	bridgeMu.Lock()
	if state == lastState &&
		authURL == lastAuthURL &&
		tailscaleIP == lastTailscaleIP &&
		deviceName == lastDeviceName &&
		errorMsg == lastErrorMessage {
		bridgeMu.Unlock()
		return
	}
	lastState = state
	lastAuthURL = authURL
	lastTailscaleIP = tailscaleIP
	lastDeviceName = deviceName
	lastErrorMessage = errorMsg
	cb := activeCallback
	bridgeMu.Unlock()

	if cb != nil {
		cb.OnStateChanged(state, authURL, tailscaleIP, deviceName, errorMsg)
	}
}

func sanitizeHostname(raw string) string {
	trimmed := strings.ToLower(strings.TrimSpace(raw))
	if trimmed == "" {
		return "lanline-android"
	}
	var b strings.Builder
	for _, r := range trimmed {
		switch {
		case r >= 'a' && r <= 'z', r >= '0' && r <= '9', r == '-':
			b.WriteRune(r)
		case r == ' ' || r == '_' || r == '.':
			b.WriteByte('-')
		}
	}
	cleaned := strings.Trim(b.String(), "-")
	if cleaned == "" {
		return "lanline-android"
	}
	if len(cleaned) > 63 {
		cleaned = strings.TrimRight(cleaned[:63], "-")
	}
	return cleaned
}
