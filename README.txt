BoxHelper (Fabric 1.21.4, клієнтський мод)

Збірка:
1. Зайди на https://fabricmc.net/develop , вибери Minecraft 1.21.4, створи шаблон і розпакуй.
2. Заміни в шаблоні папку src/ на src/ з цього архіву (разом з fabric.mod.json і minetimer.mixins.json у resources).
   Якщо версії в gradle.properties шаблону новіші, залиш свої, а з мого gradle.properties нічого не копіюй.
3. Запусти: gradlew build  (потрібна Java 21)
4. Готовий jar: build/libs/minetimer-1.0.0.jar -> кидай в mods разом з Fabric API (і Sodium, якщо хочеш).

Конфіг створиться сам: config/minetimer.json (зони, радіус, звук, ключове слово таймера).

Без локальної збірки: завантаж цю папку в новий репозиторій на GitHub (всі файли, разом з .github).
Вкладка Actions -> Build BoxHelper -> Artifacts -> BoxHelper: там буде готовий jar
(бери файл без -sources у назві).
