# Equipped KOTH title sampling (Paper, opt-in)

The ordinary placeholder sweep remains authoritative. The optional sampler only updates
text on an existing, visible, spawned text display. It never selects or grants a tag,
creates an entity, or changes the pose animation interval. It does not touch chat, TAB,
scoreboards, static lines, or how voters' tags animate.

In `settings.yml`, keep the existing display layout. Under the existing `behavior` block:

```yaml
behavior:
  fastKothTitles: true
```

Default: `false`. This requires PlaceholderAPI and a compatible EnthusiaTags provider.
The sampler does not run on Folia or when the ordinary interval is already two ticks or
less. Disable the flag to return to ordinary updates. No command or permission changes.

## Eligibility and load bounds

* Only a standalone TEXT row with exactly one unconditional, non-relational line
  `%enthusiatags_selected_animated_mm%` qualifies. Prefixes, custom replacements,
  group/line conditions, and mixed lines stay on the normal path.
* Only the current selected IDs `koth_first_ascent`, `koth_contender`, and
  `koth_veteran` get fresh samples. A missing provider, another ID, or empty,
  multiline or unresolved output abandons accelerated work until normal publication.
* Every two ticks (about 100 ms at 20 TPS) up to 16 owner rows and 12 attached viewers
  per owner rotate through the queue. The sampler reads the owner once per batch of
  viewers, on the server thread, and does not submit asynchronous jobs.
* Range is at most 24 blocks or a lower configured near distance. The live visibility,
  blocking, tracking, and display identity gates still apply. Deferred batches are
  skipped, not interrupted. Identical text does not cause a forced metadata send.
* In a crowd the round robin intentionally reduces the per-viewer rate. A new viewer
  can wait until the next ordinary row publication. Only one standalone equipped row
  per owner is sampled; do not add duplicate title rows.
* The regular sweep remains authoritative for visibility, attachments, row layout,
  fallback content, and configuration changes. Logout, removal and reload retire watches.

## Acceptance

Keep this feature off until the intended provider and matching fonts are available.
In an isolated test, check a near ordinary viewer, another beyond the near radius,
unselect/reselect, static and non-KOTH rows, vanishing, disconnect/reconnect, and
a crowd. Inspect the actual metadata stream and tick cost; a smooth standalone title
preview is not proof that the equipped row works. Test clients both with and without
the resource pack and exercise the Bedrock fallback before considering rollout.
