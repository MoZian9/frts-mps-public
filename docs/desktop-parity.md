# What the desktop apps must match

The rule from the owner: the desktop builds carry **everything** the phones have, and
everything we add from now on. Nothing is dropped quietly. Parity is a checklist, not a
feeling, so this file is the checklist. It is updated in the same change that ships a
phone feature, not afterwards.

Two rules that are not negotiable, straight from him:

- **Same behaviour, not the same pixels.** The desktop screens are designed for a computer
  window: real columns where the phone stacks, a density that suits a monitor, keyboard and
  mouse affordances, and every screen handled at any window size. The visual language stays
  the same (colours, the mark, the header wording); the measurements do not get copied from
  a 360 dp phone.
- **One number for all four builds.** Client and admin, phone and desktop, share the
  version name and code. `frts_releases.platform` keeps a Windows build and an Android build
  from ever being offered to each other.

State key: `phone` = shipped on Android, `desk` = done on desktop, `todo` = still to build.

## Services and orders

| Item | Rule on the phone | State |
| --- | --- | --- |
| Distribute a track | One track per order: name, artist, explicit, genre, platforms, artwork, audio, language, version type, featured artist, songwriter role and name, declarations | phone |
| Album release | 2–20 tracks, one date and one speed for the whole album, album name, album artwork, album version and note | phone |
| Speed and dates | «خلال يومين» 200, 3 days 150, 4 days 100, 5+ days 50, or a date picked by the client priced by distance from approval; earliest date is today + 3 | phone |
| Multi-track discount | 2+ tracks: 35% off the cheapest when every track is on the 24–48h option, otherwise 25% off the cheapest. One track alone never gets it | phone |
| Buy a ready beat | Gallery with samples; buying one records the purchase and the beat is marked sold | phone |
| Custom beat request | Service request: name, WhatsApp, then send. Price 700 | phone |
| Mix and master request | Service request, exactly like the custom beat: name, WhatsApp, how many songs, notes. No upload | phone |
| Order list and status | Pending review, approved with a date, rejected with a reason, timing change; each decision reaches the client live | phone |
| Order acknowledgement | A system message in the thread the moment any order lands, in the client's language | phone |
| Purchases | Downloads of the bought WAV and, when the studio attached them, the stems | phone |

## Chat

| Item | Rule on the phone | State |
| --- | --- | --- |
| Bubbles | Own messages on the right, the studio's on the left, the corner nearest the speaker clipped on the last of a group | phone |
| Clock and ticks | Time inside the bubble at the bottom corner, ticks on own messages | phone |
| Grouping and days | Consecutive messages from one side group; a day pill says «اليوم» / «أمس» / the date | phone |
| Input bar | Grows with the text up to six lines; mic and send swap | phone |
| Recorder | Inside the bar: red dot, running clock, cancel, and send that stops and sends | phone |
| Voice notes | Play inside the bubble with the bars and the length | phone |
| Delete a message | Long-press own message, confirm, the row is deleted for both sides | phone |
| Files in chat | Any file that arrived can be played and downloaded, including a beat the studio sent | phone |
| Retention | Messages older than 7 days are purged from the server; orders and their files stay | phone |
| Live delivery | A private channel per device and per studio; the event is a content-free refresh hint, the content comes from the authenticated read | phone |

## Rules that are about the product, not a screen

| Item | Rule | State |
| --- | --- | --- |
| Beat protection | Gallery beats: no download, no save, no share. Screen capture black and silent. A beat sent in a message is a normal file | phone |
| Capture block | Screen recording and screenshots blocked across both apps | phone |
| Language | Full Arabic and English, RTL handled, header always English: «FRTS Media Production» + «Services» / «Admin Panel» + ADMIN badge | phone |
| Theme | Light and dark, remembered per device | phone |
| Artist profiles | Saved per client, reused on later orders, with Spotify and Apple links | phone |
| Promo card | The artwork card with the store logos, shown before sending | phone |
| Updates | In-app download and install, checked per platform, with an update box | phone |
| Pairing | Studio issues a six-digit code, the client redeems it; one direction only for now | phone |
| Notifications | New message, new order, decision | phone |

## Desktop-only work that has no phone equivalent

| Item | Rule | State |
| --- | --- | --- |
| Permissions manifest | The desktop apps declare what they need themselves, in one clean flow, nothing failing later on a missing permission | todo |
| No beat files on disk | A gallery beat is never written to the disk on desktop, not even a temporary copy | todo |
| Capture block | Blocked where Windows allows it; where the platform cannot, say so instead of pretending | todo |
| Phone ↔ PC pairing | Linking a phone and a PC as the same client is its own item. The six-digit studio-to-client code does not cover it | todo |
| Update channel | A desktop build is only ever offered a desktop build, and the other way round | desk (check) |
| Window behaviour | Every screen at any window size, columns where the phone stacks, keyboard and mouse affordances, readable density | todo |
| Signing | The installer is signed with the certificate the owner has to provide; until then the build is unsigned and that is said out loud | todo |

## How this list is kept honest

- A phone feature is added to this file in the same push that ships it. If it is not here,
  it is not part of the desktop contract and it will be missed.
- The first desktop build is not reported as "packaging": it is reported as the first real
  desktop build, with what is missing against this list.
- The four-way acceptance test runs on all four builds with the same version number.
