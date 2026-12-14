# CellGuard release guide

## One-time signing setup

Generate one upload/release keystore and keep at least two encrypted backups outside the repository:

```bash
keytool -genkeypair -v \
  -keystore cellguard-upload.jks \
  -alias upload \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -dname "CN=CellGuard, O=CellGuard"
```

In **GitHub → Repository settings → Secrets and variables → Actions**, configure:

| Secret | Value |
|---|---|
| `KEYSTORE_BASE64` | Base64 of the complete `.jks` file, with no line breaks |
| `STORE_PASSWORD` | Keystore password |
| `KEY_PASSWORD` | Password for the signing key |
| `KEY_ALIAS` | Optional; defaults to `upload` |

Create the Base64 value without printing it into the repository:

```bash
base64 < cellguard-upload.jks | tr -d '\n' > cellguard-upload.jks.base64
```

Copy that file's content into the GitHub secret, then securely delete the temporary Base64 file. Do not delete the original keystore or its encrypted backups.

## Version checklist

1. Update `VERSION_NAME` and increment `VERSION_CODE` in `version.properties`.
2. Move the matching section in `CHANGELOG.md` from **Unreleased** to the release date.
3. Open a pull request and require the **Android CI & Release** workflow to pass. When production secrets are unavailable to pull requests, CI signs the release build with a disposable CI-only key so R8 behavior can still be installed and tested. That artifact must never be published and cannot update a production-signed installation.
4. Merge the verified commit into `main`.
5. Optionally run **Actions → Android CI & Release → Run workflow → auto** on `main` once more.
6. Create and push a signed or annotated version tag that exactly matches `VERSION_NAME`:

   ```bash
   git switch main
   git pull --ff-only
   git tag -s v1.0.0 -m "CellGuard 1.0.0"
   git push origin v1.0.0
   ```

   If signed Git tags are not configured, use an annotated tag (`git tag -a`) instead.

## Automated publication gates

A tag build stops before publication unless all of these are true:

- the tag is exactly `v${VERSION_NAME}`;
- the tagged commit is reachable from `origin/main`;
- all required signing secrets are present;
- tests and release lint pass;
- R8 emits mapping/configuration/usage outputs;
- the release APK and AAB are signed and verify successfully.

The resulting GitHub Release contains the installable release APK, the Play-ready AAB, and `SHA256SUMS.txt`. The R8 mapping archive stays in the workflow artifact; retain it for deobfuscating crash reports from that exact version.

## Key-loss warning

Never regenerate the key for a later version. Android treats builds signed by a different key as a different trust lineage, so existing users cannot update normally. If Play App Signing is adopted later, follow Google Play's upload-key migration process rather than replacing keys ad hoc.
