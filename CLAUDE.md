# CLAUDE.md — Gremlins Minecraft Mods

Guidance for Claude Code (and any agent) working in this repo.

## What this is

`gremlins` — an umbrella **Fabric** mod bundling independent gameplay modules.
**Java / Fabric only. There is NO Bedrock support** (do not claim any). Modules:
**Wither Wings** and **Scooter** (a one-of-a-kind companion dog).

- **MC 26.3**, Fabric Loader 0.19.5, Fabric API 0.162.0+26.3, **Java 25**.
- Base package `com.grahamwilliams.gremlins`; each feature is a sub-package wired up in
  `Gremlins#onInitialize()`.
- Client entry point `client.GremlinsClient`; mixins in `gremlins.mixins.json`
  (`mixin.*` common, `mixin.client.*` client-only). Common code never references the
  `client` package, so the dedicated server never loads it.

## Toolchain — read before touching the build

MC 26.1+ is **unobfuscated**. This repo therefore:

- Uses the **non-remapping** Loom plugin **`net.fabricmc.fabric-loom`** (v1.17.17), not
  the legacy `fabric-loom`. **No `mappings` line**; deps are `implementation`, not
  `modImplementation`.
- Uses **Mojang official names**. Gotcha: `ResourceLocation` → **`Identifier`**
  (`net.minecraft.resources.Identifier`). When in doubt about an API/name, decompile:
  `./gradlew genSources` then read the sources jar under
  `.gradle/loom-cache/minecraftMaven/.../*-sources.jar`, or `javap -classpath` the
  merged jar at `~/.gradle/caches/fabric-loom/26.3/minecraft-merged.jar`.
- **26.3 gotcha:** the entity type constants moved from `EntityType` to
  **`net.minecraft.world.entity.EntityTypes`** (`EntityTypes.WITHER`); `EntityType` is
  now only the type class.
- Requires **JDK 25**. `gradle.properties` sets `org.gradle.java.home` to the
  brew `openjdk@25` path — update it if your JDK 25 is elsewhere. Do **not** rely on
  the machine default Java. Gradle wrapper is **9.5.0** (Loom 1.17 needs the 9.5 plugin
  API); wrapper was generated in a scratch dir and copied in (the wrapper task can't run
  while the loom plugin is applied).

## Build / run / test

```bash
./gradlew build       # -> build/libs/gremlins-<version>.jar (also runs the game tests)
./gradlew runGameTest # just the game tests: headless server, ~10 s, non-zero exit on failure
./gradlew runClientGameTest # opens a game window; screenshots Scooter's poses (not in build)
./gradlew runClient   # dev client with the mod loaded
./gradlew runServer   # dev dedicated server (validates datapack recipe JSON at startup)
./gradlew genSources  # decompile MC for API inspection
```

### Releases

Players install from GitHub releases; `README.md` links `releases/latest` and carries a
version table. After a PR that bumps `mod_version` merges:

```bash
git checkout main && git pull --ff-only
./gradlew clean build                      # runs the game tests
gh release create v<version> build/libs/gremlins-<version>.jar \
  --target main --title "Gremlins <version> (Minecraft <mc>)" --notes "<what changed>"
```

Attach only the mod jar, never the `-sources` jar. Add the new row to the version table
in `README.md` in the same PR as the version bump. The mod registers items, so the
server and every client must move to the new jar together.

### Game tests

`src/gametest/` is a separate source set and mod (`gremlins-test`, never packaged into
the mod jar) holding Fabric GameTest API tests, wired up by `fabricApi.configureTests`
in `build.gradle`. They run on a real headless dedicated server of the target Minecraft
version, so they check the real registries, datapack recipe loader and command
dispatcher. Loom hooks `runGameTest` into `check`, so **`./gradlew build` fails when a
test fails**. Per-test results land in `build/gametest/junit.xml`; the run directory is
`build/run/gameTest`.

