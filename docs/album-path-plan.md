# Album path: what the client app must collect

Source: `/downloads/inventory-38010100.md` (site inventory, read-only, 16 Dec 2026)
plus his two messages of 5:24 and 5:30.

## Hard facts from the site

- A single carries exactly one track. An album carries 2 to 20 tracks, never one.
  There is no path that puts one track into an album.
- The album form is one page, not a wizard: pressing Done creates the release.
- Earliest acceptable specified date is today + 3 days, enforced by disabling
  earlier days with no message. So the «2 days / 150» tier cannot exist as a
  date. **Do not finalise the ladder until he answers** (his instruction).
  ASAP is a separate working choice.
- Artwork: square 1:1, at least 1000x1000, PNG safest, 5 MB cap on the edit
  panel; accepted .jpeg .jpg .png .gif .bmp .tiff.
- Artwork content rules stated by the site: no URLs, no TikTok names, no
  pixelation, no rotation, no poor quality, no prices, no store logos, avoid
  reusing the same artwork, explicit rights.
- Audio: WAV, MP3, M4A, FLAC, AIFF, WMA; 30 seconds to 15 minutes.
- The main artist never gets a Spotify or Apple field on either form. Profile
  linking exists only inside a track's featured-artist block.
- Three mandatory attestations, all required before Done:
  1. worldwide authorisation to sell and collect royalties;
  2. not using another artist's name without approval;
  3. the distribution agreement has been read and agreed.

## Album-level fields, in the site's order

