# Sun Sword (Paper 1.21.11)

## Build
Requires JDK 21 and Gradle: `gradle build` -> `build/libs/SunSword-1.0.0.jar`
(or open the folder in IntelliJ and run the Gradle `build` task).

## Install
1. Put the jar in `plugins/`, restart.
2. Put `SunSword-ResourcePack.zip` in `server.properties` -> `resource-pack=` (with its sha1),
   or have players add it manually. Without it the sword looks like a normal netherite sword.
3. `/sunsword [player]` (op) gives the sword.

## Controls
- Passive (main hand): Fire Resistance, +5 hearts
- Right-click: Solar Slash - crescent that flies 15 blocks, hits everything it passes
- Sneak + Right-click: Flare Shockwave - expanding fire ring, 8 block radius, knockback
- F (swap hands): Sun Beam - 1.5s telegraphed ring, then a beam from the sky.
  Deals 8 hearts to a player in full Netherite + Prot IV (magic damage, ignores shields).

All numbers and cooldowns are in `plugins/SunSword/config.yml`.