- Covered: both items are registered; the template recipe and the smithing recipe
  match and assemble (glider, gray lore line, `custom_data`, **no** `custom_name`, base
  name and damage preserved); the smithing result carries `item_model`
  `gremlins:wither_wings` on a plain base (`smithingRecipeSetsTheWitherWingsIcon`) and
  on a trimmed base (`smithingRecipePreservesEnchantmentsAndTrim`); the icon definition
  mirrors vanilla's trim-material cases in order, model by model and sprite by sprite
  (`iconDefinitionMirrorsVanillaTrimCases`); the smithing result's `equippable`
  component equals a plain netherite chestplate's with only `asset_id` changed
  (`smithingRecipeSetsThePlayerModel`); the equipment asset has exactly the
  `humanoid` (netherite) and `wings` (elytra, player texture allowed) layers and
  vanilla netherite's `trim_overrides` (`equipmentAssetHasChestplateAndWings`); a blank
  wings trim texture exists for every loaded trim pattern
  (`wingsTrimTexturesCoverEveryVanillaTrimPattern`); a player-credited Wither kill drops
  exactly one crown and environmental or mob kills drop none; `/gremlins` runs for a
  source with no permissions and prints the version from `mod_version`, and never
  names the Scooter module. Scooter (`ScooterGameTests`): the collar summons a tamed,
  sitting, named, invulnerable, scale-1.1, age-locked puppy with the `gremlins:wheaten` variant,
  the cute sound set and a red collar, and is consumed; a second collar and the give
  command are refused while he exists; reset is op-only and clears the record; the
  variant has no spawn conditions; state, scale, variant and invulnerability survive a
  save/load; he cannot fall in love or mate; player, lava and fall damage do nothing;
  every chat phrase, its priority, the mid-trick block, the look cone and the 16-block
  range; lying down ends by getting up; the pose curves hit their key frames; plain
  wolves ignore chat; spectators are ignored and each speaker has a 2 s cooldown; the
  chase goal only starts for a visible rabbit (nothing else) near a free, unleashed
  Scooter with his owner close, growls on lock-on, stops when his owner sits him, lets
  go when his owner is far and rests 3 s; he chases a rabbit for 11 s, still moving and
  still barking and growling after 8.5 s, without hurting it; he never targets, gets
  angry or bites, whether his owner is hurt, his owner hits something, he is hit, or
  he is asked directly (each against a plain-wolf control); speak sends his bark; sounds.json
  lists his OGGs under vanilla subtitles; a wolf spawn egg on him makes no puppy; he
  stays a puppy through growth ticks, `ageUp`, `setBaby(false)` and an attempted
  unlock, and a golden dandelion neither unlocks him nor gets used up;
  creative players cannot hurt him; his death clears the record; a refused spawn
  neither records him nor uses the collar; give/reset never broadcast to other ops;
  the record codec round-trips and marks itself dirty; the state codecs tolerate bad
  data; the collar is in `#c:hidden_from_recipe_viewers` and no `/gremlins`
  subcommand names him.
- **Scooter tests run in parallel in one world.** Only
  `collarSummonsOnceAndCommandsRespectTheRecord` may touch the world-level
  `ScooterRecord`; every other test builds its dog with `Scooter.makeScooter`. Every
  test that makes a Scooter uses `padding = 10` so test areas sit more than 16 blocks
  apart (chat range). In-level mock players are all named `test-mock-player`, so never
  target one by name in a command; run the command as that player instead.
  `ServerPlayer.lookAt` and action-bar messages send packets, which NPE on a
  `makeMockServerPlayer` (no connection); aim by setting rotations, and use
  `makeMockServerPlayerInLevel` when a packet is unavoidable (remove it after). That
  player's connection sits on an `EmbeddedChannel` with no encoder, so the tests read
  what it was sent (sounds, chat) by draining the channel's outbound queue
  (`drainPackets`, via reflection on the `connection` and `channel` fields). A
  capturing `CommandSource` must return `shouldInformAdmins() == true` for a
  broadcast-to-ops check to mean anything.
