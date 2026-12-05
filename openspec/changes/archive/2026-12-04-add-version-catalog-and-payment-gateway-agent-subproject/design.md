# Design

## Context

См. `proposal.md` — Why. Текущая сборка состоит из одного корневого Kotlin/Spring Boot приложения на Gradle 9.9.3. Плагины и Spring AI BOM версионируются в `build.gradle.kts`, version catalog отсутствует, а `settings.gradle.kts` содержит случайную строку `/o`, из-за которой конфигурация сейчас не компилируется. Корневое приложение задаёт Java toolchain 21; в окружении по умолчанию активна JVM 8, поэтому проверка требует явного `JAVA_HOME` с JDK 21.

## Goals / Non-Goals

**Goals:**

- Сделать `gradle/libs.versions.toml` единственным местом для явно задаваемых версий плагинов, BOM и Java toolchain.
- Перевести существующую сборку на алиасы каталога без изменения набора зависимостей и их разрешённых версий.
- Подготовить `settings.gradle.kts` к multi-project сборке и подключить ровно один подпроект `:payment-gateway-agent`.
- Дать подпроекту минимальный запускаемый каркас Spring Boot, чтобы его можно было независимо собрать и протестировать.

**Non-Goals:**

- Не переносить корневое приложение в модуль и не переименовывать его пакеты.
- Не добавлять бизнес-логику, API, protobuf-контракты или новые координаты зависимостей для агента.
- Не вводить `buildSrc`, convention plugins или CI-конфигурацию до появления второго подпроекта.

## Decisions

### Version catalog

Создать стандартный `gradle/libs.versions.toml` с тремя секциями:

- `[versions]`: `kotlin`, `spring-boot`, `spring-dependency-management`, `protobuf`, `spring-ai`, `java`.
- `[libraries]`: все текущие runtime/test-координаты и `spring-ai-bom`. Библиотеки, версии которых уже управляются Spring Boot BOM, остаются без `version`; явные версии им не назначаются.
- `[plugins]`: Kotlin JVM/Spring/JPA, Spring Boot, Spring dependency management и protobuf.

Версии, которые сейчас находятся в `plugins {}`, `extra[springAiVersion]` и `JavaLanguageVersion.of(21)`, переносятся в `[versions]`. Это сохраняет единственный source of truth и не дублирует версии между корнем и подпроектом.

Spring AI BOM остаётся подключённым через `dependencyManagement`, но импортируется из алиаса каталога, например `mavenBom(libs.spring.ai.bom.get().toString())`. Альтернатива с `platform(libs.spring.ai.bom)` отклонена, чтобы не менять текущую модель управления зависимостями.

### Multi-project settings

`settings.gradle.kts` становится общей точкой конфигурации:

- Добавляется `include(:payment-gateway-agent)`; других подпроектов нет.
- Репозиторий `mavenCentral()` переносится в `dependencyResolutionManagement`, а project-level `repositories` удаляется из корневого build-файла.
- Используется `RepositoriesMode.FAIL_ON_PROJECT_REPOS`, чтобы будущие модули не добавляли собственные репозитории и версии источников не расходились.
- Некорректная строка `/o` удаляется при полной замене файла.

Альтернатива — оставить `repositories` в каждом build-файле — отклонена: она допускает разную политику разрешения зависимостей между модулями.

### Root project and subproject layout

Корневой проект остаётся текущим приложением и продолжает применять Kotlin/Spring Boot/protobuf-плагины. Корневой `build.gradle.kts` переводится на `alias(libs.plugins.*)` и `libs.*`, сохраняя текущие задачи, protobuf plugin и `useJUnitPlatform()`.

`payment-gateway-agent` получает собственные:

- `build.gradle.kts` с Kotlin JVM/Spring и Spring Boot плагинами через алиасы;
- `PaymentGatewayAgentApplication` в пакете `ru.yomoney.hackathon.paymentgateway.agent`;
- `application.yaml` с именем `payment-gateway-agent`;
- smoke-тест `PaymentGatewayAgentApplicationTests` с `@SpringBootTest`.

Для каркаса используются только уже присутствующие в каталоге backend-координаты: `spring-boot-starter-webflux`, `reactor-kotlin-extensions`, `kotlin-reflect`, `kotlinx-coroutines-reactor`, `jackson-module-kotlin`, соответствующие test-зависимости и JUnit launcher. JPA, gRPC и Spring AI в модуль не добавляются до появления требований.

Соглашение о convention plugin сознательно отложено: для одного модуля он добавит больше инфраструктуры, чем экономит. Небольшое дублирование Java/Kotlin-настроек между корнем и модулем приемлемо до появления второго сервиса.

### Verification

Проверка выполняется с JDK 21:

```powershell
$env:JAVA_HOME = 'C:\Users\User\.jdks\graalvm-jdk-21.0.5'
.\gradlew.bat build
```

Дополнительно проверяются задачи `:payment-gateway-agent:test` и `:payment-gateway-agent:bootJar`.

Корневой smoke-тест использует H2 в `testRuntimeOnly` и `src/test/resources/application.yaml` с in-memory DataSource и тестовым DeepSeek API key. Это позволяет проверить загрузку контекста без внешней БД и без сетевых вызовов AI-провайдера.

## Risks / Trade-offs

- Случайная строка `/o` делает текущую конфигурацию нерабочей → файл `settings.gradle.kts` заменяется целиком, затем сборка проверяется с JDK 21.
- Активная JVM 8 не позволяет запустить Gradle → в задачах проверки явно задаётся `JAVA_HOME` на установленный JDK 21.
- Библиотеки без версий в каталоге могут выглядеть как неполная централизация → в design фиксируется правило: версия указывается только у не-BOM координат; версии, управляемые Spring Boot BOM, намеренно не дублируются.
- Несовпадение Kotlin plugin и Kotlin-библиотек, управляемых Spring Boot BOM → сохраняются текущие координаты и текущий порядок dependency management; проверка `build` подтверждает отсутствие регрессии.
- Дублирование части build-логики между корнем и модулем → допускается только для одного модуля; при добавлении второго подпроекта стоит вынести conventions.

## Migration Plan

Изменение затрагивает только build-файлы и новый каркас модуля; миграция данных или API не требуется. Откат выполняется возвратом `settings.gradle.kts` и корневого `build.gradle.kts`, удалением `gradle/libs.versions.toml` и каталога `payment-gateway-agent`.
