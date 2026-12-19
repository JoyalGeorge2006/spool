import test from "node:test";
import assert from "node:assert/strict";
import worker, { __test } from "../src/index.js";

// Every test answers from a stub instead of the network: the point is what the
// worker says, not what Audius or the Archive say on a given morning.
function stubFetch(routes) {
  const calls = [];
  globalThis.fetch = async (endpoint) => {
    // The query travels percent-encoded, so match on the decoded form.
    const url = decodeURIComponent(String(endpoint));
    calls.push(url);
    for (const [match, body] of routes) {
      if (url.includes(match)) {
        return new Response(typeof body === "string" ? body : JSON.stringify(body), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        });
      }
    }
    return new Response("{}", { status: 404 });
  };
  return calls;
}

const call = (path) => worker.fetch(new Request(`https://addons.example${path}`));

test("the root lists the two addons a person can paste", async () => {
  const response = await call("/");
  const body = await response.json();
  assert.equal(response.status, 200);
  assert.deepEqual(body.addons.map((a) => a.id), ["audius", "archive"]);
  assert.equal(body.addons[0].url, "https://addons.example/audius");
});

test("a manifest is what the app reads", async () => {
  const response = await call("/audius/manifest.json");
  const manifest = await response.json();
  assert.equal(manifest.id, "audius");
  assert.ok(manifest.resources.includes("search"));
  assert.equal(manifest.allowDownloads, false);
});

test("an unknown addon is a 404, and a blank search is an empty answer", async () => {
  assert.equal((await call("/nope/manifest.json")).status, 404);
  const blank = await call("/audius/search?q=");
  assert.equal(blank.status, 200);
  assert.deepEqual(await blank.json(), { tracks: [] });
});

test("audius rows carry what a list row draws", async () => {
  stubFetch([
    [
      "/v1/tracks/search",
      {
        data: [
          {
            id: "MzGQvQ",
            title: "Parayuvaan",
            duration: 252,
            genre: "Film",
            user: { name: "Jakes Bejoy", handle: "jakesbejoy" },
            artwork: { "150x150": "https://img/150.jpg", "480x480": "https://img/480.jpg", mirrors: ["x"] },
          },
          { id: "", title: "no id, dropped" },
          { id: "abc", title: "" },
        ],
      },
    ],
  ]);
  const body = await (await call("/audius/search?q=parayuvaan")).json();
  assert.equal(body.tracks.length, 1, "rows with no id or no title must not reach the app");
  const row = body.tracks[0];
  assert.equal(row.id, "MzGQvQ");
  assert.equal(row.artist, "Jakes Bejoy");
  assert.equal(row.duration, 252);
  assert.equal(row.artworkURL, "https://img/480.jpg");
});

test("an audius stream points at the catalogue, not at a signed CDN link", async () => {
  const body = await (await call("/audius/stream/MzGQvQ")).json();
  assert.match(body.url, /^https:\/\/api\.audius\.co\/v1\/tracks\/MzGQvQ\/stream\?app_name=Spool$/);
  assert.equal(body.mimeType, "audio/mpeg");
  assert.equal((await call("/audius/stream/")).status, 404);
});

test("an archive search opens items into their tracks, lossless first", async () => {
  stubFetch([
    [
      "/advancedsearch",
      { response: { numFound: 1, docs: [{ identifier: "am-live", title: "Arctic Monkeys Live", creator: "Arctic Monkeys" }] } },
    ],
    [
      "/metadata/am-live",
      {
        metadata: { title: "Arctic Monkeys Live", creator: "Arctic Monkeys" },
        files: [
          { name: "01 - Fake Tales.mp3", format: "VBR MP3", length: "178", size: "7623269", title: "Fake Tales" },
          { name: "02 - 505.flac", format: "Flac", length: "4:12", size: "31000000" },
          { name: "cover.jpg", format: "JPEG", size: "40000" },
        ],
      },
    ],
  ]);
  const body = await (await call("/archive/search?q=arctic%20monkeys")).json();
  assert.equal(body.tracks.length, 2, "the jpeg is not a track");
  assert.equal(body.tracks[0].format, "flac");
  assert.equal(body.tracks[0].audioQuality, "LOSSLESS");
  assert.equal(body.tracks[0].id, "am-live::02 - 505.flac");
  assert.equal(body.tracks[0].duration, 252);
  assert.equal(body.tracks[1].duration, 178);
  assert.equal(body.tracks[0].artist, "Arctic Monkeys");
  assert.equal(body.tracks[0].album, "Arctic Monkeys Live");
});

