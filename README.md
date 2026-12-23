# AntiUnauthorizedOP

Paper/Spigot plugin against stolen or abused OP. If someone who isn't on your list gets OP or a dangerous permission,
they get deopped and banned (you pick the commands). It also blocks commands like `/op`, `/pl` and `/lp` for everyone,
and turns itself back on if somebody disables it with PlugMan.

Tested on Paper 1.21.1, should work from 1.13 up. Java 8+. No Folia.

[فارسی](README.fa.md)

## Setup

1. drop the jar in `plugins/` and start the server
2. open `plugins/AntiUnauthorizedOP/config.yml` and put your name or UUID in `allowed_names`
3. `/auop reload`

Until you do step 2 it only logs and won't ban anyone. Check with `/auop info`.

## Commands

| command | what it does |
|---|---|
| `/auop info` | status and settings |
| `/auop check <player>` | why a player is or isn't flagged |
| `/auop reload` | reload the config |
| `/auop debug` | more console output |

Permission is `auop.admin` (op by default).

## Good to know

- On offline mode servers anyone can use your name. Lock it to your IP with `trusted_ips` or use a login plugin.
- The default punish commands include `lp user {player} clear`, which wipes their permissions. Remove it if you don't want that.
- `config.yml` isn't overwritten on updates, so check the changelog for new entries.
- Aliases from `commands.yml` or other plugins aren't detected, add them to `blocked_commands`.
- Anti-disable is a safety net, not magic. Don't give plugin manager access to people you don't trust.

Everything it does is written to `plugins/AntiUnauthorizedOP/security.log`.

## Building

```
./gradlew build
```

Needs JDK 17 or newer, the jar ends up in `build/libs/`.

## License

GPL-3.0, see [LICENSE](LICENSE).
