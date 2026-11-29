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

**Goal:** one unique, named companion dog: a collar item summons him, and he does
tricks when players talk to him in chat.

### No in-game reveal

The module must be invisible in game until the collar is handed over. So: it is not in
the `/gremlins` module list (`gremlinsCommandReportsVersionWithoutPermissions` fails if
the output contains "scooter"), `fabric.mod.json` `name`/`description` do not mention
it, the collar is in no creative tab and has no recipe, there are no advancements,
toasts or join messages, and nothing naming him is logged at INFO or above. Assets,
lang and code are fine because they only show once he exists.

All registered, synced and saved IDs are neutral, because Fabric's registry-mismatch
disconnect screen lists missing IDs and command completion lists item and sound IDs:
item `gremlins:red_collar`, sounds `gremlins:entity.wolf.yap` and
`gremlins:entity.wolf.grumble` (files under `sounds/entity/wolf_extra/`), wolf variant
`gremlins:wheaten`, attachments `gremlins:pet_state` and `gremlins:command_cooldown`,
entity tag `#gremlins:chased_by_pet`, saved data `pet_record`. Only Java class names,
wolf texture file names (paths inside the synced variant data, never displayed) and
the lang value "Scooter's Collar" still say his name. No startup log line mentions
him.

Known op-only leak, accepted: giving the collar
from the server console prints the INFO feedback line "Gave Scooter's Collar to
<player>" to the console. To keep the rest quiet, the op subcommand is named
`/gremlins gift`, its feedback (give and reset) is never broadcast to other operators,
and the collar is in `#c:hidden_from_recipe_viewers`, so recipe viewers (JEI, REI,
EMI) skip it. Summoning him tames a wolf, which grants vanilla's "Best Friends
Forever" advancement if the owner lacks it; that happens after the handover.

### Scooter's Collar and the one-per-world rule

`gremlins:red_collar` ("Scooter's Collar"; stack size 1, rare) has no recipe; ops give it with
`/gremlins gift [player]` (permission level 2, on the `gift` node so bare
`/gremlins` stays open). Using it, in the air or on a block, spawns Scooter at the
user's feet facing their way, tamed to them, sitting, named "Scooter", and consumes
the collar.

`ScooterRecord` is `SavedData` on the overworld (`data/gremlins/pet_record.dat`, an
optional UUID; data-fix type null, which Fabric API allows). Once he is summoned it
holds his UUID: a further collar only shows "Scooter is already here" on the action
bar and is not consumed, and the give command refuses. The record is set, and the
collar consumed, only once the level has accepted the new wolf (`addFreshEntity`
returned true). When he dies (only `/kill` can do it) an `AFTER_DEATH` listener clears the
record if the UUID matches, so a new collar works. `/gremlins gift reset` clears it by
hand; it does not remove any entity, so after a reset with the old dog still alive the
next collar makes a second one.

The `gremlins:pet_state` attachment codec is lenient: an unknown trick or a missing
start tick reads as idle, and the network codec maps an out-of-range trick id to NONE,
so a bad save or packet can never drop the marker.

### What makes a wolf Scooter

He is a vanilla `Wolf` with the puppy (baby wolf) body. Fresh Animations replaces
only the adult wolf model, not the baby one, so he renders with vanilla's
`BabyWolfModel` whether or not that pack is loaded, and the hair planes (below) line
up with it. The marker is the Fabric data attachment
`gremlins:pet_state` (`ScooterState`: current trick and its start game time), persistent
and synced to every client. Every Scooter behaviour checks it; no other wolf changes.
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
  `scooter{,_tame,_angry}.png` (64x32, vanilla wolf layout, with eyes also in the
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
  legs and tail, textured with `scooter_fur_baby.png` (64x64, partial alpha) in the
  `entityTranslucent` render type, because the bangs over his eyes are partly
  see-through. The model is a `BabyWolfModel` with the same part names and pivots, so
  the inherited `setupAnim` poses the hair exactly like the body (walking, sitting,
  head turns, tail), and it is drawn inside the same pose stack, so tricks move it too.
  It draws only when the render state is marked as Scooter (`ScooterPose.IS_SCOOTER`,
  set for every wolf by `WolfRendererMixin`), he has the puppy body, and he is not
  invisible. The plane coordinates come from the approved preview's `fur.json`
  ("baby" set) and are hard-coded in `ScooterFurModel`.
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
the server. Any player in the same level within 16 blocks can command him, except
spectators; each speaker gets at most one obeyed command per 2 s. The cooldown stamp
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
"come" do nothing. Sitting and standing are vanilla's owner right-click only.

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
subtitle names him. Bark pitch 0.9-1.1, growl 0.95-1.05 (`ScooterPoseSpec`).

### Tests

`ScooterGameTests` (server, in `./gradlew build`) and `ScooterClientGameTest` (client,
`./gradlew runClientGameTest`, screenshots only). Server tests run in parallel in one
world, so only one test touches the world record, and tests that make a Scooter use
`padding = 10` to sit more than 16 blocks apart.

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
