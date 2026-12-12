# Linked packs

A resource pack that is a symbolic link, or that holds one, is only loaded when the link is allowed. Links let a pack point at files outside the pack folder, so LibreBlock asks you to allow each location yourself.

## Allowing a location

Create the text file `allowed_symlinks.txt` in the LibreBlock data directory (the folder that holds `resourcepacks`). It is read once at startup as UTF-8, so restart the client after changing it.

Each line allows the link targets it matches:

| Line | Allows a link whose stored target |
| --- | --- |
| `/home/me/packs/` | starts with this text |
| `[prefix]/home/me/packs/` | starts with this text |
| `[glob]/home/me/packs/*.zip` | matches this glob |
| `[regex]/srv/packs/[0-9]+` | matches this regular expression |

Blank lines and lines starting with `#` are ignored. The text a line is compared with is the target exactly as it is stored in the link.

If the file is missing, empty, or has a line that can not be read, no link is allowed.

## What is checked

- A link in the pack folder (or one dropped on the pack screen) is followed once. A link that points at another link is not a pack.
- Every link inside a pack folder must be allowed as well, at any depth.
- A pack that is, or holds, a link that is not allowed is skipped in the pack folder. When you drop it on the pack screen, a warning is shown and nothing is copied.
