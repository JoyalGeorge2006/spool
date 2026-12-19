// Package addons serves the BitChord addon protocol in front of catalogues that
// are not BitChord's own.
//
// An addon is an ordinary HTTP server: `/manifest.json` says what it is,
// `/search?q=` returns tracks, `/stream/{id}` returns a URL to play. The app
// speaks nothing else, so this package is the whole of the server side — it
// translates those three questions into calls against a provider and hands the
// answers back in the shapes the app parses.
//
// The translation is deliberately thin. Audio never passes through here: a
// `/stream` answer is a direct URL to the provider's own CDN, so the phone
// fetches the bytes and this server only ever answers small JSON. That keeps
// the box it runs on out of the audio path and keeps its bandwidth flat no
// matter how many people are listening.
package addons

import (
	"encoding/json"
	"errors"
	"fmt"
	"log"
	"net/http"
	"net/url"
	"strings"
	"sync"
	"time"
)

// Track is one row of a `/search` answer, in the fields the app reads.
//
// The app's parser is lenient and ignores keys it does not know, so this is
// only what it uses: an id to ask `/stream` about, what to draw, and — when the
// provider states it up front — a stream URL so the app can skip the second
// round trip on the path that has to finish before audio starts.
type Track struct {
	ID           string  `json:"id"`
	Title        string  `json:"title"`
	Artist       string  `json:"artist"`
	Album        string  `json:"album,omitempty"`
	Duration     float64 `json:"duration,omitempty"`
	ArtworkURL   string  `json:"artworkURL,omitempty"`
	Format       string  `json:"format,omitempty"`
	AudioQuality string  `json:"audioQuality,omitempty"`
	StreamURL    string  `json:"streamURL,omitempty"`
}

// SearchResponse is the envelope `/search` answers with. The spec allows an
// addon to return only what it has; the app reads `tracks` and nothing else.
type SearchResponse struct {
	Tracks []Track `json:"tracks"`
}

// Stream is a `/stream/{id}` answer. Only the URL is required: everything else
// is the addon saying what it knows, which saves the player from sniffing a
// container out of an extension.
type Stream struct {
	URL        string  `json:"url"`
	Format     string  `json:"format,omitempty"`
	Codec      string  `json:"codec,omitempty"`
	Container  string  `json:"container,omitempty"`
	MimeType   string  `json:"mimeType,omitempty"`
	SampleRate float64 `json:"sampleRate,omitempty"`
}

// Manifest is what an addon says it is.
type Manifest struct {
	ID             string   `json:"id"`
	Name           string   `json:"name"`
	Version        string   `json:"version"`
	Resources      []string `json:"resources"`
	AllowDownloads bool     `json:"allowDownloads"`
}

// Provider is one catalogue behind the protocol.
type Provider interface {
	// Manifest describes the addon to the app.
	Manifest() Manifest
	// Search answers a user's query, best match first.
	Search(r *http.Request, query string, limit int) ([]Track, error)
	// Stream resolves a track id returned by Search into something playable.
	Stream(r *http.Request, id string) (Stream, error)
}

// ErrNotFound is the protocol's way of saying "this addon does not hold that
// recording". The app treats it as a miss it can route around, so it is a 404
// and not a 500.
var ErrNotFound = errors.New("not found")

// Handler serves every provider under /addons/{provider}/.
//
// The mount point is a new prefix: nothing that already answers on this server
// moves, and an addon can be taken away by dropping it from this map.
func Handler() http.Handler {
	return newServer(map[string]Provider{
		"audius":  NewAudius(),
		"archive": NewArchive(),
	})
}

// newServer is Handler with the catalogues passed in, so a test can answer the
// protocol without reaching the network.
func newServer(providers map[string]Provider) http.Handler {
	return &server{providers: providers, limiter: newLimiter(time.Minute, 120)}
}

type server struct {
	providers map[string]Provider
	limiter   *limiter
}

func (s *server) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet && r.Method != http.MethodHead {
		writeJSON(w, http.StatusMethodNotAllowed, map[string]string{"error": "method not allowed"})
		return
	}
	if !s.limiter.allow(clientIP(r)) {
		writeJSON(w, http.StatusTooManyRequests, map[string]string{"error": "slow down"})
		return
	}

	// The app encodes the track id as a single path segment, so a `/` inside an
	// id arrives as %2F. Read the escaped path and unescape once, rather than
	// reading the decoded one and losing the boundary.
	rest := strings.TrimPrefix(r.URL.EscapedPath(), "/addons/")
	name, rest, _ := strings.Cut(rest, "/")
	provider, ok := s.providers[name]
	if !ok {
		writeJSON(w, http.StatusNotFound, map[string]string{"error": "no such addon"})
		return
	}

	switch {
	case rest == "" || rest == "manifest.json":
		writeJSON(w, http.StatusOK, provider.Manifest())
		return
	case rest == "search":
		s.search(w, r, provider)
		return
	case strings.HasPrefix(rest, "stream/"):
		s.stream(w, r, provider, strings.TrimPrefix(rest, "stream/"))
		return
	default:
		writeJSON(w, http.StatusNotFound, map[string]string{"error": "no such endpoint"})
	}
}

