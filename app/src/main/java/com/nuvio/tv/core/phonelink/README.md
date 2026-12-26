# Phone link

One encrypted connection between the app on a phone and the app on a TV, shared by everything that needs one.

- The TV (`PhoneLinkHost`) announces itself on the network (`_nuviolauncher._tcp`) and listens on port 47820, or any free
  port when that one is taken. The phone (`TvLink`) finds it, or takes an address typed by hand.
- Both ends have a certificate of their own (`PhoneLinkIdentity`). Pairing shows six digits on the TV; both ends prove
  they know them with J-PAKE, tied to the two certificates (`PhoneLinkPairing`). After that each accepts only the
  certificate it paired with. A code takes one guess, and there are 12 tries in 5 minutes.
- A message is its length in 4 bytes and then JSON, up to 512 KB (`PhoneLinkConnection`).

## Adding messages of your own

1. TV: write a `PhoneLinkFeature` with a `prefix` ("play") and bind it `@Binds @IntoSet` (see `TvRemoteModule`). It gets
   every `play.*` message, in order and on a background thread; no page has to be open. Return the answer or null, throw
   `PhoneLinkException(code)` for an error. `PhoneLinkHost.send` tells every connected phone something, or only the one named in `to`.
2. Phone: `TvLink.request("play.start", body)` connects to the last TV by itself and fails within about 7 seconds.
   `hold` keeps the connection open, `messages("play")` is what the TV sends unasked, and `TvLinkState.Connected.features`
   says whether that TV's version knows the prefix.

Only paired phones get here. A guest's link (Music's party page) is not a pairing and must never become one.
