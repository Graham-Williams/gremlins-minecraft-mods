# Gremlins Minecraft Mods — Design

## What this is

A single Fabric mod (`gremlins`) that bundles several independent gameplay modules.
Java/Fabric only — **no Bedrock**. Each module lives in its own sub-package under
`com.grahamwilliams.gremlins` and is wired up from `Gremlins#onInitialize()`. Client-only
code (Scooter's pose rendering) lives in `client` and `mixin.client`, behind the
`client` entry point `GremlinsClient`; common code never references it.

## Toolchain notes (Minecraft 26.1+)

Minecraft 26.1 was the **first unobfuscated** release. Consequences for this repo:

- Fabric no longer publishes Yarn or Mojang mappings for 26.1+. We use the
  **non-remapping** Loom plugin `net.fabricmc.fabric-loom` (**not** the legacy
  `fabric-loom` remapping plugin). There is **no `mappings` line** in `build.gradle`,
  and Minecraft/mod deps are plain `implementation` (not `modImplementation`).
- All code uses **Mojang's official names**. A few names differ from the old community
  mappings — notably `ResourceLocation` is now **`net.minecraft.resources.Identifier`**.
- **Java 25** is required (Loom enforces it; the version JSON declares
  `javaVersion.majorVersion = 25`). The Gremlins Modrinth profile bundles a Zulu 25
  runtime for playing; the build needs a full **JDK 25** (`brew install openjdk@25`).
- Loom **1.17.17**, Gradle **9.5.0** (Loom 1.17 requires the Gradle 9.5 plugin API).

Pinned versions live in `gradle.properties` (currently Minecraft **26.3**, Fabric
Loader 0.19.5, Fabric API 0.162.0+26.3).

### Porting 26.1.2 to 26.3 (mod v0.2.0)

Nothing in the mod's own code or data had to change. The smithing and shapeless recipe
codecs, the `minecraft:glider` / `minecraft:lore` / `minecraft:custom_data` components,
and the item-definition and model JSON shapes are the same in 26.3, and Loom 1.17.17 and
Gradle 9.5.0 handle 26.3 as they are. One API move to know about: the entity type
constants now live in `net.minecraft.world.entity.EntityTypes` rather than `EntityType`.

### Game tests

Behaviour is checked by Fabric GameTest API tests in `src/gametest/` (a separate
`gremlins-test` mod, not shipped). `./gradlew build` runs them on a headless dedicated
server of the target version, so a version port is verified by the build rather than by
hand: item registration, both recipes and the smithing result's components, the crown
drop rules, `/gremlins`, the icon definition's one-to-one match with vanilla's
trim-material cases, and the worn model's equipment asset (its layers and trim
overrides, and a blank wings trim texture per loaded trim pattern). Rendering itself
is not covered: the tests check the data the renderer reads, not pixels.

Client-only classes cannot be used from these tests: Fabric Loader strips
`@Environment(CLIENT)` classes from the dedicated server in dev and refuses to load
them (`Cannot load class net.minecraft.client.… in environment type SERVER`). That
is why the equipment asset is asserted as JSON rather than through
`EquipmentClientInfo.CODEC`; the keys asserted are the codec's field names.

## Module: Wither Wings

**Goal:** one item — **Wither Wings** — a netherite chestplate that also glides,
earned by beating the Wither.

### Items (registered in Java)

| Item | ID | Role |
|---|---|---|
| Wither's Crown | `gremlins:withers_crown` | Trophy dropped by the Wither |
| Wither Wing Template | `gremlins:wither_wing_template` | Smithing template |

Both are plain `Item`s with placeholder 16×16 textures/models and `en_us` lang
entries. (Art is intentionally placeholder.)

### Drop-on-kill (Java, cheese-proof)

`WitherWings.init()` registers a Fabric `ServerLivingEntityEvents.AFTER_DEATH`
listener. On a death it drops **one** Wither's Crown at the Wither's location **only
if**:

- the dying entity is a `WitherBoss`, **and**
- `damageSource.getEntity()` is a `ServerPlayer` — i.e. the killing blow is credited to
  a player (mirrors vanilla kill-credit, so projectile kills count). This deliberately
  **excludes environmental kills** (lava, suffocation, etc.), so you can't cheese the
  drop by letting the world kill the Wither.

Dropping as a ground `ItemEntity` (rather than into inventory) means a full inventory
is a non-issue.

### Recipes (data-driven JSON, `data/gremlins/recipe/`)

1. **Shapeless** (`wither_wing_template.json`): `Wither's Crown + Phantom Membrane`
   → `Wither Wing Template`.
2. **Smithing** (`wither_wings.json`, `minecraft:smithing_transform`):
   - template `gremlins:wither_wing_template`
   - base `minecraft:netherite_chestplate`
   - addition `minecraft:elytra`
   - result: `minecraft:netherite_chestplate` **+ components**
     `minecraft:glider={}`, `minecraft:item_model=gremlins:wither_wings`,
     `minecraft:equippable={… asset_id=gremlins:wither_wings}`,
     `minecraft:lore=[…]`, `minecraft:custom_data={wither_wings:true}`.

**Why vanilla smithing preserves enchants:** `SmithingTransformRecipe#assemble` calls
`TransmuteRecipe.createWithOriginalComponents(result, base)`, which builds the output
as `ItemStackTemplate.apply(count, base.getComponentsPatch())` — which constructs
`new ItemStack(holder, count, basePatch)` and *then* applies the
result JSON's declared components on top. So the base chestplate's **enchantments,
damage/durability, custom name and armour trim all carry over**, and the glider
component, item model, lore and custom-data flag are layered on. No custom
`SmithingRecipe` in Java was needed. The elytra's own enchantments are consumed —
expected.

### Naming: lore, not `custom_name` (issue #5)

The result deliberately sets **no `minecraft:custom_name`**. Because the base item's
component patch is copied first, an absent `custom_name` means the item shows its own
name — "Netherite Chestplate", or whatever the player anvil-named the base chestplate.
Re-adding `custom_name` would silently clobber that name, which is what #5 was filed
about.