func (s *server) search(w http.ResponseWriter, r *http.Request, p Provider) {
	query := strings.TrimSpace(r.URL.Query().Get("q"))
	if query == "" {
		// An empty query is not an error to the app — it probes an addon with a
		// blank search to see whether it answers at all.
		writeJSON(w, http.StatusOK, SearchResponse{Tracks: []Track{}})
		return
	}
	limit := 20
	if raw := r.URL.Query().Get("limit"); raw != "" {
		if n, err := parseLimit(raw); err == nil {
			limit = n
		}
	}
	tracks, err := p.Search(r, query, limit)
	if err != nil {
		log.Printf("addons: %s search %q: %v", p.Manifest().ID, query, err)
		writeJSON(w, http.StatusBadGateway, map[string]string{"error": "the catalogue did not answer"})
		return
	}
	if tracks == nil {
		tracks = []Track{}
	}
	writeJSON(w, http.StatusOK, SearchResponse{Tracks: tracks})
}

func (s *server) stream(w http.ResponseWriter, r *http.Request, p Provider, escapedID string) {
	id, err := url.PathUnescape(escapedID)
	if err != nil || strings.TrimSpace(id) == "" {
		writeJSON(w, http.StatusBadRequest, map[string]string{"error": "no track id"})
		return
	}
	stream, err := p.Stream(r, id)
	if errors.Is(err, ErrNotFound) {
		writeJSON(w, http.StatusNotFound, map[string]string{"error": "not here"})
		return
	}
	if err != nil {
		log.Printf("addons: %s stream %q: %v", p.Manifest().ID, id, err)
		writeJSON(w, http.StatusBadGateway, map[string]string{"error": "the catalogue did not answer"})
		return
	}
	writeJSON(w, http.StatusOK, stream)
}

// ── plumbing ─────────────────────────────────────────────────────────────

func writeJSON(w http.ResponseWriter, status int, body any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.Header().Set("Cache-Control", "no-store")
	w.WriteHeader(status)
	if err := json.NewEncoder(w).Encode(body); err != nil {
		log.Printf("addons: writing a response: %v", err)
	}
}

func parseLimit(raw string) (int, error) {
	var n int
	if _, err := fmt.Sscanf(raw, "%d", &n); err != nil {
		return 0, err
	}
	if n < 1 {
		n = 1
	}
	if n > 50 {
		n = 50
	}
	return n, nil
}

// clientIP is the address to rate-limit by. The server already sits behind a
// proxy that rewrites X-Forwarded-For to the resolved client, so the first
// entry is the caller and not something they chose.
func clientIP(r *http.Request) string {
	if fwd := r.Header.Get("X-Forwarded-For"); fwd != "" {
		if first, _, ok := strings.Cut(fwd, ","); ok {
			return strings.TrimSpace(first)
		}
		return strings.TrimSpace(fwd)
	}
	host, _, found := strings.Cut(r.RemoteAddr, ":")
	if !found {
		return r.RemoteAddr
	}
	return host
}

// limiter is a small per-address budget so a public addon endpoint cannot be
// used to hammer the catalogues through this server.
type limiter struct {
	mu     sync.Mutex
	window time.Duration
	budget int
	seen   map[string]*bucket
	lastGC time.Time
}

type bucket struct {
	count int
	reset time.Time
}

func newLimiter(window time.Duration, budget int) *limiter {
	return &limiter{window: window, budget: budget, seen: map[string]*bucket{}, lastGC: time.Now()}
}

func (l *limiter) allow(ip string) bool {
	now := time.Now()
	l.mu.Lock()
	defer l.mu.Unlock()
	if now.Sub(l.lastGC) > 10*l.window {
		for k, b := range l.seen {
			if now.After(b.reset) {
				delete(l.seen, k)
			}
		}
		l.lastGC = now
	}
	b, ok := l.seen[ip]
	if !ok || now.After(b.reset) {
		l.seen[ip] = &bucket{count: 1, reset: now.Add(l.window)}
		return true
	}
	b.count++
	return b.count <= l.budget
}
