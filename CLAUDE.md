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
./gradlew runGameTest # just the game tests: headless server, ~15 s, non-zero exit on failure
./gradlew runClientGameTest # opens a game window; screenshots Scooter's poses and hat (not in build)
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
  names the Scooter module. Scooter (`ScooterGameTests`; the treats, calls, friends,
  yell, hat and reset are listed after this): the collar summons a tamed,
  sitting, named, invulnerable, scale-1.1, age-locked puppy with the `gremlins:wheaten` variant,
  the cute sound set and a red collar, and is consumed; a second collar is refused
  while he exists; the give command hands out Dog Treats and is never refused; reset,
  friend, unfriend and hat are op-only; friend and unfriend take a known offline
  player's name or a selector that finds one player, and refuse several; the mod's
  metadata (name, description) does not name him and has no contact links; the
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
  neither records him nor uses the collar; no `gift` subcommand broadcasts to other
  ops or names him in its feedback (reset aside); the record codec round-trips (owner,
  position, friends, retired), loads a 0.5.0 record and marks itself dirty only on a
  change; the state codecs tolerate bad data and an old state reads hat off; the collar
  and the treats are in `#c:hidden_from_recipe_viewers` and no `/gremlins` subcommand
  names him.
- Covered, treats and calling (`ScooterCallGameTests`): the bag is a plain,
  unstackable, hidden item that an anvil can rename; it rattles twice, cools down for
  40 ticks and is refused to spectators; the first shake summons him 14-22 blocks off
  (out of sight behind built cover; at the shaker's feet with no ground in range),
  barking, and he runs over and sits, owned by the shaker, recorded, the bag kept; a
  refused spawn records nothing; a shake within 4 blocks, or within a (creative)
  click's reach, is a treat (hearts, one happy bark, no move, sit kept); the bag held
  out to him (a click on the dog himself,
  through `Player.interactOn`) passes through for owner and stranger, plain and renamed
  bag, and leaves his sit alone, while an empty hand and a plain wolf are clicked as
  vanilla; followed by the real use it treats him for his owner and a friend and only
  rattles for a stranger; a second click while the bag cools down, dye in the off
  hand, changes neither his sit nor his collar, and the bag in the off hand leaves the
  main hand's click to vanilla; a far call moves him near and he runs the rest; his owner
  finds him standing, a friend sitting; a lead keeps him where he is with one bark and
  a vehicle does not; a flop or roll ignores a call and lying down ends with one; a
  run is dropped when the caller is gone or he is sat or leashed, leaving him sitting
  if he was sitting before or the run owed a sit; calling again keeps the run's
  deadline (he hops 10 s after the first call) unless someone else calls or he is
  moved; a run is saved with him and dropped as he loads; the dead call nobody, nor do spectators (bag,
  call, yell, tricks); a plain wolf never runs; a call across dimensions (the End)
  keeps his UUID, record and state, and a crossing the other dimension refuses logs one
  warning; a call to a dog who never loads is dropped after 100 ticks, with
  retargeting, one warning, and then the 2-minute rest (no ticket, a faint bark from
  his direction); the rest also follows a dog found on a lead, but not a caller who has
  gone or a record with no position, and a call that sets him running ends it; a really unloaded dog
  is fetched through the world record and the chunk ticket; the real `useItem` path,
  the record refresh and chat against the world record. Every path that must stay
  silent before he exists (a yell or trick with no dog, a failed summons, a bag on
  cooldown, a call while fetches rest) and a stranger's bag, call, yell and tricks are
  checked for chat, action-bar and title packets (`assertNothingSaid`).
- Covered, rules (`ScooterRulesGameTests`): owner allowed, stranger refused and a
  friend allowed only while they are one, for the treat, the bag's call, the yell and
  each trick (a stranger's bag still rattles; no bark, faint bark or cooldown for
  them); he barks every 8-14 ticks at pitch 1.2-1.4 from setting off until he arrives,
  never growls, and stops; on open ground the spot is 100 degrees or more off the
  player's view, a spot he can walk from beats a sealed pocket, and a hidden spot he
  cannot walk from still beats an open one he can; reset removes a
  loaded dog without killing him (a lead drops), clears the record and friends, drops
  a waiting call, and the next shake by someone else makes a new dog that is theirs;
  only a retired, marked wolf is removed on load (not an unknown Scooter under an empty
  record, not a plain wolf with a retired UUID); a dog reset while really unloaded is
  gone when his chunk loads; the hat flag is on for a new dog and unchanged, on or off,
  through every trick; the yell's o-count and reach table, word boundaries and case,
  the 24/48-block boundary in the world, the faint bark (speaker only, 12 blocks
  towards him, no move), the cooldown, no summons, tricks first, a bark within 4
  blocks, 7 against 8 o's across dimensions, and an unloaded dog measured to where he
  was last seen.
- **Scooter tests run in parallel in one world**, and there is one world-level
  `ScooterRecord`. So the logic takes the record it works on as a parameter
  (`DogTreatsItem.shake`, `ScooterCall.call`, `ScooterTricks.onChat(speaker, message,
  record)`, `Scooter.startOver`) and tests pass a record of their own
  (`ScooterCallGameTests.newRecord()`). The commands test
  (`collarSummonsOnceAndCommandsRespectTheRecord`) is the only one in the default batch
  that may touch the world's record; any other test that must use it (the real use
  path, the fetch, the reset through the server's hooks) gets
  **a test environment of its own** (`environment = "gremlins-test:record_..."`, an
  empty `minecraft:all_of` in
  `src/gametest/resources/data/gremlins-test/test_environment/`): tests batch by
  environment, so it runs alone. **The test world is kept between runs**
  (`build/run/gameTest/world`, the record's file included), so these tests take the
  record through `ScooterCallGameTests.worldRecord`, which empties it first, the
  retired list too: a failed run must not fail the next one. Every
  test that makes a Scooter uses `padding = 10` so test areas sit more than 16 blocks
  apart (chat range); tests that call him from afar use `ARENA_PADDING` (32) and
  `ScooterCallGameTests.arena`, which lays a floor out to 24 blocks and waits for its
  chunks to tick entities. In-level mock players are all named `test-mock-player`, so
  never target one by name in a command; run the command as that player and use `@s`,
  or for a game-profile argument (which refuses `@s`) use `@p` from a source placed
  at the player. The test server's name resolver resolves **every** name (an unknown
  one to its offline UUID), so "no such player" cannot be tested; a known offline
  player is one added with `server.services().nameToIdCache().add(...)`. A mock player
  joining broadcasts a system message to the others.
  They are in creative mode and never tick.
  `ServerPlayer.lookAt` and action-bar messages send packets, which NPE on a
  `makeMockServerPlayer` (no connection); aim by setting rotations, and use
  `makeMockServerPlayerInLevel` when a packet is unavoidable (remove it after). That
  player's connection sits on an `EmbeddedChannel` with no encoder, so the tests read
  what it was sent (sounds, chat) by draining the channel's outbound queue
  (`drainPackets`, via reflection on the `connection` and `channel` fields; it flushes
  first, because the server holds a player's packets back during a tick). A
  capturing `CommandSource` must return `shouldInformAdmins() == true` for a
  broadcast-to-ops check to mean anything.
- **Game test framework gotchas** (each one crashed or misled a run here):
  `helper.runAfterDelay` and `helper.onEachTick` must not be called from inside one of
  their own callbacks (the framework is iterating that map: the server crashes with an
  NPE in `GameTestInfo.tickInternal`); schedule from a sequence step instead. A
  sequence step may only throw `GameTestAssertException` (use `helper.assert...`); an
  `orElseThrow`, an NPE or an `AssertionError` there takes the whole server down and
  no `junit.xml` is written. The test server does not wait between ticks, so a chunk
  load takes an unpredictable number of ticks: force the chunks, wait on
  `level.isPositionEntityTicking` (`whenTicking`), and never count ticks across a
  load. `ServerPlayerGameMode.useItem` returns a `Success` carrying the held item, not
  the `SUCCESS_SERVER` constant, so compare its fields. Tests are placed millions of
  blocks from the origin and a sound packet reads its position back as floats, so a
  sound's position is only good to a block or so there (`BARK_POSITION_SLACK`). The
  top of a wall a test builds is standing ground too. Entities push each other: a
  plain wolf used as a "nothing happened to it" control gets no AI
  (`sittingWolf`), or a dog running past now and then nudges it off its spot and
  the test fails. A goal that starts on a random
  throttle (the chase) has no fixed start time: time what follows from the start (his
  lock-on growl), not from the test's first tick, or the test fails about one run in a
  hundred. Tests in one batch share the other dimensions too: two tests that force and
  unforce the same far chunk break each other, so give each its own. The mod's log
  lines are read with a log4j appender on the `gremlins` logger
  (`ScooterCallGameTests.Warnings`); it sees every test's lines, so filter for your own.
- **Client game test** (`test/client/ScooterClientGameTest`, `fabric-client-gametest`
  entrypoint): `./gradlew runClientGameTest` opens a real client, spawns Scooter,
  freezes ticking and saves one screenshot per pose to `build/scooter-screenshots/`,
  with his hat on, then front, back and side views with the hat on and with it off
  (the camera goes round him: a wolf with no AI turns only its head when rotated, and
  a frozen client takes up no new rotation anyway).
  It also asserts that the hair and hat layers are registered on the wolf renderer and
  draw for Scooter's puppy body but not for a plain puppy or while he is invisible, and
  that the hat draws only while his synced state says he wears it. It asserts
  nothing about pixels; the screenshots are for a person to look at. Loom does not hook
  it into `check`, so `./gradlew build` stays headless.
- **End-to-end chat test** (`test/client/ScooterChatClientGameTest`, also run by
  `runClientGameTest`): the client player types real chat through its connection;
  the test waits for Scooter's state on the server and for the synced trick on the
  client, for every trick (and, last, a real right-click on him with the treats in
  hand, which must shake the bag and leave him lying, then his name yelled from 10
  blocks to bring him over to stand by his owner), with and without a rabbit in view (a right-click sit and
  lie down must hold through a chase; "sit"/"up" in chat must do nothing; the owner's
  right-click stands him and gets him up from lying), then opens a **second world in
  the same session** and checks he obeys "lie down" at once. Sitting and standing are
  driven by a server-side `wolf.interact` from the real player. The server game tests call `ScooterTricks.onChat` directly,
  so only this test covers the real chat path. The treats click is the one real
  input (`context.getInput().pressKey(options -> options.keyUse)`): the client
  answers an entity click itself before the server does, so only a real click shows
  that it lets the click through and goes on to send the use. Aim the player at him (server-side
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

One unique companion dog. Ops hand out a bag of **Dog Treats** (`gremlins:dog_treats`)
with `/gremlins gift [player]`; the first shake of a bag in a world summons him for
whoever shakes. The older **Scooter's Collar** (`gremlins:red_collar`) still works but
only `/give` hands it out. Other op commands, all under `gift`: `reset` (start over),
`friend <player>` / `unfriend <player>`, `hat on` / `hat off`. His death clears the
record.

- **No in-game reveal (hard constraint).** Nothing a player can see before he is
  summoned may mention him: he is **not** in the
  `/gremlins` module list (a test enforces it), `fabric.mod.json` `name` and
  `description` do not mention him (the launcher shows them), the treats and the
  collar are in no creative tab, and there are no recipes, advancements, toasts or
  join messages for him. The bag is "Dog Treats" and never names him. Nothing about
  him is logged at startup at all, and the warnings a failed call can log say "the
  recorded pet". **`fabric.mod.json` has no `contact` block, on purpose:** a mod list
  shows those links beside the name, and the project's pages describe him (a test
  reads the metadata back and fails on any contact link). Every path a player can
  reach before he exists is silent: no chat, action-bar or title text (tests check
  the packets). Known op-only leaks, accepted: the `gift` subcommand names (`reset`,
  `friend`, `unfriend`, `hat`) show in an op's tab completion; their feedback ("Gave
  Dog Treats to <player>", "Added a friend: <player>", "Hat on", "No pet is recorded"
  and so on) is printed at INFO when run from the server console, and the reset's
  ("Forgot the recorded Scooter") names him. No feedback is ever broadcast to other
  ops, and both items are in `#c:hidden_from_recipe_viewers` so recipe viewers
  (JEI/REI/EMI) skip them. Also op-only and accepted: vanilla's own console lines
  print the entity and so his name (`Named entity Wolf['Scooter'/...] died` at INFO
  when he dies; `UUID of added entity already exists` at WARN when a level refuses
  him); an op who `/give`s the collar sees "Scooter's Collar" before he exists; and a
  command block that ran the reset keeps its feedback as Previous Output.
- **Neutral IDs.** Nothing registered, synced or saved has "scooter" in its ID, because
  a client missing the mod lists missing registry IDs on Fabric's disconnect screen and
  command completion lists item and sound IDs: items `gremlins:dog_treats` and
  `gremlins:red_collar` (display name "Scooter's Collar"), sounds
  `gremlins:entity.wolf.yap` / `gremlins:entity.wolf.grumble`
  (`sounds/entity/wolf_extra/`), wolf variant `gremlins:wheaten`, attachments
  `gremlins:pet_state` / `gremlins:pet_call` / `gremlins:bag_rattle` /
  `gremlins:command_cooldown`, entity tag `#gremlins:chased_by_pet`, saved data
  `data/gremlins/pet_record.dat`, textures `textures/entity/wolf/wheaten*.png` (hair
  `wheaten_fur_baby.png`, hat `wheaten_hat_baby.png`). `registeredIdsNeverNameHim`
  enforces it; add every new ID to it. What still says "scooter" in the jar: Java
  class/package names and the lang value "Scooter's Collar". No player sees either
  before he exists; an op who `/give`s the collar does see its name.
- **Dog Treats** (`DogTreatsItem`; stack 1, never used up, anvil-renamable, no recipe).
  Shaking it (use, in the air or on a block; spectators and the dead cannot) rattles for everyone
  nearby (vanilla `BUNDLE_DROP_CONTENTS`, twice, 4 ticks apart, the second higher),
  swings the arm and cools down for 40 ticks. Then: no Scooter recorded: summon him
  for the shaker; he does not listen to the shaker: nothing more; he is within 4
  blocks or within the shaker's click reach (so a click on him is never a call): a treat (vanilla taming hearts, one bark at pitch 1.3, nothing else
  changes); otherwise: call him. No other wolf reacts. **Held out to him** (a
  right-click on Scooter himself) it is the same shake: `WolfMixin` returns `PASS`
  from `mobInteract` for Scooter when the hand holds the bag, so vanilla's owner
  sit-toggle does not swallow the click and a sit stays a sit. **The off hand's click
  passes too when the main hand holds the bag:** a use that passes (the bag's, on
  cooldown) makes the game retry with the other hand, which would toggle his sit or
  dye his collar. With the bag in the off hand the main hand's click stays vanilla's.
  Any other item, and any other wolf, gets vanilla's click.
