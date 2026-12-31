# Headless

LibreBlock renders the game and the in-game title screen itself. Only crashes open a window outside of it, in a process of its own.
You can turn off the client title screen, rendering, or both.

## Start arguments

### Title screen

To skip the title screen and connect directly, add `--no-title` together with `--connect` or `--local`.
`--no-eros` is a deprecated alias for it.

### Rendering

To disable rendering, just add `--no-rendering` as start argument.

## Disable all gui

To disable all gui components you can also just add `--headless` as argument.
If present, rendering and the crash window will be disabled: reports are only written and printed. `LIBREBLOCK_CRASH_WINDOW=off` in the environment turns off just the window.

## Auto connect

Common options:

| Argument             | Description                                                                                                                                                            | Example  | Default                                                                   |
|----------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------|---------------------------------------------------------------------------|
| `--protocol-version` | Use a specific version to connect                                                                                                                                      | `1.20.4` | `automatic`                                                               |
| `--account`          | Id of a saved account, or a name to play offline. You can save an account with the `account` cli command. A name without a saved account is used for this start only   | `moritz` | The selected account, or an offline account with the computer's user name |

Without a window the client ends with the connection: with exit code `0` when it left itself, otherwise with `1`, after a line in the log that names the reason the server gave or says that the server closed the connection.

### Local

| Argument            | Description                  | Example                 | Default                                               |
|---------------------|------------------------------|-------------------------|-------------------------------------------------------|
| `--local`           | Set connection mode to local | -                       | -                                                     |
| `--world-generator` | Type of the world generator  | `debug`, `flat`, `void` | `flat`                                                |
| `--world-storage`   | Type of the world storage    | `debug`, `memory`       | `memory`, or `debug` with the `debug` world generator |

Example: `java -jar LibreBlock.jar --local`

### Server

| Argument    | Description                                | Example       | Default |
|-------------|--------------------------------------------|---------------|---------|
| `--connect` | Set connection mode to server              | -             | -       |
| `--address` | Address (with optional port) to connect to | `hypixel.net` | -       |

Example: `java -jar LibreBlock.jar --connect --address=hypixel.net --protocol-version=1.19.4 --account=moritz`

## CLI

LibreBlock features a command line shell, that can be used to manage it. Auto complete is available everywhere. It can also be accessed in the normal chat (starting with a dot `.`)

### Account

- `account add online`
- `account add offline moritz`
- `account list`
- `account list @[type=libreblock:microsoft_account]`

### Ping

- `ping hypixel.net`
- `ping hypixel.net 1.8.9`

### Connect

- `connect hypixel.net 1.19.4` (needs a selected account)

### Connection

- `session list`
- `session disconnect @`
- `session select 0` (The current selected session is used for session specific other commands. `session list` shows the ids; a single session needs no selecting)

### Say

- `say Moritz is the best developer ever!`

There are way more commands, those are just examples.
