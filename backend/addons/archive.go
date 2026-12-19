package addons

import (
	"fmt"
	"net/http"
	"net/url"
	"sort"
	"strings"
	"sync"
	"time"
)

// archiveItemCache is how long one item's file list is remembered. The Archive
// changes an item only when somebody re-uploads it, so minutes are generous.
const archiveItemCache = 10 * time.Minute

// archiveExpand is how many of the search hits are opened up into their tracks.
// Each one is an extra request, so this bounds a search at one round trip plus
// this many in parallel; beyond it the rows stay at item level.
const archiveExpand = 8

// Archive is the addon in front of Internet Archive's audio collection.
//
// Two things about the Archive shape this handler rather than the protocol.
// The first is that a search returns *items* — a concert, an album, a radio
// show — and the tracks are files inside the item, so a row is only a song
// after a second request. The second is that its search is a metadata query
// with its own syntax, so a user's plain words have to be translated into it or
// the answer is noise. Both live here, in the addon, which is the point: the
// app still only asks "find me this" and "play that".
type Archive struct {
	Base  string
	HTTP  *http.Client
	mu    sync.Mutex
	items map[string]archiveItem
}

type archiveItem struct {
	fetched time.Time
	files   []archiveFile
	title   string
	creator string
}

type archiveFile struct {
	Name   string `json:"name"`
	Format string `json:"format"`
	Size   string `json:"size"`
	Length string `json:"length"`
	Title  string `json:"title"`
	Artist string `json:"artist"`
}

type archiveMetadata struct {
	Metadata struct {
		Title   any `json:"title"`
		Creator any `json:"creator"`
	} `json:"metadata"`
	Files []archiveFile `json:"files"`
}

type archiveDoc struct {
	Identifier string `json:"identifier"`
	Title      any    `json:"title"`
	Creator    any    `json:"creator"`
	Year       any    `json:"year"`
}

type archiveSearchResponse struct {
	Response struct {
		NumFound int          `json:"numFound"`
		Docs     []archiveDoc `json:"docs"`
	} `json:"response"`
}

// NewArchive returns the Archive addon pointed at the public endpoints.
func NewArchive() *Archive {
	return &Archive{
		Base:  "https://archive.org",
		HTTP:  &http.Client{Timeout: 12 * time.Second},
		items: map[string]archiveItem{},
	}
}

// Manifest describes the Archive to the app.
func NewArchiveManifest() Manifest {
	return Manifest{
		ID:        "archive",
		Name:      "Internet Archive",
		Version:   "1.0.0",
		Resources: []string{"search", "stream"},
		// Much of the Archive is public domain or openly licensed, and the
		// items say so on their own pages; allowing the app to save a copy is
		// what the collection is for.
		AllowDownloads: true,
	}
}

// Manifest describes the Archive to the app.
func (a *Archive) Manifest() Manifest { return NewArchiveManifest() }

// Search maps a user's words onto the Archive's query syntax, then opens the
// best hits into their tracks.
func (a *Archive) Search(_ *http.Request, query string, limit int) ([]Track, error) {
	docs, err := a.searchItems(query, limit)
	if err != nil {
		return nil, err
	}
	if len(docs) == 0 {
		return nil, nil
	}

	// Open the hits in parallel. A search that waited on eight metadata calls
	// one after another would take eight round trips; in parallel it is one.
	type opened struct {
		index int
		item  archiveItem
	}
	results := make(chan opened, len(docs))
	var wg sync.WaitGroup
	for i, doc := range docs {
		if i >= archiveExpand {
			break
		}
		wg.Add(1)
		go func(i int, identifier string) {
			defer wg.Done()
			item, err := a.item(identifier)
			if err != nil {
				return
			}
			results <- opened{index: i, item: item}
		}(i, doc.Identifier)
	}
	wg.Wait()
	close(results)

	byIndex := map[int]archiveItem{}
	for r := range results {
		byIndex[r.index] = r.item
	}

	out := make([]Track, 0, limit)
	for i, doc := range docs {
		if len(out) >= limit {
			break
		}
		item, ok := byIndex[i]
		if !ok {
			// The metadata call failed or was not attempted: the item is still
			// playable, because /stream resolves the file when it is asked.
			out = append(out, Track{
				ID:         doc.Identifier,
				Title:      anyString(doc.Title),
				Artist:     anyString(doc.Creator),
				ArtworkURL: fmt.Sprintf("%s/services/img/%s", a.Base, url.PathEscape(doc.Identifier)),
			})
			continue
		}
		tracks := item.tracks(doc.Identifier, a.Base)
		if len(tracks) == 0 {
			out = append(out, Track{
				ID:         doc.Identifier,
				Title:      anyString(doc.Title),
				Artist:     anyString(doc.Creator),
				ArtworkURL: fmt.Sprintf("%s/services/img/%s", a.Base, url.PathEscape(doc.Identifier)),
			})
			continue
		}
		for _, t := range tracks {
			if len(out) >= limit {
				break
			}
			out = append(out, t)
		}
	}
	return out, nil
}

