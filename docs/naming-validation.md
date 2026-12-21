# Naming validation for the title and artist fields

Everything here comes from the distribution site itself, not from guessing. The
app must show a red line under the field that names the problem, and must block
submit while any of it fails. The line disappears as soon as the value is valid.

## Title: rejected words

Observed on a real submission. The site refused the release with this wording,
shown to the user on the site:

> Title verification - The title contains a version tag ('DRAFT') and
> administrative instructions ('DO NOT RELEASE') which are not permitted.

So a title is rejected when it carries:

- a version tag: `DRAFT`, `v2`, `v3`, `final`, `(final)`, `mix2`, `master v2`
- an administrative instruction: `DO NOT RELEASE`, `do not publish`,
  `hold`, `TBD`, `TODO`, `temp`
- a placeholder word: `test`, `sample`, `promo`, `demo`, `untitled`, `new track`

Version information belongs in the version field, never in the title.

## Title: the site's own notes under the field

- "Include only the album title, without featuring artists or additional information."
- "Don't add featured artists here. Add them below instead."
- "Skip the original artist's name if it's a cover song."
- Brackets become square brackets on streaming services.

So: no featuring artists in the title (they go in the featured artist field),
no extra information, and no artist name repeated when the track is a cover.

## Artist name

The site's add-artist step enforces its own character and length rules; those
are read from the site when the field is built, not assumed. The mandatory
checkbox that covers names reads:

> I'm not using any other artist's name without their approval in my name,
> song titles, or album title.

## Where this applies

- Client app, upload form: title and artist fields, per track.
- Admin app, order detail: the same validation on the admin's edited values,
  because the admin's version is what gets uploaded.
- Both apps must block the save/submit while a value is invalid.
