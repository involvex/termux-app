# Phone launcher

InVxTermux can act as an optional Android **Home** app. The app icon still opens
the terminal. After you opt in, the Home button opens a graphical home screen
with a dock, app drawer, and widgets.

This is **off by default**.

## Enable

1. Open **Settings → InVxTermux → Phone launcher**
2. Turn the switch on
3. When prompted, open Android Home-app settings and pick **InVxTermux**

You can also set `enable-home-screen-launcher=true` in `~/.termux/termux.properties`
and run `termux-reload-settings`. An in-app Settings toggle wins after you change
it.

To leave launcher mode, turn the switch off, then pick another Home app in
Android settings.

## Home screen

| Gesture / control | Action |
|---|---|
| Home button | Opens the graphical home (wallpaper + dock) |
| Dock **Terminal** pin | Opens the InVxTermux terminal |
| Other dock pins | Launch Phone, Messages, Browser when those apps exist |
| Long-press a dock pin | Replace or unpin (Terminal stays pinned) |
| Empty dock slot | Opens the app drawer to pin an app |
| Long-press an app in the drawer | Pin it to the first empty dock slot |
| **Apps** or swipe up | Searchable app drawer |
| **Widgets** or swipe left | Widget page |
| **Add widget** | System widget picker |

Back on the home screen stays on home. Back from a terminal opened via the dock
returns to the home screen.

Widgets need InVxTermux to be the default Home app so Android can bind them.

## What this is not

The first ship does not include icon packs, folders, notification dots, Material
You, or a `launcherctl` shell command. The terminal workflow (drawer Preview,
`~/repos`, Bun) is unchanged.
