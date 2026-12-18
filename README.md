# WinterFun

Christmas activities for a Paper 26.2 server, all in one plugin.

| Command | What |
|---|---|
| `/snowfight join` · `leave` · `top` | Snowball fight arena: snowballs knock players back, first to 10 hits wins a present. Admin: `/snowfight setarena` |
| `/santa` | Santa's sleigh flies over spawn every day (18:00 by default) and drops presents. Admin: `/santa now`, `/santa sethere` |
| `/secretsanta` | Put a gift in the box; on December 25 everyone gets someone else's gift. `/secretsanta status` · admin `deal` |
| `/icerace go` · `top` · `stop` | Ice boat race with checkpoints and best times. Admin: `setstart`, `addcheck`, `clearchecks`, `setfinish` |
| `/candy` | Daily candy-cane hunt near spawn, with hints. Find them all for presents |
| `/pet [name]` | Your own snow golem that follows you and throws snowballs at monsters |
| `/tour` | Welcome tour for new players (spectator fly-through). Admin: `/tour add <text>`, `/tour clear` |
| Chest shops | Sign on a chest: `[shop]` / amount / price (e.g. `2 diamond`). Buyers right-click the sign |
| `/farm on\|off\|list\|set <name> [r]\|remove` | Keep a farm's chunks loaded, or let them go (admin) |
| `/wrap [player]` | Wrap the item in your hand as a gift ("From: you"), optionally only for one player |
| `/newyear` | Countdown + fireworks show + a present for everyone at midnight on Dec 31. Admin: `/newyear test` |
| `/backup [now]` | Zips the whole world every day (05:00 by default), keeps the newest 7 (admin) |

Permission for admin parts: `winterfun.admin` (op by default). Settings are in `config.yml`.

## Build

Needs **JDK 25** and the Paper 26.2 server jar (or `paper-api` 26.2).

```
javac --release 25 -encoding UTF-8 -cp paper-26.2.jar;libraries/* -d build src/**/*.java
copy src\*.yml build\
jar --create --file WinterFun-1.0.0.jar -C build .
```