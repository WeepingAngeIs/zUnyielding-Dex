# Optional map integration contract

No map dependency or automatic marker registration is included. The supplied pack
identifies Xaero's Minimap and World Map. Xaero documents resource-pack icons and
server radar settings; this build has not verified a runtime texture callback that
honors every category, visibility and server restriction plus Cobblemon discovery.

On the physical client, adapters can call `ClientRuntime.portraits().mapIcon(candidate)`.
This uses the same portrait service and disk cache as Dex rows. It returns an empty
Optional while loading, missing art, or denied by the policy.

`MapIconAdapter.Candidate` contains a species/form/aspects/shiny request and a
`MapVisibilityPolicy.Context`. Permission/discovery evidence must come from an
actual authoritative integration. Receiving an entity through vanilla tracking
alone is not marker permission.

The policy requires:

1. Explicit server permission and native discovery, both ALLOWED.
2. Current tracking and visible status; also honor disguises and the map's filters.
3. Matching player and Pokémon dimensions.
4. Finite, nonnegative squared distance inside the explicit server range.
5. Unexpired authorization evidence belonging to the current session.

Unknown, denied, stale, hidden, untracked, cross-dimension or out-of-range candidates
produce no icon and schedule no art work. An adapter must invalidate its records on
disconnect, dimension/radar-policy change, despawn, visibility change or expiry.
The interface does not scan entities, supply positions or discover hidden Pokémon.

`InstalledPortraitProvider` is a separate optional hook for an authorized installed
sprite convention. Register before portrait requests. Native Cobblemon sprite
resolvers already work. Providers return resource locations, without copying other
mods' caches or downloading artwork.

Reference: [Xaero's author documentation](https://www.curseforge.com/minecraft/mc-mods/xaeros-minimap).
The CI gate tests and synthetic authorized map-render case do not establish a live
Xaero integration.
