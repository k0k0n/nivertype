# Security

[Polski](SECURITY.pl.md)

Found a vulnerability in Nivertype? Please don't open a public issue.
Use the private form instead: **Security → Report a vulnerability** in this repository. English and Polish are both fine.

Describe how to reproduce the problem and give the keyboard and Android versions. Fixes go into the latest release.

## What protects you
- Network code exists only in the `ota` package and runs in a separate `:ota` process. The release build fails if it appears anywhere else.
- The release build also checks the exact list of 7 permissions, the absence of logging, and that debug mode is off.
- The signing certificate must have this SHA-256 fingerprint:
  `ce0bcbeaa2a7904dd446205cedb08e057564287a9fcf43c2c0498f4667cb6f69`
- An update installs only if the package, version and signature match what the keyboard expects.
- The app has no external libraries apart from the Kotlin standard library.

To check a downloaded file yourself: `apksigner verify --print-certs nivertype-….apk`
