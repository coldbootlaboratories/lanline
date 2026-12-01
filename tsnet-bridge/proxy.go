package lanlinetsnet

import (
	"context"
	"crypto/rand"
	"crypto/subtle"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"net/http"
	"net/http/httputil"
	"net/url"
	"strings"
	"time"
)

const (
	ProxyTokenHeader                   = "X-LANline-Proxy-Token"
	TargetOriginHeader                 = "X-LANline-Target-Origin"
	HealthCheckHeader                  = "X-LANline-Health-Check"
	proxyPathPrefix                    = "/proxy"
	defaultUpstreamDialTimeout         = 8 * time.Second
	defaultHealthResponseHeaderTimeout = 8 * time.Second
)

type dialContextFunc func(ctx context.Context, network, addr string) (net.Conn, error)

type loopbackProxy struct {
	listener net.Listener
	server   *http.Server
	port     int
	token    string
}

func generateProxyToken() (string, error) {
	buf := make([]byte, 32)
	if _, err := rand.Read(buf); err != nil {
		return "", err
	}
	return hex.EncodeToString(buf), nil
}

func startLoopbackProxy(dialFn dialContextFunc) (*loopbackProxy, error) {
	token, err := generateProxyToken()
	if err != nil {
		return nil, fmt.Errorf("generate proxy token: %w", err)
	}

	listener, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		return nil, fmt.Errorf("listen on loopback: %w", err)
	}

	tcpAddr, ok := listener.Addr().(*net.TCPAddr)
	if !ok {
		_ = listener.Close()
		return nil, errors.New("unexpected listener address type")
	}

	handler := newProxyHandler(token, dialFn)
	srv := &http.Server{
		Handler:           handler,
		ReadHeaderTimeout: 15 * time.Second,
	}

	go func() {
		_ = srv.Serve(listener)
	}()

	return &loopbackProxy{
		listener: listener,
		server:   srv,
		port:     tcpAddr.Port,
		token:    token,
	}, nil
}

func (p *loopbackProxy) close() {
	if p == nil {
		return
	}
	ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
	defer cancel()
	_ = p.server.Shutdown(ctx)
	_ = p.listener.Close()
}

func newProxyHandler(expectedToken string, dialFn dialContextFunc) http.Handler {
	return newProxyHandlerWithTimeouts(
		expectedToken,
		dialFn,
		defaultUpstreamDialTimeout,
		defaultHealthResponseHeaderTimeout,
	)
}

func newProxyHandlerWithTimeout(
	expectedToken string,
	dialFn dialContextFunc,
	dialTimeout time.Duration,
) http.Handler {
	return newProxyHandlerWithTimeouts(
		expectedToken,
		dialFn,
		dialTimeout,
		defaultHealthResponseHeaderTimeout,
	)
}

