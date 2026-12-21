# Promo card redesign — where it stands

His brief (Telegram 145437232, 145439906):

- Softer, coherent look: colours from the brand red and green, real typographic
  hierarchy, gentler shapes, no flat blocks.
- The attached logo PNG is a full lockup: cherries + FRTS + «Media Production».
  Use it as the single brand element. Where a text name is needed it reads
  «FRTS Media Production», never «Media Production Services».
- Every card is produced twice, Arabic and English, and he picks.
- Stores appear as their logos, not their names. Optically balanced sizes, right
  background per logo. If a store has no usable official logo, set its name in
  the same type as the rest.

## Assets

- Logo: `/downloads/FRTS png-b000ff2f.png`, 3000x3000 RGBA.
- Store logos: Wikimedia Commons thumbnails are refused (HTTP 400, "use
  thumbnail sizes listed"). The working route is the **original SVG file** plus
  local rasterising:

      curl -s -A "FRTSMPSBuild/1.0 (mozian29@gmail.com)" -o /tmp/logos/<name>.svg \
        "https://upload.wikimedia.org/wikipedia/commons/<a>/<ab>/<File_Name>.svg"
      /opt/instinct/media/bin/convert -background none -density 300 /tmp/logos/<name>.svg \
        -resize 640x /tmp/logos/<name>.png

  Proven on Spotify: `2/26/Spotify_logo_with_text.svg` → 640x192 RGBA.

## File names found on Commons

- Spotify: `Spotify logo with text.svg`
- Amazon Music: `Amazon Music logo.svg`
- Deezer: `Deezer logo, 2023.svg`
- SoundCloud: `Soundcloud logo.svg`
- Anghami: `Anghami logo.png` (PNG, not SVG) or `Anghami Icon.svg`
- Meta: `Meta Platforms Inc. logo.svg` (verify it exists; search for "Meta logo"
  returned nothing, so check the exact title)
- RX Music: no official logo found → name in type, per his rule.

## Still to do

1. Fetch and rasterise the rest, check each visually for background and balance.
2. Design the card in a Python replica first (fast iteration), then port the
   same geometry and colours to `client/src/main/java/com/frts/mps/client/PromoCard.kt`.
3. `PromoCard.render` becomes two renders per tap (ar + en); the order screen
   saves both files.
4. Bundle the store logos in `client/src/main/res/drawable-nodpi/`.
5. Rebuild, publish, and attach the four renders (before/after × ar/en).
