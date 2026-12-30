# Development
Generally I'd say TBA, but some basic rules are here. Feel free to contact me first, before developing huge things. May be better.

## Git Rules
- `master` must always be stable and functional.
- No force pushes (or modifying the git history) in protected branches (aka. `master`).
- Bigger features on own branches. Merge only via Merge Request.

## Git access

- Don't just request developer access, I'll not just give you access, instead create a fork, and a pull requests, we will accept (or decline) it. Probably a bit of discussion.
- If you develop here for a while, you can request developer access, and I'll contact it. But probably you won't need it, but I'll probably don't refuse to give it to you.

## Pull Requests

- Just create a pull request (github, gitlab.com or gitlab.bixilon.de)
- Send me patch files per email

## Where to start

- Issues (just browse through them and pick an interesting one)
- Todos: In the code are many todos. Just search for them and resolve them.
- Interesting features you'd like to have included

## What not to include

- This is a non-profit project, so don't include anything that makes money or includes closed source code.
- No connections to other servers than mojang or resources (aka this or another git repo).
- No ads, no data collection, nothing in this direction.
- No copyright protected content.
- Server specific support (Consider writing a [mod](/doc/Modding2.md)).

## How to start

1. Fork the repository
2. Clone your fork
3. Create a branch and start developing there
4. Implement a feature (feel free to ask if you have questions)
5. Test and check for impacts
6. Submit **P**ull **R**equest (target branch should be `master`)
7. Wait for merge

## Libraries

Every package contains the license texts of all that comes from others: the folder [licenses](/licenses), with each text once. `components.json` lists the components:

- `libraries`: the Maven coordinates of the jars, `inside`: the libraries (or files) that contain it, a native statically linked into one for example
- `license` (an SPDX expression), `copyright` and `source`, where the texts are from
- `files`: its texts, `../LICENSE.md` is the GPLv3

`./gradlew checkLicenses` fails when a distributed library has no entry for exactly its version. All tasks that package the client run it. After adding or updating a library, read its license at the new version (also of what it contains: look for shaded classes, natives and their release notes), take over changed texts and then write the new version into the entry. The license must be compatible with the GPLv3 or later.
