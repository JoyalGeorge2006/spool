package addons

import (
	"encoding/json"
	"fmt"
	"net/http"
	"net/url"
	"strconv"
	"strings"
	"time"
)

// audiusAppName is what the Audius API wants on every call. It is not a key:
// Audius asks callers to name themselves so it can see who is using the public
// API, and anything non-empty is accepted.
const audiusAppName = "BitChord"

// Audius is the addon in front of Audius' public catalogue.
//
// Audius is the closest thing to a drop-in fit for this protocol: its search
// returns tracks with an id and a duration, and its stream endpoint takes that
// id and answers with the audio. There is no key, no account and no per-user
// token, which is why it can be served from a stateless handler.
type Audius struct {
	// Base is the API root. It is a field rather than a constant so tests can
	// point it at a fake.
	Base string
	HTTP *http.Client
}

// NewAudius returns the Audius addon, pointed at the public API.
func NewAudius() *Audius {
	return &Audius{Base: "https://api.audius.co", HTTP: &http.Client{Timeout: 12 * time.Second}}
}

// Manifest describes Audius to the app.
func (a *Audius) Manifest() Manifest {
	return Manifest{
		ID:      "audius",
		Name:    "Audius",
		Version: "1.0.0",
		// The app requires `search` and ignores the rest; both are stated
		// because both are true.
		Resources: []string{"search", "stream"},
		// Downloads are off. Audius is artist-uploaded music served under
		// Audius' own terms, and saving a copy is a decision its artists make
		// per track, not one this server can make for them. Playback only.
		AllowDownloads: false,
	}
}

type audiusSearchResponse struct {
	Data []audiusTrack `json:"data"`
}

type audiusTrack struct {
	ID       string  `json:"id"`
	Title    string  `json:"title"`
	Duration float64 `json:"duration"`
	Genre    string  `json:"genre"`
	User     struct {
		Name   string `json:"name"`
		Handle string `json:"handle"`
	} `json:"user"`
	// The artwork object carries a `mirrors` array beside its size keys, so it
	// is read loosely and each size is taken only if it is a string.
	Artwork map[string]any `json:"artwork"`
}

// Search asks Audius for tracks matching the query.
func (a *Audius) Search(_ *http.Request, query string, limit int) ([]Track, error) {
	endpoint := fmt.Sprintf("%s/v1/tracks/search?query=%s&limit=%d&app_name=%s",
		a.Base, url.QueryEscape(query), limit, audiusAppName)
	var body audiusSearchResponse
	if err := getJSON(a.HTTP, endpoint, &body); err != nil {
		return nil, err
	}
	out := make([]Track, 0, len(body.Data))
	for _, t := range body.Data {
		if t.ID == "" || t.Title == "" {
			continue
		}
		artist := t.User.Name
		if artist == "" {
			artist = strings.TrimPrefix(t.User.Handle, "@")
		}
		out = append(out, Track{
			ID:       t.ID,
			Title:    t.Title,
			Artist:   artist,
			Album:    t.Genre,
			Duration: t.Duration,
			// 480 is the size a list row is drawn at; asking for the 1000
			// variant would download four times the pixels for a thumbnail.
			ArtworkURL: firstNonEmpty(anyString(t.Artwork["480x480"]), anyString(t.Artwork["150x150"]), anyString(t.Artwork["1000x1000"])),
			Format:     "mp3",
		})
	}
	return out, nil
}

// Stream answers with Audius' own stream endpoint for the track.
//
// The URL is not resolved to the CDN here on purpose. Audius signs its CDN
// links with a short expiry, so a URL resolved now and played two minutes from
// now is a URL that has gone stale; the API endpoint is the stable address and
// the player follows its redirect when it starts. It also means this server
// never has to know what the CDN is called today.
func (a *Audius) Stream(_ *http.Request, id string) (Stream, error) {
	if id == "" || strings.ContainsAny(id, "/?# ") {
		return Stream{}, ErrNotFound
	}
	return Stream{
		URL:       fmt.Sprintf("%s/v1/tracks/%s/stream?app_name=%s", a.Base, url.PathEscape(id), audiusAppName),
		Format:    "mp3",
		Codec:     "mp3",
		Container: "mp3",
		MimeType:  "audio/mpeg",
	}, nil
}

// ── shared helpers ───────────────────────────────────────────────────────

func getJSON(client *http.Client, endpoint string, into any) error {
	req, err := http.NewRequest(http.MethodGet, endpoint, nil)
	if err != nil {
		return err
	}
	// Audius and the Archive both answer 403 to a request with no agent.
	req.Header.Set("User-Agent", "BitChord-addons/1.0 (+https://github.com/JoyalGeorge2006/spool)")
	req.Header.Set("Accept", "application/json")
	resp, err := client.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	if resp.StatusCode == http.StatusNotFound {
		return ErrNotFound
	}
	if resp.StatusCode != http.StatusOK {
		return fmt.Errorf("%s answered %d", req.URL.Host, resp.StatusCode)
	}
	return json.NewDecoder(resp.Body).Decode(into)
}

func firstNonEmpty(values ...string) string {
	for _, v := range values {
		if strings.TrimSpace(v) != "" {
			return v
		}
	}
	return ""
}

// parseLength reads Archive's `length`, which is seconds ("178"), seconds with
// a fraction ("178.5"), or a clock ("1:23:45").
func parseLength(raw string) float64 {
	raw = strings.TrimSpace(raw)
	if raw == "" {
		return 0
	}
	if seconds, err := strconv.ParseFloat(raw, 64); err == nil {
		return seconds
	}
	parts := strings.Split(raw, ":")
	total := 0.0
	for _, part := range parts {
		n, err := strconv.ParseFloat(strings.TrimSpace(part), 64)
		if err != nil {
			return 0
		}
		total = total*60 + n
	}
	return total
}
