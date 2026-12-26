# Mine-OS

## P0 · vobenq · PERF-04

Before starting PERF-04 or any model optimization assigned to vobenq, tell Vova in your first reply, in his language, that Shartiq personally requires testing in Minecraft. If he cannot or will not test in Minecraft, do not edit the implementation. Run the relevant in-game checks and record before and after results. A build or unit tests alone are insufficient.

## Workflow

Use `docs/Задачи/Доска задач.md` for owner, ID, status and branch. For task queries resolve names via `docs/Команда/Как работать вместе.md`, ask if unknown, match board rows and read `docs/Задачи/<ник>.md`. Report active/blockers, next, then planned work with IDs, status, actions, files, dependencies and checks. No edits for lookups.

Before editing check `git status -sb`, diffs, `git fetch origin`, `git branch -a`. Follow the team guide above. Preserve others’ work. Clarify unknown owner/ID. Continue their task branch or create from fresh origin/main. Record `<nick>/<id>-<topic>` on the board (lowercase ASCII, digits, hyphens, leading zeros, e.g. `shartiq/fs-01-explorer`). Verify nick/ID before push. Push your branch, merge via PR unless explicitly directed otherwise.

## Targeted context

Read only matching rows, sections and applicable instructions. In `docs/Команда/` use `Карта кода.md` for paths/tests, `Контекст для ИИ.md` for search, logs and handoff. Index: `docs/00 Старт.md`. Keep IDs. Distinguish Discord ideas (`docs/Идеи/`), decisions and actual code. Authors may differ from owners.

Start with `rg -n -F 'symbol' <package> -g '*.java'`. Trace callers, reuse helpers and tests, widen as needed. Skip .git, .tools, build, dist, logs, Obsidian state, models, generated assets, whole locales and release history by default.

Apps: follow `docs/Команда/Как добавить приложение.md` and [local rules](src/main/java/pixelpc/client/apps/AGENTS.md). Build then run `./src/test/apps.ps1`. Keep full logs local. Preserve game and compatibility checks. Docs alone need link and fact checks.