The marker is instead a single `minecraft:lore` line — a gray italic "Wither Wings"
under the real item name. Lore is a plain component, so it costs nothing else.

**`color: "gray"` is load-bearing — do not remove it as redundant.** Vanilla applies
`ItemLore.LORE_STYLE = Style.EMPTY.withColor(DARK_PURPLE).withItalic(true)` to every
lore line, and `ComponentUtils.mergeStyles` lets the line's *own* style win field by
field. With no explicit colour the line renders **dark purple**, not gray. (`italic:
true` genuinely *is* redundant — `LORE_STYLE` already sets it — and is kept only as
self-documentation. The two are not equally optional.)

Two consequences worth knowing: component patches overwrite per key rather than merging,
so the result's lore **replaces** any lore already on the base chestplate (irrelevant for
a normally-obtained chestplate); and recipe results are baked into the stack at craft
time, so **items fused before v0.1.1 keep their old `custom_name` and have no lore** —
the change is not retroactive.

### Inventory icon

The fused chestplate shows a bespoke icon: vanilla's netherite chestplate with elytra
wings behind it ("full wings"), with armour trim still drawn on top. The recipe result
sets `minecraft:item_model` to `gremlins:wither_wings`, and
`assets/gremlins/items/wither_wings.json` is that icon definition.

An `item_model` override replaces vanilla's *entire* icon definition, trim overlay
included. Vanilla draws inventory trim from a `minecraft:select` on
`minecraft:trim_material` in `assets/minecraft/items/netherite_chestplate.json` (11
cases, no per-pattern dimension), so our definition mirrors it case for case, in
vanilla's order: each case points at `models/item/wither_wings_<material>_trim.json`
and the fallback at `models/item/wither_wings.json`. Every model is
`minecraft:item/generated` with `layer0 = gremlins:item/wither_wings`,
`layer1 = minecraft:item/netherite_chestplate` and, on the trim models, `layer2` set
to the trim sprite vanilla's own model for that material uses.

**Why wings-only under vanilla's texture.** `textures/item/wither_wings.png` holds
only the wing pixels and is transparent wherever the chestplate is opaque; vanilla's
chestplate texture is drawn over it by name. The repo therefore ships no copy of
vanilla art, and the icon follows a vanilla chestplate retexture or resource pack on
its own. The trim sprites (`minecraft:trims/items/chestplate_trim_<material>`) are
generated into the item atlas by vanilla's `atlases/items.json`, so they too are
referenced, never copied.

**The netherite case.** Vanilla's netherite-trim-on-netherite model uses
`chestplate_trim_netherite_darker`, not `chestplate_trim_netherite`; ours does the
same. It is the kind of detail the sync test exists to catch.

**Upkeep contract.** The definition must match vanilla's one to one. When Mojang adds
a trim material, add one case and one model; when one is renamed or re-paletted,
rename or re-point it. `iconDefinitionMirrorsVanillaTrimCases` reads both definitions
off the classpath and fails the build at a version port until that is done, naming
the case or sprite that differs. Like the lore line, the icon only applies to items
fused after the jar that introduced it (v0.3.0). Not tried: a world opened without the
mod is expected to draw the fused item with the missing-model placeholder; it would
still work. A client without the mod cannot join a server running it at all.

**History.** A custom icon was rejected on issue #5 in September 2026 over the cost of
replicating the trim cases. Reversed in October 2026 (the PR that added this section
records the pick: the full-wings mockup).

### Worn look: chestplate plus wings (v0.4.0)

On the player (and an armour stand) the fused item renders as the netherite
chestplate **with elytra wings on the back**. No client code: it uses vanilla's
equipment-asset system (1.21.2+).

**Mechanism.** The `minecraft:equippable` component's `asset_id` names a file
`assets/<ns>/equipment/<id>.json` whose `layers` map holds one texture list per
layer type. The recipe result sets `equippable` to exactly what a plain netherite
chestplate has (`Item.Properties#humanoidArmor`: slot `chest`, equip sound
`minecraft:item.armor.equip_netherite`, builder defaults for the flags and the
`item.shears.snip` shearing sound) with `asset_id` swapped to
`gremlins:wither_wings`. The recipe writes every field out explicitly, including the
ones equal to the codec defaults, so the file documents the intent; the two
`Optional` fields (`camera_overlay`, `allowed_entities`) are absent because absent is
their only "empty" spelling. `smithingRecipeSetsThePlayerModel` compares the whole
record against the real chestplate's, so a drifted sound or flag fails the build.

`assets/gremlins/equipment/wither_wings.json` has two layers and vanilla's trim
override:

- `humanoid`: `minecraft:netherite`. `HumanoidArmorLayer` draws it on the body model,
  exactly as vanilla netherite's own asset does.
- `wings`: `minecraft:elytra` with `use_player_texture: true`. `WingsLayer` draws the
  elytra model for **any** chest item whose asset has a `wings` layer (it checks only
  that `assetId` is present), and `use_player_texture` substitutes the player's own
  elytra or cape skin, as a real elytra does.
- `trim_overrides`: copied verbatim from vanilla's `netherite.json`
  (`minecraft:trim/netherite_darker` when the trim material is netherite). An
  `asset_id` override replaces vanilla's whole asset, overrides included, so the
  darker netherite-on-netherite palette would otherwise be lost.
  `equipmentAssetHasChestplateAndWings` compares the block against vanilla's at build
  time, so a vanilla change to it shows up at a version port.

No other layers. `humanoid_leggings`, `horse_body` and `nautilus_body` are for slots
and mobs this item never fills, and `humanoid_baby` is deliberately left out: the
renderer skips an absent layer type silently (`EquipmentLayerRenderer` returns on an
empty list, no warning), players are never babies, and `HumanoidArmorLayer` uses the
adult layer for armour stands. The one visible consequence is that a baby zombie
wearing a stray pair shows no chestplate.

