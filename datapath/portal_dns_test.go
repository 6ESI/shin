package datapath

import (
	"bytes"
	"encoding/binary"
	"strings"
	"testing"
)

var testPortalAddress = [4]byte{198, 18, 0, 1}

// buildQuery writes a DNS query for name with the given type, recursion
// desired, plus optional extra bytes after the question (such as an EDNS
// record, counted in the additional section).
func buildQuery(id uint16, name string, questionType uint16, extra []byte, additional uint16) []byte {
	query := binary.BigEndian.AppendUint16(nil, id)
	query = binary.BigEndian.AppendUint16(query, 0x0100) // RD
	query = binary.BigEndian.AppendUint16(query, 1)
	query = binary.BigEndian.AppendUint16(query, 0)
	query = binary.BigEndian.AppendUint16(query, 0)
	query = binary.BigEndian.AppendUint16(query, additional)
	for _, label := range strings.Split(name, ".") {
		query = append(query, byte(len(label)))
		query = append(query, label...)
	}
	query = append(query, 0)
	query = binary.BigEndian.AppendUint16(query, questionType)
	query = binary.BigEndian.AppendUint16(query, dnsClassIN)
	return append(query, extra...)
}

func TestAnswerDNSGivesARecordForAQuestion(t *testing.T) {
	query := buildQuery(0x1234, "connectivitycheck.gstatic.com", dnsTypeA, nil, 0)

	reply, err := answerDNS(query, testPortalAddress)
	if err != nil {
		t.Fatalf("answerDNS: %v", err)
	}

	if got := binary.BigEndian.Uint16(reply[0:2]); got != 0x1234 {
		t.Errorf("id = %#x, want 0x1234", got)
	}
	flags := binary.BigEndian.Uint16(reply[2:4])
	if flags&0x8000 == 0 {
		t.Error("reply is not marked as a response")
	}
	if flags&0x0100 == 0 {
		t.Error("recursion desired was not copied from the query")
	}
	if rcode := flags & 0xF; rcode != 0 {
		t.Errorf("rcode = %d, want 0", rcode)
	}
	if got := binary.BigEndian.Uint16(reply[6:8]); got != 1 {
		t.Fatalf("answers = %d, want 1", got)
	}
	if !bytes.Equal(reply[dnsHeaderSize:len(query)], query[dnsHeaderSize:]) {
		t.Error("question section was not copied unchanged")
	}

	answer := reply[len(query):]
	want := []byte{
		0xC0, 0x0C, // pointer to the question name
		0, 1, // type A
		0, 1, // class IN
		0, 0, 0, dnsAnswerTTL,
		0, 4,
		198, 18, 0, 1,
	}
	if !bytes.Equal(answer, want) {
		t.Errorf("answer = % x\nwant     % x", answer, want)
	}
}

func TestAnswerDNSGivesNoRecordsForOtherTypes(t *testing.T) {
	const typeAAAA = 28
	query := buildQuery(7, "www.google.com", typeAAAA, nil, 0)

	reply, err := answerDNS(query, testPortalAddress)
	if err != nil {
		t.Fatalf("answerDNS: %v", err)
	}
	if got := binary.BigEndian.Uint16(reply[6:8]); got != 0 {
		t.Errorf("answers = %d, want 0", got)
	}
	if len(reply) != len(query) {
		t.Errorf("reply length = %d, want header and question only (%d)", len(reply), len(query))
	}
	if rcode := binary.BigEndian.Uint16(reply[2:4]) & 0xF; rcode != 0 {
		t.Errorf("rcode = %d, want 0 so the client falls back to IPv4", rcode)
	}
}

