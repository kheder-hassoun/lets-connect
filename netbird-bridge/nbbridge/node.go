// Package nbbridge wraps NetBird's embeddable client (client/embed) in an API that
// gomobile can export to Kotlin/Java: only strings, ints, byte slices, errors and
// plain objects cross the boundary.
//
// The client runs in userspace ("netstack") mode: no VpnService, no root and no
// virtual network adapter. Only sockets opened through this Node use the tunnel.
package nbbridge

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"os"
	"path/filepath"
	"strconv"
	"sync"
	"time"

	"github.com/netbirdio/netbird/client/embed"
)

// Node is one embedded NetBird peer.
type Node struct {
	mu     sync.Mutex
	client *embed.Client
}

// NewNode prepares a peer. Nothing touches the network until Start.
//
//   - setupKey:      NetBird setup key. Only needed for the first registration; after that
//     the identity stored in stateDir is used, so it may be empty.
//   - managementURL: empty = NetBird Cloud.
//   - stateDir:      app-private directory; keeps the peer's identity between runs.
func NewNode(deviceName, setupKey, managementURL, stateDir string) (*Node, error) {
	if err := os.MkdirAll(stateDir, 0o700); err != nil {
		return nil, fmt.Errorf("state dir: %w", err)
	}
	configPath := filepath.Join(stateDir, "config.json")
	opts := embed.Options{
		DeviceName:    deviceName,
		SetupKey:      setupKey,
		ManagementURL: managementURL,
		ConfigPath:    configPath,
		StatePath:     filepath.Join(stateDir, "state.json"),
		LogLevel:      "info",
	}
	if setupKey == "" {
		// The embed API insists on a credential at every start, even for a peer that is
		// already registered. Its own saved private key is the right one: it logs in as the
		// existing peer and leaves the stored identity unchanged.
		privateKey, err := storedPrivateKey(configPath)
		if err != nil {
			return nil, errors.New("this device is not registered yet: a setup key is required")
		}
		opts.PrivateKey = privateKey
	}
	c, err := embed.New(opts)
	if err != nil {
		return nil, err
	}
	return &Node{client: c}, nil
}

// storedPrivateKey reads this peer's WireGuard private key from the config NetBird wrote at
// registration.
func storedPrivateKey(configPath string) (string, error) {
	raw, err := os.ReadFile(configPath)
	if err != nil {
		return "", err
	}
	var cfg struct {
		PrivateKey string `json:"PrivateKey"`
	}
	if err := json.Unmarshal(raw, &cfg); err != nil {
		return "", err
	}
	if cfg.PrivateKey == "" {
		return "", errors.New("no private key in config")
	}
	return cfg.PrivateKey, nil
}

// Start connects to the management server and brings the tunnel up. It blocks until the
// engine is running or fails (or timeoutSeconds passes).
func (n *Node) Start(timeoutSeconds int) error {
	ctx, cancel := context.WithTimeout(context.Background(), time.Duration(timeoutSeconds)*time.Second)
	defer cancel()
	return n.client.Start(ctx)
}

// Stop shuts the tunnel down.
func (n *Node) Stop() error {
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	return n.client.Stop(ctx)
}

// LocalIP is this peer's address on the NetBird network (e.g. 100.64.0.5), or "".
func (n *Node) LocalIP() string {
	st, err := n.client.Status()
	if err != nil {
		return ""
	}
	return st.LocalPeerState.IP
}

// PeerCount returns how many other peers the management server told us about, and how
// many of those are currently connected.
func (n *Node) PeerCount() int { return n.countPeers(false) }

// ConnectedPeerCount returns the number of peers with an established tunnel.
func (n *Node) ConnectedPeerCount() int { return n.countPeers(true) }

func (n *Node) countPeers(connectedOnly bool) int {
	st, err := n.client.Status()
	if err != nil {
		return 0
	}
	count := 0
	for _, p := range st.Peers {
		if !connectedOnly || p.ConnStatus.String() == "Connected" {
			count++
		}
	}
	return count
}

// PeersSummary lists peers as "name|ip|status|relayed" lines, for the spike's debug screen.
func (n *Node) PeersSummary() string {
	st, err := n.client.Status()
	if err != nil {
		return err.Error()
	}
	out := ""
	for _, p := range st.Peers {
		out += fmt.Sprintf("%s|%s|%s|%t\n", p.FQDN, p.IP, p.ConnStatus.String(), p.Relayed)
	}
	return out
}

