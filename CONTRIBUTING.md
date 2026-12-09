# Участие в разработке (Contributing)

## Архитектурные правила

1. **Соблюдайте границы слоёв и модулей:**
   - Pure JVM-модули (`:core:domain`, `:feature:guard:domain`, `:feature:browser:domain`, `:feature:browser:data`, `:feature:ritual:domain`) **не должны** импортировать классы `android.*`.
   - Между фичами (`guard`, `browser`, `ritual`) **запрещены** прямые зависимости. Связывание происходит только в `:app` (`KuroAppContainer`).
2. **Сохраняйте совместимость с установленной версией:**
   - Не изменяйте `applicationId`, имена классов Android Manifest и ключи `SharedPreferences`.
3. **Минимализм интерфейса и региональный контекст:**
   - На главном экране не должно быть служебных номеров версий, лишних статусных панелей и дублирующих переключателей.
   - Не добавляйте сторонние DNS-провайдеры или сервисы из подсанкционного/российского сегмента.

## Проверка перед Pull Request

```bash
./gradlew :core:domain:test :feature:guard:domain:test :feature:browser:domain:test :feature:browser:data:test :feature:ritual:domain:test :feature:guard:data:testDebugUnitTest :feature:ritual:data:testDebugUnitTest :app:assembleDebug --console=plain
```

Все тесты должны проходить с **0** ошибок и **0** предупреждений компилятора Kotlin.