// Stream resolves a row into a direct file URL.
//
// A row that came from an opened item carries its file name in the id; a row
// that did not is an item id, and the best file inside it is chosen here.
func (a *Archive) Stream(_ *http.Request, id string) (Stream, error) {
	identifier, name, hasName := strings.Cut(id, "::")
	if identifier == "" {
		return Stream{}, ErrNotFound
	}
	if hasName && name != "" {
		return a.streamFor(identifier, archiveFile{Name: name, Format: formatOf(name)}), nil
	}
	item, err := a.item(identifier)
	if err != nil {
		return Stream{}, err
	}
	best, ok := bestFile(item.files)
	if !ok {
		return Stream{}, ErrNotFound
	}
	return a.streamFor(identifier, best), nil
}

func (a *Archive) streamFor(identifier string, file archiveFile) Stream {
	stream := Stream{
		// /download is the stable address for a file inside an item; it
		// redirects to whichever storage node holds it, which is why the
		// metadata's `server` field is not baked in here.
		URL:      fmt.Sprintf("%s/download/%s/%s", a.Base, url.PathEscape(identifier), escapePath(file.Name)),
		Format:   shortFormat(file.Format),
		MimeType: mimeFor(file.Format),
	}
	switch shortFormat(file.Format) {
	case "flac":
		stream.Codec, stream.Container = "flac", "flac"
	case "ogg":
		stream.Codec, stream.Container = "vorbis", "ogg"
	default:
		stream.Codec, stream.Container = "mp3", "mp3"
	}
	return stream
}

func (a *Archive) searchItems(query string, limit int) ([]archiveDoc, error) {
	words := archiveWords(query)
	if len(words) == 0 {
		return nil, nil
	}
	rows := limit
	if rows < 5 {
		rows = 5
	}
	fetch := func(q string) ([]archiveDoc, error) {
		endpoint := fmt.Sprintf(
			"%s/advancedsearch.php?q=%s&fl%%5B%%5D=identifier&fl%%5B%%5D=title&fl%%5B%%5D=creator&fl%%5B%%5D=year&rows=%d&page=1&output=json",
			a.Base, url.QueryEscape(q), rows)
		var body archiveSearchResponse
		if err := getJSON(a.HTTP, endpoint, &body); err != nil {
			return nil, err
		}
		return body.Response.Docs, nil
	}

	// One name and nothing else — "arctic monkeys", "nujabes" — is the phrase
	// against either field.
	docs, err := fetch(filteredQuery(words))
	if err != nil {
		return nil, err
	}
	if len(docs) > 0 {
		return docs, nil
	}

	// A person types an artist and then a song, and the Archive's fields are
	// exact: "fleetwood mac dreams" as a phrase is in neither field, but
	// creator:"fleetwood mac" with title:"dreams" is the record itself. So try
	// every place the split between artist and title could fall, longest artist
	// first, in parallel — a search that walked them one by one would be four
	// round trips before it answered.
	type attempt struct {
		index int
		docs  []archiveDoc
		err   error
	}
	results := make(chan attempt, len(words))
	var wg sync.WaitGroup
	for i := len(words) - 1; i >= 1; i-- {
		wg.Add(1)
		go func(i int) {
			defer wg.Done()
			docs, err := fetch(splitQuery(words[:i], words[i:]))
			results <- attempt{index: i, docs: docs, err: err}
		}(i)
	}
	wg.Wait()
	close(results)

	byIndex := map[int][]archiveDoc{}
	for r := range results {
		if r.err == nil && len(r.docs) > 0 {
			byIndex[r.index] = r.docs
		}
	}
	for i := len(words) - 1; i >= 1; i-- {
		if docs, ok := byIndex[i]; ok {
			return docs, nil
		}
	}

	// Nothing matched the fields. The Archive's own text index is looser, and
	// a loose answer is better than an empty list that reads as "no music".
	return fetch(looseQuery(words))
}

