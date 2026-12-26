# Minecraft Versions

LibreBlock speaks the protocol of one release itself, currently 26.4. Servers of older releases are joined through the embedded ViaVersion, which translates every packet.

That release is registered in `org.libreblock.protocol.versions.VersionLoader`. Its packet ids come from [packet_ids.json](/src/main/resources/assets/libreblock/data/packet_ids.json), which is generated from reviewed specs
(see [Data Tables](/util/ReadMe.md#data-tables)), and so do its registries.

Versions whose registries still come from PixLyzer (1.20.4) are in the [versions.json](/src/main/resources/assets/libreblock/mapping/versions.json). No new versions are added there.

## versions.json

The file is a huge json object, see below:

```json
{
  "<Version id>": {
    "name": "<version Name>",
    "packets": "<version id or custom packets>",
    "protocol_id": "<protocol id>",
    "type": "*snapshot*|release|april_fool"
  }
}
```

The json key is custom one, normally the same as the protocol id (if so, you can omit the versionId field). Because Mojang needed to change the versionIds in 1.16.4-pre1 (["New network protocol scheme, with a high bit (bit 30) set for snapshots. The protocol version will increase by 1 for each snapshot, but full releases may keep the same protocol version as the previous full release in cases where the network protocols are compatible"](https://www.minecraft.net/en-us/article/minecraft-1-16-4-pre-release-1)), I needed to change the version ids. The version id will now increment for each version/snapshot, but only if the protocol id changes too. Used for sorting and even more important: Multi protocol support. The number simply is bigger if the version is newer.

## Example

```json
{
  "753": {
    "name": "1.16.3",
    "packets": 740
  }
}
```

## Mapping

`packets` can be an int, if so the version mapping of the corresponding version will be used. If one packet is added, removed, shifted, or simply it's id changes, you need to provide the full packet mapping. The id depends on the order.

```json
{
  "packets": {
    "c2s": [
      "confirm_teleport"
    ],
    "s2c": [
      "entity_object_spawn"
    ]
  }
}
```

All packets in `packets` are by default in `PLAY` state. If you need to specify another state, use:

```json
{
  "packets": {
    "c2s": {
      "play": [
        "confirm_teleport"
      ]
    },
    "s2c": {
      "play": [
        "entity_object_spawn"
      ]
    }
  }
}
```

The packet id is index aware, the packet id is inferred by the index. All ids are mapped in code (`DefaultPackets.kt`) to their corresponding classes by the name.

---
Note: Do not check for `protocol_id` (especially in entity data or packets), this data is not reliable (because snapshot ids are that much higher)! Use version ids.

## How to support a newer release

Never open the game's code, deobfuscated or decompiled, and no mappings either. What changed comes from specs, see [Clean room](CleanRoom.md).

1. Get the specs of the new release reviewed: at least `protocol/packet-changes`, the per-state packet specs and those the other data tables are made from. Where a spec is missing, ask for it.
2. Run `python3 util/assets_properties_generator.py <version>`, it adds the hashes of the assets to the `assets_properties.json`.
3. Run the scripts in `util/data`, they write the data tables, among them `packet_ids.json` with the packet names of every state and direction in id order. Do not edit the tables by hand.
4. Set the name and the protocol id at `VersionLoader`, and the other places that name the release (search for both).
   Create a constant with a new version id (higher than the previous one) at `org.libreblock.protocol.protocol.ProtocolVersions`, you will use it to compare 2 versions.
5. Implement the packet changes of `protocol/packet-changes`: new packets go into `DefaultPackets.kt` with the name from the table, others are adjusted in their classes.
6. Update ViaVersion to a release that knows the new protocol, so that older servers still work.
7. Run the unit and integration tests and the [parity tests](contributing/ParityTests.md), then start a server of the new release and join it.
