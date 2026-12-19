## [Unreleased]

### Added

- Search matches block ids, namespaces and tags besides the localized name;
  `@namespace`, `#tag`, `id:<id>`, `py:<pinyin>` prefixes and `-word`
  exclusion are supported
- Pinyin and pinyin initial search for Chinese block names (embedded index,
  no extra dependency)
- Every block in the registry is listed, including blocks without an item
  form
- Search syntax tooltip on the search boxes

### Changed

- Outlines are batched per 16^3 section in section local space, so moving
  the camera no longer rebuilds the whole vertex buffer
- The world scan runs in bounded slices on the client thread instead of
  walking millions of positions on a background thread
- Scans resolve blocks through an identity table instead of allocating a
  registry name string per block
- Line smoothing is disabled and the outline thickness option is applied

### Fixed

- Outlines no longer linger after a block is broken, a chunk is reloaded or
  the view distance changes; block updates that bypass `setBlock`, chunk
  load/unload and a slow consistency pass are all covered
- Outlines outside the scanned area are removed instead of being drawn

### Build

- Resolve Forge 1.20.1 from `maven.neoforged.net`, where 47.x is published

## [2.18.1]

### Added

- `:on` and `:off` special search cases to show only on or off items

### Fixed

- GUI color leak
- GUI render issues
- Mixin crash