func TestAnswerDNSDropsAdditionalRecords(t *testing.T) {
	// An EDNS OPT record: root name, type 41, payload size, rest zero.
	opt := []byte{0, 0, 41, 0x10, 0, 0, 0, 0, 0, 0, 0}
	query := buildQuery(9, "captive.apple.com", dnsTypeA, opt, 1)

	reply, err := answerDNS(query, testPortalAddress)
	if err != nil {
		t.Fatalf("answerDNS: %v", err)
	}
	if got := binary.BigEndian.Uint16(reply[10:12]); got != 0 {
		t.Errorf("additional records = %d, want 0", got)
	}
	if got := binary.BigEndian.Uint16(reply[6:8]); got != 1 {
		t.Errorf("answers = %d, want 1", got)
	}
	if !bytes.HasSuffix(reply, testPortalAddress[:]) {
		t.Error("reply does not end with the portal address")
	}
}

func TestAnswerDNSRejectsMalformedQueries(t *testing.T) {
	good := buildQuery(1, "example.com", dnsTypeA, nil, 0)

	response := append([]byte(nil), good...)
	response[2] |= 0x80

	twoQuestions := append([]byte(nil), good...)
	twoQuestions[5] = 2

	notQuery := append([]byte(nil), good...)
	notQuery[2] |= 0x28 // opcode 5 (update)

	pointer := buildQuery(1, "example.com", dnsTypeA, nil, 0)
	pointer[dnsHeaderSize] = 0xC0

	cases := map[string][]byte{
		"empty":          nil,
		"short header":   good[:5],
		"truncated name": good[:dnsHeaderSize+4],
		"no type":        good[:len(good)-3],
		"response":       response,
		"two questions":  twoQuestions,
		"not a query":    notQuery,
		"pointer name":   pointer,
	}
	for name, query := range cases {
		if _, err := answerDNS(query, testPortalAddress); err == nil {
			t.Errorf("%s: answerDNS accepted a malformed query", name)
		}
	}
}

func TestRedirectResponse(t *testing.T) {
	reply := string(redirectResponse("http://192.168.43.1:8080/"))

	if !strings.HasPrefix(reply, "HTTP/1.1 302 Found\r\n") {
		t.Errorf("status line wrong: %q", reply)
	}
	if !strings.Contains(reply, "\r\nLocation: http://192.168.43.1:8080/\r\n") {
		t.Errorf("Location header missing: %q", reply)
	}
	if !strings.HasSuffix(reply, "\r\n\r\n") {
		t.Errorf("headers not terminated: %q", reply)
	}
}

func TestIsPortalTarget(t *testing.T) {
	accepted := []string{"http://192.168.43.1:8080/", "http://10.0.0.1:8080/portal"}
	refused := []string{
		"",
		"http://",
		"https://192.168.43.1/",
		"http://evil/\r\nSet-Cookie: x",
		"http://a b/",
		"javascript:alert(1)",
		"http://" + strings.Repeat("a", 300),
	}
	for _, target := range accepted {
		if !isPortalTarget(target) {
			t.Errorf("refused %q", target)
		}
	}
	for _, target := range refused {
		if isPortalTarget(target) {
			t.Errorf("accepted %q", target)
		}
	}
}

func TestReadRequestHead(t *testing.T) {
	request := "GET /generate_204 HTTP/1.1\r\nHost: connectivitycheck.gstatic.com\r\n\r\nleftover"
	if err := readRequestHead(strings.NewReader(request)); err != nil {
		t.Errorf("complete request: %v", err)
	}

	leadingBlank := "\r\nGET / HTTP/1.1\r\nHost: x\r\n\r\n"
	if err := readRequestHead(strings.NewReader(leadingBlank)); err != nil {
		t.Errorf("leading blank line: %v", err)
	}

	unfinished := "GET / HTTP/1.1\r\nHost: x\r\n"
	if err := readRequestHead(strings.NewReader(unfinished)); err == nil {
		t.Error("accepted a request with no blank line")
	}

	endless := "GET / HTTP/1.1\r\n" + strings.Repeat("X-Pad: aaaaaaaaaaaaaaaa\r\n", 2000)
	if err := readRequestHead(strings.NewReader(endless)); err == nil {
		t.Error("read past the size limit")
	}
}
