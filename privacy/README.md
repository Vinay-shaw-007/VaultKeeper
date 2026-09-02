# Privacy policy

`index.html` is the page Google Play requires at a public URL. It is a single
self-contained file — no external CSS, fonts or scripts — so it can be dropped onto
any static host as-is.

## Contact address

The page lists `vinayshaw.personal@gmail.com`, in two places — the "Who this policy
covers" list and the closing "Contact" section. Both are `mailto:` links. If it ever
changes, change both, and check nothing was missed:

```
grep -rn @gmail.com privacy/
```

This address must stay reachable for as long as the app is listed. A policy page is
indexed by search engines and scraped harder than a store listing, so expect it to
attract spam; that is the cost of the contact obligation, not a reason to publish an
address you do not read.

It replaced `vinayshaw108@gmail.com` on 2 September 2026. That address had been
chosen to keep the published contact separate from the identity on the git commits
(`abhishaw5339@gmail.com`), and **that separation no longer exists** — the new
contact is the account identity. It is a reasonable trade for having one inbox
instead of two, but it is a trade: the address on this page is now the same one a
scraper can tie to the account that owns the Play listing. If the separation is ever
wanted back, it is this file that has to change, not the account.

## Where to host it

**This repository is private, and GitHub Pages does not serve private repositories
on the free plan** — it needs GitHub Pro or above. So the obvious route of enabling
Pages here does not work. Two options that do:

1. **A separate public repository** containing only this page. Create it, copy
   `index.html` in, enable Pages in Settings → Pages, and the policy is served from
   `https://<user>.github.io/<repo>/`. The app's source stays private.
2. **Any free static host** — Cloudflare Pages, Netlify, or similar.

Play requires the URL to be publicly reachable without a login, and reviewers do
check it. A link that 404s or asks for credentials fails review.

## Keeping it accurate

The claims in the page are deliberately checkable, and each is tied to something in
the code. If any of these change, the policy has to change with them:

| Claim | Where it comes from |
| --- | --- |
| No `INTERNET` permission | the merged release manifest |
| Exactly three permissions | the merged release manifest |
| Backup disabled | `allowBackup="false"` in `AndroidManifest.xml` |
| SQLCipher + per-field AES-256-GCM | `DatabaseModule`, `CredentialMappers` |
| Export KDF is 600,000 iterations | `AesGcmVaultExportCodec` |
| Clipboard cleared after ~30 seconds | `SecureClipboard` |
| No third-party SDKs | `gradle/libs.versions.toml` |
| Autofill reads only the form description, never stores it | `VaultAutofillService`, `AutofillStructureParser` |
| Autofill fills only on an explicit tap | `AutofillResponseBuilder` |

That last pair is here because it is exactly what went wrong once. The autofill
service shipped while this page still described an app that had none, and the page
is the document with legal weight — a privacy policy that omits the one feature
reading data from *other* apps is the kind of gap a reviewer is entitled to treat as
a misrepresentation. **A new feature that touches data outside this app is not
finished until it appears here.**

## Publishing an update

Editing `index.html` in this repository changes nothing that anyone can see. The
live page is served from the separate public repository described above, so a change
here has to be copied there and pushed before Play or a user sees it. Check the
published page, not the file, after any edit:

```
https://vinay-shaw-007.github.io/vaultkeeper-privacy/
```

Adding any analytics, crash reporting or network capability makes this policy false
and also changes the Play Data safety answers.
