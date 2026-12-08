# Contributing

## Bug reports

1. Check that the bug is reproducible on `master` and not already reported.
2. Include the LibreBlock version or commit, your OS and the log (first exception first). Paste logs in a code block, not on third party sites.

## Development

See [doc/contributing/Development.md](doc/contributing/Development.md).

## Clean room

LibreBlock contains no code from Minecraft and is written without looking at it. Read [doc/CleanRoom.md](doc/CleanRoom.md) before contributing code.

- Never copy, translate or paraphrase the game's code, decompiled or otherwise, and never use its mappings.
- If you have read the game's code (decompiled, deobfuscated, leaked or in a mod's source that includes it), you may write specs in the dirty room, but not code for this repository in the areas you read.
- Write behavior specs with [doc/specs/TEMPLATE.md](doc/specs/TEMPLATE.md). Only specs from parity tests are public; run `python3 util/cleanroom/check_spec.py --public doc/specs` before opening a pull request.
- By opening a pull request with code, you declare that you wrote it without access to the game's code.
- Don't paste text or tables from the Minecraft Wiki: its license is not compatible with the GPL. Facts are fine, in your own words.
- Never commit the game's files or data generated from them (jars, assets, data generator reports, worlds).

## Questions

Open an [issue](https://github.com/360900/LibreBlock/issues).