**Gotcha: trim on the wings.** `EquipmentLayerRenderer` applies the trim pass to every
layer type except `humanoid_baby`, the wings included, reading
`textures/trims/entity/wings/<pattern>.png`. Vanilla ships no such textures (an elytra
cannot be trimmed), and `PalettedTextureManager` answers a missing base texture with
the missing-texture sprite and a logged error, which would paint the magenta checker
over the wings of any trimmed pair. The mod therefore ships a fully transparent
64x32 PNG per vanilla trim pattern under
`assets/minecraft/textures/trims/entity/wings/`. These add files vanilla lacks and
override nothing. `wingsTrimTexturesCoverEveryVanillaTrimPattern` walks the server's
trim-pattern registry and checks each has a fully transparent texture, so a new
vanilla pattern fails the build until its blank is added (one generated 87-byte
file). A trim pattern from another mod still hits the missing texture; acceptable.
This was reasoned from the 26.3 source, not observed in game, so the first in-game
QA should include a trimmed pair.

**Other things to know.**

- A missing or misnamed equipment asset is silent: `EquipmentAssetManager` returns an
  empty `MISSING` info and nothing renders. A malformed one logs `Couldn't parse data
  file` during the client's resource reload. The title-screen smoke check catches the
  second, not the first; the game test catches both for our own file.
- The `wings` layer draws 0.125 blocks behind the body, so the wings sit behind the
  chestplate rather than through it, as on a vanilla elytra.
- Like the lore and the icon, the worn look is baked in at craft time: pairs fused
  before v0.4.0 still wear as a plain chestplate.

### Durability & flight are native

The `minecraft:glider` component (added in 1.21.2) gives the chestplate elytra-style
gliding: it drains 1 durability/sec while gliding and refuses to glide at
`damage >= maxDamage - 1`, so gliding can never fully destroy it (survives at 1, like
an elytra). Armor/combat durability is the normal netherite-chestplate behaviour.
**No durability code is written or overridden.** Firework rockets boost a
glider-component chestplate exactly as they boost an elytra (the boost logic keys off
the glider component / gliding state, not the elytra item).

### One-way

There is intentionally no recipe to split Wither Wings back into a chestplate + elytra.

## Module: Scooter

**Goal:** one unique, named companion dog: a bag of treats summons him and calls him,
he comes when his name is yelled, and he does tricks when his owner or a friend talks
to him in chat.

### No in-game reveal

The module must be invisible in game until he is summoned. So: it is not in
the `/gremlins` module list (`gremlinsCommandReportsVersionWithoutPermissions` fails if
the output contains "scooter"), `fabric.mod.json` `name`/`description` do not mention
it, the treats and the collar are in no creative tab and have no recipe, there are no
advancements, toasts or join messages, and nothing naming him is logged by this mod at
INFO or above. The bag is called "Dog Treats" and nothing about it names him. Assets,
lang and code are fine because they only show once he exists.

`fabric.mod.json` has **no `contact` block**. A mod list (Mod Menu, a launcher) shows
those links next to the name and description, and the project's pages describe him, so
a homepage or sources link would put a description of him one click away.
`theModsOwnDescriptionNeverNamesHimOrLinksAnywhere` reads the metadata back from the
loader and fails if the name or description names him or if any contact link exists.

Before he exists, nothing the mod does puts words in front of a player: a yell or a
trick phrase with no dog, a summons that fails, a bag or a speaker on cooldown, and
(once he exists) a stranger's bag, call, yell and tricks send no chat message and no
action-bar or title text. The tests check the packets the player was sent for each.

All registered, synced and saved IDs are neutral, because Fabric's registry-mismatch
disconnect screen lists missing IDs and command completion lists item and sound IDs:
items `gremlins:dog_treats` and `gremlins:red_collar`, sounds `gremlins:entity.wolf.yap`
and `gremlins:entity.wolf.grumble` (files under `sounds/entity/wolf_extra/`), wolf
variant `gremlins:wheaten`, attachments `gremlins:pet_state`, `gremlins:pet_call`,
`gremlins:bag_rattle` and `gremlins:command_cooldown`, entity tag
`#gremlins:chased_by_pet`, saved data `pet_record`, textures
`textures/entity/wolf/wheaten*.png` (the hat is `wheaten_hat_baby.png`). Only Java class
names and the lang value "Scooter's Collar" still say his name. No startup log line
mentions him, and the three warnings this mod can log about a call (he did not load, he
has no known position, another dimension refused him) say "the recorded pet".
`registeredIdsNeverNameHim` enforces the IDs.