// DialTCP opens a TCP connection to host:port through the tunnel.
func (n *Node) DialTCP(host string, port int, timeoutMs int) (*Conn, error) {
	ctx, cancel := context.WithTimeout(context.Background(), time.Duration(timeoutMs)*time.Millisecond)
	defer cancel()
	c, err := n.client.DialContext(ctx, "tcp", net.JoinHostPort(host, strconv.Itoa(port)))
	if err != nil {
		return nil, err
	}
	return &Conn{c: c}, nil
}

// ListenTCP accepts TCP connections arriving through the tunnel on the given port.
func (n *Node) ListenTCP(port int) (*Listener, error) {
	l, err := n.client.ListenTCP(":" + strconv.Itoa(port))
	if err != nil {
		return nil, err
	}
	return &Listener{l: l}, nil
}

// OpenUDP binds a UDP socket on the tunnel at the given port.
func (n *Node) OpenUDP(port int) (*Packet, error) {
	p, err := n.client.ListenUDP(":" + strconv.Itoa(port))
	if err != nil {
		return nil, err
	}
	return &Packet{p: p}, nil
}

// Conn is a stream connection.
type Conn struct{ c net.Conn }

// Read fills buf and returns the byte count. It returns an error at end of stream.
func (c *Conn) Read(buf []byte) (int, error) { return c.c.Read(buf) }

// ReadBytes reads up to max bytes and returns exactly what arrived (never nil on success).
// Preferred over Read from Kotlin: the data comes back as a return value.
func (c *Conn) ReadBytes(max int) ([]byte, error) {
	buf := make([]byte, max)
	n, err := c.c.Read(buf)
	if n > 0 {
		return buf[:n], nil
	}
	if err == nil {
		return []byte{}, nil
	}
	return nil, err
}

// Write sends buf.
func (c *Conn) Write(buf []byte) (int, error) { return c.c.Write(buf) }

// SetReadTimeoutMs makes the next Read fail after the given time; 0 clears it.
func (c *Conn) SetReadTimeoutMs(ms int) error {
	if ms <= 0 {
		return c.c.SetReadDeadline(time.Time{})
	}
	return c.c.SetReadDeadline(time.Now().Add(time.Duration(ms) * time.Millisecond))
}

// RemoteAddr is the peer's tunnel address as host:port.
func (c *Conn) RemoteAddr() string { return c.c.RemoteAddr().String() }

// Close closes the connection.
func (c *Conn) Close() error { return c.c.Close() }

// Listener accepts stream connections.
type Listener struct{ l net.Listener }

// Accept blocks until a connection arrives or the listener is closed.
func (l *Listener) Accept() (*Conn, error) {
	c, err := l.l.Accept()
	if err != nil {
		return nil, err
	}
	return &Conn{c: c}, nil
}

// Close stops listening.
func (l *Listener) Close() error { return l.l.Close() }

// Packet is a datagram socket.
type Packet struct {
	p net.PacketConn

	mu       sync.Mutex
	lastFrom string
}

// ReceiveFrom blocks for one datagram, copies it into buf and returns its length.
// The sender is available from LastSender afterwards.
func (p *Packet) ReceiveFrom(buf []byte) (int, error) {
	n, addr, err := p.p.ReadFrom(buf)
	if err != nil {
		return 0, err
	}
	p.mu.Lock()
	p.lastFrom = addr.String()
	p.mu.Unlock()
	return n, nil
}

// ReceiveBytes blocks for one datagram and returns its content.
func (p *Packet) ReceiveBytes(max int) ([]byte, error) {
	buf := make([]byte, max)
	n, err := p.ReceiveFrom(buf)
	if err != nil {
		return nil, err
	}
	return buf[:n], nil
}

// LastSender is the "host:port" of the most recent datagram.
func (p *Packet) LastSender() string {
	p.mu.Lock()
	defer p.mu.Unlock()
	return p.lastFrom
}

// SendTo sends one datagram to host:port through the tunnel.
func (p *Packet) SendTo(buf []byte, host string, port int) (int, error) {
	addr, err := net.ResolveUDPAddr("udp", net.JoinHostPort(host, strconv.Itoa(port)))
	if err != nil {
		return 0, err
	}
	return p.p.WriteTo(buf, addr)
}

// Close closes the socket.
func (p *Packet) Close() error { return p.p.Close() }
