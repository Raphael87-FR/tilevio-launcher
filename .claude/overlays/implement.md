Project overlay for this skill (tilevio). Where it contradicts the text above, it wins.

- **No full test suite.** Ignore "the full test suite once at the end". Run only the test classes of what you changed (`./gradlew :app:testDebugUnitTest --tests <class>`), plus `./gradlew :app:compileDebugKotlin` when no test covers a change. The whole suite runs in CI on every pull request (`.github/workflows/ci.yml`), and locally it slows the machine down.