- **He listens only to his owner and friends** (`ScooterCall.listensTo`). Friends are
  UUIDs in the record, managed by the op commands, which take vanilla's game-profile
  argument (any player the server knows, online or not; exactly one, else "Name one
  player"). Anyone else gets the rattle and
  nothing else: no treat, no call, no yell, no trick, no faint bark, no cooldown. The
  first shake with no Scooter recorded is open to anyone and makes them his owner.
- **Calling** (`ScooterCall`; every number is a constant at its top). A dead or
  spectating caller is ignored (bag, call, chat). Mid flop or roll: ignored (lying
  down ends). Leashed (only his owner can do that): he barks once and stays. Riding
  (anyone can push him into a boat): he gets off and comes. Loaded, same
  dimension, within 24 blocks: he runs from where he is. Otherwise he is first put at a
  spot near the caller with `Scooter.relocate` (the void rescue's move: UUID, record
  and attachments survive a dimension change; vanilla can lose him silently if the
  other dimension refuses the copy, so `relocate` checks and logs one WARN). **Not
  loaded:** a `TicketType.PORTAL`
  ticket (radius 3; it expires by itself after 300 ticks, so it is never removed by
  hand) loads the chunk of the record's last-seen position, and `tickFetch` polls for
  him for up to 100 ticks; if he never appears, one WARN and nothing else. A second
  call while one waits only retargets it. **Fetch rest:** a fetch that could not bring
  him (never appeared, or found on a lead) rests
  fetches for `FETCH_COOLDOWN_TICKS` (2400, in memory on the record); until then a call
  to him unloaded places no ticket and the caller hears a faint bark from his recorded
  direction (`Outcome.FAINT_BARK`), so the WARN is logged at most once per rest. The
  rest must not outlast its cause: any call that returns `COMING` clears it, and a
  caller who left or died before he loaded starts none. A record with no position
  starts none either: a faint bark, and its WARN once.
- **The spot** (first summons and far calls): safe ground 14-22 blocks away in an
  entity-ticking chunk, best of 24 candidates: (1) no line of sight from the player's
  eyes, (2) 100 degrees or more off their view, (3) any; within each, one he can path
  from first; last resort the player's feet.
- **The run:** `ScooterComeGoal` (priority 1, move and look only) plus
  `ScooterCall.tick`, state in the `gremlins:pet_call` attachment (`Coming`; saved
  with him). A sit is lifted, and remembered. **He barks happily all the way** (at set-off, then every 8-14 ticks, pitch
  1.2-1.4, volume 2 so it carries from the spot; never a growl) and stops on arrival
  (within 2 blocks). He stays standing by his owner and sits by a friend (vanilla
  follow would take him back) and after the first summons. No arrival in 10 s: a hop
  to the caller's side; the same caller calling again mid-run keeps that deadline
  (unless the call moves him), so re-calling cannot put the hop off. Caller gone, or
  he is sat, leashed or mounted: the run is dropped (`ScooterCall.abandon`) and he
  sits again if he was sitting when called or the run owed a sit. **Never leave a run
  on him across a load:** entities are saved before `ENTITY_UNLOAD` fires, so the
  attachment is persistent and `ENTITY_LOAD` abandons a run he was saved with. A
  dimension change makes a new entity and fires `ENTITY_LOAD` too, so `call` reads the
  old run before moving him.
- **The yell** (`ScooterTricks`, same cooldown as tricks): his name with two or more
  o's as its own word, any case. Reach 24 x 2^(n-2) blocks for n o's (horizontal, to
  him or to his last-seen position; capped at 24 o's); in another dimension n >= 8. It
  carries: called as by the bag, or within 4 blocks one bark. It does not: only the
  speaker hears a faint bark 12 blocks off in his direction (another dimension: any
  direction, quieter). It never summons. **Tricks come first:** only a message no trick
  came of is tried as a yell.
- **Reset starts over** (`Scooter.startOver`): clears the record (UUID, owner,
  position, friends, a waiting call) and removes the dog: loaded, he is discarded at
  once (no death; a lead drops); not loaded, his UUID goes on the record's `retired`
  list and he is discarded at the end of the tick he loads in (never from inside
  `ENTITY_LOAD`). **Safety rule:** only a marked wolf whose UUID is on that list is
  ever removed; an unknown Scooter is left alone even under an empty record. The next
  first shake summons a new dog for whoever shakes.
- **Santa hat:** `ScooterState.hat`, true for every new Scooter (bag or collar), false
  in older saves, preserved by `withTrick`/`idle` (never build a state by hand when
  changing a trick). `ScooterHatLayer`/`ScooterHatModel` draw six cuboids on the baby
  wolf's head part (so it follows his head and his trick poses), on the hair layer's
  terms plus the flag. **All hat numbers live in `ScooterHatSpec`**; the texture is
  `textures/entity/wolf/wheaten_hat_baby.png` (64x16, opaque, `entityCutout`).
- **He is a vanilla `Wolf`**, marked by the `gremlins:pet_state` data attachment
  (`ScooterState`: trick + start game time + hat; persistent, synced to all clients). Every
  behaviour checks the marker, so other wolves are untouched. He has the **puppy
  body**: `setBaby(true)` plus vanilla's age lock, which `AgeableMobMixin` makes
  permanent for him (no dandelion toggle, no unlock, no `setAge` to adult). Fresh
  Animations does not replace the baby wolf model, so he always renders with vanilla's
  `BabyWolfModel`.
- **One per world:** `ScooterRecord` (overworld saved data, `data/gremlins/pet_record.dat`)
  holds his UUID once summoned, plus his owner, his last-seen dimension and block
  (refreshed every 100 ticks while loaded and as he unloads), his friends and the
  retired list. Every field but the UUID is lenient and optional, so a 0.5.0 record
  loads; it has no owner until he next loads. While he is recorded a shake never
  summons, and a collar shows "Scooter is already here" on the action bar and is kept.
- **Look:** wolf variant `gremlins:wheaten` with an empty `spawn_conditions` (never
  spawns naturally); he wears the baby textures
  `textures/entity/wolf/wheaten{,_tame,_angry}_baby.png` (32x32, `BabyWolfModel`
  layout); the adult 64x32 ones are kept but unused. The `cute` sound set, red collar,
  `minecraft:scale` 1.1 on the puppy body (`Scooter.SCALE`).
- **Long hair** (client only): `ScooterFurLayer` draws `ScooterFurModel`, zero-thickness
  planes on a copy of the baby wolf's part tree (so its own `setupAnim` poses them),
  with `wheaten_fur_baby.png` (64x64, partial alpha) in `entityTranslucent`. Scooter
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
  runs on the server thread): his owner or a friend (alive, not spectating) within 16 blocks,
  at most one obeyed command per speaker per 2 s (stamped on the player entity, see the gotcha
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
- **Lenient codecs:** an unknown trick, a missing start tick or a missing or unreadable
  hat flag in a save reads as its default, and an out-of-range trick id from the
  network reads as NONE, so bad data never drops the marker.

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