- **Client game test** (`test/client/ScooterClientGameTest`, `fabric-client-gametest`
  entrypoint): `./gradlew runClientGameTest` opens a real client, spawns Scooter,
  freezes ticking and saves one screenshot per pose to `build/scooter-screenshots/`.
  It also asserts that the hair layer is registered on the wolf renderer and draws for
  Scooter's puppy body but not for a plain puppy or while he is invisible. It asserts
  nothing about pixels; the screenshots are for a person to look at. Loom does not hook
  it into `check`, so `./gradlew build` stays headless.
- **End-to-end chat test** (`test/client/ScooterChatClientGameTest`, also run by
  `runClientGameTest`): the client player types real chat through its connection;
  the test waits for Scooter's state on the server and for the synced trick on the
  client, for every trick, with and without a rabbit in view (a right-click sit and
  lie down must hold through a chase; "sit"/"up" in chat must do nothing; the owner's
  right-click stands him and gets him up from lying), then opens a **second world in
  the same session** and checks he obeys "lie down" at once. Sitting and standing are
  driven by a server-side `wolf.interact` from the real player. The server game tests call `ScooterTricks.onChat` directly,
  so only this test covers the real chat path. Aim the player at him (server-side
  teleport with rotation) before "bang bang": he wanders.
- **Gotcha: never keep per-player state in a JVM-wide static keyed on the server tick
  count.** In singleplayer each world gets a new integrated server whose tick count
  restarts at 0. The speaker cooldown used to be a static map, so after opening a
  second world every command read as "too soon" for as long as the first world had
  run: chat tricks silently did nothing. It now lives in a non-persistent attachment
  on the player entity (`Scooter.LAST_COMMAND_TICK`), and a stamp from the future
  counts as expired.
- **Porting to a new Minecraft version:** bump `gradle.properties` and
  `fabric.mod.json`, then run `./gradlew build`. A green build means the mod loads and
  behaves on that version; it does not cover the client (icons, tooltip rendering,
  the worn chestplate-plus-wings model, flight feel), which still needs an in-game
  look. Quick client check: `./gradlew
  runClient` to the title screen, then grep `run/logs/latest.log` for `gremlins` with
  `WARN`. The loader is silent on success; a broken icon model logs `Unable to bake
  item model: 'gremlins:wither_wings'` and `Missing textures in model gremlins:...`
  (verified by breaking one on purpose).
- Observed on 26.3 while checking these tests: with an ingredient in
  `wither_wing_template.json` changed to an item ID that does not exist, the game test
  server did not start. It logged `Registry loading errors` / `Failed to parse
  gremlins:wither_wing_template from pack gremlins` and exited with `Failed to load
  registries due to errors`, so the build failed before any test ran. Other kinds of
  recipe error, and the regular dedicated server, were not tried.
- When you add behaviour, add a test for it, and check the test fails when the
  behaviour is broken.

## Wither Wings design (summary)

`gremlins:withers_crown` (Wither drop) + Phantom Membrane → `gremlins:wither_wing_template`
→ smith with a Netherite Chestplate + Elytra → a netherite chestplate carrying the
vanilla `minecraft:glider` component.

- **Drop is cheese-proof:** only on a Wither death whose `DamageSource.getEntity()` is a
  `ServerPlayer` (player-credited kill, projectiles included); environmental kills give
  nothing. Implemented via `ServerLivingEntityEvents.AFTER_DEATH`.
- **Enchants/durability preserved:** vanilla `smithing_transform` copies the base item's
  component patch, then layers the result JSON's components (glider, item_model,
  lore, custom_data) on top — so no custom Java recipe is needed. The elytra's enchants are
  consumed (expected). **Armour trim carries over too** — it is just another component.
