package datapath

import (
	"net"
	"sync/atomic"
	"time"

	"gvisor.dev/gvisor/pkg/tcpip/adapters/gonet"
	"gvisor.dev/gvisor/pkg/tcpip/transport/tcp"
	"gvisor.dev/gvisor/pkg/tcpip/transport/udp"
	"gvisor.dev/gvisor/pkg/waiter"
)

// Modes a Session runs in. gomobile carries them to Kotlin as plain numbers.
const (
	// ModeInternet forwards every flow to its destination.
	ModeInternet = 0
	// ModePortal keeps guests offline and steers them to the sign-in page:
	// every name resolves to portalAddress, HTTP on port 80 is redirected to
	// the portal target, and every other flow is refused.
	ModePortal = 1
)

const (
	portalHTTPPort = 80
	dnsPort        = 53

	// portalIdleTimeout closes a portal connection or DNS flow that has gone
	// quiet, so abandoned flows do not pile up.
	portalIdleTimeout = 10 * time.Second
)

// portalAddress is what every name resolves to in portal mode. It sits in the
// benchmarking range (RFC 2544), so it never collides with a hotspot subnet and
// always routes out through the TUN, where this stack answers it.
var portalAddress = [4]byte{198, 18, 0, 1}

// portal holds the mode and redirect target, read on every new flow.
type portal struct {
	mode   atomic.Int32
	target atomic.Pointer[string]
}

// newPortal starts in portal mode: guests are offline until the app opens the
// internet, so a session that has not been configured yet leaks nothing.
func newPortal() *portal {
	p := &portal{}
	p.mode.Store(ModePortal)
	empty := ""
	p.target.Store(&empty)
	return p
}

func (p *portal) isActive() bool { return p.mode.Load() == ModePortal }

// setTarget stores where port 80 is redirected. It reports false, and keeps
// the previous target, for anything that is not a plain http URL.
func (p *portal) setTarget(target string) bool {
	if !isPortalTarget(target) {
		return false
	}
	p.target.Store(&target)
	return true
}

// handleTCP answers one TCP flow in portal mode. Port 80 gets the redirect;
// every other port, and port 80 before a target is known, is refused with a
// reset so the client fails fast instead of waiting.
func (p *portal) handleTCP(request *tcp.ForwarderRequest) {
	target := *p.target.Load()
	if request.ID().LocalPort != portalHTTPPort || target == "" {
		request.Complete(true)
		return
	}

	var queue waiter.Queue
	endpoint, tcpipErr := request.CreateEndpoint(&queue)
	if tcpipErr != nil {
		request.Complete(true)
		return
	}
	request.Complete(false)

	go serveRedirect(gonet.NewTCPConn(&queue, endpoint), target)
}

// serveRedirect reads one request and answers it with the redirect.
func serveRedirect(conn net.Conn, target string) {
	defer conn.Close()
	if err := conn.SetDeadline(time.Now().Add(portalIdleTimeout)); err != nil {
		return
	}
	if err := readRequestHead(conn); err != nil {
		return
	}
	conn.Write(redirectResponse(target))
}

// handleUDP answers DNS in portal mode and refuses every other datagram, which
// also keeps QUIC from reaching the internet.
func (p *portal) handleUDP(request *udp.ForwarderRequest) bool {
	if request.ID().LocalPort != dnsPort {
		return false
	}

	var queue waiter.Queue
	endpoint, tcpipErr := request.CreateEndpoint(&queue)
	if tcpipErr != nil {
		return false
	}

	go serveDNS(gonet.NewUDPConn(&queue, endpoint))
	return true
}

// serveDNS answers every query on one flow until it has been idle for
// portalIdleTimeout. The query that created the flow is the first one read.
func serveDNS(conn net.Conn) {
	defer conn.Close()
	buffer := make([]byte, maxDatagramSize)
	for {
		if err := conn.SetReadDeadline(time.Now().Add(portalIdleTimeout)); err != nil {
			return
		}
		read, err := conn.Read(buffer)
		if err != nil {
			return
		}
		reply, err := answerDNS(buffer[:read], portalAddress)
		if err != nil {
			continue
		}
		if _, err := conn.Write(reply); err != nil {
			return
		}
	}
}
