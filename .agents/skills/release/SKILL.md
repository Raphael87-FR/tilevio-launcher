---
name: release
description: Prepare a Tilevio Launcher version, verify its signed APK, and publish its GitHub release end to end. Use for /release, version changes, or a missing release for an existing tag.
---

# Release Tilevio

Read `docs/release.md`. Work in `Raphael87-FR/tilevio-launcher`. Track the Android version, commit, remote tag, and GitHub release with its APK separately. A merged PR is closed even if its description still mentions pending tests.

## Identify remaining work

- Check `git status -sb`, `app/build.gradle.kts`, local and remote tags, `gh release list`, and `gh release view vX.Y.Z`. Distinguish a confirmed absence from network or permission errors. Check the associated PR with `gh pr view` if needed.
- For a new version, ask for X.Y.Z if missing. Update `versionName` and increment `versionCode` exactly once. Run the tests and builds in the guide, verify the signatures, and keep the signed APK with its SHA-256 digest and source revision.
- For an existing build, reuse the verified APK without changing the version or rebuilding. Verify its origin and compare Git trees if a merge commit is involved. Report any missing or mismatched binary before substituting another one.
- A release request covers the whole chain: version bump, build, verification, branch, commit, push, PR with auto-merge, and the published GitHub release. Do not ask for a go-ahead between steps. Stop only on a failure, a mismatch, or a missing version number, or where the user asked only to prepare.
- Follow the repository's other Git instructions, including commit times. Never move a tag. If the remote tag is missing, target the full verified commit SHA already on GitHub.

## Verify and publish

1. Check the APK manifest with `aapt dump badging` for `dev.tilevio.launcher` and the expected version name and code. Verify the signature with `apksigner` and compare the certificate's SHA-256 fingerprint with that of the previous GitHub APK. Stop on any mismatch. Copy the file to a temporary directory as `tilevio-X.Y.Z.apk`.
2. Write release notes in English covering user-visible changes since the previous version. Include the installation instructions from the guide.
3. Raphaël handles TV testing, possibly after publication: do not wait for it or ask for results. Respect any known unresolved failures. If asked only to prepare the release, provide the APK path and state that publication is still pending.
4. Once the version PR has passed CI and merged, publish by following the guide, targeting the merge commit after comparing its Git tree with the built source. Reuse an existing draft or add a missing APK with `gh release upload`. If the file already exists, compare its contents. Never overwrite a different file. After an error, check the remote state before retrying. Never upload to Google Play.
5. Verify the remote tag, publication status, release notes, and attached APK. Download the APK to a separate directory and compare it with the original using `cmp`. Report the GitHub link and comparison result. A tag alone does not complete publication.