// item fetches and caches one item's file list.
func (a *Archive) item(identifier string) (archiveItem, error) {
	a.mu.Lock()
	if cached, ok := a.items[identifier]; ok && time.Since(cached.fetched) < archiveItemCache {
		a.mu.Unlock()
		return cached, nil
	}
	a.mu.Unlock()

	var meta archiveMetadata
	if err := getJSON(a.HTTP, fmt.Sprintf("%s/metadata/%s", a.Base, url.PathEscape(identifier)), &meta); err != nil {
		return archiveItem{}, err
	}
	item := archiveItem{
		fetched: time.Now(),
		files:   audioFiles(meta.Files),
		title:   anyString(meta.Metadata.Title),
		creator: anyString(meta.Metadata.Creator),
	}
	a.mu.Lock()
	if len(a.items) > 512 {
		// A bounded cache: this is a convenience, not a store, and an addon
		// that grows without limit on a shared box is a leak.
		a.items = map[string]archiveItem{}
	}
	a.items[identifier] = item
	a.mu.Unlock()
	return item, nil
}

// tracks turns one item's audio files into rows.
func (item archiveItem) tracks(identifier, base string) []Track {
	files := item.files
	if len(files) == 0 {
		return nil
	}
	// Best first, and at most four per item: a 40-track concert would
	// otherwise bury every other result in the search answer.
	sort.SliceStable(files, func(i, j int) bool {
		return qualityRank(files[i].Format) > qualityRank(files[j].Format)
	})
	if len(files) > 4 {
		files = files[:4]
	}
	out := make([]Track, 0, len(files))
	for _, f := range files {
		title := f.Title
		if title == "" {
			title = strings.TrimSuffix(baseName(f.Name), ".mp3")
			title = strings.TrimSuffix(title, ".flac")
			title = strings.TrimSuffix(title, ".ogg")
		}
		artist := f.Artist
		if artist == "" {
			artist = item.creator
		}
		out = append(out, Track{
			ID:           identifier + "::" + f.Name,
			Title:        title,
			Artist:       artist,
			Album:        item.title,
			Duration:     parseLength(f.Length),
			ArtworkURL:   fmt.Sprintf("%s/services/img/%s", base, url.PathEscape(identifier)),
			Format:       shortFormat(f.Format),
			AudioQuality: qualityLabel(f.Format),
		})
	}
	return out
}

// archiveQuery turns what a person typed into the Archive's metadata query.
//
// The Archive searches metadata fields, not full text, so "arctic monkeys do i
// wanna know" asked as bare words finds podcasts that happened to mention it.
// Asked against title and creator it finds the recording. Words are dropped
// that would otherwise be read as syntax, because a stray parenthesis from a
// user is a parse error on the Archive's side, not a search.
func archiveQuery(query string) string {
	words := archiveWords(query)
	if len(words) == 0 {
		return "mediatype:audio"
	}
	return filteredQuery(words)
}

// filteredQuery asks for the whole phrase in either field.
func filteredQuery(words []string) string {
	joined := strings.Join(words, " ")
	return fmt.Sprintf("mediatype:audio AND (title:(%s) OR creator:(%s))", joined, joined)
}

// splitQuery asks for an artist and a title as separate fields.
func splitQuery(artist, title []string) string {
	return fmt.Sprintf("mediatype:audio AND (creator:(%s) AND title:(%s))",
		strings.Join(artist, " "), strings.Join(title, " "))
}

