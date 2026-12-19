package addons

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"strings"
	"sync"
	"testing"
)

// ── the protocol, without a network ──────────────────────────────────────

func TestManifestIsWhatTheAppReads(t *testing.T) {
	rec := httptest.NewRecorder()
	newServer(map[string]Provider{"audius": &Audius{Base: "https://example.invalid", HTTP: http.DefaultClient}}).
		ServeHTTP(rec, httptest.NewRequest(http.MethodGet, "/addons/audius/manifest.json", nil))

	if rec.Code != http.StatusOK {
		t.Fatalf("status %d", rec.Code)
	}
	var manifest Manifest
	if err := json.Unmarshal(rec.Body.Bytes(), &manifest); err != nil {
		t.Fatalf("manifest is not JSON: %v", err)
	}
	if manifest.ID != "audius" || manifest.Name == "" || manifest.Version == "" {
		t.Fatalf("manifest is missing what identifies it: %+v", manifest)
	}
	if !contains(manifest.Resources, "search") {
		t.Fatalf("an addon the app cannot search is an addon it will not use: %+v", manifest.Resources)
	}
}

func TestUnknownAddonAndBlankSearch(t *testing.T) {
	srv := newServer(map[string]Provider{"audius": &Audius{Base: "https://example.invalid", HTTP: http.DefaultClient}})

	rec := httptest.NewRecorder()
	srv.ServeHTTP(rec, httptest.NewRequest(http.MethodGet, "/addons/nope/manifest.json", nil))
	if rec.Code != http.StatusNotFound {
		t.Fatalf("unknown addon answered %d", rec.Code)
	}

	// The app probes an addon with an empty query to see whether it answers at
	// all, so a blank search is a 200 with no rows rather than an error.
	rec = httptest.NewRecorder()
	srv.ServeHTTP(rec, httptest.NewRequest(http.MethodGet, "/addons/audius/search?q=", nil))
	if rec.Code != http.StatusOK {
		t.Fatalf("blank search answered %d", rec.Code)
	}
	var body SearchResponse
	if err := json.Unmarshal(rec.Body.Bytes(), &body); err != nil {
		t.Fatalf("blank search is not JSON: %v", err)
	}
	if len(body.Tracks) != 0 {
		t.Fatalf("blank search returned %d rows", len(body.Tracks))
	}
}

// ── Audius ───────────────────────────────────────────────────────────────

const audiusBody = `{"data":[
 {"id":"MzGQvQ","title":"Parayuvaan","duration":252,"genre":"Film",
  "user":{"name":"Jakes Bejoy","handle":"jakesbejoy"},
  "artwork":{"150x150":"https://img/150.jpg","480x480":"https://img/480.jpg"}},
 {"id":"","title":"no id, dropped","duration":10},
 {"id":"abc","title":"","duration":10}
]}`

func TestAudiusSearchMapsRows(t *testing.T) {
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/v1/tracks/search" {
			t.Errorf("asked for %s", r.URL.Path)
		}
		if got := r.URL.Query().Get("query"); got != "parayuvaan" {
			t.Errorf("query reached Audius as %q", got)
		}
		if got := r.URL.Query().Get("app_name"); got == "" {
			t.Error("no app_name: Audius answers 403 to that")
		}
		w.Write([]byte(audiusBody))
	}))
	defer upstream.Close()

	addon := &Audius{Base: upstream.URL, HTTP: upstream.Client()}
	tracks, err := addon.Search(httptest.NewRequest(http.MethodGet, "/", nil), "parayuvaan", 10)
	if err != nil {
		t.Fatalf("search: %v", err)
	}
	// Two of the three rows are unusable and must not reach the app: one has no
	// id to stream, one has no title to draw.
	if len(tracks) != 1 {
		t.Fatalf("got %d rows, want 1: %+v", len(tracks), tracks)
	}
	got := tracks[0]
	if got.ID != "MzGQvQ" || got.Title != "Parayuvaan" || got.Artist != "Jakes Bejoy" {
		t.Fatalf("row came through wrong: %+v", got)
	}
	if got.Duration != 252 {
		t.Fatalf("duration %v", got.Duration)
	}
	if got.ArtworkURL != "https://img/480.jpg" {
		t.Fatalf("artwork %q - the 480 variant is the one a row is drawn at", got.ArtworkURL)
	}
}

