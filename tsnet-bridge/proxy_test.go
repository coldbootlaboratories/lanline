package lanlinetsnet

import (
	"bufio"
	"context"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"

	"tailscale.com/logpolicy"
	"tailscale.com/paths"
)

func TestProxyRejectsMissingOrInvalidToken(t *testing.T) {
	dialer := &net.Dialer{}
	proxy, err := startLoopbackProxy(dialer.DialContext)
	if err != nil {
		t.Fatalf("startLoopbackProxy failed: %v", err)
	}
	defer proxy.close()

	baseURL := fmt.Sprintf("http://127.0.0.1:%d/proxy/v1/models", proxy.port)

	// Missing token
	resp, err := http.Get(baseURL)
	if err != nil {
		t.Fatalf("GET failed: %v", err)
	}
	_ = resp.Body.Close()
	if resp.StatusCode != http.StatusForbidden {
		t.Fatalf("expected 403 for missing token, got %d", resp.StatusCode)
	}

	// Wrong token
	req, _ := http.NewRequest(http.MethodGet, baseURL, nil)
	req.Header.Set(ProxyTokenHeader, "wrong-token")
	req.Header.Set(TargetOriginHeader, "http://127.0.0.1:1234")
	resp, err = http.DefaultClient.Do(req)
	if err != nil {
		t.Fatalf("GET with wrong token failed: %v", err)
	}
	_ = resp.Body.Close()
	if resp.StatusCode != http.StatusForbidden {
		t.Fatalf("expected 403 for wrong token, got %d", resp.StatusCode)
	}
}

func TestProxyForwardsAuthAndStripsInternalHeaders(t *testing.T) {
	var seenPath string
	var seenAuth string
	var seenProxyToken string
	var seenTargetOrigin string

	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		seenPath = r.URL.RequestURI()
		seenAuth = r.Header.Get("Authorization")
		seenProxyToken = r.Header.Get(ProxyTokenHeader)
		seenTargetOrigin = r.Header.Get(TargetOriginHeader)
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(`{"data":[{"id":"qwen2.5-32b"}]}`))
	}))
	defer upstream.Close()

	dialer := &net.Dialer{}
	proxy, err := startLoopbackProxy(dialer.DialContext)
	if err != nil {
		t.Fatalf("startLoopbackProxy failed: %v", err)
	}
	defer proxy.close()

	req, _ := http.NewRequest(
		http.MethodGet,
		fmt.Sprintf("http://127.0.0.1:%d/proxy/v1/models?limit=10", proxy.port),
		nil,
	)
	req.Header.Set(ProxyTokenHeader, proxy.token)
	req.Header.Set(TargetOriginHeader, upstream.URL)
	req.Header.Set("Authorization", "Bearer hermes-secret")

	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatalf("proxy request failed: %v", err)
	}
	defer resp.Body.Close()

	body, _ := io.ReadAll(resp.Body)
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("expected 200, got %d: %s", resp.StatusCode, string(body))
	}
	if seenPath != "/v1/models?limit=10" {
		t.Fatalf("expected forwarded path /v1/models?limit=10, got %q", seenPath)
	}
	if seenAuth != "Bearer hermes-secret" {
		t.Fatalf("expected Authorization header forwarded, got %q", seenAuth)
	}
	if seenProxyToken != "" || seenTargetOrigin != "" {
		t.Fatalf("internal LANline headers leaked upstream: token=%q origin=%q", seenProxyToken, seenTargetOrigin)
	}
}