- **The item keeps its own name** (issue #5). The result sets no `custom_name`, so it
  reads "Netherite Chestplate", or whatever Graham anvil-named the base chestplate; a
  gray italic `minecraft:lore` line marks it as Wither Wings. Do **not** re-add
  `custom_name` — it would clobber his anvil name.
- **Winged icon, trim kept.** The result carries `minecraft:item_model:
  gremlins:wither_wings`. That override replaces vanilla's whole icon definition, so
  `assets/gremlins/items/wither_wings.json` mirrors vanilla's `minecraft:trim_material`
  select with 11 per-material models (`models/item/wither_wings_<material>_trim.json`;
  netherite uses the `_darker` sprite, as vanilla does). The texture is wings-only and
  is layered *under* vanilla's own `minecraft:item/netherite_chestplate` texture, so the
  repo copies no vanilla art and follows vanilla retextures.
  `iconDefinitionMirrorsVanillaTrimCases` is the sync check: it fails at a version port
  when Mojang adds, renames or re-palettes a trim material; the fix is one more case
  plus one more model. Not tried: a world opened without the mod is expected to draw
  the fused item with the missing-model placeholder; it would still work. A client
  without the mod cannot join a server running it at all. Gotcha: every item has a
  default `item_model` equal to its own ID, so `has(ITEM_MODEL)` is always true —
  assert the value.
- **Worn look: chestplate plus wings.** The result's `minecraft:equippable` is a
  plain netherite chestplate's with `asset_id` set to `gremlins:wither_wings`, and
  `assets/gremlins/equipment/wither_wings.json` is that equipment asset: a `humanoid`
  layer (`minecraft:netherite`, the vanilla chestplate on the body) and a `wings`
  layer (`minecraft:elytra` with `use_player_texture`, so a player's own elytra/cape
  skin shows, as on a real elytra). Vanilla's `WingsLayer` draws wings for any chest
  item whose asset has a `wings` layer, so no client code is needed. **Trim darkening
  on the worn item now comes from the asset's `trim_overrides`** (copied from vanilla
  netherite's; the asset replaces vanilla's whole, overrides included). Gotcha: the
  wings layer gets a trim pass too and vanilla has no `trims/entity/wings/*` textures,
  so the mod ships a fully transparent one per vanilla trim pattern under
  `assets/minecraft/textures/trims/entity/wings/`; without them a trimmed pair draws
  the missing-texture checker on the wings. The asset is only sent through vanilla's
  resource system: a missing asset renders nothing and logs nothing, a malformed one
  logs a `Couldn't parse data file` error at resource load.
- **Only affects items fused AFTER this jar.** Recipe results are baked into the stack
  at craft time, so Wither Wings crafted before v0.1.1 keep the old `custom_name` and
  have no lore, ones fused before v0.3.0 keep the plain chestplate icon, and ones fused
  before v0.4.0 still wear as a plain chestplate with no wings. Expect this during
  in-game QA — an old item looking old does NOT mean the change failed; fuse a fresh
  one to check.
- **Durability/flight are native** to the glider component — write no durability code.
- One-way (no un-smithing recipe).

Full detail in `DESIGN.md`.

## Scooter design (summary)

One unique companion dog, summoned by **Scooter's Collar** (`gremlins:red_collar`),
which only ops can hand out: `/gremlins gift [player]`; `/gremlins gift reset` forgets
the recorded dog (recovery). His death also clears the record.

- **No in-game reveal (hard constraint).** Nothing a player can see before the collar
  is handed over may mention him: he is **not** in the
  `/gremlins` module list (a test enforces it), `fabric.mod.json` `name` and
  `description` do not mention him (the launcher shows them), the collar is in no
  creative tab, and there are no recipes, advancements, toasts or join messages for
  him. Nothing about him is logged at startup at all. Known op-only leaks, accepted:
  giving the collar
  from the server console prints the INFO feedback line "Gave Scooter's Collar to
  <player>" to the console. The give subcommand itself is named neutrally
  (`/gremlins gift`), its feedback never broadcasts to other ops, and the collar is in
  `#c:hidden_from_recipe_viewers` so recipe viewers (JEI/REI/EMI) skip it.
