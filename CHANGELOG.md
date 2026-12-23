# Changelog

## Unreleased

- Limit melee, ammunition, shuriken and armor XP to health actually lost. Exclude overkill and damage from nested hits while preserving bow and crossbow rewards on fully absorbed hits.

## 1.21.1-1.0.0

- Port tool XP, modifier-slot rewards, translations, upgrade chime and administrator command to NeoForge 1.21.1.
- Add optional modular armor progression using TinkersArmoryNirvana extensions.
- Use synchronized item data, server configuration, exact level caps, overflow-safe costs and multi-level grants.
- Defer action/death rewards until final cancellation and result checks.
- Attribute bow/crossbow hit XP through the persistent launcher-source API, and track special ammo/shuriken damage for kill settlement.
- Verify switched hands, snapshot isolation, persistence, ordinary/special arrows, crossbows, shurikens, cancellation and rejected attribution through an optional server fixture.
