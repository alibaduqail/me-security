# Changelog

## 1.4.1-1.20.1 - Unreleased

First release for Minecraft 1.20.1, on Forge. It has everything in 1.4.1 for Minecraft 1.21.1, listed below. AE2 dropped its own security terminal in this version of Minecraft; this brings one back.

### Differences from Minecraft 1.21.1

- The Security Terminal's screen follows the look of AE2 for 1.20.1, with check boxes instead of switches.
- AE2 for 1.20.1 cannot pause crafting jobs or upgrade crafting units in place, so there is nothing to permit there.

### Compatibility

- Minecraft 1.20.1, Forge 47.1.3 or newer 47.x, AE2 15.4.10 through 15.4.12 and GuideME 20.1.7 or newer 20.1.x. AE2 Wireless Terminals 15.3.3 is optional.

## 1.4.1 - 2027-01-01

### Security

- **A storage bus loses an ME Chest when its builder loses access.** A bus that was already attached to an ME Chest could go on reading, taking and inserting after its builder lost Build, or after the network got its first Security Terminal. It is now checked for as long as it is attached.
- Placing a facade by clicking an empty spot in a cable's block now needs Build like any other. Only a modified game client could do that.
- The network status screen no longer sends its list once after the player lost access to it.

### Fixed

- A memory card that may not change a P2P tunnel no longer reports that its settings were loaded.
- A policy file that is missing one of its lists now stops the server, like any other damaged one, instead of loading as if nobody were trusted.

### Compatibility

- No save format or network protocol changes from 1.4.0, so 1.4.0 and 1.4.1 clients and servers can connect to each other. The fixes only need the server to update.
- Minecraft 1.21.1, NeoForge 21.1.250 or newer 21.1.x, AE2 19.2.20 and GuideME 21.1.1 or newer. AE2 Wireless Terminals 19.5.1 through 19.6.x is optional.

## 1.4.0 - 2026-12-29

### Security

- **Adding a cable no longer lets a stranger claim a base that has no Security Terminal yet.** One cable used to be enough to place a terminal there and lock the builder out. Now only the player who placed more of the network's devices than anyone else can secure it, or join it to a protected network. Cables do not count unless the network has nothing else.
- **Chargers on a protected network are protected.** Anyone could put an item in or take one out by clicking. That now needs Insert or Extract, and a stranger's attempt raises the alarm.

### Added

- **Denied attempts log.** The Security Terminal keeps the last 20 times a stranger was denied on its network: who tried what, how often and how long ago. The latest one shows at the bottom of the screen. Click it, or the new button on the left, for the rest, and click an attempt to select that player.
- Tabs above the player list for trusted, online and all players. The screen opens on the trusted ones.
- Player faces, a dot for who is online, and a line under each name that says what the player may do, in place of the five unlabeled lights.

### Changed

- If you share a base, whoever placed the most devices has to place the Security Terminal. They can transfer ownership afterward. Networks that already have a terminal are not affected.
- `/mesecurity bypass` now also lets an operator secure a network someone else built.
- You can turn on a permission for a player who is not trusted yet. That trusts them with it, in one click.
- **Remove trust** asks for a second click, because trusting the player again does not bring their permissions back.
- The search field no longer takes focus when the screen opens, so the inventory key closes the screen again. If you turned on AE2's option to focus the search field, it still does.

### Compatibility

- The network protocol changed to version 7, so the client and the server must both update.
- The save format is unchanged. An older version ignores the log and drops it the next time it saves.
- Minecraft 1.21.1, NeoForge 21.1.250 or newer 21.1.x, AE2 19.2.20 and GuideME 21.1.1 or newer. AE2 Wireless Terminals 19.5.1 through 19.6.x is optional.

## 1.3.3 - 2026-12-27

### Fixed

