package datapath

import (
	"encoding/binary"
	"net"
	"net/netip"
	"testing"
	"time"

	"gvisor.dev/gvisor/pkg/tcpip/link/channel"
)

var testClient = netip.MustParseAddrPort("192.168.43.20:40000")

// newPortalTestStack is the test stack with the session's forwarders and a
// portal in front of them, starting in portal mode as a real session does.
func newPortalTestStack(t *testing.T) (*channel.Endpoint, *portal, *udpMapper) {
	t.Helper()
	netStack, link := newPingTestStack(t)
	gate := newPortal()
	mapper := installForwarders(netStack, &net.Dialer{}, func() uint64 { return unbound }, gate)
	t.Cleanup(mapper.retireAll)
	return link, gate, mapper
}

func TestPortalAnswersDNSInsideTheStack(t *testing.T) {
	link, _, _ := newPortalTestStack(t)
	resolver := netip.MustParseAddrPort("8.8.8.8:53")
	query := buildQuery(0x4242, "connectivitycheck.gstatic.com", dnsTypeA, nil, 0)

	inject(link, udpPacket(testClient, resolver, query))

	src, payload, ok := clientDatagram(link, 2*time.Second)
	if !ok {
		t.Fatal("no DNS reply came back to the client")
	}
	if src != resolver {
		t.Errorf("reply came from %v, want %v", src, resolver)
	}
	reply := []byte(payload)
	if len(reply) < dnsHeaderSize || binary.BigEndian.Uint16(reply[0:2]) != 0x4242 {
		t.Fatalf("reply is not an answer to the query: % x", reply)
	}
	if got := binary.BigEndian.Uint16(reply[6:8]); got != 1 {
		t.Fatalf("answers = %d, want 1", got)
	}
	if want := portalAddress[:]; string(reply[len(reply)-4:]) != string(want) {
		t.Errorf("answer address = %v, want %v", reply[len(reply)-4:], want)
	}
}

func TestPortalKeepsOtherUDPOffline(t *testing.T) {
	link, _, _ := newPortalTestStack(t)
	peer, port := listenPeer(t)
	destination := netip.AddrPortFrom(localIPv4(t), port)

	inject(link, udpPacket(testClient, destination, []byte("hello")))

	peer.SetReadDeadline(time.Now().Add(500 * time.Millisecond))
	if read, _, err := peer.ReadFromUDP(make([]byte, 64)); err == nil {
		t.Fatalf("portal mode let %d bytes through to the internet", read)
	}
}

func TestInternetModeForwardsUDP(t *testing.T) {
	link, gate, _ := newPortalTestStack(t)
	gate.mode.Store(ModeInternet)
	peer, port := listenPeer(t)
	destination := netip.AddrPortFrom(localIPv4(t), port)

	inject(link, udpPacket(testClient, destination, []byte("hello")))

	if payload, _ := receiveFrom(t, peer); payload != "hello" {
		t.Errorf("peer got %q, want %q", payload, "hello")
	}
}

func TestSessionSetModeAndTarget(t *testing.T) {
	session := &Session{portal: newPortal()}

	if session.Mode() != ModePortal {
		t.Fatalf("new session mode = %d, want portal", session.Mode())
	}
	session.SetMode(ModeInternet)
	if session.Mode() != ModeInternet {
		t.Errorf("mode after SetMode(internet) = %d", session.Mode())
	}
	session.SetMode(42)
	if session.Mode() != ModePortal {
		t.Errorf("an unknown mode should mean portal, got %d", session.Mode())
	}

	if !session.SetPortalTarget("http://192.168.43.1:8080/") {
		t.Error("refused a valid target")
	}
	if session.SetPortalTarget("http://x/\r\nInjected: 1") {
		t.Error("accepted a target with a line break")
	}
	if got := *session.portal.target.Load(); got != "http://192.168.43.1:8080/" {
		t.Errorf("target = %q, want the last valid one", got)
	}

	empty := &Session{}
	empty.SetMode(ModeInternet)
	if empty.Mode() != ModeInternet || empty.SetPortalTarget("http://a/") {
		t.Error("a session without a portal should forward and refuse targets")
	}
}
