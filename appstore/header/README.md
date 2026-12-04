# App Store product page header

One image, `header.png`, for the Header and Search Results tab in App Store Connect (#228). Apple
added the product page header in October 2026 for iOS and iPadOS 27 and later. Without one the
page shows the screenshots as before, so this is an addition rather than a fix.

```
/usr/bin/python3 scripts/appstore_header.py
/usr/bin/python3 scripts/appstore_header.py --guides
```

The first writes `header.png`. The second writes `header-guides.png` with the safe area drawn on
top, for review only; it never goes to App Store Connect. Pillow is the only dependency, as for
`appstore/social/make_card.py`. The render is the same every time.

## The idea

A walked path. One magenta line winds up a lit hill and goes over the top beside two trees, with
quieter hills behind. A header is the brand rather than a feature tour, and this is the site's
visual language: paths and trees, with the walked path as the one magenta line, in the magenta of
the app's icon.

It is drawn rather than screenshotted, so it stays sharp at full size, and it has no text, so one
image serves both store languages. If a line is ever added, it has to be localized for en-US and
da, and the voice rules for the screenshots apply to it.

## The rules it has to meet

| | |
|---|---|
| Size | 3840 x 1646 pixels, PNG, no alpha channel |
| Safe area | 1646 x 661 at x 1097, y 493, from Apple's creative assets specifications |
| Colours | Read from `website/assets/iamjarl-design@*/dist/identity/walkful.css`: sand `#F5EFE6`, cards `#FFFCF7`, charcoal `#2B2825` (mixed into the sand for the hills and trees), magenta `#F140FE` for the path |
| Content | No price, no URL, no copyright symbol, no other platform, no Apple recognition, fit for a 4+ rating |

**The header and the posters differ for now.** The posters in `appstore/` still use `#A435D2`,
from before Walkful had its own identity. The header follows the identity, and the next poster set
can catch up.

**Everything that has to be seen sits inside the safe area, and the script checks it.** That is
the path from where it enters the safe area to where it goes over the hill, and the two trees at
the top. The render stops with an error if a change pushes one of them out. Devices crop the full
width differently, so the hills, the far trees and the near end of the path may go. Check it by eye
in the guides render as well.

**The alpha channel is the one that gets a header rejected.** `sips -g pixelWidth -g pixelHeight
-g hasAlpha appstore/header/header.png` has to report 3840, 1646 and no alpha before the upload.

## Where it goes

App Store Connect, Asset Library, Header and Search Results. The header is reviewed on its own,
and an approved one can be published on the version that is already live, so it does not wait for
a release. The Search Results asset is left out on purpose: it takes the place of the screenshots
in search results, which is a separate decision.
