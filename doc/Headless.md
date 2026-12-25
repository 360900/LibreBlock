# Headless

LibreBlock renders the game and the in-game title screen itself. JavaFX is only started lazily for crash and error dialogs.
You can turn off the client title screen, rendering, or both.

## Start arguments

### Title screen

To skip the title screen and connect directly, add `--no-title` together with `--connect` or `--local`.
`--no-eros` is a deprecated alias for it.

### Rendering

To disable rendering, just add `--no-rendering` as start argument.

## Disable all gui

To disable all gui components you can also just add `--headless` as argument.
If present, rendering and the JavaFX dialogs will be disabled.

## Auto connect

Common options:

| Argument             | Description                                                                                                                                                                      | Example  | Default              |
|----------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------|----------------------|
| `--protocol-version` | Use a specific version to connect                                                                                                                                                | `1.20.4` | `automatic`          |
| `--account`          | UUID of the account to use. You can create an account with the `account` cli command. If the account does not exist, a temporary account with that name is automatically created | `moritz` | Username of computer |

Without a window the client ends with the connection: with exit code `0` when it left itself, otherwise with `1`, after a line in the log that names the reason the server gave or says that the server closed the connection.

### Local

| Argument            | Description                  | Example                 | Default  |
|---------------------|------------------------------|-------------------------|----------|
| `--local`           | Set connection mode to local | -                       | -        |
| `--world-generator` | Type of the world generator  | `debug`, `flat`, `void` | `debug`  |
| `--world-storage`   | Type of the world storage    | `debug`, `memory`       | `memory` |

Example: `java -jar LibreBlock.jar --local`

### Server

| Argument    | Description                                | Example       | Default |
|-------------|--------------------------------------------|---------------|---------|
| `--connect` | Set connection mode to server              | -             | -       |
| `--address` | Address (with optional port) to connect to | `hypixel.net` | -       |

Example: `java -jar LibreBlock.jar --connect --address=hypixel.net --protocol-version=1.19.4 --account=9e6ce7c5-40d3-483e-8e5a-b6350987d65f`

## CLI

LibreBlock features a command line shell, that can be used to manage it. Auto complete is available everywhere. It can also be accessed in the normal chat (starting with a dot `.`)

### Account

- `account add online`
- `account list`
- `account list @[type=libreblock:microsoft_account]`

### Ping

- `ping hypixel.net`
- `ping hypixel.net 1.8.9`

### Connect

- `connect hypixel.net 1.19.4`

### Connection

- `session list`
- `session disconnect @`
- `session select 1` (The current selected session is used for session specific other commands)

### Say

- `say Moritz is the best developer ever!`

There are way more commands, those are just examples.
