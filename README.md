**English** | [Русский](README.ru.md)

# Borya Packmate

[![CI](https://img.shields.io/github/actions/workflow/status/otternetwork/mcfriend-advanced/ci.yml?branch=otter&style=for-the-badge&logo=githubactions&logoColor=white&label=CI)](https://github.com/otternetwork/mcfriend-advanced/actions/workflows/ci.yml)
[![Version](https://img.shields.io/github/v/release/otternetwork/mcfriend-advanced?style=for-the-badge&logo=github&logoColor=white&label=Version&color=2b74b8)](https://github.com/otternetwork/mcfriend-advanced/releases/latest)
[![Issues](https://img.shields.io/github/issues/otternetwork/mcfriend-advanced?style=for-the-badge&logo=github&logoColor=white&label=Issues)](https://github.com/otternetwork/mcfriend-advanced/issues)
[![Stars](https://img.shields.io/github/stars/otternetwork/mcfriend-advanced?style=for-the-badge&logo=github&logoColor=white&label=Stars&color=E3B341)](https://github.com/otternetwork/mcfriend-advanced/stargazers)

[![Minecraft](https://img.shields.io/badge/Minecraft-1.21.1%20%7C%201.20.1-52A535?style=for-the-badge&logo=minecraft&logoColor=white)](#build-targets)
[![Loaders](https://img.shields.io/badge/Loaders-Fabric%20%7C%20Forge%20%7C%20NeoForge-E0A575?style=for-the-badge)](#build-targets)
[![License](https://img.shields.io/badge/License-Non--commercial-8A2BE2?style=for-the-badge)](LICENSE)
[![Modrinth](https://img.shields.io/modrinth/dt/b3VWTSvK?style=for-the-badge&logo=modrinth&logoColor=white&color=00AF5C&label=Modrinth)](https://modrinth.com/project/b3VWTSvK)
[![CurseForge](https://img.shields.io/curseforge/dt/1901024?style=for-the-badge&logo=curseforge&logoColor=white&color=F16436&label=CurseForge)](https://www.curseforge.com/minecraft/mc-mods/borya-packmate)

> **One Borya per server, and it stays that way.** This fork promises to keep a single shared Borya for the whole
> server: one home, one bag, one skill tree, and every player can interact with him. That works best for friends
> playing as a single household. If you want a personal Borya for each player, other Borya mods already do that.

**Borya Packmate** is otternetwork's fork of **mcfriend-advanced** by
[Sollarix Software](https://github.com/Sollarix-Software), a continuation of the **“Borya”** (mcfriend) mod for
Minecraft: one shared Borya for your whole server, and he knows your mods. Releases up to v1.3.1 were named
`-otter`; from v1.3.2 they are `-packmate`. The mod id stays `mcfriend`. One shared mod codebase with thin wrappers
for Fabric, Forge and NeoForge on 1.21.1, plus a branch for 1.20.1 (Forge and NeoForge).

The project is non-commercial: by the author's condition, the mod is not monetized.

## Download

<p>
  <a href="https://github.com/otternetwork/mcfriend-advanced/releases/latest">
    <img alt="Download" height="60" src="https://img.shields.io/badge/%E2%AC%87%20Download-latest%20release-2ea44f?style=for-the-badge">
  </a>
</p>

Pick the file for your game, for example `mcfriend-…-1.20.1-forge.jar` for Minecraft 1.20.1 with Forge, and put it
into the `mods` folder.

This fork releases Minecraft 1.21.1 (Fabric, Forge, NeoForge) and 1.20.1 (Forge, NeoForge). For 1.16.5, take
[Sollarix's releases](https://github.com/Sollarix-Software/mcfriend-advanced/releases): the 1.16.5 code here is
theirs and gets none of this fork's changes.

## Where the project comes from

- The original “Borya” mod was created by **DoNila** (the mod's channel is [t.me/mcfriend_borya](https://t.me/mcfriend_borya)).
- The port to a shared codebase and multiple loaders is [norwenkenji/mcfriend](https://github.com/norwenkenji/mcfriend)
  (now [noctivvv/mcfriend](https://github.com/noctivvv/mcfriend)).
- QoL, base and interface improvements are in [Kenshelent/mcfriend](https://github.com/Kenshelent/mcfriend).
- [Sollarix-Software/mcfriend-advanced](https://github.com/Sollarix-Software/mcfriend-advanced) continues
  norwenkenji's port with Kenshelent's changes (its git history starts from norwenkenji's code). It is developed by
  **MrHelenberg** ([Sollarix Software](https://github.com/Sollarix-Software)) with contributions from others.
- **This repository**, [otternetwork/mcfriend-advanced](https://github.com/otternetwork/mcfriend-advanced), is a
  GitHub fork of Sollarix's mcfriend-advanced. It is built and tested for a friends' Forge 1.20.1 server with one
  shared Borya. The `otter` branch is Sollarix's `main` plus the changes below; Sollarix's `main` is merged in
  regularly, and fixes are offered back to Sollarix as pull requests.
- The order queue, supplies, `/borya tree add`, ambient talk and jokes are based on
  [Borya Plus](https://github.com/andrermakov2013-ctrl/Borya-plus), with its author's permission. Thank you!
- History, authorship and all credits are preserved.

## What it has on top of Sollarix's port

Changes you get only in this fork. Bug fixes are offered to Sollarix; once Sollarix takes one, it moves to the next
section. The mod integrations below are developed here.

- **Old command name:** `/боря очнись` still works next to `/borya wakeup`; both are for operators only.
- **For server owners:** the log line at startup names the exact build.
- **Fixes in this fork:** Dynamic Trees: he picks up the wood only after the falling tree has landed, waits a few
  seconds while someone stands where the tree will fall, and a player behind him no longer stops the felling; one
  broken line in the settings file no longer resets the other settings, and a file he can't read is kept as a backup.
- **Sollarix's 1.21.1 features brought to 1.20.1:** he answers chat messages addressed to him ("Боря, ..."), notices
  placed dynamite and TNT minecarts and catches the fuse earlier, Plasmo Voice, dialogue choices in each player's
  language and an English prompt for AI replies, the Building and TaCZ buttons in the Borya skill branch.

### New things Borya does (Minecraft 1.20.1 and 1.21.1)

Many of these come from other Borya forks that share DoNila's licence (Serj-Kir's mcfriend-remake, MrGlany's
myfriend-Borya-reborn, Sovai-0, artemsavostin2932-wq, Velcheor137, andrermakov2013-ctrl's Borya Plus); they were
rewritten for this codebase. All of them are on 1.20.1 (Forge, NeoForge) and 1.21.1 (Fabric, Forge, NeoForge), unless
marked *(1.20.1 only)*.

- **Orders:** craft orders from an order window (he plans crafting and smelting, gathers missing materials and brings
  the result), mining orders by a sample block, "Руби тут" to chop where you point. Anyone can cancel an order.
  Materials come from chests and from modded storage at home (drawers, placed backpacks, Sophisticated Storage,
  Occultism), and what is left over goes back there.
  A queue of up to 6 orders that he works through one by one; anyone can add, reorder or remove them, and the queue
  survives a restart. Orders also use a stonecutter, smithing table or blast furnace that stands near home, and what
  he makes goes into his bag, never into his tool slots. If an order ends only partly done, he says so and how much
  he made. Ordered items already in his bag count, and he waits for his own ingots in the furnace instead of mining more.
- **Supplies:** he counts food, wood, stone, coal and ingots in his bag and home chests (also inside Sophisticated
  Backpacks, placed backpacks, drawers and Occultism storage at home) and asks for more when something drops below
  its minimum; `/borya supplies` shows and sets the minimums for everyone.
- **Food:** fishing at open water (new skill, plus Rich catch) and cooking raw meat and fish in a free furnace or
  smoker near home. For himself he hunts only until he has eaten enough or carries enough food.
- **Sleep:** he carries his bed out of the rain, also when it starts after he fell asleep.
- **Home:** repairs after explosions (the destroyed blocks, with dirt where grass or a path was, after a player
  agrees; the crater first, then the floor and the walls from the bottom up; he skips what he can't reach or place
  and says so at the end, and he stops to eat when hungry; from the home chests he takes only as many blocks as the
  repair needs; cauldrons and composters come back empty), filling a pit you point at, repairing trampled garden
  plots and holes in beds (he needs a hoe for it, and he no longer hoes lawns and paths next to a field), no trampling
  of farmland by himself and paths around crop beds when there is a way around, bringing loot home from never-opened
  loot chests. On a bed he replants what grew there; if he doesn't know that, the crop most common around it; if that
  is unknown too or he has no such seeds, any seeds he has. He harvests ripe torchflowers as well. When you
  ask him from the wheel to work the beds or feed the animals and there is nothing he can do, he says why (no seeds,
  no hoe, no feed, no shears, he can't get there, or nothing to do).
- **Storage:** paw marks on "his" chests as a priority hint, sorting by what a chest already holds, things go back to
  where he took them, and a hungry Borya takes a little food from other home chests.
- **Mining:** finds (enchanted books, golden apples), a one-line report after an asked-for trip or wood order, picking
  up drops after the work; up to 32 torches placed a bit less often and torch preparation for postponed trips.
  His own mining trips have a goal ("For diamonds", "Coal and iron"): only the goal's ores count toward the trip
  target, while he still mines every ore he sees and brings it home as extra; a trip ends after 20 minutes, 1500
  blocks dug or a long stretch without the goal ore, and he says why; the wheel and the H window show the trip's
  stage; any player can end a trip with "End the trip", also while he is still preparing. When the lowest floor of
  his mine is used up, he goes on with the next one above it. "Coal and iron" needs a
  stone pickaxe or better (greyed in the wheel, and he won't set off without one).
- **Skills and fighting:** a second page in the Borya branch (thick fur, generous, fishing, rich catch, go to this
  block, sleep guard - he fights the monsters that keep you from sleeping, needs the Combat skill), crossbow and
  accuracy, modest growth from activity. The combat branch has 17 levels, enough points for all its 17 skills. The
  first gardening skill and the first herding skill come free with their branches. Admins can give Borya-branch points
  with `/borya tree add`. House check: once a day he looks over the home and offers small fixes, and does them only
  after a player agrees. The skills window opens without a stall, and a click buys the skill that is under the cursor
  at that moment.
- **Life:** on a new world, or an old one you add the mod to, he appears next to the first player who joins,
  whenever that happens (also on a server that ran for a while before anyone came), following you through Nether portals and back, "Follow me" follows the
  player who picked it (anyone can
  call him, the last call wins; if that player logs out or is in another world, he follows the nearest player as
  before), a diary he writes in a book and quill, Borya's Bell (and
  `/borya return`) to bring him back after he left for good (until then no frozen copy of him stays in the world),
  making up after a grudge with food or a flower, a
  greeting when you crouch three times, harmless departure lightning, no rain shelter inside a door (when he is half
  empty he goes out in the rain for food, grumbling), dirt for his own blocks dug at least 8 blocks from players, and now and then
  a thought or a joke when he is idle outdoors (`ambientTalk` in the server's `mcfriend.json` turns it off).
  When a player dies, he gathers the dropped items and gives them back (unless a grave mod already took them). The
  Generous skill also brings gifts on occasions, counted in days spent together. When he leaves alone, he leaves a note
  at the door. Now and then he snatches the food you're eating, as a joke (`foodTheft` in `mcfriend.json` turns it
  off; idea from Madiii765's borya-is-stealing, CC0). "Это наш дом" far from the old home asks first. When you log
  out while sitting in a boat or an aircraft with him, he gets off first onto dry land (or goes home), so he stays
  in the world for everyone. He doesn't get into an empty boat nobody steers, and gets out of one he was left in:
  onto the shore, or in open water into the water to swim after you.
- **AI chat replies:** with a language model set up in his settings, he answers chat messages that start with his name
  ("Borya, ..."), in the language of your Minecraft. The model gets your message as you typed it, your language, his
  character and how he is right now: what he is doing, health, hunger, energy, mood, how he feels about the players,
  whether he has a home, what is in his paw and his bag, the place, time of day and weather, and which creatures and how
  many players he sees. He adds no player names, no coordinates and no earlier messages. This is on by default and asks
  a model on the same computer (Ollama); the text goes elsewhere only if you choose another address or service, such as
  OpenAI or OpenRouter. On a server the server's settings and model are used.
- **Settings:** a "Light graphics" option for weak PCs; "Read lines aloud" (Appearance page, off by default) reads
  his new lines with the computer's own voice (on Windows the system voice from the Speech settings; a voice for
  your language must be installed there). On the Behavior page, "AI chat replies" sets how close you must be for him to
  answer your chat messages through the AI (4 to 24 blocks), and with Ping Wheel installed "Bridges to Ping Wheel
  pings" lets him place blocks from his bag to reach your ping.

### Integrations with other mods (Minecraft 1.20.1 and 1.21.1)

Made for our modpack (Forge 1.20.1); each one switches itself on only when that mod is installed. On 1.21.1 they work
on the loaders where the mod exists; exceptions are marked below.

- **Storage:** iron chests (Iron Chests) and barrels count as his home storage everywhere; he also uses Storage
  Drawers and Functional Storage drawers (only drawers that already hold the item, locks and void upgrades
  respected), Occultism dimensional storage, placed Sophisticated Backpacks and Sophisticated Storage chests and
  barrels (filters respected, nothing put where a void or compacting upgrade would destroy or change it, ones with an
  Infinity Upgrade not used). Contents seen through a controller or a Tom's Simple Storage connector are not counted
  twice. Items move only through the mods' own transfer code, so nothing is duplicated or lost;
  trapped and locked containers are left alone, and so is the owner-locked Supplementaries safe. Lootr chests, barrels
  and shulker boxes are never his storage, so every player keeps their own loot. A placed
  Traveler's Backpack is not his storage, since the mod also puts a dead player's backpack down that
  way: he never breaks one, leaves the one placed on your death, or dropped, for you, never throws a backpack away
  (with everything in it), and its sleeping bags are never his bed.
- **Furnaces:** Borya smelts, cooks and fills orders in Iron Furnaces furnaces in plain mode (no blasting/smoking,
  factory or generator augment, auto-IO off); other mods' furnaces built on the vanilla furnace, smoker or blast
  furnace work too. Exclude a furnace with the `mcfriend:not_furnace` tag; toggle `ironfurnaces.furnaces` (Iron
  Furnaces: Forge 1.20.1, NeoForge 1.21.1).
- **Can't be captured:** the Ars Nouveau containment jar, Occultism soul gem, Forbidden & Arcanus quantum catcher,
  the Sophisticated Backpacks mob catcher and the Supplementaries cage and jars no longer take Borya.
- **Magic:** players' damage spells pass him by while heals and buffs still land (Ars Nouveau, Iron's Spells); Iron's
  priests heal him; player-owned summons, familiars and tamed wolves are friends, not enemies, and don't attack him
  (on Fabric 1.21.1 tamed animals are friends but may still target him); he reacts to a player's healing or helpful
  spell as he does to a potion; Blood Magic can't sacrifice him *(1.20.1
  only)*.
- **Mining and tools:** he digs through modded ore and rock in his mine and brings modded ore home (dangerous blocks
  such as stella arcanum stay untouched); he recognises and uses modded tools and armor (Tinkers' Construct, Forbidden
  & Arcanus); Tinkers' mining level and broken-tool flag are read on 1.20.1 only.
- **Trees:** tomCraft, Biomes O' Plenty and Croptopia trees count as trees (ripe Croptopia crops are harvested, its
  seeds are not replanted yet); Twilight Forest magic saplings are never planted by him.
- **Fabric Seasons:** when Serene Seasons is absent, Borya follows Fabric Seasons: seasonal remarks and diary, autumn
  stock-up, earlier homecoming in winter, and he plants only crops that grow in the current season (Fabric 1.21.1
  only).
- **Worlds and travel:** every portal is a hazard he walks around, mods can't pull him into other dimensions, and if
  he ends up there anyway he returns home on his own. With Waystones he comes along on warps in the same world when
  he follows you. With TeleportCraft, FTB Essentials or another mod with a `/tpa` command: `/tpa borya`
  (also `/borya tp`) takes you to him and `/borya come` calls him to you. TeleportCraft's `/back` works after it
  (on Fabric `/back` doesn't see it).
- **Immersive Aircraft:** Borya boards as a passenger when the player he follows sits in an aircraft with a free seat
  (never an empty or armed one, never the last seat a player nearby may want); he gets off only when it has landed
  and stopped, onto solid ground; toggle `immersiveAircraft` (not on Forge 1.21.1).
- **Curios:** he has ring, necklace and charm slots and wears a curio you give him; the wheel item «Сними украшения»
  gets it back. On Fabric 1.21.1 the same goes through Accessories; not on Forge 1.21.1.
- **Map and tooltips:** his home is marked on the JourneyMap map; Jade shows what he is doing, his hunger and mood,
  and whether he is fainted, knocked out or asleep (no Jade on Forge 1.21.1). If the server turns on `xaero.homeWaypoint`, the wheel shares his home as a Xaero's
  Minimap waypoint you can add.
- **Building:** blocks placed with Building Wands are protected like hand-placed ones; dirt, sand and gravel you put
  down don't count as "a player built here". What was built before the mod came he can
  not know, so he never takes cobblestone, bricks, planks, stairs and the like for his orders, whoever put them there.
- **Immersive Engineering:** he walks around razor wire, conveyors and bare (uninsulated) wires, keeps his paths out
  of reach of a running Tesla coil when there is another way, waits outside it when you stand next to the coil, and never digs multiblock parts in his mine (Forge 1.20.1, NeoForge 1.21.1).
- **Bosses:** he never fights the bosses of L_Ender's Cataclysm and Mowzie's Mobs (Ignis, the Leviathan, the
  Netherite Monstrosity, Frostmaw, the Ferrous Wroughtnaut, Umvuthi and others, plus any mod's boss in the common
  bosses tag), backs away from them and warns you the first time (Forge 1.20.1, NeoForge 1.21.1). The same goes for
  Captain Cornelia (Aquamirae), the four bosses of Bosses of Mass Destruction, the Wildfire (Friends & Foes) and the
  bosses of Legendary Monsters. He also keeps away from the Iceologer (Friends & Foes) and the Bomber (Legendary
  Monsters), and the Stratling trader (Legendary Monsters) is a friend.
- **Unknown modded enemies:** he judges them by health and damage: he fights the weak ones, avoids the strong ones and
  treats one with 150 health or more as a boss. `bosses.byStrength=false` in `mcfriend-server.properties` turns this
  off.
- **Alex's Caves:** Borya flees lit nuclear bombs and triggered Nucleepers far beyond their blast. He steps around
  primal magma, radioactive waste and tesla bulbs, and never digs next to acid. He doesn't fight Tremorzilla,
  Luxtructosaurus, Hullbreaker, Forsaken or other dangerous cave mobs, and treats player-tamed dinosaurs as friends
  (on 1.21.1 with Alex's Caves Continued on all loaders or the unofficial port on NeoForge).
- **Quark:** tamed shibas and foxhounds are friends like tamed wolves; he doesn't fight wraiths and backs away from
  them, never digs monster boxes, and blossom and ancient trees count as trees (Forge 1.20.1, NeoForge 1.21.1).
- **Scorched Guns:** its gun mobs that only hunt players no longer crash the server next to Borya; they leave him
  alone, and fight back if he hits them (Scorched Guns 2 on Forge 1.20.1, Scorched Guns Neoforged on NeoForge 1.21.1;
  the same rule covers any mod whose player-only targeting would fail on him). He runs from burning kegs.
- **Vanilla Backport:** Borya backs away from the Creaking instead of fighting it, leaves the copper golem alone, and
  uses copper chests like any chest (locks respected).
- **Mekanism:** personal chests and barrels are their owner's, not his storage; he uses bins like drawers (only bins
  that already hold the item or are locked to it; not the creative bin) (Forge 1.20.1, NeoForge 1.21.1).
- **Refined Storage:** like an AE2 network, an RS network at home takes his surplus through an interface or grid
  (only while he follows a player at home) and gives you food and tools with `/mcfriend_rs take`, with your Security
  Manager rights; RS blocks themselves are not chests to him (Forge and NeoForge 1.20.1 with RS 1.12, NeoForge and
  Fabric 1.21.1 with RS 2).
- **MineColonies:** he doesn't chop, dig, build or farm on colony land unless the colony lets the nearest player
  within 32 blocks of him break and place blocks. With nobody that near the land is closed to him, your own colony
  too. He says why he won't work there, still crosses such land on his way, and takes blocks for orders from outside it; colonists, guards and visitors are friends; huts, racks and warehouses are not his storage,
  and he never breaks huts, construction tape or other colony blocks (Forge 1.20.1, NeoForge 1.21.1).
- **Friends & Foes:** he goes for the real Illusioner and doesn't mistake the copies for an army; when your tame Glare
  grumbles at a dark corner of his home, he offers to put a torch there ("House check" skill). He has a line for each new
  creature, leaves Maulers unfed, breeds Penguins and Crabs only when asked, steps around crab eggs, and counts the
  golems and the Rascal as friends (Forge and NeoForge 1.20.1, Fabric and NeoForge 1.21.1).
- **Guard Villagers:** guards are friends: their stray arrows don't hurt Borya or make him angry, they never target
  him, he never fights them (Forge 1.20.1, NeoForge and Fabric 1.21.1).
- **Handcrafted, Macaw's Furniture and Another Furniture:** he never breaks furniture on his way, and chairs, benches
  and sofas are not beds to him (the Handcrafted fancy bed is a real bed, so he can sleep in it); Another Furniture
  drawers are storage, its shelves and flower boxes are not.
- **Cobblemon:** he never attacks, fears or breeds Pokémon and calls you over to see each new wild species (up to 20).
  He never fells apricorn trees and never breaks PCs, healing machines, pastures, fossil machines, display cases or
  gilded chests (Fabric and NeoForge 1.21.1, Forge 1.20.1).
- **Pixelmon:** the same goes for Pokémon, and trainers and other NPCs are friends. He never fells apricorn or berry
  trees or breaks their fruit leaves, and never breaks PCs, healers, day cares, trade machines, PokéStops, shrines or
  Pixelmon furniture. The Box and Fridge work as home chests, machines don't. He never tosses Poké Balls, candies,
  berries or other Pixelmon valuables, and leaves mints on the farm alone (Forge 1.20.1, NeoForge 1.21.1).
- **Cooking for Blockheads:** fridges, counters and cabinets are home storage where he looks for food; into an empty
  kitchen slot he puts only food, and he never breaks kitchen blocks on his way.
- **Let's Do Vinery:** Borya picks ripe grapes (bushes, vines, lattices) in his garden by hand and leaves the vines
  growing; never fells apple and dark cherry trees; leaves fermentation barrels, presses and wine racks alone (not his
  storage, never broken on the way); never throws away or drinks wine.
- **Hardcore Revival:** with the First aid skill Borya runs to a knocked-out player he is following, fights off enemies
  and wakes them up after the mod's rescue time (or, with `hardcorerevival.revive=false`, guards them and calls other
  players for help) (Forge 1.20.1 and all 1.21.1 loaders).
- **After death:** with Corail Tombstone he remembers your grave as he does with GraveStone and Corpse, leads you to it
  and guards it; the items stay in the grave for you (NeoForge 1.21.1 and Forge 1.20.1). With Corpse he can
  take everything out of your body and hand it to you right there; what does not fit stays with him, apart from his bag,
  until you have room. He helps every player this way, one at a time, each only to their own grave or body.
- **He notices other mods' things:** the first time he sees a fridge, a waystone, a blood altar, a smeltery, a water
  wheel, a globe, a storage network, a wine barrel, a cow in a jar, a Lootr chest, a Twilight Forest portal or a
  backpack on the floor, he has something to say about it, and later it can come up in his small talk. He has lines for
  some of the mods' harmless creatures too. `mod_things=false` in `mcfriend-server.properties` turns off the remarks
  about things.
- **Traps:** he walks around armed SecurityCraft mines and the front of claymores.
- **Comforts:** a sleeping bag or hammock is never his own bed; he sleeps in a sleeping bag you put down next to him
  in the mine and brings it back to you in the morning.
- **Other:** he avoids tomCraft punji traps, never throws away backpacks or shulker boxes, item magnets leave alone
  the drops he is about to pick up (not on Fabric), a player's TeleportCraft `/sethome` helps him find home *(1.20.1
  only)*, his debug items are hidden in JEI and in the creative tab, and he has a few new remarks (a whole tree felled
  at once, being teleported by a spell - not on Fabric, some Additional Structures buildings).

## What Sollarix added on top of norwenkenji's port

Most of this was made by MrHelenberg (Sollarix Software). Parts marked *(otternetwork)* were contributed from this
fork and taken by Sollarix.

- **Borya speaks your language:**
  - English, translated by Serj-Kir in [mcfriend-remake](https://github.com/Serj-Kir/mcfriend-remake), on all
    versions; also French, Portuguese, German, Chinese and Japanese;
  - on a server each player hears Borya in their own language;
  - more of his lines and messages translated *(otternetwork)*.
- **New skill branches:**
  - gardening and herding;
  - a bigger bag and building, now a separate “Building” branch;
  - first aid, and going back for your things after you die;
  - skills can be bought on a Forge 1.20.1 server *(otternetwork)*.
- **Borya notices more:**
  - different kinds of damage, potions (also splash and lingering ones), music discs, fireworks and TNT minecarts;
  - he takes a nod or a head shake as an answer to his questions;
  - he reacts to PatPat and to any player's pings, and carries a torch in the dark;
  - he rides a boat with you, eats in the boat and waits out the rain under a roof.
- **Looks:** a 3D tail and built-in cat skins (the six skins were redrawn).
- **Convenience:**
  - a settings screen (also reachable from Minecraft's options) and a short setup on first join; on a server the
    settings that the server decides are hidden *(otternetwork)*;
  - Borya is shown in the player list (`Tab`), and there is a history of what he said;
  - commands are in English (`/borya ...`);
  - on 1.21.1 he answers chat messages addressed to him.
- **Works with other mods** (only when that mod is installed; some only on certain versions):
  - nature and farming: Dynamic Trees (he fells them at the base), Farmer's Delight, Serene Seasons, Naturalist,
    Alex's Mobs, Weather2;
  - staying safe: he avoids Create machinery and SecurityCraft traps, keeps away from Ice and Fire dragons and
    other dangerous beasts, reacts to From The Fog, Zombie Awareness and Tough As Nails;
  - fighting: Better Combat weapon reach, Combat Roll, TaCZ guns (first stage, off by default);
  - storage and carrying: at home, while he follows you, he puts his surplus into an Applied Energistics 2 or Refined
    Storage network; Butchercraft carcasses; Carry On (any player can carry Borya);
  - fun and voice: Emotecraft, Exposure photos, Simple Voice Chat and Plasmo Voice.
- **Kenshelent's features on Forge 1.20.1:** the features listed below first came to Sollarix on 1.21.1 only.
  otternetwork brought them to Forge 1.20.1, MrHelenberg added his fixes, and otternetwork fixed what turned up in
  the in-game test.
- **Fixes** (a selection):
  - nothing gets lost from a full bag: items that don't fit a special slot stay *(otternetwork)*, a tool offered
    to him doesn't cost him his stacks, and tools he borrowed go back to whoever gave them;
  - a hungry Borya with a full bag makes room for food instead of starving next to it *(otternetwork)*;
  - barrels at home work for ore, excess and food *(otternetwork)*;
  - he leaves his burrow when the monsters can't reach him *(otternetwork)*;
  - he finds the bed in a new home *(otternetwork)*;
  - he doesn't lie down in a bed through a wall, a monster behind a wall doesn't keep him awake, "Иди домой" stops
    ore mining near you, and AE2 deposits work while he follows you at home *(otternetwork)*;
  - `/time set day` no longer makes him think it is the world's first day *(otternetwork)*;
  - in his mine, torches go on the walls, not on the steps or on blocks he is about to dig, and he doesn't freeze
    on the emergency stairs when his pickaxe breaks or it rains *(otternetwork)*;
  - lines that stayed silent speak again, and his speech stays above the action bar *(otternetwork)*;
  - a player with a different mod version can't join and get glitches *(otternetwork)*;
  - the settings file can't be corrupted by a crash;
  - Borya's window (`H`): his head no longer flickers with Entity Culling, and the distance text is sharp at any
    interface scale *(otternetwork)*;
  - "Lead us home": the staircase out of a cave goes up to the real ground, also in rain, and never walls you in; if
    something shoots at him on the way he runs to you instead of going home alone *(otternetwork)*;
  - with a full bag he stops walking back and forth for things he has no room for *(otternetwork)*;
  - time added with `/time add` counts as time he has lived, jumping the clock with `/time set` does not
    *(otternetwork)*;
  - the wheel's "Active search" and "Passive tracking" show whether they are on right now *(otternetwork)*;
  - a quieter server log *(otternetwork)*.

Kenshelent's changes (from the Kenshelent fork):

- **Built-in `borya-glow`:** a passive locator pointer, an active search that highlights Borya,
  and a settings screen right in the mod, no separate addon needed.
- **Smart base system (Home / Temporary place / Old homes):**
  - Borya recognizes an open **temporary place** on his own (crafting table + chest/barrel/bed), closes it
    when it is torn down, and tells a camp from a move.
  - An archive of **old homes**: the auto-detector does not drag Borya back to an abandoned base, and when
    a new home with walls is settled in, Borya asks about moving on his own.
  - You can assign a base by hand: `R` → **Home… → “This is our home”** (at least a crafting table is
    required; without walls he grumbles but accepts). The zone adapts to chests, barrels and beds.
  - Support for **barrels** for storing loot.
  - **`F9`** — 3D display of the zones: green is home, orange is a temporary place, red is an old home.
- **A single radial menu on `R`:** a 3D model of Borya in the center (a click opens the `H` window),
  a **“Skills”** button with a `(+N)` counter, items grouped into folders **“Actions…”**
  (with **“Tracking…”** inside), **“Tasks…”**, **“Home…”**. The hanging question
  *“Give it / Let it lie”* about firewood is gone.
- **Reviving Borya in survival:** right-click the fallen Borya or `R` → **“Revive”** —
  takes 1 heart from the player and raises Borya with 2 hearts and 20% saturation.
- **Less skill spam:** instead of a permanent label, Borya himself mentions a new point
  and rarely (once every 6–10 minutes) reminds you if it is unspent.
- **`H` preview fix:** no shaking of the model and head (including with `EntityCulling`),
  the blue channel of the sky color is fixed.

## Languages

The interface and Borya's lines follow the player's language: Russian (`ru_*`) gets Russian, English
(`en_us`, `en_gb` and other `en_*`) gets English. The code is ready for other languages: a translation is looked up by the language code
(`fr_fr` → `fr`, `pt_br` → `pt`…), and whatever it lacks is shown in English, then in Russian.
On a server and in network play every player has their own language: the same Borya talks to each player in their own language.
Details and how to add texts are in [`docs/CONTRIBUTING.md`](docs/CONTRIBUTING.md#5-тексты-и-перевод) (in Russian).
The English translation was made by **Serj-Kir** in [mcfriend-remake](https://github.com/Serj-Kir/mcfriend-remake).
English is available on all builds: 1.21.1, 1.20.1 and 1.16.5.

## How the repository is organized

**One shared mod codebase, many loader wrappers.** Borya's logic (mind, memory, skills,
building, window, camera) lives in `common/` and does not know which loader it was launched on.
Only a thin layer in `loaders/` knows the loader; it implements six platform interfaces.

The one-line rule: **`common/` contains no `net.fabricmc`, no `net.minecraftforge`
and no `net.neoforged`**. This is checked by the `checkCommonPurity` task in every build:
a violation fails the build.

### Build targets

| Target | MC | Loader | Folder | Java |
|---|---|---|---|---|
| `common` | 1.21.1 | — (neutral code) | `common/` | 21 |
| Fabric 1.21.1 | 1.21.1 | Fabric Loader 0.16.14, API 0.116.15 | `loaders/fabric-1.21.1/` | 21 |
| Forge 1.21.1 | 1.21.1 | Forge 52.1.20 | `loaders/forge-1.21.1/` | 21 |
| NeoForge 1.21.1 | 1.21.1 | NeoForge 21.1.209 | `loaders/neoforge-1.21.1/` | 21 |
| Forge 1.20.1 | 1.20.1 | Forge 47.4.28 | `versions/forge-1.20.1/forge/` | 17 |
| NeoForge 1.20.1 | 1.20.1 | NeoForge 47.1.106 | `versions/forge-1.20.1/forge/` (`-Ploader=neoforge`) | 17 |
| Fabric 1.16.5 | 1.16.5 | Fabric Loader 0.16.9, API 0.42.0+1.16 | `versions/1.16.5/fabric/` | 21 |
| Forge 1.16.5 | 1.16.5 | Forge 36.2.39 | `versions/1.16.5/forge/` | 8 |

This fork does not release the 1.16.5 builds; the 1.16.5 code is kept as Sollarix had it, and CI no longer builds it.

1.20.1 has **its own copy** of the shared code (`versions/forge-1.20.1/common/`): the 1.20.1 and 1.21.1 APIs
differ too much for one folder. The differences are described
in [`versions/forge-1.20.1/DELTA.md`](versions/forge-1.20.1/DELTA.md).

1.16.5 also has its own copy (`versions/1.16.5/common/`) for two loaders: Fabric is built with
`gradlew build` on JDK 21, Forge with the `versions/1.16.5/build.ps1` pipeline (transpile to Java 8,
yarn→MCP remap, `reobfJar`). Details are in [`versions/1.16.5/DELTA.md`](versions/1.16.5/DELTA.md).

The lines (`lines/`, translations `lines_<code>/`) and translations (`lang/`) are shared by all versions and live only in the root
`common/src/main/resources`: the 1.20.1 and 1.16.5 builds pick them up on their own. If a version needs its own
variant of a file, it is placed at the same path in `versions/*/common/src/main/resources` and overrides the shared one.

### Structure

```
common/                        shared mod code for 1.21.1
  src/main/java/net/donila/friend/
    platform/                  SPI: Platform, Registry, Network, Events, Client, ClientOnly
    entity/ mind/ skills/ task/ home/ place/ talk/ diary/ ...
    client/                    window, camera, sprites, client mixins
  src/main/resources/          assets, mcfriend.mixins.json, mcfriend.client.mixins.json
  src/test/java/               unit tests, one set for 1.21.1 and 1.20.1

loaders/
  fabric-1.21.1/               entry point, tweaks, network, events, registry
  forge-1.21.1/                official Mojang names, no reobf
  neoforge-1.21.1/             mixins are declared in neoforge.mods.toml

versions/
  forge-1.20.1/                common/ + forge/ + probe/ (looking for incompatibilities with the 1.20.1 API)
  1.16.5/                      common/ + fabric/ + forge/

docs/                          architecture, contributing, review, the author's permission
tools/                         build-all.ps1, review.ps1
.github/                       CODEOWNERS, issue forms, PR template, SECURITY.md, CI
```

## Building

You need JDK 21 (for 1.20.1 Gradle fetches 17 itself via a toolchain).

Linux / macOS:

```bash
cd loaders/fabric-1.21.1
./gradlew build
```

Windows (PowerShell):

```powershell
$env:JAVA_HOME = '<path>\jdk-21'
cd loaders/neoforge-1.21.1
cmd /c "gradlew.bat build --console=plain"
```

`build` also runs the unit tests in `loaders/neoforge-1.21.1` and `versions/forge-1.20.1/forge`.

To build the four default Gradle targets at once and get a table of jars and SHA-256 sums:
`.\tools\build-all.ps1`. NeoForge 1.20.1 and Fabric 1.16.5 are also Gradle targets, but are not
included in the script's default list; Forge 1.16.5 is built separately by
`.\versions\1.16.5\build.ps1 -Targets forge`.

Running in game (dev):

```powershell
cd loaders/fabric-1.21.1 ;  cmd /c "gradlew.bat runClient"
cd loaders/forge-1.21.1 ;   cmd /c "gradlew.bat runClient"
cd loaders/neoforge-1.21.1; cmd /c "gradlew.bat runClient"
cd versions/forge-1.20.1/forge; cmd /c "gradlew.bat runServer"
```

Do not build the project while `runClient` is open: `build` cleans `build/classes`, and the running
client crashes with `NoClassDefFoundError`. This is the most common false “breakage” here.

Ready-made files and checksums are on the [releases page](https://github.com/otternetwork/mcfriend-advanced/releases);
release targets, file names and tag rules are in [`docs/RELEASES.md`](docs/RELEASES.md).

## Contributing

`main` is protected. The process is the same for everyone:

1. A branch from `main`: `feature/<what>`, `port/<loader>-<mc>`, `fix/<what>`.
2. Atomic commits: one reason, one commit.
3. A pull request from the template; CI builds the targets.
4. Review by Sollarix Software maintainers; without an explicit “approved” there is no merge.
5. Squash merge, the branch is deleted.

Details are in [`docs/CONTRIBUTING.md`](docs/CONTRIBUTING.md) and [`docs/REVIEW.md`](docs/REVIEW.md).
A port to a new loader or version lives in `loaders/` or `versions/`, and the shared code
is not touched without need.

Bugs and suggestions for Borya Packmate go to
[this fork's Issues](https://github.com/otternetwork/mcfriend-advanced/issues): there are forms in English and
Russian. Problems with Sollarix's own builds, 1.16.5 included, go to
[Sollarix's Issues](https://github.com/Sollarix-Software/mcfriend-advanced/issues). Please report a vulnerability
privately, see [`.github/SECURITY.md`](.github/SECURITY.md).
How to cut a release and maintain the repository — [`docs/MAINTAINING.md`](docs/MAINTAINING.md).

## Authors and license

The author of the mod is **DoNila** (`net.donila.friend`); `LICENSE` in the root records his rights.

In a public statement the author **allowed the community to extend and port the mod** —
“do whatever you want with Borya” — on the single condition: **do not monetize it**.
The basis, quotes and limits are in [`docs/AUTHOR_PERMISSION.md`](docs/AUTHOR_PERMISSION.md),
the screenshot is [`docs/author-permission.png`](docs/author-permission.png).

That is why there will be no paid access to builds, no selling of the mod and no ads inside the builds.

The port and shared code are by norwenkenji and contributors; QoL improvements by Kenshelent;
further development by [Sollarix Software](https://github.com/Sollarix-Software); this fork, the Forge 1.20.1 port of
Kenshelent's features and the fixes marked above by [otternetwork](https://github.com/otternetwork).
Every contributor's work is preserved in the git history.

The code added in this fork can be used anywhere, as long as the source of your work stays public and open to forks:
see [`LICENSE-OTTER.md`](LICENSE-OTTER.md).
