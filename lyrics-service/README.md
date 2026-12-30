# Shared lyrics

A small Cloudflare Pages site with a D1 database. Lyrics a listener adds to a song in Stream Goat are kept here, and
other listeners' apps ask for them when a song has none elsewhere. `Lyrics.kt` in both apps is its client.

- `GET /v1/songs/{video id}`: the lyrics shared for a song, best first
- `PUT` / `DELETE` on the same address: share, change or take back your own (`X-Lyrics-Key`, a random key the app makes
  for each song; only its hash is stored)
- `POST /v1/lyrics/{number}/report`: "these are wrong"; three reports from different people hide them

It takes only subtitles with times, without web links, and limits how often one address can use it. Addresses are
stored scrambled, for that limit only.

## Setting it up

1. Create a D1 database and run `schema.sql` in it.
2. Create a Pages project with the database bound as `DB` and a long random secret named `SALT`.
3. Deploy `_worker.js` to it, and put its address in `SERVICE` in both `Lyrics.kt` files.

## Removing something

In the database's console: `DELETE FROM lyrics WHERE song = 'the video id';`

## Test

With `miniflare@4` installed in this folder: `node test.mjs`
