# Privacy

[Polski](PRIVACY.pl.md)

Nivertype has no accounts, ads or trackers. The author runs no server and receives no data from the app.
**Nivertype never sends what you type off your phone.** The only possible exception is voice typing, described below.

## Connections
| Address | Purpose | What is sent |
|---|---|---|
| `api.github.com` and GitHub's file servers | updates | a request for the latest release and the file download |

GitHub also sees your IP address, as when you open any web page. The keyboard checks for updates in the background every few hours
and whenever you ask it to. You can turn background checks off in the app, under **Updates**.

## Permissions
| Permission | Used for |
|---|---|
| Microphone | voice typing, only after you tap the microphone above the keys |
| Notifications | news about a new version |
| Installing apps | Nivertype updates |
| Screenshots folder | screenshots in the clipboard; read-only access to the folder you choose |

Speech is recognized by a system service, on the phone by default. If you turn off "On this phone only (offline)", the service (for example Google's) may send the recording to its server.

## What the keyboard stores on your phone
- Learned words and word pairs, typos you corrected yourself and corrections you undid, what the language model learned (numbers only, no text), how far your finger usually lands from each letter, your shortcuts, pinned texts and recent emoji. You can delete them in the settings and turn learning off.
- The last answer from GitHub about the latest release, so it isn't downloaded again without need.
- Where your finger landed on the last letters is kept in memory only, to pick the right correction. It is cleared when you switch fields.
- Clipboard history is kept in memory, and copies of images in the app's private folder. All of it disappears after an hour.
- The keyboard learns nothing in password fields.
- Android doesn't include this data in its own backup. A backup file is created only when you ask for it, and it is encrypted with your password (AES-256).
- Uninstalling Nivertype removes all of its data from the phone, except backups you saved to a file.