func TestAudiusStreamPointsAtTheCatalogue(t *testing.T) {
	addon := &Audius{Base: "https://api.audius.example", HTTP: http.DefaultClient}
	stream, err := addon.Stream(httptest.NewRequest(http.MethodGet, "/", nil), "MzGQvQ")
	if err != nil {
		t.Fatalf("stream: %v", err)
	}
	if !strings.HasPrefix(stream.URL, "https://api.audius.example/v1/tracks/MzGQvQ/stream") {
		t.Fatalf("stream URL %q", stream.URL)
	}
	if stream.Format != "mp3" || stream.MimeType != "audio/mpeg" {
		t.Fatalf("stream does not say what it is: %+v", stream)
	}
	if _, err := addon.Stream(httptest.NewRequest(http.MethodGet, "/", nil), ""); err == nil {
		t.Fatal("an empty id should be a miss, not a URL")
	}
}

// ── Internet Archive ─────────────────────────────────────────────────────

func TestArchiveQueryIsTolerant(t *testing.T) {
	cases := []struct {
		in       string
		mustHave []string
	}{
		{"arctic monkeys", []string{"mediatype:audio", "title:(arctic monkeys)", "creator:(arctic monkeys)"}},
		// A user's punctuation is syntax to the Archive, so it must not survive.
		{"arctic monkeys (live)", []string{"title:(arctic monkeys live)"}},
		{"  ", []string{"mediatype:audio"}},
		{"bad:query[with]syntax", []string{"title:(bad query with syntax)"}},
	}
	for _, c := range cases {
		got := archiveQuery(c.in)
		for _, want := range c.mustHave {
			if !strings.Contains(got, want) {
				t.Errorf("archiveQuery(%q) = %q, missing %q", c.in, got, want)
			}
		}
		if strings.ContainsAny(got, "()[]") == false && c.in != "  " {
			t.Errorf("archiveQuery(%q) = %q, lost its grouping", c.in, got)
		}
	}
}

func TestArchiveSearchExpandsItemsIntoTracks(t *testing.T) {
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch {
		case strings.HasPrefix(r.URL.Path, "/advancedsearch"):
			w.Write([]byte(`{"response":{"numFound":1,"docs":[
			 {"identifier":"am-live","title":"Arctic Monkeys Live","creator":"Arctic Monkeys"}]}}`))
		case r.URL.Path == "/metadata/am-live":
			w.Write([]byte(`{"metadata":{"title":"Arctic Monkeys Live","creator":"Arctic Monkeys"},
			 "files":[
			  {"name":"01 - Fake Tales.mp3","format":"VBR MP3","length":"178","size":"7623269","title":"Fake Tales"},
			  {"name":"02 - 505.flac","format":"Flac","length":"4:12","size":"31000000"},
			  {"name":"cover.jpg","format":"JPEG","size":"40000"}]}`))
		default:
			t.Errorf("unexpected call %s", r.URL.Path)
		}
	}))
	defer upstream.Close()

	addon := &Archive{Base: upstream.URL, HTTP: upstream.Client(), items: map[string]archiveItem{}}
	tracks, err := addon.Search(httptest.NewRequest(http.MethodGet, "/", nil), "arctic monkeys", 20)
	if err != nil {
		t.Fatalf("search: %v", err)
	}
	if len(tracks) != 2 {
		t.Fatalf("got %d rows, want the item's two audio files: %+v", len(tracks), tracks)
	}
	// Lossless first: the row a listener sees first should be the best copy.
	if tracks[0].Format != "flac" || tracks[0].AudioQuality != "LOSSLESS" {
		t.Fatalf("first row is not the lossless one: %+v", tracks[0])
	}
	if tracks[0].ID != "am-live::02 - 505.flac" {
		t.Fatalf("id %q - the row must carry its own file", tracks[0].ID)
	}
	if tracks[0].Duration != 252 {
		t.Fatalf("clock length parsed as %v, want 252", tracks[0].Duration)
	}
	if tracks[1].Duration != 178 {
		t.Fatalf("seconds length parsed as %v, want 178", tracks[1].Duration)
	}
	if tracks[0].Artist != "Arctic Monkeys" || tracks[0].Album != "Arctic Monkeys Live" {
		t.Fatalf("row lost its item: %+v", tracks[0])
	}
	if !strings.Contains(tracks[0].ArtworkURL, "/services/img/am-live") {
		t.Fatalf("artwork %q", tracks[0].ArtworkURL)
	}
}