- **Neutral IDs.** Nothing registered, synced or saved has "scooter" in its ID, because
  a client missing the mod lists missing registry IDs on Fabric's disconnect screen and
  command completion lists item and sound IDs: item `gremlins:red_collar` (display name
  "Scooter's Collar"), sounds `gremlins:entity.wolf.yap` / `gremlins:entity.wolf.grumble`
  (`sounds/entity/wolf_extra/`), wolf variant `gremlins:wheaten`, attachments
  `gremlins:pet_state` / `gremlins:command_cooldown`, entity tag `#gremlins:chased_by_pet`,
  saved data `data/gremlins/pet_record.dat`. `registeredIdsNeverNameHim` enforces it.
  What still says "scooter" in the jar: Java class/package names, the wolf texture file
  names (referenced from the `wheaten` variant's asset paths, which are synced to
  clients but never shown) and the lang value "Scooter's Collar", none of which a
  player sees before the collar exists.
- **He is a vanilla `Wolf`**, marked by the `gremlins:pet_state` data attachment
  (`ScooterState`: trick + start game time; persistent, synced to all clients). Every
  behaviour checks the marker, so other wolves are untouched. He has the **puppy
  body**: `setBaby(true)` plus vanilla's age lock, which `AgeableMobMixin` makes
  permanent for him (no dandelion toggle, no unlock, no `setAge` to adult). Fresh
  Animations does not replace the baby wolf model, so he always renders with vanilla's
  `BabyWolfModel`.
- **One per world:** `ScooterRecord` (overworld saved data, `data/gremlins/pet_record.dat`)
  holds his UUID once summoned; a second collar shows "Scooter is already here" on the
  action bar and is kept; give is refused.
- **Look:** wolf variant `gremlins:wheaten` with an empty `spawn_conditions` (never
  spawns naturally); he wears the baby textures
  `textures/entity/wolf/wheaten{,_tame,_angry}_baby.png` (32x32, `BabyWolfModel`
  layout); the adult 64x32 ones are kept but unused. The `cute` sound set, red collar,
  `minecraft:scale` 1.1 on the puppy body (`Scooter.SCALE`).
- **Long hair** (client only): `ScooterFurLayer` draws `ScooterFurModel`, zero-thickness
  planes on a copy of the baby wolf's part tree (so its own `setupAnim` poses them),
  with `scooter_fur_baby.png` (64x64, partial alpha) in `entityTranslucent`. Scooter
  only (`ScooterPose.IS_SCOOTER`), puppy body only, hidden while invisible. Plane
  coordinates are hard-coded from the approved preview's `fur.json`.
- **Invulnerable** (`setPermanentlyInvulnerable`; 26.3 has no `setInvulnerable`), and
  `EntityMixin` extends that to creative-mode players, and the void rescue (below)
  catches out-of-world damage, so only `/kill` can kill him. **Cannot breed** (`AnimalMixin`
  blocks love mode, `WolfMixin` blocks `canMate` both ways and returns no offspring
  from `getBreedOffspring`, which also covers a wolf spawn egg used on him).
- **Leash and void.** Only his owner can leash him (`WolfMixin` overrides
  `canHaveALeashAttachedTo`; moving a lead the owner holds onto a fence or mob still
  works), so nobody else can drag him off. Falling out of the world (damage that
  bypasses invulnerability) never kills him: `LivingEntityMixin` calls
  `Scooter.rescueFromVoid`, which lands him, unhurt, on solid ground below his owner
  (online, alive, not spectating, same dimension, not below the world themselves; if
  the owner is high up, on the surface round them; never in powder snow), else
  at the world spawn in its own dimension (so out of the End or Nether he goes to the
  overworld spawn), searching up to 8 blocks round it (each sky-open column only 4
  blocks below its top, so never into a cave; farmland, slabs and other short blocks
  count as ground), never on the Nether roof, else
  the overworld spawn. A lead he was on drops as an item where he lands. `/kill` still
  kills him and clears the record. Tests force-load the spawn chunk to find a dog moved
  there, and put a block of ground at the (void) test-world spawn.
- **Tricks keep a sit.** A flop or roll from sitting leaves the sit order in place, so
  he is still sitting afterwards; from lying down he gets up. `ScooterTrickGoal` holds
  only move and look, never jump, so vanilla's float goal keeps him up in water.
