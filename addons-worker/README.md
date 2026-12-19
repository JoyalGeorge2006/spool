# Spool addons

The BitChord addon protocol in front of two catalogues that are not ours:
Audius and the Internet Archive. It runs as a Cloudflare Worker on Joyal's own
account, free plan, as a project of its own — it shares nothing with Discovery
Loop and nothing with the app's build or release pipelines.

## What it answers

One prefix per catalogue:

| Addon | Paste this into Add an addon |
| --- | --- |
| Audius | `https://spool-addons.<account>.workers.dev/audius` |
| Internet Archive | `https://spool-addons.<account>.workers.dev/archive` |

Under each prefix: `GET /manifest.json`, `GET /search?q=`, `GET /stream/{id}`.
The app tries the pasted URL and then the same URL plus `/manifest.json`, so
either form works.

Audio never passes through the worker. A `/stream` answer is a direct URL to the
catalogue's own storage, so the phone fetches the bytes and this only ever
answers small JSON. That keeps it inside the free plan's CPU budget and keeps
bandwidth flat however many people are listening.

## Running the tests

```sh
node --test test/*.test.js
```

They answer from stubs, not from the network, so they test what the worker says
rather than what a catalogue happens to return this morning. The live check is
separate: after deploying, call the deployed URL (see "Verifying a deploy").

## Deploying

```sh
npx wrangler deploy
```

or paste `src/index.js` into a Worker in the Cloudflare dashboard. No bindings,
no KV, no D1, no secrets: the worker is stateless.

## Verifying a deploy

```sh
BASE=https://spool-addons.<account>.workers.dev
curl -s $BASE/audius/manifest.json
curl -s "$BASE/audius/search?q=arctic%20monkeys&limit=3"
curl -s $BASE/audius/stream/<id from the search>
curl -s $BASE/archive/manifest.json
curl -s "$BASE/archive/search?q=fleetwood%20mac%20dreams&limit=3"
curl -s $BASE/archive/stream/<id from the search>
```

A stream answer is a URL; fetching it should answer 200 or 302 with audio.

## Limits a listener will hit

- **Audius** is remixes, covers and independent uploads — not official studio
  albums — in MP3, not lossless. Downloads are off: saving a copy is each
  artist's decision.
- **Internet Archive** is live recordings, radio and public-domain material.
  No official catalogue either; metadata is uneven, some items are hour-long
  shows, and quality runs from a soundboard to a phone recording.

Both are more music that is legally free, not a replacement for a real
catalogue.