date choice -> album artwork -> number of songs (2-20) -> artist or band ->
album title -> album version (standard / Radio Edit / other) -> label ->
copyright year -> genre (the site's list) -> optional secondary genre ->
language of lyrics -> one block per track -> the three attestations.

## Per-track fields

song title; version; featured artist (repeatable, each with type
main/feature/remixer) with its linking block (yes: Spotify Artist URI/URL and
optional Apple artist URL; no: "hasn't set up profiles"); instrumental or
lyrics; songwriter credits (Original Composition reveals a repeatable sub-form:
role from Composer / Lyricist / Composer + Lyricist / Producer / Engineer /
Mixer Engineer / Mastering Engineer / Vocalist / Instrumentalist / Actor /
Publisher, plus first, middle and last name); audio file; explicit.

## Storage plan

- `frts_orders`: add `album_name text`, `album_version text`,
  `album_version_note text`, `album_cover_path text`,
  `attested_rights boolean`, `attested_names boolean`, `attested_terms boolean`,
  `album_date date` (already added in 0016).
- `frts_track_items`: add `songwriters jsonb` (array of
  {role, first, middle, last}), `featured jsonb` (array of
  {name, role, link_kind, spotify, apple}), keeping the existing
  `featured_artist` text for compatibility.
- Server validation at order create: album needs 2-20 tracks, an album name and
  an album cover, one date, all three attestations; artwork rules checked on the
  client and re-checked on the server where they are checkable from text
  (URL, @handle, store names, price patterns).
- Admin order screen shows the album block and the per-track credits; the
  uploader reads only the admin's version, as with everything else.

## Order of work

1. Schema (0017) + server validation + admin read paths.
2. Client album form: album card (name, cover, version, date, count) and the
   per-track credits/featured blocks; attestations before submit.
3. Artwork validation shared in `core` so both apps apply it.
4. Admin screen shows it.
5. Rebuild and publish; tell him exactly what was added.

## Still open

- The ladder: 2-day tier cannot be a date. Waiting on his answer.
- Genre list: the single form shows 41 options, Edit Album shows 62. The album
  upload page's own list was not observed. Keep the 41 list until seen.
- Whether the album upload page asks for the p-line or phonographic year: not
  seen on the upload form, only in Edit Album.

## Organisation and role rules (his message of 5:34)

1. ASAP is the first option in the speed list.
2. Every track block collapses: a minus toggle shrinks it to the track number
   and its name, hiding every field. Same for albums and separate tracks.
3. Every client picker is a dropdown that opens, except platforms, which stay as
   rows with checkmarks.
4. Songwriter roles: the site's eleven are the ceiling, nothing invented --
   Composer, Lyricist, Composer + Lyricist, Producer, Engineer, Mixer Engineer,
   Mastering Engineer, Vocalist, Instrumentalist, Actor, Publisher.
   **The client sees only four: Composer, Lyricist, Composer + Lyricist,
   Mastering Engineer** (his message of 5:38). The admin keeps the eleven.
5. «نفس أدوار التراك الأول» on any later track copies the first track's roles
   into it. Works for albums and for separate-track orders.
6. Price tiers are not final until he answers the 2-day / 150 question.

Implementation notes:
- `PickerDialog` in `core/ui/Picker.kt` is already the searchable list dialog;
  every `SecondaryButton(...) { picker = "x" }` site becomes a dropdown-style
  button that opens it. Platforms keep `Chip` rows.
- Track collapse state lives in `TrackDraft` (`var open by mutableStateOf(true)`);
  the header row shows «تراك N» plus the name once typed, and a minus/plus icon.
- Roles: one shared constant in `core` so client and admin cannot drift.
- The copy-first-roles action copies the role/name list only, never the audio,
  the cover or the titles.

## The site's real required set (probe, 5:41)

Everything filled and only the artwork left empty: the site returned exactly one
message, «The album cover field is required», pointing at the artwork block. It
did not advance and nothing was created. So:

- The only hard block beyond what the app already collects is the artwork.
- Do not invent extra required fields.
- The four client songwriter roles are accepted there, and Mastering Engineer is
  genuinely available as a songwriter role on the site.

App rule: artwork is required and blocks submit; everything else blocks only
where the app genuinely cannot proceed without it (audio, title, artist,
platforms, the transfer screenshot, the three attestations).

## Acceptance test before the Windows handoff (not a feature)

Run on isolated fixtures, report each as passed or failed with what was observed.

1. Pair one client's phone and desktop with the six-digit code; both see the
   same purchase and the same thread.
2. A second client cannot read those rows or their files, even when asking by
   record id.
3. A used or expired pairing code cannot link a third device.
4. Both admin sessions act on the same order at the same moment: one grant, one
   final state, no duplicate notification.

The shared version number is release coordination only, never proof that all
four artifacts passed.

## Queued from 7:36 to 7:42 (his messages 146002886 - 146035700)

1. Messages as a list of conversations, each opening on its own; deleting one
   conversation reaches the server, which keeps the content and purges it within
   a week rather than deleting it instantly.
2. One brand element per screen. Done in 1.0.16: the small mark left every top
   bar, the large lockup stays where the brand is introduced.
3. After a featured artist's name is typed, ask whether that artist has profiles
   already or a new one is created, mirroring the site's own choice. Part of the
   featured-artist block, still to build.
4. Mix and master request: same flow and detail as a beat purchase, reaches the
   admin like a beat order, no payment taken.
5. Green field borders, rounded, visible in both themes. Done in 1.0.16.
6. Playback: verify files play after upload, add upload validation, and give the
   voice recorder a WhatsApp-style bar (elapsed, cancel, send).
7. Every notice shows the company name and logo first, then the notice. Done in
   1.0.16 for messages, orders and updates.
8. One version number across all four builds. Done structurally: the workflow
   now reads a single VERSION_CODE / VERSION_NAME for both apps, the old
   per-app variables are deleted, and both apps publish at 1.0.16 / code 17.
9. A professional visual pass over every screen in both apps: spacing and
   rhythm, type scale, radii, button states, list rows, transitions, loading and
   empty states, and a dark theme as considered as the light one.
10. Real-time sync with Supabase Realtime on the relevant tables instead of
    polling, keeping the periodic checks as a safety net, with reconnect and
    resync that neither loses nor duplicates.
11. Playback fallback: the player downloads the file first and plays it locally,
    and every track and beat carries «افتح بأي برنامج» through a content URI from
    the app's provider with the right audio mime type. Built, compiling.

## Featured artist parity and album auto-fill (8:22)

1. A featured artist gets exactly the same choices as the main artist: whether
   they already have a profile or one must be created, and if they have one, a
   Spotify link and an Apple Music link, collected the same way. No reduced
   version for featured artists.
2. In an album (several tracks, album chosen), typing an artist name in one
   track fills it into every other track of the album, and any track's value can
   still be edited on its own afterwards. The auto-fill never locks a field.