func newProxyHandlerWithTimeouts(
	expectedToken string,
	dialFn dialContextFunc,
	dialTimeout time.Duration,
	healthResponseHeaderTimeout time.Duration,
) http.Handler {
	boundedDial := dialFn
	if dialTimeout > 0 {
		boundedDial = func(ctx context.Context, network, addr string) (net.Conn, error) {
			dialCtx, cancel := context.WithTimeout(ctx, dialTimeout)
			defer cancel()
			return dialFn(dialCtx, network, addr)
		}
	}

	transport := &http.Transport{
		DialContext:           boundedDial,
		ForceAttemptHTTP2:     false,
		MaxIdleConns:          16,
		// Keep idle pool short so we don't reuse half-open sockets closed by LM Studio
		// (Node.js defaults to 5s keep-alive) or frozen during Android Doze.
		IdleConnTimeout:       15 * time.Second,
		TLSHandshakeTimeout:   10 * time.Second,
		ExpectContinueTimeout: 1 * time.Second,
		// Zero response header timeout so slow reasoning models or Hermes agent tools
		// never get aborted while working before emitting the first token.
		ResponseHeaderTimeout: 0,
	}

	// Dedicated fresh-connection transport for lightweight health-check pings.
	// DisableKeepAlives guarantees a health check never hangs on a zombie pooled TCP socket.
	healthTransport := &http.Transport{
		DialContext:           boundedDial,
		ForceAttemptHTTP2:     false,
		DisableKeepAlives:     true,
		TLSHandshakeTimeout:   8 * time.Second,
		ExpectContinueTimeout: 1 * time.Second,
		ResponseHeaderTimeout: healthResponseHeaderTimeout,
	}

	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		providedToken := r.Header.Get(ProxyTokenHeader)
		if len(providedToken) == 0 ||
			subtle.ConstantTimeCompare([]byte(providedToken), []byte(expectedToken)) != 1 {
			writeJsonError(w, http.StatusForbidden, "Forbidden: invalid LANline proxy token.")
			return
		}

		rawTargetOrigin := strings.TrimSpace(r.Header.Get(TargetOriginHeader))
		targetURL, err := parseTargetOrigin(rawTargetOrigin)
		if err != nil {
			writeJsonError(w, http.StatusBadRequest, fmt.Sprintf("Invalid target origin: %v", err))
			return
		}

		isHealthCheck := strings.TrimSpace(r.Header.Get(HealthCheckHeader)) == "1"
		selectedTransport := transport
		if isHealthCheck {
			selectedTransport = healthTransport
		}

		trimmedPath := strings.TrimPrefix(r.URL.Path, proxyPathPrefix)
		if trimmedPath == "" {
			trimmedPath = "/"
		} else if !strings.HasPrefix(trimmedPath, "/") {
			trimmedPath = "/" + trimmedPath
		}

		rp := &httputil.ReverseProxy{
			Transport: selectedTransport,
			// FlushInterval: -1 forces immediate flushing after every Write, guaranteeing
			// zero-buffering real-time SSE token streaming across the Tailscale tunnel.
			FlushInterval: -1,
			Rewrite: func(pr *httputil.ProxyRequest) {
				pr.Out.URL.Scheme = targetURL.Scheme
				pr.Out.URL.Host = targetURL.Host
				pr.Out.URL.Path = singleJoiningSlash(targetURL.Path, trimmedPath)
				pr.Out.URL.RawPath = ""
				pr.Out.URL.RawQuery = r.URL.RawQuery
				pr.Out.Host = targetURL.Host
				// Strip internal LANline proxy headers so they never reach upstream servers.
				pr.Out.Header.Del(ProxyTokenHeader)
				pr.Out.Header.Del(TargetOriginHeader)
				pr.Out.Header.Del(HealthCheckHeader)
			},
			ErrorHandler: func(rw http.ResponseWriter, req *http.Request, proxyErr error) {
				if errors.Is(proxyErr, context.Canceled) {
					return
				}
				if isTimeoutError(proxyErr) {
					writeJsonError(
						rw,
						http.StatusGatewayTimeout,
						fmt.Sprintf("Tailscale tunnel timed out reaching %s.", targetURL.Host),
					)
					return
				}
				writeJsonError(
					rw,
					http.StatusBadGateway,
					fmt.Sprintf("Tailscale tunnel could not reach %s: %v", targetURL.Host, proxyErr),
				)
			},
		}

		rp.ServeHTTP(w, r)
	})
}

func isTimeoutError(err error) bool {
	if errors.Is(err, context.DeadlineExceeded) {
		return true
	}
	var netErr net.Error
	return errors.As(err, &netErr) && netErr.Timeout()
}

func parseTargetOrigin(raw string) (*url.URL, error) {
	if raw == "" {
		return nil, errors.New("missing target origin header")
	}
	u, err := url.Parse(raw)
	if err != nil {
		return nil, err
	}
	scheme := strings.ToLower(u.Scheme)
	if scheme != "http" && scheme != "https" {
		return nil, fmt.Errorf("unsupported scheme %q", u.Scheme)
	}
	if u.Host == "" {
		return nil, errors.New("missing host")
	}
	u.Scheme = scheme
	return u, nil
}

func singleJoiningSlash(a, b string) string {
	aClean := strings.TrimRight(a, "/")
	bClean := strings.TrimLeft(b, "/")
	if aClean == "" {
		return "/" + bClean
	}
	if bClean == "" {
		return aClean
	}
	return aClean + "/" + bClean
}

func writeJsonError(w http.ResponseWriter, statusCode int, message string) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(statusCode)
	_ = json.NewEncoder(w).Encode(map[string]any{
		"error": map[string]string{
			"message": message,
		},
	})
}
