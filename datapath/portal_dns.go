package datapath

import (
	"bufio"
	"encoding/binary"
	"errors"
	"io"
	"strings"
)

// This file holds the parts of portal mode that only touch bytes: building DNS
// replies and the HTTP redirect. They import nothing from gVisor so they can be
// tested on their own.

const (
	dnsHeaderSize = 12
	dnsTypeA      = 1
	dnsClassIN    = 1

	// dnsAnswerTTL is short so guests look names up again soon after the
	// portal opens the internet, instead of holding the portal's address.
	dnsAnswerTTL = 5

	// maxRequestHead bounds how much of an HTTP request portal mode reads
	// before answering. The redirect is the same whatever was asked.
	maxRequestHead = 16 << 10
)

var errNotStandardQuery = errors.New("not a standard query with one question")

// answerDNS builds the reply to query. A question for an A record gets one
// answer pointing at address. Any other type gets a successful reply with no
// records, which tells the client the name exists without that record, so it
// falls back to IPv4 instead of retrying.
func answerDNS(query []byte, address [4]byte) ([]byte, error) {
	if len(query) < dnsHeaderSize {
		return nil, errNotStandardQuery
	}
	flags := binary.BigEndian.Uint16(query[2:4])
	isResponse := flags&0x8000 != 0
	opcode := (flags >> 11) & 0xF
	questions := binary.BigEndian.Uint16(query[4:6])
	if isResponse || opcode != 0 || questions != 1 {
		return nil, errNotStandardQuery
	}

	end, err := questionEnd(query, dnsHeaderSize)
	if err != nil {
		return nil, err
	}
	questionType := binary.BigEndian.Uint16(query[end-4 : end-2])
	questionClass := binary.BigEndian.Uint16(query[end-2 : end])
	answers := uint16(0)
	if questionType == dnsTypeA && questionClass == dnsClassIN {
		answers = 1
	}

	// Response, authoritative, recursion available; recursion desired is
	// copied from the query; response code 0 (no error).
	replyFlags := uint16(0x8000|0x0400|0x0080) | flags&0x0100

	reply := make([]byte, 0, end+16)
	reply = append(reply, query[0], query[1]) // same ID
	reply = binary.BigEndian.AppendUint16(reply, replyFlags)
	reply = binary.BigEndian.AppendUint16(reply, 1)       // questions
	reply = binary.BigEndian.AppendUint16(reply, answers) // answers
	reply = binary.BigEndian.AppendUint16(reply, 0)       // authority records
	reply = binary.BigEndian.AppendUint16(reply, 0)       // additional records
	reply = append(reply, query[dnsHeaderSize:end]...)
	if answers == 1 {
		reply = append(reply, 0xC0, dnsHeaderSize) // name: pointer to the question's
		reply = binary.BigEndian.AppendUint16(reply, dnsTypeA)
		reply = binary.BigEndian.AppendUint16(reply, dnsClassIN)
		reply = binary.BigEndian.AppendUint32(reply, dnsAnswerTTL)
		reply = binary.BigEndian.AppendUint16(reply, 4)
		reply = append(reply, address[:]...)
	}
	return reply, nil
}

// questionEnd returns the offset just past the question starting at offset:
// a name written as plain labels, then its type and class.
func questionEnd(message []byte, offset int) (int, error) {
	for {
		if offset >= len(message) {
			return 0, errNotStandardQuery
		}
		length := int(message[offset])
		if length == 0 {
			offset++
			break
		}
		// 64 and above are compression pointers or reserved: a question
		// never uses them, so treat the message as malformed.
		if length > 63 {
			return 0, errNotStandardQuery
		}
		offset += 1 + length
	}
	if offset+4 > len(message) {
		return 0, errNotStandardQuery
	}
	return offset + 4, nil
}

// redirectResponse is the whole reply portal mode sends to any request on port
// 80. A redirect, rather than a page, is what makes Android, iOS and Windows
// decide the network has a sign-in page and show their own sign-in prompt.
func redirectResponse(target string) []byte {
	return []byte("HTTP/1.1 302 Found\r\n" +
		"Location: " + target + "\r\n" +
		"Cache-Control: no-cache, no-store, must-revalidate\r\n" +
		"Content-Length: 0\r\n" +
		"Connection: close\r\n" +
		"\r\n")
}

// isPortalTarget reports whether target is safe to put in a Location header:
// a plain http URL with no line breaks that could add headers of its own.
func isPortalTarget(target string) bool {
	return strings.HasPrefix(target, "http://") &&
		len(target) > len("http://") &&
		len(target) <= 256 &&
		!strings.ContainsAny(target, "\r\n \t")
}

// readRequestHead consumes the request line and headers, up to the blank line
// that ends them, so the reply comes after the request was read.
func readRequestHead(r io.Reader) error {
	reader := bufio.NewReaderSize(io.LimitReader(r, maxRequestHead), 4096)
	isFirstLine := true
	for {
		line, err := reader.ReadString('\n')
		if err != nil {
			return err
		}
		isBlank := strings.TrimRight(line, "\r\n") == ""
		// A blank line before the request line is allowed and skipped.
		if isBlank && !isFirstLine {
			return nil
		}
		if !isBlank {
			isFirstLine = false
		}
	}
}