Known op-only leaks, accepted: the op subcommands under `/gremlins gift` are `reset`,
`friend`, `unfriend` and `hat` (an op's tab completion shows them), and their feedback
says "Dog Treats", "friend", "Hat on"/"Hat off" and "pet"; only the reset's feedback
names him ("Forgot the recorded Scooter"), as it always did. From the server console
that feedback is printed at INFO. None of it is broadcast to other operators, and both
items are in `#c:hidden_from_recipe_viewers`, so recipe viewers (JEI, REI, EMI) skip
them. Summoning him tames a wolf, which grants vanilla's "Best Friends Forever"
advancement if the owner lacks it; that happens as he appears.

More of the same kind, all seen only by an operator or whoever reads the server
console:

- **Vanilla's own log lines name him**, since they print the entity and he has a custom
  name: `Named entity Wolf['Scooter'/...] died: ...` at INFO when he dies (only `/kill`
  does that), and `UUID of added entity already exists: Wolf['Scooter'/...]` at WARN
  when a level refuses him (a refused summons, or a refused crossing between
  dimensions). Both come after he has existed or as he is being made.
- **The collar's display name** ("Scooter's Collar") is shown to an operator who
  `/give`s themselves `gremlins:red_collar` before he exists, in the give feedback and
  on the item. No command of this mod hands the collar out, and the bag never names him.
- **A command block that ran `/gremlins gift reset`** keeps the feedback ("Forgot the
  recorded Scooter") as its Previous Output for anyone who can open it (operators in
  creative mode).

### Dog Treats, the collar and the one-per-world rule

`gremlins:dog_treats` ("Dog Treats"; stack size 1, never used up, renamable in an anvil
like any item) has no recipe; ops give a bag with `/gremlins gift [player]` (permission
level 2, on the `gift` node so bare `/gremlins` stays open). The give is never refused:
any number of bags may exist and anyone may hold one. The 16x16 icon is a kraft-paper
bag with a bone printed on it.

Shaking the bag (using it, in the air or on a block) puts the item on a 40-tick
cooldown for that player, swings the arm and rattles: vanilla's
`item.bundle.drop_contents`, heard by everyone nearby, twice, the second 4 ticks later
and a little higher (`DogTreatsItem`; the second rattle is played from `inventoryTick`
off a transient stamp on the player, `gremlins:bag_rattle`). Spectators and the dead cannot use it.
Then, on the server (`DogTreatsItem.shake`):

1. **No Scooter recorded:** he is summoned, tamed to the shaker whoever they are, at a
   spot some way off (see "The spot" below), barks, runs to them and sits.
2. **He does not listen to the shaker** (below): nothing more. The bag has rattled.
3. **He is within 4 blocks, or within the shaker's reach for a click**
   (`isWithinEntityInteractionRange`; a creative player's reach is 5 blocks and it is
   measured from the eyes to his hitbox, so he can be clicked from further than 4
   blocks feet to feet), loaded, in the same dimension: a treat. Vanilla's taming
   hearts (`EntityEvent.TAMING_SUCCEEDED`) and one bark at pitch 1.3. Nothing else
   changes: a sit stays a sit. So a click on him is always a treat, never a call.
4. **Otherwise:** he is called to the shaker (see "Calling and coming").

No other wolf reacts to the bag in any way.

**Holding the bag out to him** (right-clicking Scooter himself with it) is a shake like
any other. Vanilla would take the click first: `Wolf.mobInteract` toggles a tamed
wolf's sit for its owner and consumes the click, so the bag would never be used and his
owner could not give him a treat that way. `WolfMixin` returns `PASS` from
`mobInteract` when the wolf is Scooter and the hand holds Dog Treats (a renamed bag is
the same item), for anyone, so the click falls through to the item's `use`: a treat up
close, and a sit stays a sit. With anything else in hand, and for every other wolf with
or without the bag, the click is vanilla's.

The off hand's click passes too while the **main hand** holds the bag. When a use
passes, the game tries the click again with the other hand, and the bag's use passes
while it is on its cooldown: a second click, or a held button, would otherwise reach
vanilla through the off hand and toggle his sit every few ticks, or dye his collar with
a dye held there. With the bag in the **off hand** nothing is changed for the main
hand, which goes first as it does over any off-hand item: his owner's click sits or
stands him (or uses what the main hand holds), and the bag is reached only when vanilla
lets the main hand's click through: for anyone but his owner, and for his owner only
with a dye of the colour his collar already is.

`gremlins:red_collar` ("Scooter's Collar"; stack size 1, rare), the first way to summon
him, is still registered and works as it did, but no command hands it out; an op can
`/give` it. Using it spawns Scooter at the user's feet facing their way, tamed to them,
sitting, and consumes the collar. While a Scooter is recorded it only shows "Scooter is
already here" on the action bar and is not consumed.

### The record

`ScooterRecord` is `SavedData` on the overworld (`data/gremlins/pet_record.dat`;
data-fix type null, which Fabric API allows). Once he is summoned it holds:

| Field | What |
|---|---|
| `pet` | his UUID; it is what stops a second summons |
| `owner` | his owner's UUID, read off him when he is recorded and whenever he is seen |
| `last_seen` | the dimension and block he was last seen at |
| `friends` | UUIDs of the players, besides his owner, he listens to |
| `retired` | UUIDs of Scooters reset while they were not loaded (see "Reset") |

Every field but `pet` is optional and read leniently, so a 0.5.0 record (a UUID only)
still loads, and a field that cannot be read is dropped without losing the rest. Such a
record has no owner until he next loads; a loaded Scooter is asked directly whose he
is, so that only matters for calling him while he is unloaded.

`last_seen` is kept current cheaply: when he is recorded or moved by this code, every
100 ticks while he is loaded (`Scooter.RECORD_REFRESH_TICKS`, from the wolf's own
tick), and on Fabric's `ServerEntityEvents.ENTITY_UNLOAD`, so it is where he was saved.
The record marks itself dirty only when something changed.

The record is set (and a collar consumed) only once the level has accepted the new
wolf (`addFreshEntity` returned true). When he dies (only `/kill` can do it) an
`AFTER_DEATH` listener clears his UUID, owner, position and friends if the UUID
matches, so the next shake summons a new one.

The `gremlins:pet_state` attachment codec is lenient: an unknown trick, a missing
start tick or a missing or unreadable hat flag reads as its default, and the network
codec maps an out-of-range trick id to NONE, so a bad save or packet can never drop
the marker.

### Who he listens to

Only his owner and his friends (`ScooterCall.listensTo`: the wolf's own owner check
when he is loaded, else the record's owner, or anyone in the record's friends). Ops
manage friends with `/gremlins gift friend <player>` and
`/gremlins gift unfriend <player>`. The argument is vanilla's game-profile argument
(as `/op` and `/whitelist` use), so it takes the name of any player the server knows,
online or not, or a selector that finds players; a name the server cannot resolve fails
with vanilla's "That player does not exist". It must come to exactly one player ("Name
one player" otherwise), and the commands fail with "No pet is recorded" when there is
no Scooter. Only someone he listens to can give him a treat,
call him with the bag or the yell, or command a chat trick. For anyone else the bag
still rattles and swings, and he does not react at all: no bark, no faint bark, no
cooldown. The one exception is the first shake in a world with no Scooter: it summons
him for whoever shakes, and makes them his owner.

### Calling and coming

A call (`ScooterCall.call`) from someone he listens to, in this order (a dead or
spectating caller is ignored outright: nobody he could go to):

- **Mid flop or roll:** ignored. Lying down is ended by a call.
- **On a lead:** he stays and barks once. Only his owner can put him on one, so a lead
  is his owner's say.
- **Riding something:** he gets off (`stopRiding`) and the call goes on. Anyone can
  push him into a boat or a minecart, so a vehicle must not be a way to keep him.
- **Loaded, in the caller's dimension, within 24 blocks:** he runs from where he is.
- **Loaded but further, or in another dimension:** he is moved to a spot near the
  caller (below) by the same `Scooter.relocate` the void rescue uses (a
  `TeleportTransition` across dimensions, which keeps his UUID and attachments and so
  the record), and runs the rest. Vanilla removes him from the dimension he leaves
  before the other one takes the copy, and says nothing if it refuses it (his UUID is
  already known there), so `relocate` checks that the target level really holds him and
  logs one WARN if not ("the recorded pet could not be placed in ..."). Nothing is
  respawned: the record still names him, and a reset starts over.
- **Not loaded:** his last known chunk is loaded with a chunk ticket and the call waits
  for him (`ScooterCall.tickFetch`, once per server tick). The ticket is vanilla's
  `TicketType.PORTAL` with radius 3: it loads and ticks entities, keeps an otherwise
  empty dimension running, and expires by itself after 300 ticks, so this code never
  removes it (removing it could take a real portal's ticket with it). Entities load
  some ticks after their chunk, so the wait polls for his UUID for up to 100 ticks,
  then calls him as above. If he never appears the call is dropped with one WARN line
  ("the recorded pet did not load at ..."); nothing is respawned and the record is
  kept. A second call while one is waiting only changes who he will go to. The wait
  is not saved: it dies with the server, like the ticket.
- **Not loaded, and fetches are resting:** a fetch that could not bring him (he never
  appeared, or he turned up on a lead and stayed) rests fetches for 2 minutes
  (`FETCH_COOLDOWN_TICKS`, 2400; kept in the record in memory, not saved, and cleared
  with the record). Until then a call to him unloaded places no ticket and starts no
  wait: the caller alone hears the faint bark of a yell that does not carry, from the
  direction of his last known position. So a dog who cannot be reached costs one chunk
  load and one WARN per two minutes however often he is called. The rest must not
  outlast its cause: **any call that sets him running ends it** (unleash him, call him
  once, and he can be fetched again at once), a loaded dog is called as ever while
  fetches rest, and a fetch whose caller has left or died by the time he loads starts
  no rest, since nothing was wrong with where he is.
- **No known position** (a 0.5.0 record whose dog has not loaded since): he is never
  looked for. The caller hears the faint bark from a random direction, and one WARN
  ("the recorded pet has no known position") is logged the first time only. No rest
  starts.

**The run.** `ScooterComeGoal` (priority 1: below the trick goal, above sitting,
following and the chase; move and look flags only, so he still floats) paths to the
caller every 5 ticks at the chase's sprint speed, with a 48-block path limit and four
times the usual search effort. The run's state is the attachment `gremlins:pet_call`
(caller, deadline, whether to sit on arrival, next bark, whether he was sitting when he
was called), and `ScooterCall.tick` decides how it goes, whatever his AI is doing:

- A sit order is lifted when the run starts, and remembered.
- **He barks happily all the way:** once as he sets off, then every 8 to 14 ticks
  (picked at random each time) until he arrives, his yap at pitch 1.2 to 1.4, never a
  growl. These barks are played at volume 2, so they carry 32 blocks and are heard
  from the spot he is brought to.
- He has arrived within 2 blocks of the caller. By his **owner** he stays standing (and
  follows as a tamed wolf does); by a **friend** he sits, or vanilla's follow-owner
  would take him straight back. After the **first summons** he sits.
- If he has not arrived after 10 s he hops to safe ground beside the caller and ends
  the same way. **Calling again does not put that off:** when the same caller calls
  mid-run and the call does not have to move him, the run keeps its deadline (and a
  sit it owed on arrival), so a dog who cannot get there is at his caller's side 10 s
  after the first call however often the bag is shaken. Someone else's call, or one
  that moves him, is a new run with 10 s of its own.
- If the caller logs out, dies, changes dimension or becomes a spectator, or he is sat,
  leashed or put in a vehicle, the run is dropped (`ScooterCall.abandon`) and he is
  left as he should be without it: **sitting if he was sitting when he was called, or
  if the run was to end in a sit**, standing otherwise. A flop or roll only pauses it.
- **A run does not outlive his chunk or the server.** The attachment is saved with him
  (entities are saved before Fabric's unload event fires, and an autosave or a crash
  never fires it, so the sit could not be put back at unload), and a Scooter who loads
  with a run on him has it dropped the same way in `ENTITY_LOAD`. A dog saved mid-run
  comes back sitting if he was sitting before the call. (A crossing between dimensions
  makes a new entity, which loads too: `call` reads the run before it moves him and
  starts the new one after.)

**The spot.** Where he is put for a first summons or a far call
(`ScooterCall.spotNear`): safe standing ground (the void rescue's landing rule, never
in water) 14 to 22 blocks from the player, within 6 blocks of their height, in a chunk
that is ticking entities. Of 24 random candidates the best is taken, in this order:

1. one with no line of sight from the player's eyes;
2. one outside their view, 100 degrees or more off the direction they are looking;
3. any other.

Within each, a spot he can find a path from (checked with a wolf that is never added
to the level) beats one he cannot. With no safe ground in range at all he appears at
the player's feet, as with the collar. All of these numbers are constants at the top of
`ScooterCall`.

### The yell

Chat is also how he is called by name (`ScooterTricks`, same handler, same 2 s
per-speaker cooldown, spectators and the dead ignored). His name with **two or more o's**, any case,
as a word of its own (`\bsc(o{2,})ter\b`: "SCOOOOOTER!!!" counts, "scooters" and
"scoter" do not), calls him to the speaker. The longest such word in the message
counts. It never summons: with no Scooter recorded it does nothing.

Reach is **24 x 2^(n-2) blocks** for n o's:

| o's | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 |
|---|---|---|---|---|---|---|---|---|
| blocks | 24 | 48 | 96 | 192 | 384 | 768 | 1536 | 3072 |

O's past 24 add nothing (the reach is already beyond any world's edge). The distance is
horizontal, to him or, when he is not loaded, to where the record last saw him. In
another dimension he hears a yell of **8 o's or more**, whatever the distance. The
constants are `YELL_BASE_REACH`, `YELL_MAX_OS` and `YELL_OTHER_DIMENSION_OS` in
`ScooterTricks`.

- **It carries:** he is called exactly as by the bag. If he is already within 4 blocks
  he just barks once (the "speak" trick).
- **It does not carry:** he does not come. The speaker alone hears one faint bark from
  his direction: his yap sent to that player only, 12 blocks from them towards him, at
  volume 0.8. If he is in another dimension it comes from a random horizontal direction
  at volume 0.4. No chat message, no action-bar text.

Tricks come first: the trick phrases keep their order, a message he obeyed as a trick
is never also a call ("Scooter, speak!" is a bark), and only a message no trick came of
is tried as a yell. Someone he does not listen to gets nothing, not even the faint
bark.

### Reset

`/gremlins gift reset` starts over (`Scooter.startOver`): it clears the record (his
UUID, owner, position and friends), drops a call that is waiting for him, and removes
the dog. If he is loaded he is discarded at once: no death, no death effects, and no
drops but a lead he is on. If he is not loaded his UUID goes on the record's `retired`
list; a wolf that loads (`ServerEntityEvents.ENTITY_LOAD`) carrying the Scooter marker
with a UUID on that list is queued and removed at the end of that server tick
(removing an entity from inside the load callback is not safe), and its UUID comes off
the list.

**Only a retired UUID is ever removed.** A marked wolf whose UUID is not on the list is
never touched by this code, even when the record is empty, so a lost or damaged record
file can never delete a dog; a plain wolf is never touched either. After a reset the
next first shake summons a new Scooter (a new UUID) owned by whoever shakes.

### What makes a wolf Scooter

He is a vanilla `Wolf` with the puppy (baby wolf) body. Fresh Animations replaces
only the adult wolf model, not the baby one, so he renders with vanilla's
`BabyWolfModel` whether or not that pack is loaded, and the hair planes (below) line
up with it. The marker is the Fabric data attachment
`gremlins:pet_state` (`ScooterState`: current trick, its start game time, and whether he
wears his hat), persistent and synced to every client. Every Scooter behaviour checks it; no other wolf changes.
`Scooter.makeScooter` sets everything else:

- **Puppy body, for good:** `setBaby(true)` plus vanilla's age lock (set through the
  `AgeableMobAccessor` invoker). `AgeableMobMixin` keeps it that way for Scooter: the
  golden dandelion (vanilla's age-lock toggle) does nothing to him and is not used up,
  `setAgeLocked(false)` is ignored, and any `setAge` to adult age is ignored, so growth
  ticks, feeding age-ups and `setBaby(false)` all leave him a puppy.
- **Look:** wolf variant `gremlins:wheaten` (`data/gremlins/wolf_variant/wheaten.json`)
  with an empty `spawn_conditions`, so variant selection never picks it. The baby
  assets `textures/entity/wolf/wheaten{,_tame,_angry}_baby.png` (32x32,
  `BabyWolfModel` layout) are what he wears. The adult assets
  `wheaten{,_tame,_angry}.png` (64x32, vanilla wolf layout, with eyes also in the
  off-face spot Fresh Animations uses for blinking) stay for completeness; he never
  uses them while he is age-locked. Sound set: vanilla `cute` (ambient, hurt and so
  on); his own bark and growl are separate events, below. Collar: red.
- **Size:** `minecraft:scale` base **1.1** on the puppy body (`Scooter.SCALE`, the one
  place to tune it). Attribute bases are saved with the entity. The trick pose numbers
  are in model pixels inside the entity-scale transform, so they scale with him and
  need no change when the scale does.
- **Long hair (client only):** `ScooterFurLayer`, a render layer on the wolf renderer
  registered through Fabric's `LivingEntityRenderLayerRegistrationCallback`, draws
  `ScooterFurModel`: 15 zero-thickness cuboids hung off the baby wolf's head, body,
  legs and tail, textured with `wheaten_fur_baby.png` (64x64, partial alpha) in the
  `entityTranslucent` render type, because the bangs over his eyes are partly
  see-through. The model is a `BabyWolfModel` with the same part names and pivots, so
  the inherited `setupAnim` poses the hair exactly like the body (walking, sitting,
  head turns, tail), and it is drawn inside the same pose stack, so tricks move it too.
  It draws only when the render state is marked as Scooter (`ScooterPose.IS_SCOOTER`,
  set for every wolf by `WolfRendererMixin`), he has the puppy body, and he is not
  invisible. The plane coordinates come from the approved preview's `fur.json`
  ("baby" set) and are hard-coded in `ScooterFurModel`.
- **Santa hat (client only to draw, server to decide):** the state's `hat` flag is true
  for every newly summoned Scooter (bag or collar), false in a save from before it
  existed, and kept through every trick (`ScooterState.withTrick`/`idle` rewrite the
  trick and nothing else). Ops flip it with `/gremlins gift hat on` and
  `/gremlins gift hat off`, which need him loaded ("The recorded pet is not loaded"
  otherwise). `ScooterHatLayer` draws `ScooterHatModel` on the same terms as the hair
  (Scooter only, puppy body only, hidden while invisible) while the flag, copied into
  the render state as `ScooterPose.HAT`, is set. The hat is six cuboids on the baby
  wolf's **head** part, so it turns with his head and follows every trick pose: a white
  brim, three red tiers stepping in and back, a dark red tip drooping to one side and a
  white pom-pom. It sits on top of his head and covers his ears. **Every number is in
  `ScooterHatSpec`** (cuboids in head-part space, their texture offsets, the texture
  path and size); the model is built from that list alone. The texture
  `wheaten_hat_baby.png` (64x16) is flat colour per cuboid (red `#c0281f`, dark red
  `#8f1c16`, white `#f4f1ea`) with a few percent of per-pixel shading, drawn opaque in
  `entityCutout`.
- **Invulnerable:** `setPermanentlyInvulnerable(true)` (26.3 renamed `setInvulnerable`).
  Vanilla still lets creative-mode players hurt invulnerable entities, so
  `EntityMixin` makes `isInvulnerableToBase` true for Scooter against anything that
  does not bypass invulnerability, and the void rescue below catches out-of-world
  damage, so `/kill` is the only way he dies.
  Creative players are otherwise trusted: one could craft a spawn egg whose entity
  data carries the attachment and so clone him.
- **Never breeds:** `AnimalMixin` makes `canFallInLove` false and cancels `setInLove`;
  `WolfMixin` makes `canMate` false when either wolf is Scooter, and makes
  `getBreedOffspring` return null when either parent is him (a wolf spawn egg used on
  him calls it directly). No puppy can inherit the variant. Feeding still heals him.

- **Leash:** only his owner can leash him. `WolfMixin` overrides
  `canHaveALeashAttachedTo`: the entity must be his owner, or his owner must already
  hold the lead (so the owner can still tie him to a fence or pass the lead to a mob).
  Otherwise a stranger could lead him away, or into the void.
- **Void:** out-of-world damage bypasses invulnerability, so `LivingEntityMixin`
  intercepts `onBelowWorld` for him and `Scooter.rescueFromVoid` moves him, unhurt, to
  the first safe destination of: (1) solid ground below his owner, if the owner is in
  the server's player list, alive, not a spectator, in the same dimension and not below
  the world (if the owner is high above the ground, gliding or flying, the surface
  search below is run round the owner instead); (2) the world spawn in its own dimension (normally the overworld, so out
  of the End or the Nether he crosses over with a `TeleportTransition`), on solid
  ground in the spawn column or up to 8 blocks round it; (3) the overworld spawn the
  same way. A landing is ground he can stand on (a colliding block below, or a block
  shorter than a full block in his space, such as farmland, a slab, a carpet or snow,
  which he stands on top of) with clear, lava-free space above. The owner search starts
  in the block the owner's body is in and each sky-open column is searched only 4
  blocks below its top, so a blocked column moves on to the next one and he never ends
  up in a cave under the owner's base or the spawn point; in a ceiling dimension each
  column is searched from below the roof, so never on the Nether roof. Never back over
  the void, so no rescue loops. Powder snow is never a landing (it reports no collision
  when checked without an entity). Only a world with no
  ground at all near spawn gets the bare spawn point. A lead he was on is removed and
  dropped as an item where he lands (not into the void). `/kill` (generic kill) is
  unaffected and still kills him, which clears the record.
- **Tricks in water:** `ScooterTrickGoal` holds only the move and look flags, so
  vanilla's `FloatGoal` (jump flag) keeps him afloat during a flop or roll.
- **Collar on the client** returns `CONSUME` (no swing); the server's
  `SUCCESS_SERVER` swings the hand on success, so a refused collar shows no swing.

Otherwise vanilla tame behaviour: follows, teleports, sits on the owner's right-click.

### Chat tricks

`ServerMessageEvents.CHAT_MESSAGE` calls `ScooterTricks.onChat`. It is already on the
server thread: vanilla hands the signed message to a `FutureChain` whose executor is
the server. His owner or a friend (see "Who he listens to") in the same level within
16 blocks can command him, except spectators; anyone else is ignored. Each speaker
gets at most one obeyed command per 2 s. The cooldown stamp
(the server tick count of the last obeyed command) is a non-persistent attachment on
the player entity, so it dies with the entity and the server; a JVM-wide map once
outlived the integrated server and blocked every command after a second singleplayer
world was opened. A stamp later than the current tick counts as expired. The message
is lower-cased and matched anywhere, with word boundaries ("unspeakable" is not
"speak"); the
first phrase in this order that matches, and whose condition holds, wins:

| Phrase | Effect |
|---|---|
| bang bang | needs the speaker looking at him (eye-line within 15 degrees of his centre, or hitting his box inflated by 0.3, with line of sight): flops onto his back, holds, rolls on round to his feet |
| roll over | one full roll about his long axis |
| lie down | lies flat; kept in place by the vanilla sit order but drawn standing-and-lowered, not sitting |
| speak | barks once (`gremlins:entity.wolf.yap`: three recordings of his own bark) |

There are deliberately no chat commands to sit or stand him: "sit", "stay", "up" and
"come" do nothing. Sitting and standing are vanilla's owner right-click only. Calling
him is the bag or his name (above).

Bang bang and roll over end lying when they start, but keep a sit order, so a dog who
was sitting is sitting again when the trick ends (the renderer draws the trick, not
the sit, meanwhile). While one plays, only
another bang bang or roll over gets through. Lying ends on a flop or roll, or the
owner's right-click (the tick sees the sit order gone, clears the sitting pose, which
vanilla's sit goal would leave set if it never started, e.g. off the ground), and he
then gets up over 0.3 s. Barking does not get him up. Tricks are server-authoritative; clients only draw
the synced state. A `ScooterTrickGoal` at priority 0 takes the move/look/jump flags
during a flop or roll so he holds still.

**Drawing the poses.** `WolfRendererMixin` copies the trick and its elapsed ticks (plus
the partial tick, so motion is smooth) into the render state through Fabric's
`RenderStateDataKey`; `LivingEntityRendererMixin` applies `ScooterPose` at the end of
`setupRotations`, after the body-yaw rotation and inside the entity-scale transform.
Pose-stack transforms apply before the model, so they stack on top of an EMF model's
own animation, as vanilla's death tip-over and upside-down flip do. Rolls turn about
his long (Z) axis around a pivot 5 px up, dropping up to 3 px when on his side or
back; lie down lowers him 3 px so the legs sink into the floor (numbers for the puppy
body). Every number (pivot,
drops, angles, timings, easing) is in `ScooterPoseSpec`, shared with the server for
trick durations; `poseCurvesHitTheirKeyFrames` pins the key frames.

### Chasing rabbits

`ScooterChaseGoal` (priority 5, just above follow-owner). Only rabbits are tagged
`#gremlins:chased_by_pet`; 26.3 has no squirrel. Tamed pets would be skipped at
runtime if the tag ever grows.

He chases as if he can't stop. Whenever he is free (not sitting, lying or mid-trick,
not leashed) with his owner within 24 blocks and sees a rabbit within 12 blocks, he
growls (`gremlins:entity.wolf.grumble`) and sprints after it at speed 1.7. Once within
2 blocks he does not stop: every few ticks he darts to a new point on a 1.8-block
circle round it, with excited hops. All the while he barks every 0.5-1.2 s, with a
growl instead of a bark every 3-5 s; the sounds are played on the server, so everyone
nearby hears them. There is no time limit: he keeps on while the rabbit stays within
16 blocks and his owner within 24. When he loses it (or is sat by his owner, lies down or does
a trick) he rests 3 s and will go again. Past 24 blocks from his owner he lets go, and
vanilla follow and teleport bring him back.