- **Creative players are trusted.** A creative player could craft a spawn egg whose
  entity data carries the `gremlins:pet_state` attachment and clone him; nothing stops
  that, by design.
- **Sounds:** `gremlins:entity.wolf.yap` (his own barks,
  `sounds/entity/wolf_extra/yap1-3.ogg`) and `gremlins:entity.wolf.grumble` (a CC0
  recording credited in README); both play throughout a chase. Subtitles reuse
  vanilla's wolf keys, so no subtitle names him.
- **Chat tricks** (`ScooterTricks`, `ServerMessageEvents.CHAT_MESSAGE`, which already
  runs on the server thread): any non-spectator player within 16 blocks, at most one
  obeyed command per speaker per 2 s (stamped on the player entity, see the gotcha
  above); first matching phrase wins:
  bang bang (speaker must look at him), roll over, lie down, speak. **No sit/stay or
  up/come chat commands** (removed on purpose; a test checks they do nothing): sitting
  and standing are vanilla's owner right-click, which also gets him up from lying.
  Matching uses word boundaries. Mid flop or roll only another flop or roll gets
  through. Poses are drawn client-side by pose-stack transforms (`ScooterPose`, via
  mixins on `WolfRenderer#extractRenderState` and `LivingEntityRenderer#setupRotations`)
  so they stack on top of EMF animations. **All pose numbers live in
  `ScooterPoseSpec`**; change them there.
- **Chases rabbits obsessively** (`ScooterChaseGoal`, tag `#gremlins:chased_by_pet`,
  rabbits only; 26.3 has no squirrel): sprints, then darts and hops round it, barking
  with growls mixed in, no time limit while it is within 16 blocks and his owner within
  24; 3 s rest after losing it. `canUse` is throttled like vanilla target goals; tests
  call the unthrottled `canStart`.
- **Never harms anything:** `MobMixin` refuses him any target (which neutralises every
  vanilla wolf target goal, and so melee and leap) and makes `doHurtTarget` deal
  nothing; `WolfMixin` refuses him anger. Plain wolves are untouched.
- **Lenient codecs:** an unknown trick or missing start tick in a save reads as idle,
  and an out-of-range trick id from the network reads as NONE, so bad data never drops
  the marker.

## `/gremlins` command (smoke test)

`com.grahamwilliams.gremlins.command.GremlinsCommand` — a **tracer bullet** registered via
Fabric's `CommandRegistrationCallback` (`fabric-command-api-v2`), wired up from
`Gremlins#onInitialize()`. Replies to the sender only with
`Gremlins v<version> — modules: <list>`. **Zero gameplay impact.**

- **No `.requires(...)`** — deliberately available to all players, not just ops. Don't add
  a permission level; it is purely informational.
- Version comes from `FabricLoader.getInstance().getModContainer("gremlins")` →
  `getMetadata().getVersion().getFriendlyString()`. **Never hardcode it** — the point is
  that it can't lie about what's actually running.
- Uses `source.sendSuccess(() -> msg, false)` and never touches `getPlayerOrException()`,
  so the **server console** can run it too.
- **Adding a module:** append its display name to the `MODULES` list in that class
  (except Scooter, which must stay hidden; see above).
- Use it to verify a deploy: if `/gremlins` prints the expected version, the jar is loaded
  server-side and server→client messaging works.
- Source files are kept **pure ASCII** (the em dash is written as the escape `\u2014`) since javac's
  default source encoding is platform-dependent.

## Self-maintenance

When you add or change a capability, module, dependency, command, or architectural
decision, **update this file, `README.md`, and `DESIGN.md`** before considering the
task done. This is how context persists for the next agent/session in this repo. Keep
all docs free of anything sensitive (paths under a real home dir are fine; no secrets).

## Git workflow

`main` is protected — only Graham merges, via a PR he reviews. Do real work on feature
branches (e.g. `feature/wither-wings`); commit/push feature branches freely. Never push
to `main`.
