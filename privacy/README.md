# Privacy policy

`index.html` is the page Google Play requires at a public URL. It is a single
self-contained file — no external CSS, fonts or scripts — so it can be dropped onto
any static host as-is.

## Contact address

The page lists `vinayshaw108@gmail.com`, in two places — the "Who this policy
covers" list and the closing "Contact" section. Both are `mailto:` links. If it ever
changes, change both:

```
grep -n vinayshaw108@gmail.com privacy/index.html
```

Note this is deliberately not the address on the git commits in this repository. A
policy page is indexed by search engines and scraped harder than a store listing, so
keeping the published contact separate from the development identity is worth
maintaining.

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

Adding any analytics, crash reporting or network capability makes this policy false
and also changes the Play Data safety answers.