`canUse` is throttled like vanilla's target goals (a 1-in-5 roll per tick), and only
the nearest three candidates are ray-cast for line of sight. Tests call the
unthrottled `canStart`. The goal only moves him and makes noise.

### He never harms anything

Scooter attacks nothing, ever. Every vanilla wolf target goal (owner hurt by, owner
hurt, hurt by, the untamed random target, skeletons, angry-at-player) works by calling
`Mob.setTarget`, and the melee and leap goals need a target, so `MobMixin` refuses him
any non-null target, which neutralises them all without touching other wolves' goals.
`WolfMixin` refuses him an anger timer or anger target, so he is never angry, and as a
backstop `MobMixin` makes his `doHurtTarget` return false without dealing damage.
Tests check, each against a plain-wolf control, that he does not go for a mob that hurts
his owner, does not join his owner's fight, does not retaliate when hit, and cannot be
made to target, anger or bite, and that a rabbit chased for 11 s is unhurt.

### Sounds

`assets/gremlins/sounds.json` defines `gremlins:entity.wolf.yap` (three recordings
of his bark, `sounds/entity/wolf_extra/yap1-3.ogg`) and `gremlins:entity.wolf.grumble`
(`sounds/entity/wolf_extra/grumble.ogg`, cut from a CC0 recording credited in README; one
file, so swapping the cut is a copy). Both are used heavily while he chases.
Their subtitles reuse vanilla's `subtitles.entity.wolf.bark` and `.growl`, so no
subtitle names him. Bark pitch 0.9-1.1, growl 0.95-1.05 (`ScooterPoseSpec`); the happy
bark for a treat is 1.3 and the barks on a run 1.2-1.4 (`ScooterCall`). The bag's
rattle is vanilla's `item.bundle.drop_contents`; the mod adds no sound for it.

