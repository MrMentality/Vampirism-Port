# Optional recipe viewers

Vampirism Port targets Minecraft 1.20.1 / Fabric / Java 17. JEI, EMI and REI are
optional, client-side integrations. Vampirism does not bundle these viewers.

Reference versions for local testing:
- EMI 1.1.24+1.20.1+fabric
- REI 12.1.785+fabric with its own dependencies (Architectury 9.2.14 and
  Cloth Config 11.1.118).
- Existing JEI support remains available.

The six original categories are hunter weapon table, alchemical cauldron,
tasks, blessings, potion table and alchemy table. Additional reference displays
cover oil application and removal, holy water brewing, repairs, cauldron fuel,
and blood sieve conversion. They are views of existing operations, not
new crafting recipes. Dynamic altar rituals without item outputs are not
represented as ordinary crafting recipes.

Potion and alchemy table amounts describe a batch, not a separate charge for
every bottle. Task/reward and conditional operation data are for reference.
The blood sieve displays local registry data; a server datapack may differ.
Oil is a dedicated category (rather than a generic crafting tree).

## Transfer

The native adapters only offer input transfer for the weapon table and
alchemical cauldron (including cauldron fuel), and only when the current menu,
faction, skills, recipe, synchronized lava quantity, output compatibility,
empty target slots and empty cursor permit it. Exact custom NBT, fluids and
other conditional operations must be handled manually. No output is extracted
and no new network transfer protocol is added.

REI transfer also requires its own compatible server-side support. When it
is absent, use REI to inspect recipes and add ingredients manually.

When running multiple viewers, the same native category IDs avoid duplicated
custom categories in the EMI/JEI bridge. The viewers themselves manage
their overlay/keybind behavior. Full GUI and multiplayer transfer validation
on the chosen client mod combination remains necessary.
