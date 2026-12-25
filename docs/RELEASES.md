# Releases

Downloads, release notes and SHA-256 checksums of every jar are on the GitHub releases page:
https://github.com/otternetwork/mcfriend-advanced/releases (latest:
https://github.com/otternetwork/mcfriend-advanced/releases/latest).

The same jars are published on the store pages:

- Modrinth: https://modrinth.com/project/b3VWTSvK
- CurseForge: https://www.curseforge.com/minecraft/mc-mods/borya-packmate

## Release targets

One mod, five builds. The files are NOT interchangeable: a jar for the wrong game version or loader does not load.

| MC | Loader | File |
|---|---|---|
| 1.21.1 | Fabric (needs Fabric API) | `mcfriend-<version>-1.21.1-fabric.jar` |
| 1.21.1 | Forge | `mcfriend-<version>-1.21.1-forge.jar` |
| 1.21.1 | NeoForge | `mcfriend-<version>-1.21.1-neoforge.jar` |
| 1.20.1 | Forge | `mcfriend-<version>-1.20.1-forge.jar` |
| 1.20.1 | NeoForge | `mcfriend-<version>-1.20.1-neoforge.jar` |

`<version>` is the tag without `v`, for example `mcfriend-1.3.4-packmate-1.20.1-forge.jar`. Versions end in
`-packmate` since v1.3.2-packmate (`-otter` before). Loader versions and build folders: README, "Build targets".

1.16.5 (Fabric and Forge) jars were released only in v1.0.0-otter and v1.1.0-otter. The 1.16.5 code here is
Sollarix's and gets none of this fork's changes; for 1.16.5 take
[Sollarix's releases](https://github.com/Sollarix-Software/mcfriend-advanced/releases). CI still builds it, as a
non-blocking check.

## Where the version comes from

The base version is the single `mod_version` field in [`version.properties`](../version.properties); every
target reads it. CI and release pass `-Pmod_version=...` and do not rewrite files in git. A push or PR build is
`<base>-dev+<short sha>`; a release from tag `vX.Y.Z...` gets `X.Y.Z...` inside the mod. `mod_version` must equal
the tag without `v`, or `release.yml` stops.

How GitHub, Modrinth and CurseForge read the tag (`release.yml`, `tools/publish-common.sh`):

| Tag | GitHub | Modrinth `version_type` / CurseForge `releaseType` |
|---|---|---|
| `v1.3.4-packmate` (`v1.3.1-otter` before) | normal release (Latest) | `release` |
| `v1.1.0` | normal release (Latest) | `release` |
| `v1.4.0-packmate.rc.1`, `v1.1.0-beta.1`, `v1.1.0-rc.1` | prerelease | `beta` |
| `v1.1.0-alpha.1` | prerelease | `alpha` |

Any other suffix after a hyphen is a prerelease and `beta`; a suffix containing `alpha` is `alpha`.

Each jar goes to Modrinth as its own version `<version>+<mc>-<loader>` (for example `1.3.4-packmate+1.21.1-fabric`),
then to CurseForge with the same display name. Fabric builds declare the required dependency Fabric API. A version
or file that is already uploaded is skipped.

## Release gate

`release.yml` builds without tests, so it releases a tag only if the newest `ci.yml` run for the tagged commit
(a push to `otter`, or `gh workflow run ci.yml --ref <tag>`) passed the five release targets above. How to tag and
what to do when a release breaks: [`MAINTAINING.md`](MAINTAINING.md).

## Install

1. Install the loader with its official installer.
2. Put ONE jar into the `mods` folder (`%APPDATA%\.minecraft\mods`).
3. Start that loader's profile.

On a server, the same jar goes into the server's `mods`: the mod is needed on both client and server.

## Upstream history

From Sollarix-Software/mcfriend-advanced, before this fork: 1.0.0 had six builds (1.21.1 Fabric/Forge/NeoForge,
1.20.1 Forge, 1.16.5 Fabric/Forge), and 1.0.5 added NeoForge 1.20.1 (47.1.106). Their files, checksums and test
notes are on [Sollarix's releases](https://github.com/Sollarix-Software/mcfriend-advanced/releases).