test("an artist and a title typed together still finds the record", async () => {
  const calls = [];
  globalThis.fetch = async (endpoint) => {
    // The query travels percent-encoded, so match on the decoded form.
    const url = decodeURIComponent(String(endpoint));
    calls.push(url);
    // Only the artist-and-title split has the record; every other shape the
    // worker tries answers empty, so only the split can win.
    if (url.includes("creator:(fleetwood mac) AND title:(dreams)")) {
      return new Response(
        JSON.stringify({ response: { numFound: 1, docs: [{ identifier: "rumours", title: "Dreams" }] } }),
        { status: 200 },
      );
    }
    if (url.includes("/metadata/")) {
      return new Response(
        JSON.stringify({
          metadata: { title: "Dreams" },
          files: [{ name: "01 Dreams.mp3", format: "VBR MP3", length: "254", size: "8000000" }],
        }),
        { status: 200 },
      );
    }
    return new Response(JSON.stringify({ response: { numFound: 0, docs: [] } }), { status: 200 });
  };

  const body = await (await call("/archive/search?q=fleetwood%20mac%20dreams")).json();
  assert.equal(body.tracks.length, 1);
  assert.equal(body.tracks[0].id, "rumours::01 Dreams.mp3");
  assert.ok(
    calls.some((url) => url.includes("title:(fleetwood mac dreams)")),
    "the precise shape is tried first",
  );
  assert.ok(
    calls.some((url) => url.includes("creator:(fleetwood mac) AND title:(dreams)")),
    "then the artist-and-title split",
  );
});

test("an archive stream resolves both kinds of row", async () => {
  stubFetch([
    [
      "/metadata/am-live",
      {
        metadata: { title: "Live" },
        files: [
          { name: "track one.mp3", format: "VBR MP3", size: "100" },
          { name: "disc1/track two.flac", format: "Flac", size: "900" },
        ],
      },
    ],
  ]);

  const direct = await (await call("/archive/stream/am-live::disc1/track%20two.flac")).json();
  assert.equal(direct.url, "https://archive.org/download/am-live/disc1/track%20two.flac");
  assert.equal(direct.codec, "flac");

  const item = await (await call("/archive/stream/am-live")).json();
  assert.match(item.url, /disc1\/track%20two\.flac$/, "an item id resolves to its best file");

  assert.equal((await call("/archive/stream/missing")).status, 404);
});

test("the query builder keeps a person's words and drops their syntax", () => {
  assert.equal(
    __test.filteredQuery(__test.archiveWords("arctic monkeys")),
    "mediatype:audio AND (title:(arctic monkeys) OR creator:(arctic monkeys))",
  );
  assert.deepEqual(__test.archiveWords("bad:query[with]syntax"), ["bad", "query", "with", "syntax"]);
  assert.deepEqual(__test.archiveWords("   "), []);
});

test("lengths and formats read the way the Archive writes them", () => {
  assert.equal(__test.parseLength("178"), 178);
  assert.equal(__test.parseLength("178.5"), 178.5);
  assert.equal(__test.parseLength("4:12"), 252);
  assert.equal(__test.parseLength("1:02:03"), 3723);
  assert.equal(__test.parseLength(""), 0);
  assert.equal(__test.qualityRank("Flac"), 40);
  assert.equal(__test.qualityRank("JPEG"), 0);
  assert.equal(__test.anyString(["A", "B"]), "A, B");
});
