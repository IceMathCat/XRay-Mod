## [2.19.0] - 2026-12-19

First public release of the fork: Advanced XRay for Minecraft 1.20.1 / Forge with rewritten search, a suggestion panel and sectioned outline rendering.

### Added

- Search matches block ids, namespaces and tags besides the localized name;
  `@namespace`, `#tag`, `id:<id>`, `py:<pinyin>` prefixes and `-word`
  exclusion are supported
- Pinyin and pinyin initial search for Chinese block names (embedded index,
  no extra dependency)
- Every block in the registry is listed, including blocks without an item
  form
- Search syntax tooltip on the search boxes
- Suggestion panel on the search boxes: click to see starred, recent,
  frequent, recently opened and recommended rows, and rows translate a
  display name into the syntax that actually matches (`@mod`, `#tag`)
- Candidate rows are ranked by frequency, freshness (14 day half life) and
  match quality, with a did-you-mean row when a query matches almost
  nothing
- Gray inline completion (tab accepts), page up/down paging, middle click to
  star, right click to copy the query, shift+right to forget it
- Suggestion data lives in `config/axray_suggest.json`; the `[suggest]`
  config section controls the panel, its per source quotas and the history
  size

### Changed

- Outlines are batched per 16^3 section in section local space, so moving
  the camera no longer rebuilds the whole vertex buffer
- The world scan runs in bounded slices on the client thread instead of
  walking millions of positions on a background thread
- Scans resolve blocks through an identity table instead of allocating a
  registry name string per block
- Line smoothing is disabled and the outline thickness option is applied
- Outlines are emitted in the translucent world stage and switch GL state
  through `RenderSystem`, which keeps Embeddium based packs in a consistent
  depth state

### Fixed

- Outlines no longer linger after a block is broken, a chunk is reloaded or
  the view distance changes; block updates that bypass `setBlock`, chunk
  load/unload and a slow consistency pass are all covered
- Outlines outside the scanned area are removed instead of being drawn
- Outlines vanished once the player left the chunk range around the origin:
  section keys were shifted a second time, so the scan read chunk (0, 0)
  and rejected every other chunk
- Search box tooltips wrap at a fixed width instead of overflowing on small
  windows or large GUI scales

### Build

- Resolve Forge 1.20.1 from `maven.neoforged.net`, where 47.x is published

## [2.18.1]

### Added

- `:on` and `:off` special search cases to show only on or off items

### Fixed

- GUI color leak
- GUI render issues
- Mixin crash