func TestProxyFlushesSseImmediatelyWithoutBuffering(t *testing.T) {
	releaseSecondChunk := make(chan struct{})

	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		flusher, ok := w.(http.Flusher)
		if !ok {
			http.Error(w, "no flusher", http.StatusInternalServerError)
			return
		}
		w.Header().Set("Content-Type", "text/event-stream; charset=utf-8")
		w.WriteHeader(http.StatusOK)
		_, _ = fmt.Fprint(w, "data: {\"choices\":[{\"delta\":{\"content\":\"first\"}}]}\n\n")
		flusher.Flush()

		select {
		case <-releaseSecondChunk:
		case <-r.Context().Done():
			return
		case <-time.After(5 * time.Second):
			return
		}

		_, _ = fmt.Fprint(w, "data: [DONE]\n\n")
		flusher.Flush()
	}))
	defer upstream.Close()

	dialer := &net.Dialer{}
	proxy, err := startLoopbackProxy(dialer.DialContext)
	if err != nil {
		t.Fatalf("startLoopbackProxy failed: %v", err)
	}
	defer proxy.close()

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	req, _ := http.NewRequestWithContext(
		ctx,
		http.MethodPost,
		fmt.Sprintf("http://127.0.0.1:%d/proxy/v1/chat/completions", proxy.port),
		strings.NewReader(`{"model":"test","messages":[],"stream":true}`),
	)
	req.Header.Set(ProxyTokenHeader, proxy.token)
	req.Header.Set(TargetOriginHeader, upstream.URL)

	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatalf("SSE proxy request failed: %v", err)
	}
	defer resp.Body.Close()

	reader := bufio.NewReader(resp.Body)
	firstLineCh := make(chan string, 1)
	go func() {
		line, _ := reader.ReadString('\n')
		firstLineCh <- line
	}()

	// Chunk 1 MUST arrive before we release chunk 2 — proves zero buffering!
	select {
	case line := <-firstLineCh:
		if !strings.Contains(line, `"first"`) {
			t.Fatalf("unexpected first SSE line: %q", line)
		}
	case <-time.After(2 * time.Second):
		t.Fatal("first SSE chunk was buffered instead of flushed immediately")
	}

	close(releaseSecondChunk)
	rest, _ := io.ReadAll(reader)
	if !strings.Contains(string(rest), "[DONE]") {
		t.Fatalf("expected [DONE] in remaining stream, got %q", string(rest))
	}
}

func TestParseDnsServerList(t *testing.T) {
	servers := parseDnsServerList("192.168.1.1, fe80::1%wlan0, 8.8.8.8:53, invalid-entry")
	if len(servers) < 4 {
		t.Fatalf("expected parsed + fallback DNS servers, got %v", servers)
	}
	if servers[0] != "192.168.1.1:53" {
		t.Fatalf("expected 192.168.1.1:53 first, got %q", servers[0])
	}
	if servers[1] != "[fe80::1]:53" {
		t.Fatalf("expected [fe80::1]:53 second, got %q", servers[1])
	}
}

func TestParseAndroidInterfacesJsonPopulatesAltAddrs(t *testing.T) {
	raw := `[
		{"name":"wlan0","index":12,"mtu":1500,"up":true,"loopback":false,"multicast":true,"addrs":["192.168.1.42/24","fe80::1%wlan0/64"]},
		{"name":"rmnet0","index":13,"mtu":1420,"up":true,"loopback":false,"pointToPoint":true,"addrs":[]}
	]`
	ifaces := parseAndroidInterfacesJson(raw)
	if len(ifaces) != 3 {
		t.Fatalf("expected wlan0 + rmnet0 + synthetic lo, got %d interfaces", len(ifaces))
	}
	if ifaces[0].Name != "wlan0" || !ifaces[0].IsUp() {
		t.Fatalf("unexpected first interface: %+v", ifaces[0])
	}
	addrs, err := ifaces[0].Addrs()
	if err != nil || len(addrs) != 2 {
		t.Fatalf("expected 2 addresses on wlan0, got %v (err=%v)", addrs, err)
	}
	if !strings.HasPrefix(addrs[0].String(), "192.168.1.42/") {
		t.Fatalf("expected 192.168.1.42 CIDR, got %q", addrs[0].String())
	}
	// Even with empty addrs, AltAddrs must be non-nil so Addrs() never hits netlinkrib.
	if ifaces[1].AltAddrs == nil {
		t.Fatal("expected non-nil AltAddrs on interface with zero addresses")
	}
}

func TestConfigureAndroidSandboxEnvPreventsLogsDirPanic(t *testing.T) {
	baseDir := t.TempDir()
	stateDir := filepath.Join(baseDir, "lanline_tsnet")

	t.Setenv("TS_LOGS_DIR", "")
	t.Setenv("HOME", "")
	t.Setenv("XDG_CACHE_HOME", "")
	t.Setenv("XDG_CONFIG_HOME", "")
	t.Setenv("TMPDIR", "")

	if err := configureAndroidSandboxEnv(stateDir); err != nil {
		t.Fatalf("configureAndroidSandboxEnv failed: %v", err)
	}

	expectedLogs := filepath.Join(stateDir, "logs")
	if got := os.Getenv("TS_LOGS_DIR"); got != expectedLogs {
		t.Fatalf("expected TS_LOGS_DIR=%q, got %q", expectedLogs, got)
	}
	if got := paths.AppSharedDir.Load(); got != stateDir {
		t.Fatalf("expected AppSharedDir=%q, got %q", stateDir, got)
	}
	if got := logpolicy.LogsDir(func(string, ...any) {}); got != expectedLogs {
		t.Fatalf("expected logpolicy.LogsDir()=%q, got %q", expectedLogs, got)
	}
}

