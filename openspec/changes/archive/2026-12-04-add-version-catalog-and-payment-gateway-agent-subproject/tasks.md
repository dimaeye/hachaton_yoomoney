# Tasks

## 1. Settings

- [x] 1.1 Заменить `settings.gradle.kts` на корректный файл с `rootProject.name = hackathon` и `include(:payment-gateway-agent)`, удалив строку `/o`; проверить командой `.\gradlew.bat projects --console=plain` с JDK 21, что оба проекта перечислены и ошибка компиляции settings отсутствует.
- [x] 1.2 Добавить в `settings.gradle.kts` централизованный `dependencyResolutionManagement` с `mavenCentral()` и `RepositoriesMode.FAIL_ON_PROJECT_REPOS`; проверить, что `rg repositories --glob *.gradle.kts` не находит project-level репозиториев.

## 2. Version Catalog

- [x] 2.1 Создать `gradle/libs.versions.toml` с версиями Kotlin, Spring Boot, Spring dependency management, protobuf, Spring AI и Java, а также с plugin- и library-алиасами для всех текущих координат; проверить, что каждая координата из исходного `build.gradle.kts` присутствует, а `spring-ai-bom` и плагины ссылаются на `[versions]`.
- [x] 2.2 Проверить отсутствие явных версий у библиотек, управляемых Spring Boot BOM, и наличие версии только у `spring-ai-bom`; зафиксировать результат просмотром TOML и выводом `rg version\s*= gradle/libs.versions.toml`.

## 3. Root Build

- [x] 3.1 Перевести корневой `build.gradle.kts` на `alias(libs.plugins.*)` и `libs.*`, удалить `extra[springAiVersion]` и project-level `repositories`, сохранив зависимости, BOM, protobuf и `useJUnitPlatform()`; проверить `.\gradlew.bat help --console=plain` с JDK 21.
- [x] 3.2 Подключить Spring AI BOM из `libs.spring.ai.bom` и Java toolchain из `libs.versions.java`; проверить `.\gradlew.bat dependencies --configuration runtimeClasspath --console=plain` и убедиться, что сборка разрешает те же группы/артефакты.

## 4. Payment Gateway Agent

- [x] 4.1 Создать `payment-gateway-agent/build.gradle.kts` с Kotlin/Spring Boot плагинами через алиасы и только существующими backend/test-координатами из каталога; проверить `.\gradlew.bat :payment-gateway-agent:dependencies --configuration runtimeClasspath --console=plain`.
- [x] 4.2 Добавить `PaymentGatewayAgentApplication` в `ru.yomoney.hackathon.paymentgateway.agent`, `application.yaml` с именем `payment-gateway-agent` и smoke-тест `@SpringBootTest`; проверить `.\gradlew.bat :payment-gateway-agent:test --console=plain`.
- [x] 4.3 Проверить сборку исполняемого артефакта подпроекта задачей `.\gradlew.bat :payment-gateway-agent:bootJar --console=plain` и наличием jar в `payment-gateway-agent/build/libs/`.

## 5. Integration

- [x] 5.1 Выполнить `.\gradlew.bat clean build --console=plain` с JDK 21 и проверить успешную сборку корневого проекта и `:payment-gateway-agent`, включая все тесты.
- [x] 5.2 Проверить, что в `build.gradle.kts` и `payment-gateway-agent/build.gradle.kts` не осталось inline-версий зависимостей или плагинов; версии допускаются только в `gradle/libs.versions.toml`, кроме версии самого проекта.

## Workflow follow-up

- Заархивировать change после проверки результата и выполнения требований проекта к review.
