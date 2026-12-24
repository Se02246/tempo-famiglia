# Tempo Famiglia (English)

**Category-based screen time limits synced across devices — for yourself or for your child.**

[Italiano](README.md)

Tempo Famiglia lets you group apps into categories with a shared counter across all devices in a group — whether you want to cut back on social media yourself or manage screen time for a child. All rules are freely configurable, and the sync server is **self-hosted**: your data stays on your server, with no central server, no ads, and open-source code (MIT license).

## Highlights (v1.15)

- **Full Italian & English localization** (`res/values/strings.xml` + `res/values-en/strings.xml`, plus bilingual `/privacy?lang=en`).
- **Two usage paths on first launch ("Who is this device for?"):**
  - **For me** — self-control (e.g. social detox). This device is monitored and you set the limits. PIN is optional (recommended as light friction).
  - **For a child** — parental control, choosing between **Child's device** (monitored) and **Parent's device** (remote control, no local monitoring or permissions required).
- **Multiple groups on the same server** — a parent/manager device can link to multiple independent groups (e.g. "My devices", "Child's devices") with a switcher and a **"What do you want to manage?"** chooser at launch. Each monitored device belongs to a single group.
- **4 default unlimited categories** (seed only, freely editable):
  - **Games** (unlimited): Fortnite, Minecraft, Roblox.
  - **Entertainment** (unlimited): YouTube, Netflix, Prime Video, Disney+.
  - **Social** (unlimited): Instagram, Facebook, Threads, TikTok, X.
  - **Utility** (unlimited): WhatsApp, Calculator, Phone, Messages, Settings, Clock, Camera.
  Missing apps stay pre-assigned and activate automatically if installed.

## Set up your personal server in 10 minutes

1. Clone this repository on your server:
   ```bash
   git clone https://github.com/Se02246/tempo-famiglia.git
   ```
2. Run the Docker server from `server/` (see [DEPLOY.md](DEPLOY.md)). Port `3000`, persistent volume at `/data`.
3. Attach your HTTPS domain and verify `https://tempo.yourdomain.com/health` responds with `{"ok":true,...}`.
4. Open Tempo Famiglia, choose your mode, verify your server URL, and tap **Create a device group** to receive your `TF-XXXX-XXXX-XXXX` group code.
5. Link additional devices with the same server URL and group code.

Without a server, the app still works locally on a monitored device (no cross-device sync). Parent/remote mode requires a personal server.

## Permissions (monitored devices only)

- **Usage access** — detect the foreground app and count minutes per category.
- **Display over other apps** — show the blocking overlay when a limit is reached.
- **Notifications** — persistent discreet service notification and remaining-time warnings.
- **Unrestricted battery** — prevent Android from stopping background tracking.

No `AccessibilityService` and no `Device Admin`.

## Privacy & security

- Only package name, category, daily usage minutes, role, device name, and permission booleans are synced to **your** server.
- No screen contents, no location, no ads, no third-party analytics.
- Group codes are stored as salted HMAC-SHA256 hashes on the server and encrypted with Android Keystore on-device.
- Daily usage history (a few KB/day by category, device, and app) is kept permanently on **your** server and locally with no automatic expiration until you manually delete it from the app behind the PIN, with CSV/JSON export available.

## Development

```bash
# Android unit tests (JVM)
./android/scripts/run-unit-tests.sh

# Server tests
cd server && npm test
```

## License

[MIT](LICENSE)
