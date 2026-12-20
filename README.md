# AntiUnauthorizedOP

[![Build](https://github.com/theNuvex/AntiUnauthorizedOP/actions/workflows/release.yml/badge.svg)](https://github.com/theNuvex/AntiUnauthorizedOP/actions/workflows/release.yml)
[![License: GPL v3](https://img.shields.io/badge/license-GPLv3-blue.svg)](LICENSE)

A Paper/Spigot plugin that looks for players who have OP or dangerous permissions without being allowed to, and
punishes them. It also blocks sensitive commands for everybody and tries to stay alive if someone disables it
while the server is running.

[فارسی](README.fa.md)

Tested on Paper 1.21.1. It is built against the 1.20.1 API and only uses calls that exist since 1.13, so it should
load on anything from 1.13 up to the current versions (Java 8 or newer). Reports from other versions are welcome.

## How it works

- Every 2 seconds (configurable) all online players are checked for OP and for permissions that match
  `dangerous_permissions`. A second, cheaper scan looks at the OP flag only, every half second.
- Commands that can change permissions (`op`, `lp`, ...) trigger an extra check right afterwards. Players are also
  checked when they join.
- Anyone who is not on the trust list and fails the check gets `punish_commands` run on them (deop, ban, ...). If that
  doesn't solve it, they are kicked.
- `blocked_commands` are cancelled for everyone, trusted players included. Case, leading slashes (`//wand`),
  `namespace:` prefixes and commands inside `/execute ... run` or `/sudo` are all taken into account.
- Everything important goes to `security.log` (UTF-8, rotated), whatever the console verbosity is.

## Installation

1. Download the jar from the [releases page](../../releases) and put it in `plugins/`, then start the server once.
2. Open `plugins/AntiUnauthorizedOP/config.yml` and replace `CHANGE_ME` in `allowed_names` with your own name or UUID.
3. Run `/auop reload`.

While `allowed_names` is empty or still says `CHANGE_ME` the plugin only watches and logs. Nobody gets punished, so a
fresh install can never ban its owner. `/auop info` tells you if punishments are `active` or `MONITOR-ONLY`.

## The config file

It lives in `plugins/AntiUnauthorizedOP/config.yml`. It is created on the first start and never overwritten by the
plugin, so editing the copy inside the jar or in the source does nothing on a server that already started once. Run
`/auop reload` after editing. If the file has a YAML error the plugin says so and keeps the old settings (on startup it
stays in monitor-only mode).

## Trusting players

```yaml
allowed_names:
  - "7b2c0a6e-1d3f-4b6a-9a52-0d6f3c1e8f10"   # UUID, survives name changes, preferred
  - "Moderator:2026-12-31"                  # name, trusted until that day (inclusive)

trusted_ips:                                  # optional
  - "Moderator=203.0.113.7"
```

On an online-mode server use UUIDs. On an **offline-mode** server anybody can join with any name, so a name proves
nothing: pin it to an address with `trusted_ips` (a pinned player who connects from another address is not trusted) or
protect the names with a login plugin. The plugin warns about this on startup. Behind a proxy the address it sees is the
proxy's. Put names in quotes, YAML turns a bare `yes`, `no`, `on` or `off` into a boolean.

## Commands and permissions

| Command | Permission |
|---|---|
| `/auop help`, `/auop info` | `auop.info` |
| `/auop check <player>` | `auop.check` |
| `/auop debug` | `auop.debug` |
| `/auop reload` | `auop.reload` |
| (alerts about repeated blocked-command attempts) | `auop.alert` |
| all of the above | `auop.admin` |

They all default to op. An untrusted OP gets punished though, so in practice give them to trusted players or a
permission group.

## Configuration

Every option is explained in [`config.yml`](src/main/resources/config.yml). The ones you will use most:

| Option | |
|---|---|
| `allowed_names`, `trusted_ips` | who is trusted |
| `punish_commands` | console commands run on a detection, `{player}` is replaced |
| `dangerous_permissions` | patterns only trusted players may have (`x.*` matches `x` and everything below it) |
| `blocked_commands` | commands nobody may run in game |
| `enable_punish` | `false` = only detect and log |
| `op_audit` | report (and optionally deop) operators in `ops.json` who aren't trusted |
| `anti_disable` | self protection, see below |

The default `punish_commands` contain `lp user {player} clear`, which wipes all permissions and groups of the player
for good. Remove it if you don't want that.

## Anti-disable

If the plugin gets disabled while the server keeps running, it switches itself back on in the next tick and bans the
player whose command looked responsible (if there was one). It goes through other plugins' schedulers for that,
because Bukkit won't schedule anything for a disabled plugin. Stops, restarts and reloads are left alone, but only when
the console or a trusted player typed them, and the number of automatic re-enables per minute is limited.

This depends on how the plugin manager works internally. It is a safety net, not a guarantee, and it can't survive a plugin
manager *unload* or somebody deleting the jar. The real protection is not giving plugin manager access to people you
don't trust.

## Building

```
./gradlew build
```

You need JDK 17 or newer for Gradle, the jar is compiled for Java 8 and ends up in `build/libs/`. Tests use JUnit 5, the
integration tests use [MockBukkit](https://github.com/MockBukkit/MockBukkit).

Pushing to the main branch runs the build and creates a GitHub release for the `version` in `gradle.properties` if
there isn't one yet.

## Limitations

- The plugin reacts after a permission change was applied, it can't stop the change itself.
- Folia is not supported, it uses the classic Bukkit scheduler.
- Blocking works on what the player types. Aliases from `commands.yml` are expanded later and aren't checked, so block
  the real command and not only the alias.

## Contributing and security

See [CONTRIBUTING.md](CONTRIBUTING.md). Please report ways around the plugin privately, as described in
[SECURITY.md](SECURITY.md).

## License

GPL-3.0-or-later, see [LICENSE](LICENSE).