### Tests

Server tests (in `./gradlew build`): `ScooterGameTests` (the dog himself, tricks, the
chase, the collar and the commands), `ScooterCallGameTests` (the bag, the summons,
calling and coming, the fetch) and `ScooterRulesGameTests` (who he listens to, the
barks on a run, the spot's order of preference, reset, the hat, the yell). Client
tests (`./gradlew runClientGameTest`): `ScooterClientGameTest` (screenshots and the
layer rules) and `ScooterChatClientGameTest` (real chat, and a real right-click on him
with the treats in hand: the client answers an entity click before the server does, so
only that shows the click gets through to the bag).

Server tests run in parallel in one world, so the logic takes the `ScooterRecord` it
works on as a parameter and each test passes a record of its own. Only tests that need
the world's own record touch it: the commands test in the default batch, and the real
use path, the fetch and the reset through the server's hooks, each of which has a test
environment of its own (`data/gremlins-test/test_environment/`), which gives it a batch
to itself. The test world, record file included, is kept between runs, so those tests
empty the record (retired list too) before they start. Tests
that make a Scooter use `padding = 10` to sit more than 16 blocks apart; tests that
call him from afar use a 32-block padding and build their own floor.

Covered directly: the first summons and its spot (range, out of sight behind built
cover, behind the player on open ground, a walkable spot over a sealed pocket, a
hidden spot he cannot walk from over an open one he can, the feet fallback), the run and both ways it ends, the happy barks and their timing, owner
against friend against stranger for the treat, the call, the yell and every trick, the
bag held out to him through the real interact path (owner and stranger, plain and
renamed bag, with an empty hand and a plain wolf as controls), calling again mid-run
(the deadline holds), every way a run is dropped and how it leaves him, a run saved
with him and dropped as he loads, a dead player's bag, call, yell and tricks, a
vehicle against a lead, the rest from fetching (it starts for a dog who never loaded
or was found on a lead, not for a caller who left or a record with no position, and
ends when a call sets him running) and its faint bark and single warning, a second
click while the bag cools down (with a dye in the off hand), a treat from within a
creative player's reach, a refused crossing
between dimensions and its warning, friends named by a known offline player's name and
by selector, the silence of every path before he exists (no chat, action-bar or title
packet), the mod's metadata, a
call across dimensions (the End), a call to a dog in a chunk that is really unloaded
(through the ticket), a call that never finds him, the reset with a loaded dog and
with a really unloaded one, the retired-list safety rule, the yell's reach table and
its boundaries, and the hat flag through every trick. Not covered by a server test:
the Nether as the other dimension, a server restart between a reset and the retired
dog loading (the list's save format is covered, the restart itself is not), a friend
command naming a player the server cannot resolve (the test server resolves every
name, so vanilla's own failure cannot be provoked there), and anything drawn (the
hat's look is the client test's screenshots).

## Utility: the `/gremlins` command

Not a gameplay module — a **tracer bullet**. `GremlinsCommand` registers `/gremlins` via
Fabric's `CommandRegistrationCallback`; it prints
`Gremlins v<version> — modules: <list>` to whoever ran it and does nothing else.

Design constraints, deliberate:

- **Zero gameplay impact** and **no permission gate** (any player can run it) — it exists
  only to answer "is the mod actually loaded on the server, and which version?".
- The version is read at runtime from the mod's own metadata rather than a constant, so a
  stale jar can never report a version it isn't.
- Non-player sources (the dedicated-server console) are handled; the command never
  assumes a player.
- The module list is a single `List<String>` constant — a new module is one added line.
  Scooter is deliberately left out (no in-game reveal).

## Planned future modules

- **Warden safe-zone** (reward likely **"Warden's Eyes"**): a Warden-gated mod that
  establishes a protected zone. **Needs Java** — it hooks explosion handling to cancel
  damage inside the zone; not expressible as a datapack.
- **Shared / team Ender Chest**: a team-wide shared inventory, separate from the normal
  per-player ender chest.

Both are unstarted; captured here so the intent persists.