func TestArchiveFallsBackWhenTheFieldedQueryFindsNothing(t *testing.T) {
	var mu sync.Mutex
	var calls []string
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if !strings.HasPrefix(r.URL.Path, "/advancedsearch") {
			w.WriteHeader(http.StatusNotFound)
			return
		}
		q := r.URL.Query().Get("q")
		mu.Lock()
		calls = append(calls, q)
		mu.Unlock()
		// Only the loosest shape has anything, which is the last thing tried.
		if strings.Contains(q, "title:(") || strings.Contains(q, "creator:(") {
			w.Write([]byte(`{"response":{"numFound":0,"docs":[]}}`))
			return
		}
		w.Write([]byte(`{"response":{"numFound":1,"docs":[
		 {"identifier":"loose-hit","title":"Something","creator":"Someone"}]}}`))
	}))
	defer upstream.Close()

	addon := &Archive{Base: upstream.URL, HTTP: upstream.Client(), items: map[string]archiveItem{}}
	tracks, err := addon.Search(httptest.NewRequest(http.MethodGet, "/", nil), "a lyric fragment", 10)
	if err != nil {
		t.Fatalf("search: %v", err)
	}
	if len(tracks) != 1 || tracks[0].ID != "loose-hit" {
		t.Fatalf("fallback returned %+v", tracks)
	}
	mu.Lock()
	defer mu.Unlock()
	if len(calls) < 3 {
		t.Fatalf("expected the fielded shapes and then the loose one, got %v", calls)
	}
	if !strings.Contains(calls[0], "title:(a lyric fragment)") {
		t.Fatalf("the precise shape should be tried first, got %v", calls)
	}
	if last := calls[len(calls)-1]; strings.Contains(last, "title:(") || strings.Contains(last, "creator:(") {
		t.Fatalf("the loose shape should be last, got %v", calls)
	}
}

func TestArchiveSplitsArtistFromTitle(t *testing.T) {
	var mu sync.Mutex
	var seen []string
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if !strings.HasPrefix(r.URL.Path, "/advancedsearch") {
			w.WriteHeader(http.StatusNotFound)
			return
		}
		q := r.URL.Query().Get("q")
		mu.Lock()
		seen = append(seen, q)
		mu.Unlock()
		// The record exists only under the artist-and-title shape, which is how
		// a person actually types a song: "fleetwood mac dreams".
		if strings.Contains(q, "creator:(fleetwood mac) AND title:(dreams)") {
			w.Write([]byte(`{"response":{"numFound":1,"docs":[
			 {"identifier":"rumours","title":"Dreams","creator":"Fleetwood Mac"}]}}`))
			return
		}
		w.Write([]byte(`{"response":{"numFound":0,"docs":[]}}`))
	}))
	defer upstream.Close()

	addon := &Archive{Base: upstream.URL, HTTP: upstream.Client(), items: map[string]archiveItem{}}
	tracks, err := addon.Search(httptest.NewRequest(http.MethodGet, "/", nil), "fleetwood mac dreams", 10)
	if err != nil {
		t.Fatalf("search: %v", err)
	}
	if len(tracks) != 1 || tracks[0].ID != "rumours" {
		t.Fatalf("got %+v, want the record found through the artist-title split", tracks)
	}
	mu.Lock()
	defer mu.Unlock()
	if len(seen) < 2 {
		t.Fatalf("expected more than one shape tried, got %v", seen)
	}
}

