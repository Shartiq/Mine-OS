# Client applications

Root rules apply. Read the relevant section of [Как добавить приложение](<../../../../../../docs/Команда/Как добавить приложение.md>) for input, lifecycle or registration.

- Start in the affected package. Compare one similar implementation and its test under `src/test/java/pixelpc/client/apps/`. Check `../DesktopApp.java`, `../AppSession.java` and `../AppTabs.java` only for shared behavior.
- Build discovery uses direct subfolders with `App.java`. Some features are embedded pages. Trace their host before creating a launcher entry. Never edit generated `build/AppCatalog.java`.
- For network actions follow the packet to its server handler. Keep authorization on the server. Check input bounds, Esc, tab switching and all three locales. Report in-game checks separately from the catalog tests.
