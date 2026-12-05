# Repository Guidelines

## Project Structure & Module Organization
- `src/main/kotlin/ru/yomoney/hackathon/` contains Kotlin/Spring Boot code. Group new components by feature below this package, such as `payment/`, `web/`, or `grpc/`.
- `src/main/resources/application.yaml` holds shared configuration. Add profile-specific settings in `application-<profile>.yaml`.
- `src/test/kotlin/ru/yomoney/hackathon/` mirrors production packages and contains tests.
- `build.gradle.kts` and `gradle/wrapper/` define the build. Generated `build/` output and IDE metadata are not source.

## Build, Test, and Development Commands
Run these from the repository root in PowerShell:

- `.\gradlew.bat bootRun` starts the application locally.
- `.\gradlew.bat test` runs all JUnit 5 tests.
- `.\gradlew.bat build` compiles, tests, and packages the application.
- `.\gradlew.bat clean build` performs a clean verification build.

Use `./gradlew` on macOS or Linux. Java 21 is required.

## Coding Style & Naming Conventions
- Use Kotlin idioms, existing tab indentation, lowercase packages, PascalCase classes, camelCase functions and properties, and `UPPER_SNAKE_CASE` constants.
- Suffix Spring components by role: `XController`, `XService`, `XRepository`, and `XConfiguration`.
- No formatter or lint task is configured; format in IntelliJ IDEA and organize imports before committing.
- Do not edit generated gRPC/protobuf sources under `build/`; change source `.proto` files instead.

## Testing Guidelines
- Tests use JUnit 5 via `kotlin-test-junit5`; Spring Boot starters cover WebFlux, gRPC, JPA, and coroutines.
- Mirror production packages, suffix test classes with `Tests`, and name methods for expected behavior (e.g. `returnsPaymentStatus`).
- Add focused tests for new services, controllers, and gRPC behavior. Reserve `@SpringBootTest` for integration tests; no coverage threshold is configured.
- Run one class with `.\gradlew.bat test --tests "ru.yomoney.hackathon.HackathonApplicationTests"`.

## Commit & Pull Request Guidelines
- History contains only `initial commit`; use short, imperative subjects such as `Add payment status endpoint`.
- Keep commits focused and explain behavior or configuration changes when needed.
- Pull requests should summarize the change, include test evidence (`.\gradlew.bat build`), link issues, and note API/configuration changes. Attach logs or screenshots for observable behavior.
- Do not commit `build/`, `.gradle/`, IDE files, or credentials.

## Configuration & Security
- Keep environment-specific endpoints, ports, and credentials out of version control; use environment variables or untracked local profiles.
- Update `application.yaml` for shared settings and document required environment variables in the pull request.