func TestArchiveStreamResolvesBothKindsOfRow(t *testing.T) {
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path == "/metadata/am-live" {
			w.Write([]byte(`{"metadata":{"title":"Live"},
			 "files":[{"name":"track one.mp3","format":"VBR MP3","size":"100"},
			          {"name":"disc1/track two.flac","format":"Flac","size":"900"}]}`))
			return
		}
		w.WriteHeader(http.StatusNotFound)
	}))
	defer upstream.Close()

	addon := &Archive{Base: upstream.URL, HTTP: upstream.Client(), items: map[string]archiveItem{}}

	// A row that already knows its file: no second call, and the spaces and
	// subdirectory in the name survive.
	direct, err := addon.Stream(httptest.NewRequest(http.MethodGet, "/", nil), "am-live::disc1/track two.flac")
	if err != nil {
		t.Fatalf("stream: %v", err)
	}
	want := upstream.URL + "/download/am-live/disc1/track%20two.flac"
	if direct.URL != want {
		t.Fatalf("stream URL %q, want %q", direct.URL, want)
	}
	if direct.Format != "flac" || direct.Codec != "flac" {
		t.Fatalf("stream does not say what it is: %+v", direct)
	}

	// A row that is only an item id: the best file inside it is chosen.
	item, err := addon.Stream(httptest.NewRequest(http.MethodGet, "/", nil), "am-live")
	if err != nil {
		t.Fatalf("stream: %v", err)
	}
	if !strings.HasSuffix(item.URL, "/disc1/track%20two.flac") {
		t.Fatalf("picked %q, want the lossless file", item.URL)
	}

	if _, err := addon.Stream(httptest.NewRequest(http.MethodGet, "/", nil), "missing"); err == nil {
		t.Fatal("an item that does not exist should be a miss")
	}
}

func TestParseLength(t *testing.T) {
	cases := map[string]float64{"178": 178, "178.5": 178.5, "4:12": 252, "1:02:03": 3723, "": 0, "junk": 0}
	for in, want := range cases {
		if got := parseLength(in); got != want {
			t.Errorf("parseLength(%q) = %v, want %v", in, got, want)
		}
	}
}

// ── the real catalogues ──────────────────────────────────────────────────

// TestLiveCatalogues talks to Audius and the Archive for real. It is off by
// default because a unit suite should not fail when a catalogue is having a bad
// morning; run it with SPOOL_ADDONS_LIVE=1 to prove the mapping still holds.
func TestLiveCatalogues(t *testing.T) {
	if os.Getenv("SPOOL_ADDONS_LIVE") == "" {
		t.Skip("set SPOOL_ADDONS_LIVE=1 to exercise the real catalogues")
	}
	req := httptest.NewRequest(http.MethodGet, "/", nil)

	audius := NewAudius()
	tracks, err := audius.Search(req, "arctic monkeys", 5)
	if err != nil {
		t.Fatalf("audius search: %v", err)
	}
	if len(tracks) == 0 {
		t.Fatal("audius returned no tracks")
	}
	stream, err := audius.Stream(req, tracks[0].ID)
	if err != nil {
		t.Fatalf("audius stream: %v", err)
	}
	// A stream URL that does not answer is worse than no addon: prove the
	// catalogue accepts the address this server hands out.
	resp, err := http.Get(stream.URL)
	if err != nil {
		t.Fatalf("audius stream URL: %v", err)
	}
	resp.Body.Close()
	if resp.StatusCode >= 400 {
		t.Fatalf("audius stream URL answered %d", resp.StatusCode)
	}
	t.Logf("audius: %q by %q -> %s", tracks[0].Title, tracks[0].Artist, resp.Request.URL.Host)

	archive := NewArchive()
	rows, err := archive.Search(req, "arctic monkeys", 10)
	if err != nil {
		t.Fatalf("archive search: %v", err)
	}
	if len(rows) == 0 {
		t.Fatal("archive returned no rows")
	}
	playable := 0
	for _, row := range rows {
		s, err := archive.Stream(req, row.ID)
		if err != nil {
			continue
		}
		resp, err := http.Get(s.URL)
		if err != nil {
			continue
		}
		resp.Body.Close()
		if resp.StatusCode < 400 {
			playable++
			t.Logf("archive: %q [%s] -> %s", row.Title, row.Format, s.URL)
		}
	}
	if playable == 0 {
		t.Fatal("archive returned rows but none of them resolved to a playable file")
	}
}

func contains(values []string, want string) bool {
	for _, v := range values {
		if v == want {
			return true
		}
	}
	return false
}

// urlEncoded keeps the linter honest about the import when a test is trimmed.
var _ = url.PathEscape
