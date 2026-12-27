# Play Store listing copy

Paste-ready. Play's limits are 30 characters for the title, 80 for the short
description and 4000 for the full description; each block below is within them and
the counts are noted so an edit can be checked.

Nothing here is a claim the app cannot back up. Every security statement maps to
something a reader could verify from the APK, which is the point — the whole
positioning rests on being checkable rather than trusted.

---

## App name — 30 characters

```
VaultKeeper: Offline Passwords
```

Exactly 30, the maximum. `VaultKeeper: Password Manager` (29) is the obvious
alternative and matches the higher-volume search term, but "password manager" is
one of the most contested queries on the store and a new app with no install base
will not rank for it. "Offline" is what the people who would actually choose this
app are searching for, and there is far less competing for it.

## Short description — 78 characters

```
No account, no sync, no internet permission. Passwords never leave your phone.
```

This is the line that appears under the icon in search results and it is doing the
heaviest lifting in the listing. It leads with the permission claim because that is
the one thing here no cloud competitor can copy.

## Full description — 3,988 characters

```
VaultKeeper keeps your passwords on your phone and nowhere else.

Most password managers ask you to trust a company with every credential you own. VaultKeeper asks you to trust very little, because it cannot send your data anywhere: the app does not request Android's INTERNET permission. You can check that yourself before installing — the permission list is three entries long, and none of them can reach a network.

No account. No sign-up. No sync server. No subscription.


HOW YOUR VAULT IS PROTECTED

• The database is encrypted on disk with SQLCipher (AES-256)
• Every password, note and one-time code key is encrypted a second time with AES-256-GCM, so it stays sealed even while the vault is open
• The key lives in the Android Keystore and cannot be copied off your device
• Unlocking is real decryption, not a screen that could be bypassed — a wrong PIN produces nothing at all
• Five wrong attempts start a wait that survives force-quitting the app, and it gets longer each time
• The vault locks itself when you leave: at once, or after 1, 5 or 15 minutes
• Fingerprint unlock uses Class 3 biometrics only, the strongest tier Android offers
• Screenshots and the recent-apps preview are blocked, so your vault never appears in a thumbnail
• Android's cloud backup is switched off, so your vault is never uploaded to Drive


WHAT YOU CAN DO

• Save site names, addresses, usernames, passwords and notes
• Get one-time codes for two-step sign-in, made on your phone
• Generate strong passwords, with the length and characters a site asks for
• Find passwords you use twice, and ones that are easy to guess
• Organise entries into groups you create, with filter chips and collapsible sections
• Search as you type
• Sort by name, or by when entries were last changed
• Get warned before saving a duplicate, with an explanation of why it matched
• Copy a password to the clipboard — it is cleared after about 30 seconds
• Undo a deletion within four seconds
• Fill logins in other apps with the built-in autofill service, behind the same lock
• Save a new login when you sign in somewhere, after checking it yourself
• Bring in your passwords from Chrome, Firefox, Bitwarden, 1Password and others with a CSV file
• Get a reminder when logins are not in a backup yet


ABOUT AUTOFILL

Once you switch VaultKeeper on in Android's settings, tapping a login field in another app shows a VaultKeeper row. Tap it, unlock the vault, and choose the login inside VaultKeeper, which tells you which app or website is asking. The other app only ever receives the login you pick. VaultKeeper can remember that choice, and suggest the same login there next time.

One honest limit. Chrome uses Google's own password manager on web pages until you choose "Autofill using another service" in Chrome's settings. VaultKeeper tells you when that is needed and opens the right screen.


MOVING TO A NEW PHONE

Because nothing syncs, you move the vault yourself with an encrypted export file, protected by a passphrase you choose. It uses PBKDF2-HMAC-SHA256 at 600,000 iterations, the figure OWASP recommends. Importing merges rather than replaces, so nothing already saved is overwritten.

Keep that file safe. If you lose its passphrase, nobody can recover it — including the developer.


WHAT IT DOES NOT DO

Worth knowing before you install:

• Autofill on web pages in Chrome needs one Chrome setting changed first — see above
• No sync between devices, by design
• One-time code keys are typed or pasted. There is no QR scanner, because the app does not ask for the camera
• It cannot tell you whether a password has been leaked. That would need the internet
• No web or desktop version
• No password recovery. If you forget your PIN, your fingerprint can set a new one. With neither, the vault cannot be opened. That is what makes it secure.


No ads. No analytics. No trackers. The app asks the Play Store on your phone whether there is an update, and nothing from your vault goes with that.
```

---

## Notes on the choices

**The "what it does not do" section is deliberate.** The instinct is to cut it, and
it is the section most likely to be cut by someone editing this later. Leave it in.
Autofill fills and saves now, so the lines that said it did not have gone. The limit
that is left matters more, not less. Someone who installs a password
manager, enables autofill and then finds nothing appears on github.com in Chrome
will conclude the app is broken, when it is one setting inside Chrome that is off by
default. Saying so in the listing costs a few installs and prevents the one-star
review that says "autofill doesn't work". It also sets the expectation that no-sync
is a design choice rather than an unfinished feature.

**The last line used to say "No data collection of any kind".** Since 1.1 the app contains Google's
in-app updates library, and Google says it collects device details and the app's version when that is
used. The Data safety form has to be answered with that in mind, and this line must not claim more than
the form does.

**This copy describes the next release, not the one that is live.** Release `1 (1.0)`
has no Settings screen, does not lock itself, cannot save a login from another app or
import a CSV file, and offers logins in the autofill dropdown instead of inside
VaultKeeper. It has no notes, one-time codes, password check or backup reminder either.
Paste this when `versionCode 2` goes out. One
line should not wait: the live listing says entries can be sorted by when they were
created, and no version of the app has done that.

**The long lines in the full description are deliberate — do not re-wrap them.** Play
preserves newlines in the description exactly as entered and reflows nothing, so every
line break in that block becomes a line break on the store page. Hard-wrapping the
prose at 80 columns for editor comfort, which is how this file used to read, produced
paragraphs that broke mid-sentence at whatever width the source happened to use rather
than at the width of the reader's phone. Only the breaks that carry meaning are real
newlines now: between paragraphs, around the section headings, and one per bullet. The
prose paragraphs are single lines however long they look here, and your editor's soft
wrap is what makes them readable, not the file. This was caught in the Console's own
listing preview, which is worth looking at before saving for exactly this reason.

**No superlatives.** No "most secure", no "military-grade", no "unbreakable". Play's
metadata policy discourages unverifiable claims, and in this category they read as a
warning sign to exactly the audience most likely to install. Specific numbers do the
work instead.

**Formatting is plain.** Bullets and blank lines only, no emoji or box-drawing
characters. Play's policy discourages decorative characters in the title and short
description in particular.

## Other listing fields

- **Category:** Tools. Not Finance — a password manager is not a financial product,
  and Finance pulls in review scrutiny that gains nothing here.
- **Tags:** password manager, security, privacy, offline
- **Privacy policy URL:** https://vinay-shaw-007.github.io/vaultkeeper-privacy/
- **Screenshots:** `playstore/screenshots/`, eight of them, already Play-compliant
- **Feature graphic:** `playstore/feature-graphic.png`, 1024×500, 24-bit PNG. Rendered by `playstore/render-feature-graphic.ps1` from the same shield geometry and gradient stops as the launcher icon, so the store art cannot drift from the installed icon.
- **App icon:** `playstore/icon-512.png`
