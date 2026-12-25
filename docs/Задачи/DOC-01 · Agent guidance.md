---
tags: [mine-os, задача]
---
# DOC-01 · Agent guidance

[[Доска задач]] · [[Shartiq]] · `shartiq/doc-01-agent-guidance` from `9670025`.

## Scope

Reduce routine context reads. Keep existing team rules and tests. No runtime, asset, build or gameplay changes. The board owns status. The root instructions own agent workflow. [[Карта кода]] owns paths. [[Контекст для ИИ]] owns examples and handoff. Client app guidance lives beside the packages.

## Audit at 9670025

- Of 889 tracked files under src, 585 were resources and 216 were production Java files. Start in the feature package. Look up assets by ID.
- The old chat prompt requested several whole notes. The map and app tutorial referenced 0.23.0 while the manifest specified 0.79.0. Build paths and app counts now point back to their owners.
- Only the app tree needs additional local instructions. Cross-cutting systems like Minecord and hardware share the root workflow.

## Review

- Trace a cooling change from the map to the sync method and test without reading generated files.
- Check app discovery against build.ps1 and verify Markdown links, Obsidian links and named paths.
- Verify the diff contains only documentation. Review the branch before merging.
