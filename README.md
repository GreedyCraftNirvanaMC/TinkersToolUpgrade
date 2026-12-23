# Tinkers Tool Upgrade

<img src="src/main/resources/tinkerstoolupgrade-logo.png" alt="Tinkers Tool Upgrade logo" width="192">

A Minecraft **1.21.1 / NeoForge** port of boni's MIT-licensed **Tinkers Tool Leveling**, for TinkersNirvana. Optional TinkersArmoryNirvana integration adds progression to modular armor.

## Installation

Use Java 21 and NeoForge 21.1.265 or newer. TinkersNirvana 1.21.1-1.0.8 requires NeoForge 21.1.268 or newer. Install this mod on both the client and server, together with:

- **TinkersNirvana 1.21.1-1.0.5+** (`tconsnirvana`), required.
- **TinkersArmoryNirvana 1.21.1-1.0.12+** (`conarm`), optional.

Neither dependency is bundled. Importing Forge 1.12.2 worlds/item NBT is not supported.

## Progression

- Effective survival-mode block breaking grants 1 XP per block, including native area mining. Mature crop harvesting with a kama/scythe also counts. Canceled or unsuccessful actions do not award XP.
- Successful tilling and path creation grant 1 XP. Simulation queries do not count.
- Melee attacks, special ammunition and thrown shurikens earn credit for health lost by the target. Absorption and overkill grant no damage credit. For example, a 12-damage hit on a target with 1 health left earns 1 XP. The target tracks each player's contribution per tool until it dies. Totems and canceled deaths do not settle rewards. The tool must still be uniquely identifiable in that player's inventory.
- Blocking with a supported tool awards XP based on blocked damage; successful battlesign projectile reflections also count.
- Every equipped, initialized, unbroken modular armor piece receives XP from actual health damage. This is an addon policy; damage fully prevented by armor does not award armor XP.
- Each upgrade grants exactly **one extra modifier slot** through public dependency APIs. Materials, installed modifiers, other addons' rewards and inventory contents are preserved.
- Item XP and identity persist and synchronize. Armor uses the namespaced extension API. Tool levels use `ToolUpgradeApi`; XP uses a separate data component, avoiding per-hit changes to tool material data.
- Level names, XP tooltips, messages and the original level-up chime are included. Original translations are retained with English fallback for new text.

Creative/spectator gameplay and broken equipment do not earn XP. One grant can award multiple upgrades. A configured level cap is exact; lowering it never revokes existing slots. Integer overflow is prevented. Rejected upgrades do not consume their XP cost.

Initial modifier slots are configured by TinkersNirvana itself (`tools.initialModifierSlots`). This addon only supplies upgrade rewards.

Bow/crossbow hits faster than 0.4 blocks/tick grant the actual launcher 5 XP per second of its saved full draw time, rounded up. The launcher still earns this reward when absorption hearts prevent all health loss. Ordinary arrows, Tinkers arrows/bolts and split projectiles use `ToolRanged.launcherFor`, including after switching the held item or saving/loading the projectile. Missing source/identity records, ambiguous copied identities and equipment no longer in the shooter's inventory are rejected. No XP is written into projectile snapshots.

## Configuration

NeoForge creates `serverconfig/tinkerstoolupgrade-server.toml` in each world and synchronizes it to clients. Put a template in `defaultconfigs/` for new worlds.

| Setting | Default | Meaning |
| --- | --- | --- |
| `general.maximumLevels` | `-1` | Maximum level; `0`/`-1` means unlimited |
| `general.levelUpMessages` | `true` | Upgrade messages |
| `general.levelUpSounds` | `true` | Upgrade chime for its owner |
| `experience.defaultBaseXp` | `500` | First-upgrade tool cost |
| `experience.levelMultiplier` | `2.0` | Subsequent cost multiplier; minimum 2 |
| `experience.baseXpForItems` | Four area tools at `4500` | Entries such as `tconsnirvana:tools/hammer=4500` override costs |
| `experience.armorBaseXp` | `500` | First-upgrade armor cost |
| `experience.armorXpMultiplier` | `1.0` | XP per point of actual damage, per equipped piece |

The first cost is the base XP; each subsequent cost multiplies the previous one and rounds down, preserving the original order. Costs saturate at the signed 64-bit limit. Existing XP and rewards survive configuration changes. Armor slot totals remain subject to the armory API's validation limits.

Existing `tconstruct:` item overrides still apply to the corresponding `tconsnirvana:` items when no installed mod claims the `tconstruct` ID. The current ID takes precedence, followed by the full legacy ID and then the old short form such as `tconstruct:hammer`.

## Command

`/levelupTool [xp]` requires permission level 4 and supported equipment in the main hand. Without an argument, it grants enough XP for the next upgrade; otherwise it grants the supplied positive amount. Works with tools and assembled modular armor, including a creative administrator. Broken equipment and level limits still apply.

## Building

Build both dependency projects first using Java 21. Put the checkouts alongside this one, or provide absolute JAR paths:

```powershell
.\gradlew.bat build -PtinkersNirvanaJar=C:/path/to/TinkersNirvana.jar -PtinkersArmoryNirvanaJar=C:/path/to/TinkersArmoryNirvana.jar
```

The default development versions are TinkersNirvana 1.21.1-1.0.8 and NeoForge 21.1.268. Default paths are in `build.gradle`. Both JARs are required to compile the optional integration. `-PwithoutArmory` omits armory from development runtime while retaining compile-time API access. `runClient` and `runServer` use the same properties. Output is in `build/libs/`; dependencies, game files and local paths are not committed.

## Verification

`build` runs 10 overflow/rounding boundary checks. For targeted server logic verification, run `runServer -PverifyRanged` with the same dependency paths. The fixture uses a separate `run-ranged-checks` directory and checks melee and ranged damage, overkill, absorption, nested hits, item XP overrides and optional armor progression with fake players. It shuts the server down automatically. Use a local `server.properties` with `server-ip=127.0.0.1` and an unused port. Verification sources are excluded from normal builds and release JARs. These checks do not verify client input, visuals or audio.

## Credits and license

Original progression design, translations and chime: **boni / Tinkers Tool Leveling**, MIT. See [LICENSE](LICENSE), [NOTICE.md](NOTICE.md) and [TEMPLATE_LICENSE.txt](TEMPLATE_LICENSE.txt).
