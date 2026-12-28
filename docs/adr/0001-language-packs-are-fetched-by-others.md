# Language packs are downloaded by Dither Launcher or the browser

Putting every language in the APK would make it several times larger, and the keyboard has no internet permission, on purpose, because it sees everything typed. So English and all layouts are built in, and each other language's pack is a file on a GitHub pre-release. Dither Launcher fetches it and hands it over, or the user downloads it in the browser and picks the file. The keyboard holds each pack's checksum and refuses any other file.

## Consequences

- A changed pack needs a new version of the keyboard, since the checksums ship in it.
- The release that holds the packs must stay a pre-release: the launcher updates the keyboard from the repository's latest release.