func TestProxyBoundsHangingUpstreamDialTimeout(t *testing.T) {
	hangingDial := func(ctx context.Context, network, addr string) (net.Conn, error) {
		<-ctx.Done()
		return nil, ctx.Err()
	}

	handler := newProxyHandlerWithTimeout("secret-tok", hangingDial, 150*time.Millisecond)
	srv := httptest.NewServer(handler)
	defer srv.Close()

	start := time.Now()
	req, _ := http.NewRequest(http.MethodPost, srv.URL+"/proxy/v1/chat/completions", strings.NewReader(`{}`))
	req.Header.Set(ProxyTokenHeader, "secret-tok")
	req.Header.Set(TargetOriginHeader, "http://100.64.0.99:1234")

	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatalf("expected HTTP 504 response from proxy, got transport error: %v", err)
	}
	defer resp.Body.Close()

	elapsed := time.Since(start)
	if resp.StatusCode != http.StatusGatewayTimeout {
		body, _ := io.ReadAll(resp.Body)
		t.Fatalf("expected 504 Gateway Timeout for stalled peer dial, got %d: %s", resp.StatusCode, string(body))
	}
	if elapsed > 2*time.Second {
		t.Fatalf("expected dial timeout to abort quickly, took %v", elapsed)
	}
}

func TestProxyHealthCheckUsesFreshConnectionsAndStripsHeader(t *testing.T) {
	var seenRemoteAddrs []string
	var seenHealthHeaders []string

	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		seenRemoteAddrs = append(seenRemoteAddrs, r.RemoteAddr)
		seenHealthHeaders = append(seenHealthHeaders, r.Header.Get(HealthCheckHeader))
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(`{"data":[{"id":"test-model"}]}`))
	}))
	defer upstream.Close()

	dialer := &net.Dialer{}
	proxy, err := startLoopbackProxy(dialer.DialContext)
	if err != nil {
		t.Fatalf("startLoopbackProxy failed: %v", err)
	}
	defer proxy.close()

	for i := 0; i < 2; i++ {
		req, _ := http.NewRequest(
			http.MethodGet,
			fmt.Sprintf("http://127.0.0.1:%d/proxy/v1/models", proxy.port),
			nil,
		)
		req.Header.Set(ProxyTokenHeader, proxy.token)
		req.Header.Set(TargetOriginHeader, upstream.URL)
		req.Header.Set(HealthCheckHeader, "1")

		resp, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatalf("health-check request %d failed: %v", i, err)
		}
		_, _ = io.ReadAll(resp.Body)
		_ = resp.Body.Close()
		if resp.StatusCode != http.StatusOK {
			t.Fatalf("expected 200 on health check %d, got %d", i, resp.StatusCode)
		}
	}

	if len(seenRemoteAddrs) != 2 {
		t.Fatalf("expected 2 upstream requests, got %d", len(seenRemoteAddrs))
	}
	if seenRemoteAddrs[0] == seenRemoteAddrs[1] {
		t.Fatalf("expected health-check requests to use fresh TCP connections, but reused %s", seenRemoteAddrs[0])
	}
	for i, h := range seenHealthHeaders {
		if h != "" {
			t.Fatalf("expected %s header stripped upstream on call %d, got %q", HealthCheckHeader, i, h)
		}
	}
}

func TestProxyHealthCheckResponseHeaderTimeoutReturns504(t *testing.T) {
	release := make(chan struct{})
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		select {
		case <-release:
		case <-r.Context().Done():
		case <-time.After(3 * time.Second):
		}
	}))
	defer func() {
		close(release)
		upstream.Close()
	}()

	dialer := &net.Dialer{}
	handler := newProxyHandlerWithTimeouts("secret-tok", dialer.DialContext, 2*time.Second, 150*time.Millisecond)
	srv := httptest.NewServer(handler)
	defer srv.Close()

	req, _ := http.NewRequest(http.MethodGet, srv.URL+"/proxy/v1/models", nil)
	req.Header.Set(ProxyTokenHeader, "secret-tok")
	req.Header.Set(TargetOriginHeader, upstream.URL)
	req.Header.Set(HealthCheckHeader, "1")

	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatalf("expected 504 from proxy, got transport error: %v", err)
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusGatewayTimeout {
		body, _ := io.ReadAll(resp.Body)
		t.Fatalf("expected 504 Gateway Timeout on stalled health response header, got %d: %s", resp.StatusCode, string(body))
	}
}
