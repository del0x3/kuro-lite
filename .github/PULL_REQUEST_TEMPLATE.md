## Что изменено
<!-- Краткое описание изменений и затронутых модулей (:core:*, :feature:*, :app) -->

## Границы архитектуры
- [ ] Pure JVM-модули (`:core:domain`, `:feature:*:domain`, `:feature:browser:data`) не содержат `android.*`-импортов
- [ ] Между доменами `guard`, `browser`, `ritual` нет горизонтальных зависимостей
- [ ] `applicationId` и имена Manifest-компонентов не изменены

## Проверки
- [ ] `./gradlew :core:domain:test :feature:guard:domain:test :feature:browser:domain:test :feature:browser:data:test :feature:ritual:domain:test :feature:guard:data:testDebugUnitTest :feature:ritual:data:testDebugUnitTest :app:assembleDebug`
