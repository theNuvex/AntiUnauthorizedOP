# Changelog

## 1.0.0 (2026-12-20)

First public release.

- Finds players with OP or a dangerous permission who are not in `allowed_names` and runs `punish_commands` on them.
  If the commands don't get rid of the problem the player is kicked.
- Monitor-only until `allowed_names` is filled in, so a fresh install can't ban its owner.
- `blocked_commands` are cancelled for everyone, also with a namespace (`minecraft:op`), in another case, or wrapped in
  `/execute ... run` or `/sudo`.
- `trusted_ips` pins a name or UUID to addresses, `name:yyyy-MM-dd` makes a trust entry expire.
- `op_audit` checks `ops.json` for operators that are not trusted.
- Alerts for staff when someone keeps trying blocked commands, tab completion hiding, and a rotating `security.log`.
- Anti-disable: the plugin switches itself back on if it is disabled while the server keeps running, and bans the player
  whose command looked responsible. Only the console or a trusted player can announce a stop or reload.
- The temporary whitelist after a punishment is written to `whitelist-state.txt`, so a crash can't leave it on for good.
- `/auop reload` refuses a config that would stop trusting the player who runs it.
- Console commands are only built for plain player names. A name like `@a` on an offline-mode server never ends up
  in `ban {player}`.
- Built for Paper/Spigot 1.13 and newer and for Java 8 up to the newest versions. Built with Gradle.
