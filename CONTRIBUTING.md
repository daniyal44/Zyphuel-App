# 🤝 Contributing to Zyphuel

We love! contributions. Please read this guide before opening a pull request.

## Development Process

1. **Fork the repository** and create a branch from `main`:
   ```bash
   git checkout -b feature/amazing-feature
   ```

2. **Create a feature branch** from the latest `main`:
   ```bash
   git checkout main
   git pull origin main
   git checkout -b feature/amazing-feature
   ```

3. **Make your changes** following the project's conventions:
   - Kotlin with Jetpack Compose (Material 3) for Android
   - SwiftUI for iOS
   - State Management: `MainViewModel` with `StateFlow`
   - Room DB: Retain `UserEntity`, `OrderEntity`, `AuditLogEntity`, and `NotificationEntity`

4. **Add/verify tests** - Run `./gradlew :app:testDebugUnitTest` to ensure all 54 tests pass

5. **Update documentation** - Keep `.md` files in sync with code changes:
   - `FEATURES_DOCUMENTATION.md`
   - `README.md`
   - `changes.md`
   - `TESTING.md`

6. **Version bump** - Run `python scripts/sync_versions.py --bump` to increment the version:
   - Android: `versionCode` increments by 1
   - iOS and docs are synchronized automatically

7. **Test on both platforms** - Android: `./gradlew :app:compileDebugKotlin` + `:app:testDebugUnitTest`; iOS: `ios/bootstrap.sh test`

8. **Commit with attribution**:
   ```bash
   git commit -m "feat: add amazing feature

   🤖 Generated with Codebuff
   Co-Authored-By: Codebuff <noreply@codebuff.com>"
   ```

9. **Push and create PR** - Push your branch and open a Pull Request against `main`

## Code Standards

- Follow existing Kotlin/Swift style conventions
- Include `testTag` for key interactive UI elements
- Never hardcode credentials - use `BuildConfig` from git-ignored properties/env
- Auth is Email + Password only (PBKDF2-HMAC-SHA256 + RateLimiter 4 attempts / 5-minute cooldown)
- Room schema bumps MUST ship a registered `Migration` in BOTH builders
- `fallbackToDestructiveMigration()` is permanently banned

## Platform Parity Rule

**Every functional change MUST land on BOTH platforms** in the same change set:
- Android (Kotlin/Compose, `app/`) and iOS (SwiftUI, `ios/`)
- A feature, fix, Firestore rule, pricing constant, permission, or bug fix that exists on only one platform is an **incomplete** change

## Versioning

Sequential Version Increment Standard (`0.0.0.0.0.XXX`):
- Initial baseline: `0.0.0.0.0.100`
- First completed change: `0.0.0.0.0.101`
- Second completed change: `0.0.0.0.0.102`
- etc.

Run `python scripts/sync_versions.py --bump` to increment sequentially.

## Security Rules

- **Zero Leak / Anti-Breach Guarantee**: Never disclose customer data, user records, or credentials
- **Strict `.gitignore` Enforcement**: Keep all sensitive files excluded from Git
- **Public Example Templates Only**: Only include sanitized `.example` templates
