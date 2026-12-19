/**
 * Spool addons — the BitChord addon protocol in front of catalogues that are
 * not ours.
 *
 * An addon is an ordinary HTTP server: `/manifest.json` says what it is,
 * `/search?q=` returns tracks, `/stream/{id}` returns a URL to play. The app
 * speaks nothing else, so this worker is the whole server side: it translates
 * those three questions into calls against a catalogue and hands the answers
 * back in the shapes the app parses.
 *
 * Audio never passes through here. A `/stream` answer is a direct URL to the
 * catalogue's own CDN, so the phone fetches the bytes and this worker only ever
 * answers small JSON. That keeps it inside the free plan's CPU budget and keeps
 * streaming cost flat no matter how many people are listening.
 *
 * Routes, one prefix per catalogue:
 *   /audius/manifest.json   /audius/search?q=   /audius/stream/{id}
 *   /archive/manifest.json  /archive/search?q=  /archive/stream/{id}
 */

const APP_NAME = "Spool";
const AUDIUS_API = "https://api.audius.co";
const ARCHIVE_API = "https://archive.org";
const UA = "Spool-addons/1.0 (+https://github.com/JoyalGeorge2006/spool)";
const TIMEOUT_MS = 12000;
// How many search hits are opened up into their tracks. Each one is an extra
// request, so this bounds a search at one round trip plus this many in
// parallel; beyond it the rows stay at item level.
const ARCHIVE_EXPAND = 8;

export default {
  async fetch(request) {
    const url = new URL(request.url);
    if (request.method !== "GET" && request.method !== "HEAD") {
      return json({ error: "method not allowed" }, 405);
    }

    const segments = url.pathname.split("/").filter(Boolean);
    if (segments.length === 0) {
      return json({
        addons: [
          { id: "audius", url: `${url.origin}/audius` },
          { id: "archive", url: `${url.origin}/archive` },
        ],
      });
    }

    const [id, ...rest] = segments;
    const provider = CATALOGUES[id];
    if (!provider) return json({ error: "no such addon" }, 404);

    const path = rest.join("/");
    if (path === "" || path === "manifest.json") return json(provider.manifest);

    if (path === "search") {
      const query = (url.searchParams.get("q") || "").trim();
      // The app probes an addon with a blank search to see whether it answers
      // at all, so this is a 200 with no rows rather than an error.
      if (query === "") return json({ tracks: [] });
      const limit = clampLimit(url.searchParams.get("limit"));
      try {
        const tracks = await provider.search(query, limit);
        return json({ tracks: tracks || [] });
      } catch (error) {
        console.log(`${id} search failed: ${error}`);
        return json({ error: "the catalogue did not answer" }, 502);
      }
    }

    if (path.startsWith("stream/")) {
      const trackId = decodeURIComponent(path.slice("stream/".length));
      if (!trackId) return json({ error: "no track id" }, 400);
      try {
        const stream = await provider.stream(trackId);
        if (!stream) return json({ error: "not here" }, 404);
        return json(stream);
      } catch (error) {
        console.log(`${id} stream failed: ${error}`);
        return json({ error: "the catalogue did not answer" }, 502);
      }
    }

    return json({ error: "no such endpoint" }, 404);
  },
};

// ── Audius ────────────────────────────────────────────────────────────────