- The game no longer stops at startup when AE2 Wireless Terminals 19.6.x is installed. ME Security now accepts AE2 Wireless Terminals 19.5.1 through 19.6.x instead of 19.5.1 only ([#34](https://github.com/alibaduqail/me-security/issues/34)).
- Large crafting CPUs no longer slow the server down. While a player had a crafting CPU screen open, and when something exploded next to a CPU, the permission check went through the whole CPU again for each of its blocks. It now goes through it once.

### Compatibility

- No save format or network protocol changes from 1.3.2, so 1.3.2 and 1.3.3 clients and servers can connect to each other. The crafting CPU fix only needs the server to update.
- Minecraft 1.21.1, NeoForge 21.1.250 or newer 21.1.x, AE2 19.2.20 and GuideME 21.1.1 or newer. AE2 Wireless Terminals 19.5.1 through 19.6.x is optional.

## 1.3.2 - 2026-12-12

### Fixed

- The Security Terminal now applies rapid permission changes while the player list refreshes. Previously, some clicks could be ignored, leaving permissions enabled after you tried to revoke them.
- Clicking the ownership transfer arrow now focuses the confirmation field so you can type the player's name immediately.
- Access notices stay visible over open menus and wrap on smaller screens. Players are told when a permission change closes their menu.
- Interacting with a Security Terminal during a conflict no longer triggers the intrusion alarm or Security Emitters.
- Retired terminals now identify themselves correctly. The retirement command no longer claims the entire network is unprotected when another terminal is still active.

### Changed

- The selected player's name stays above their permissions, even if trusting them moves their row to another page. Right-click the search field to clear it.
- Shortened tooltips and expanded the in-game guide with setup instructions, collection examples and emitter behavior.
- The server now indexes player names when loading world data, making large player directories faster to browse.

### Compatibility

- No save format or network protocol changes from 1.3.1. Update both the client and server for all fixes.
- Minecraft 1.21.1, NeoForge 21.1.250 or newer 21.1.x, AE2 19.2.20 and GuideME 21.1.1 or newer. AE2 Wireless Terminals 19.5.1 remains optional.

## 1.3.1 - 2026-12-08

### Changed

- Removed the "Players" label and the page counter (such as "1 / 3") under the player list in the Security Terminal screen. The scrollbar beside the list already shows where you are.

### Compatibility

- Minecraft 1.21.1, NeoForge 21.1.250 or newer, Applied Energistics 2 19.2.20, GuideME 21.1.1 or newer, optional AE2 Wireless Terminals 19.5.1, optional Jade or WTHIT.
- No save or protocol changes from 1.3.0, so 1.3.0 and 1.3.1 clients and servers can connect to each other as long as they use the same AE2 version.

## 1.3.0 - 2026-11-27

### Added

- **ME Security Emitter.** A new level-emitter-style cable part that emits a two-tick redstone pulse, like an observer's, whenever an action is denied on its network: opening a terminal or device, taking items, building, breaking, or tampering with the Security Terminal. Wire it to a lamp, a door or anything else. Its screen, which only the network's owner can open, chooses whether only strangers (players who are neither the owner nor trusted) or everyone trigger it, and whether the output is inverted. Crafted from a level emitter and an engineering processor.
- **Intrusion Alert Card.** A new upgrade card for wireless terminals (AE2's own, and AE2 Wireless Terminals' when installed), crafted from an advanced card and a wireless receiver. When a stranger is denied on a network, the owner and trusted players carrying a carded terminal linked to it get an alert above their hotbar with a ping, at any range and in any dimension. Each intruder is reported at most once a minute. Alerts are live only, so nothing is kept for players who are offline, and every report is also written to the server log.

## 1.2.3 - 2026-11-27

### Added

- Jade and WTHIT tooltips for the Security Terminal: everyone sees the owner's name, and each player sees their own access (Owner, their granted permissions, or None), or a warning when the network's access is blocked. Neither mod is required; the tooltip goes through AE2's built-in tooltip support.

### Compatibility

- Minecraft 1.21.1, NeoForge 21.1.250 or newer, Applied Energistics 2 19.2.20, GuideME 21.1.1 or newer, optional AE2 Wireless Terminals 19.5.1, optional Jade or WTHIT.
- No save or protocol changes from 1.2.2. Payload protocol stays at 6, so 1.2.x clients and servers can connect to each other as long as they use the same AE2 version. The tooltip needs 1.2.3 on the server; a 1.2.2 server sends no tooltip data.

## 1.2.2 - 2026-11-26

### Fixed

- The Security Terminal screen no longer flickers when you click Trust player, Remove trust or a permission switch. The controls used to grey out for a moment on every click while the change was saved.
- Permission switches no longer stay highlighted after you click them and move the mouse away.

### Changed

- Removed the "Changes saved" note under the trust button; a saved change already shows in the switches and the player list. A note still appears when a change fails.
- NeoForge and GuideME are no longer pinned to exact versions: any NeoForge 21.1.250 or newer 21.1.x and GuideME 21.1.1 or newer are accepted. AE2 and AE2 Wireless Terminals stay exact.

### Compatibility

- Minecraft 1.21.1, NeoForge 21.1.250 or newer, Applied Energistics 2 19.2.20, GuideME 21.1.1 or newer, optional AE2 Wireless Terminals 19.5.1.
- No save or protocol changes from 1.2.1. Payload protocol stays at 6, so 1.2.0, 1.2.1 and 1.2.2 clients and servers can connect to each other as long as they use the same AE2 version.

## 1.2.1 - 2026-11-26

### Changed

- Updated to Applied Energistics 2 19.2.20, the newest AE2 for Minecraft 1.21.1. AE2 19.2.20 is now required; 19.2.17 is no longer supported.
- AE2 Wireless Terminals 19.5.1 remains the supported optional version; it officially supports AE2 19.2.17 through 19.x.

### Compatibility

- Minecraft 1.21.1, NeoForge 21.1.250, Applied Energistics 2 19.2.20, GuideME 21.1.1, optional AE2 Wireless Terminals 19.5.1.
- No save or protocol changes from 1.2.0. Payload protocol stays at 6, and 1.2.0 and 1.2.1 clients and servers can connect to each other as long as they use the same AE2 version.

## 1.2.0 - 2026-11-26

The largest update since 1.0.0. The Security Terminal now protects the network's hardware as well as its storage, adds a Collect permission, operator recovery commands and a rebuilt screen. Client and server must both update.

### Added

- **Hardware protection.** Build now covers placing, mining, wrenching, rotating, configuring and upgrading AE2 network hardware, including drives, controllers, crafting CPUs, quantum bridges and spatial devices, plus full-block hardware from AE2 add-ons that hosts grid nodes. Protected hardware survives explosions and mob griefing.
- **Storage-cell protection.** Cells in protected drives, ME Chests, IO Ports and Spatial IO Ports are managed by hand by players with Build; hoppers and buses can no longer pull them out. Ordinary item and fluid automation keeps working.
- **Collect permission.** Players can withdraw their own completed autocrafting outputs, up to the requested amount, without Extract. Craft now only requests, pauses and cancels jobs.
- **Operator commands.** `/mesecurity info`, `setowner`, `retire` and `bypass` (permission level 2) recover networks whose owner is gone. Bypass ends as soon as the operator is de-opped.
- **Menu tags.** `ae2security:owner_menus`, `hardware_menus` and `storage_menus` let pack makers classify add-on menus. Unknown add-on menus require Build.

### Changed

- The Security Terminal screen is rebuilt from AE2's own terminal parts: AE2's frame and toolbar, a scrollable player list with lock icons and per-player permission lights, AE2 toggle switches, a warning badge for conflicting or disconnected networks, and ownership transfer as a toolbar tab with a compact confirmation popup. It follows resource packs that restyle AE2.
- Securing an existing ME network, or bridging a protected network into one, requires having helped build it.
- Security Terminals can no longer be placed by fake players such as Create deployers.
- Reducing a permission only closes the ME screens that depend on it.
- Denial notices are rate-limited per message, so a different reason is no longer hidden.

### Fixed

- Copied Security Terminals (structure templates, `/clone`, pick-block, world editors) get their own identity instead of sharing the original's policy, where removing either copy unprotected the other. Moved terminals keep theirs.
- Terminals placed without an owning player no longer lock their network.
- Terminals forget chunks their network has provably left, so split-off pieces are released and saved footprints stop growing.
- P2P attunement, monitor configuration, facades and view cells in shared terminals require Build. Part-click packets check reach, and Wireless Terminals shortcuts recheck range.
- The transfer prompt and labels no longer get cut off for long player names.
- Lower per-tick overhead for protected networks and cell automation.

### Compatibility and upgrading

- Minecraft 1.21.1, NeoForge 21.1.250, Applied Energistics 2 19.2.17, GuideME 21.1.1, optional AE2 Wireless Terminals 19.5.1.
- Payload protocol 6: client and server must both use 1.2.0.
- Saved data moves to format 4 automatically. Worlds from 1.0.0 and 1.1.0 keep their exact permissions; nobody gains Collect.
- The license is now LGPL-3.0-or-later.

## 1.1.0 - 2026-10-02

- Refined the security terminal screen layout.
- Added server-sided acknowledgements for policy edits and disabled pending trust and ownership-transfer actions until they complete.
- Added the search field's help to standard tooltips and narration.

## 1.0.0 - 2026-09-20

First stable release for Minecraft 1.21.1.

### Added

- AE2 cable-subpart Security Terminal with cable-color rendering and a survival recipe.
- UUID-based ownership and trusted-player access with Insert, Extract, Craft, and Build permissions. Trusted players always receive viewing access.
- Owner-only AE2-style management screen with player search, permission toggles, trust removal, and typed ownership-transfer confirmation.
- Server-side enforcement for supported wired, wireless, quantum-linked, storage, fluid, crafting, crafting-status, and pattern-terminal paths.
- Build enforcement for AE2 cable-bus part placement, wrench removal, block mining, and cable recoloring. Security Terminal removal is always owner-only.
- Persistent fail-closed policy associations, split reconciliation, and explicit multiple-terminal conflict handling.
- Optional AE2 Wireless Terminals 19.5.1 integration, including passive restock-inventory synchronization protection.
- Creative tab, English localization, tooltips, original terminal textures, and an in-game GuideME page.

### Fixed before stable

- Placement checks now follow actual cable colors, occupied faces, and outward grid connections instead of unrelated nearby grids.
- Recoloring cannot bypass Build permission or merge protected grids.
- Denied placement resynchronizes the affected cable-bus positions to prevent client ghost parts.
- Rapid permission clicks are applied in order instead of being lost to stale snapshots.
- Reducing a permission closes affected open AE2 menus immediately.
- The terminal item uses AE2's normal color tinting instead of rendering as a blank white icon.

### Compatibility

- Minecraft 1.21.1
- Java 21
- NeoForge 21.1.250
- Applied Energistics 2 19.2.17
- GuideME 21.1.1 (supplied by AE2)
- Optional AE2 Wireless Terminals 19.5.1

These versions are intentionally exact because the addon uses version-specific enforcement hooks.

### Known boundaries

This release controls supported player access and AE2 cable-bus modifications. It does not protect standalone controllers or drives, removable storage cells, external inventories and machine outputs, explosions, or arbitrary third-party tools. It is not a land-claim mod.