// looseArchiveQuery is the fallback: the same words, without the field
// restriction, so a phrase the fields do not contain still finds something.
func looseArchiveQuery(query string) string {
	words := archiveWords(query)
	if len(words) == 0 {
		return "mediatype:audio"
	}
	return looseQuery(words)
}

// looseQuery is the same words without the field restriction.
func looseQuery(words []string) string {
	return "mediatype:audio AND (" + strings.Join(words, " ") + ")"
}

func archiveWords(query string) []string {
	clean := strings.Map(func(r rune) rune {
		switch r {
		case '(', ')', '[', ']', '{', '}', '"', ':', '^', '~', '\\', '/', '?', '*', '!', '&', '|', '+', '-':
			return ' '
		}
		return r
	}, query)
	fields := strings.Fields(clean)
	if len(fields) > 12 {
		fields = fields[:12]
	}
	return fields
}

// audioFiles keeps only the formats that are actually audio, and only files
// that have bytes behind them.
func audioFiles(files []archiveFile) []archiveFile {
	out := make([]archiveFile, 0, len(files))
	for _, f := range files {
		if qualityRank(f.Format) == 0 {
			continue
		}
		if f.Size == "0" {
			continue
		}
		out = append(out, f)
	}
	return out
}

// qualityRank orders the formats the Archive publishes. Zero means "not audio
// we can play", which is what filters the rest out.
func qualityRank(format string) int {
	switch strings.ToLower(format) {
	case "24bit flac", "96khz 24bit flac", "flac", "24-bit flac":
		return 40
	case "320kbps mp3":
		return 30
	case "vbr mp3":
		return 20
	case "ogg vorbis", "64kbps mp3", "128kbps mp3", "mp3":
		return 10
	}
	return 0
}

func shortFormat(format string) string {
	switch {
	case strings.Contains(strings.ToLower(format), "flac"):
		return "flac"
	case strings.Contains(strings.ToLower(format), "ogg"):
		return "ogg"
	case strings.Contains(strings.ToLower(format), "mp3"):
		return "mp3"
	}
	return ""
}

func formatOf(name string) string {
	lower := strings.ToLower(name)
	switch {
	case strings.HasSuffix(lower, ".flac"):
		return "Flac"
	case strings.HasSuffix(lower, ".ogg"), strings.HasSuffix(lower, ".oga"):
		return "Ogg Vorbis"
	}
	return "MP3"
}

func qualityLabel(format string) string {
	switch qualityRank(format) {
	case 40:
		return "LOSSLESS"
	case 30, 20:
		return "HIGH"
	default:
		return "LOW"
	}
}

func mimeFor(format string) string {
	switch shortFormat(format) {
	case "flac":
		return "audio/flac"
	case "ogg":
		return "audio/ogg"
	}
	return "audio/mpeg"
}

func bestFile(files []archiveFile) (archiveFile, bool) {
	if len(files) == 0 {
		return archiveFile{}, false
	}
	best := files[0]
	for _, f := range files[1:] {
		if qualityRank(f.Format) > qualityRank(best.Format) {
			best = f
		}
	}
	return best, true
}

func baseName(path string) string {
	if i := strings.LastIndex(path, "/"); i >= 0 {
		return path[i+1:]
	}
	return path
}

// escapePath escapes each segment of a file name but keeps its slashes, since
// an item's files can live in a subdirectory.
func escapePath(name string) string {
	parts := strings.Split(name, "/")
	for i, part := range parts {
		parts[i] = url.PathEscape(part)
	}
	return strings.Join(parts, "/")
}

// anyString reads a metadata field that may be a string, a list of strings or
// missing entirely — the Archive does all three within one collection.
func anyString(value any) string {
	switch v := value.(type) {
	case string:
		return v
	case []any:
		parts := make([]string, 0, len(v))
		for _, item := range v {
			if s, ok := item.(string); ok && s != "" {
				parts = append(parts, s)
			}
		}
		return strings.Join(parts, ", ")
	}
	return ""
}