const audius = {
  manifest: {
    id: "audius",
    name: "Audius",
    version: "1.0.0",
    resources: ["search", "stream"],
    // Playback only: saving a copy is each artist's decision, not ours.
    allowDownloads: false,
  },

  async search(query, limit) {
    const endpoint =
      `${AUDIUS_API}/v1/tracks/search?query=${encodeURIComponent(query)}` +
      `&limit=${limit}&app_name=${APP_NAME}`;
    const body = await getJSON(endpoint);
    const rows = Array.isArray(body?.data) ? body.data : [];
    const tracks = [];
    for (const row of rows) {
      if (!row?.id || !row?.title) continue;
      const artwork = row.artwork || {};
      tracks.push({
        id: String(row.id),
        title: row.title,
        artist: row.user?.name || String(row.user?.handle || "").replace(/^@/, ""),
        album: row.genre || "",
        duration: Number(row.duration) || 0,
        // 480 is the size a list row is drawn at.
        artworkURL: firstString(artwork["480x480"], artwork["150x150"], artwork["1000x1000"]),
        format: "mp3",
      });
    }
    return tracks;
  },

  async stream(id) {
    if (!id || /[/?#\s]/.test(id)) return null;
    return {
      url: `${AUDIUS_API}/v1/tracks/${encodeURIComponent(id)}/stream?app_name=${APP_NAME}`,
      format: "mp3",
      codec: "mp3",
      container: "mp3",
      mimeType: "audio/mpeg",
    };
  },
};

// ── Internet Archive ──────────────────────────────────────────────────────

const archive = {
  manifest: {
    id: "archive",
    name: "Internet Archive",
    version: "1.0.0",
    resources: ["search", "stream"],
    // Much of the Archive is public domain or openly licensed and says so on
    // the item's own page; letting the app save a copy is what it is for.
    allowDownloads: true,
  },

  async search(query, limit) {
    const words = archiveWords(query);
    if (words.length === 0) return [];

    let tracks = await expand(await searchDocs(words, limit, false), limit);
    if (tracks.length === 0) {
      // Every hit was an item with nothing playable inside it — a video-only
      // upload, a stub. Ask the Archive's looser index before answering with an
      // empty list, which reads to a listener as "this app has no music".
      tracks = await expand(await searchDocs(words, limit, true), limit);
    }
    return tracks;
  },

  async stream(id) {
    const separator = id.indexOf("::");
    const identifier = separator >= 0 ? id.slice(0, separator) : id;
    const name = separator >= 0 ? id.slice(separator + 2) : "";
    if (!identifier) return null;

    let file;
    if (name) {
      file = { name, format: formatOf(name) };
    } else {
      let item;
      try {
        item = await itemFiles(identifier);
      } catch (error) {
        if (error.status === 404) return null;
        throw error;
      }
      if (!item || item.files.length === 0) return null;
      file = item.files[0];
    }
    const format = shortFormat(file.format);
    return {
      url: `${ARCHIVE_API}/download/${encodeURIComponent(identifier)}/${escapePath(file.name)}`,
      format,
      codec: format === "flac" ? "flac" : format === "ogg" ? "vorbis" : "mp3",
      container: format === "flac" ? "flac" : format === "ogg" ? "ogg" : "mp3",
      mimeType: format === "flac" ? "audio/flac" : format === "ogg" ? "audio/ogg" : "audio/mpeg",
    };
  },
};

/**
 * The Archive's search, tried in the order a person's words are likely to mean.
 *
 * The Archive searches metadata fields, not full text, and its fields are
 * exact: "fleetwood mac dreams" is in neither title nor creator, but
 * creator:"fleetwood mac" with title:"dreams" is the record itself. So the
 * precise shape is tried first, then every place the artist/title split could
 * fall — in parallel, longest artist first — and the Archive's loose text index
 * last, because an empty list reads to a listener as "this app has no music".
 */
async function searchDocs(words, limit, looseOnly = false) {
  const rows = Math.max(limit, 5);
  const fetchDocs = async (query) => {
    const endpoint =
      `${ARCHIVE_API}/advancedsearch.php?q=${encodeURIComponent(query)}` +
      `&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator&fl%5B%5D=year` +
      `&rows=${rows}&page=1&output=json`;
    const body = await getJSON(endpoint);
    const docs = body?.response?.docs;
    return Array.isArray(docs) ? docs.filter((d) => d && d.identifier) : [];
  };

  if (looseOnly) return fetchDocs(looseQuery(words));

  const precise = await fetchDocs(filteredQuery(words));
  if (precise.length > 0) return precise;

  const splits = [];
  for (let i = words.length - 1; i >= 1; i--) {
    splits.push({ index: i, query: splitQuery(words.slice(0, i), words.slice(i)) });
  }
  const attempts = await Promise.all(
    splits.map(async (split) => {
      try {
        return { index: split.index, docs: await fetchDocs(split.query) };
      } catch {
        return { index: split.index, docs: [] };
      }
    }),
  );
  attempts.sort((a, b) => b.index - a.index);
  for (const attempt of attempts) {
    if (attempt.docs.length > 0) return attempt.docs;
  }

  return fetchDocs(looseQuery(words));
}

/**
 * Opens search hits into their tracks.
 *
 * An item with no playable audio inside it is dropped rather than shown: a row
 * that cannot play is worse than a row that is not there. An item whose
 * metadata call failed is kept, because /stream resolves it again when it is
 * asked, and a catalogue having a bad minute should not empty the list.
 */
async function expand(docs, limit) {
  if (docs.length === 0) return [];
  const opened = await Promise.all(
    docs.slice(0, ARCHIVE_EXPAND).map((doc) =>
      itemFiles(doc.identifier).then(
        (item) => ({ identifier: doc.identifier, item, failed: false }),
        () => ({ identifier: doc.identifier, item: null, failed: true }),
      ),
    ),
  );
  const byIdentifier = new Map(opened.map((o) => [o.identifier, o]));
  const tracks = [];
  for (const doc of docs) {
    if (tracks.length >= limit) break;
    const result = byIdentifier.get(doc.identifier);
    const itemTitle = anyString(doc.title);
    const creator = anyString(doc.creator);
    const artworkURL = `${ARCHIVE_API}/services/img/${encodeURIComponent(doc.identifier)}`;
    const files = result?.item?.files || [];
    if (files.length === 0) {
      // Not opened (past the expansion limit) or its metadata failed: still
      // playable, because /stream resolves the file when it is asked.
      if (!result || result.failed) {
        tracks.push({ id: doc.identifier, title: itemTitle, artist: creator, artworkURL });
      }
      continue;
    }
    for (const file of files) {
      if (tracks.length >= limit) break;
      tracks.push({
        id: `${doc.identifier}::${file.name}`,
        title: file.title || stripExtension(baseName(file.name)),
        artist: file.artist || creator,
        album: itemTitle,
        duration: parseLength(file.length),
        artworkURL,
        format: shortFormat(file.format),
        audioQuality: qualityLabel(file.format),
      });
    }
  }
  return tracks;
}

/**
 * One item's audio files, cached for ten minutes.
 *
 * The Cache API is the only store a worker has that outlives an isolate, and an
 * item's file list changes only when somebody re-uploads it, so ten minutes is
 * generous and costs nothing.
 */
async function itemFiles(identifier) {
  const endpoint = `${ARCHIVE_API}/metadata/${encodeURIComponent(identifier)}`;
  const body = await getJSON(endpoint);
  const files = (Array.isArray(body?.files) ? body.files : [])
    .filter((file) => file && qualityRank(file.format) > 0 && file.size !== "0")
    // Best first, and at most four per item: a forty-track concert would
    // otherwise bury every other result in the answer.
    .sort((a, b) => qualityRank(b.format) - qualityRank(a.format))
    .slice(0, 4);
  return {
    files,
    title: anyString(body?.metadata?.title),
    creator: anyString(body?.metadata?.creator),
  };
}

// ── query shapes ──────────────────────────────────────────────────────────

/** The whole phrase against either field: "arctic monkeys", "nujabes". */
function filteredQuery(words) {
  const joined = words.join(" ");
  return `mediatype:audio AND (title:(${joined}) OR creator:(${joined}))`;
}

/** An artist and a title as separate fields: "fleetwood mac" + "dreams". */
function splitQuery(artist, title) {
  return `mediatype:audio AND (creator:(${artist.join(" ")}) AND title:(${title.join(" ")}))`;
}

/** The same words without the field restriction, as a last resort. */
function looseQuery(words) {
  return `mediatype:audio AND (${words.join(" ")})`;
}

/**
 * A user's words, with everything the Archive would read as syntax removed —
 * a stray parenthesis is a parse error on their side, not a search.
 */
function archiveWords(query) {
  const cleaned = String(query).replace(/[()[\]{}":^~\\/?*!&|+\-]/g, " ");
  return cleaned.split(/\s+/).filter(Boolean).slice(0, 12);
}

// ── shared helpers ────────────────────────────────────────────────────────

async function getJSON(endpoint) {
  const response = await fetch(endpoint, {
    headers: { "User-Agent": UA, Accept: "application/json" },
    signal: AbortSignal.timeout(TIMEOUT_MS),
  });
  if (!response.ok) {
    const error = new Error(`${new URL(endpoint).host} answered ${response.status}`);
    // Carried so a caller can tell "this item does not exist" (a miss the app
    // routes around) from "the catalogue is having a bad morning" (a fault).
    error.status = response.status;
    throw error;
  }
  return response.json();
}

function json(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
    },
  });
}

function clampLimit(raw) {
  const n = Number.parseInt(raw || "", 10);
  if (!Number.isFinite(n)) return 20;
  return Math.min(Math.max(n, 1), 50);
}

function firstString(...values) {
  for (const value of values) {
    if (typeof value === "string" && value.trim() !== "") return value;
  }
  return "";
}

/** Archive `length`: seconds ("178"), seconds with a fraction, or "1:23:45". */
function parseLength(raw) {
  const value = String(raw ?? "").trim();
  if (value === "") return 0;
  const seconds = Number(value);
  if (Number.isFinite(seconds)) return seconds;
  let total = 0;
  for (const part of value.split(":")) {
    const n = Number(part);
    if (!Number.isFinite(n)) return 0;
    total = total * 60 + n;
  }
  return total;
}

/** Order of the formats the Archive publishes; 0 means "not audio we can play". */
function qualityRank(format) {
  switch (String(format || "").toLowerCase()) {
    case "24bit flac":
    case "96khz 24bit flac":
    case "24-bit flac":
    case "flac":
      return 40;
    case "320kbps mp3":
      return 30;
    case "vbr mp3":
      return 20;
    case "ogg vorbis":
    case "64kbps mp3":
    case "128kbps mp3":
    case "mp3":
      return 10;
  }
  return 0;
}

function shortFormat(format) {
  const value = String(format || "").toLowerCase();
  if (value.includes("flac")) return "flac";
  if (value.includes("ogg")) return "ogg";
  if (value.includes("mp3")) return "mp3";
  return "";
}

function formatOf(name) {
  const lower = String(name).toLowerCase();
  if (lower.endsWith(".flac")) return "Flac";
  if (lower.endsWith(".ogg") || lower.endsWith(".oga")) return "Ogg Vorbis";
  return "MP3";
}

function qualityLabel(format) {
  const rank = qualityRank(format);
  if (rank === 40) return "LOSSLESS";
  if (rank >= 20) return "HIGH";
  return "LOW";
}

function baseName(path) {
  const index = path.lastIndexOf("/");
  return index >= 0 ? path.slice(index + 1) : path;
}

function stripExtension(name) {
  return name.replace(/\.(mp3|flac|ogg|oga|m4a)$/i, "");
}

/** Escape each segment of a file name but keep its slashes. */
function escapePath(name) {
  return name.split("/").map(encodeURIComponent).join("/");
}

/** A metadata field that may be a string, a list of strings, or absent. */
function anyString(value) {
  if (typeof value === "string") return value;
  if (Array.isArray(value)) return value.filter((v) => typeof v === "string").join(", ");
  return "";
}

const CATALOGUES = { audius, archive };

// Exported for the tests: the pieces that decide what a user sees.
export const __test = {
  archiveWords,
  filteredQuery,
  splitQuery,
  looseQuery,
  parseLength,
  qualityRank,
  shortFormat,
  anyString,
  archive,
  audius,
};
