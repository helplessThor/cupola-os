# Publishing Cupola OS on F-Droid

Cupola OS uses Gradle Product Flavors to cleanly separate the public open-source F-Droid release from the personal Hyundai Eon edition:

- **`public` flavor (`com.cupolaos.launcher`)**: Canonical F-Droid APK (`app/build/outputs/apk/public/release/app-public-release.apk`).
  - Zero proprietary SDKs, zero Google Play Services, zero trackers.
  - `dependenciesInfo { includeInApk = false; includeInBundle = false }` enabled for F-Droid reproducible-build scanner compliance.
  - `REQUEST_INSTALL_PACKAGES` stripped via `app/src/public/AndroidManifest.xml` (updates managed by F-Droid).
  - MIT licensed (`LICENSE`) with Fastlane metadata under `fastlane/metadata/android/en-US/`.
- **`personal` flavor (`com.cupolaos.launcher.eon`)**: Personal Hyundai Eon Magna+ (Red Passion) edition (`app/build/outputs/apk/personal/release/app-personal-release.apk`), installable side-by-side with `public`.

## Example `fdroiddata` Metadata (`metadata/com.cupolaos.launcher.yml`)

```yaml
Categories:
  - Navigation
  - System
License: MIT
AuthorName: Cupola OS Contributors
SourceCode: https://github.com/YOUR_USERNAME/cupola-os
IssueTracker: https://github.com/YOUR_USERNAME/cupola-os/issues
AutoName: Cupola OS

RepoType: git
Repo: https://github.com/YOUR_USERNAME/cupola-os.git

Builds:
  - versionName: 1.0.0
    versionCode: 1
    commit: v1.0.0
    subdir: app
    gradle:
      - public

AutoUpdateMode: Version
UpdateCheckMode: Tags
CurrentVersion: 1.0.0
CurrentVersionCode: 1
```

## Pre-Submission Checklist
1. Push repository to a public Git host (GitHub / Codeberg / GitLab) and tag `v1.0.0`.
2. Copy selected PNGs from `previews/` into `fastlane/metadata/android/en-US/images/phoneScreenshots/` (landscape & portrait).
3. Ensure `local.properties` and `app/cupola-release.jks` are **not** committed (already in `.gitignore`).
4. Verify local F-Droid-equivalent build from a clean tree:
   ```bash
   ./gradlew assemblePublicRelease
   ```
5. Open a merge request against `https://gitlab.com/fdroid/fdroiddata` adding `metadata/com.cupolaos.launcher.yml`.
