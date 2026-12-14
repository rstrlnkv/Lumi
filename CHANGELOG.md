# Changelog

All notable changes to Lumi are written here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

**English** · [Русский](CHANGELOG.ru.md)

## [Unreleased]

### Added
- On Android 10 and later, you can turn on automatic downloads over unmetered connections. Save the verified APK to Downloads when you’re ready to install it.

### Changed
- What’s new now follows the app language and groups changes by type.
- Automatic update checks follow your selected channel. Dev checks every two hours, Beta every six hours and Stable once a day. Android may defer a check.

## [0.2.0] - 2026-12-13

### Added
- Keep your chosen Stable, Beta or Dev channel across updates. Change it even with daily checks off, or silence update notifications separately.
- Lumi checks the publisher signature, APK details and build number before offering a newer release on GitHub.
- Start-page tiles show a site's real icon more often, the way Safari finds it: also icons the site keeps at its
  usual address without naming them, vector (SVG) icons, and icons that only appear once you open the site.
- A site that offers only a tiny icon gets a letter tile in the site's own colour on the start page, instead of a
  blurry little icon. Bookmark and History rows keep the small icon.
- A fresh Lumi starts with ten popular sites in Favorites (Google, YouTube, Wikipedia, Gmail,
  Amazon, Reddit, X, Instagram, GitHub and Netflix), so the start page is not empty. Delete the
  ones you do not want; they do not come back.
- Sites now ask before they look for or connect to devices on your home network or on your phone.
  You can allow or block each site.
- Lumi asks Android for the local network permission when a site needs it.
- A clear page when local network access is blocked.
- Once a day Lumi checks GitHub for a newer build and shows a notification; a tap opens the release.
  “Check for updates” and “Update channel” (Stable, Beta, DEV) are in Settings → Updates.
- About Lumi shows the update channel, when updates were last checked, and a “Check now” button.
- Settings are redesigned into categories: Appearance, Privacy, Sites and more. Appearance has Theme (System, Light,
  Dark, in Lumi's own colours), Wallpaper colours (off gives a monochrome palette) and the Address bar style.
- Settings → Privacy → Delete browsing data lets you choose what to delete: History, Cookies and site data, Cache,
  and Close all tabs. Private tabs stay.
- Settings → Sites: “Site data” lists the sites from your history so you can delete their data, “Sites without
  tracker protection” lists your exceptions, and “Local network access” shows and changes your answers.
- The shield sheet has “Delete data of this site”.
- “Downloads” in the More menu opens your downloads.
- Drag a tile on the start page to reorder your Favorites.

### Changed
- Favorites icons are larger (64 dp) and sharper (192 px), and use the site's touch icon or web app
  manifest icon. Icons saved before refresh once.
- Site icons and search suggestions no longer reach devices on your own network.
- The version line reads “0.1.0 DEV (Build N)”: the version, the channel and the build number.
- Menus are redesigned as rounded Material 3 groups.

### Fixed
- Site icons and search suggestions now load with a VPN or proxy that gives fake addresses.
- Sites you blocked from your local network before can ask again.
- A site's translucent bar at the bottom of the screen now colours the strip under the address bar too.
- Links that open another app, such as a bank's payment button or a phone number, work again: Lumi asks
  before it opens the app.
- The DEV badge on About Lumi has the size and place from the design.
- Missing and tiny site icons now show correctly for sites such as Google, YouTube, Amazon, Netflix and Instagram.
- A bottom bar that a site paints with its page decoration, as on netflix.com, now colours the strip under the
  Compact bar, and a new strip appears in the site's colour at once, without a white first frame.
- Icons on the bars are correct again after you change the theme.

## [0.1.0-dev.1] - 2026-11-14

### Added
- A bottom address bar in two styles, Compact and Classic, that slides away as you scroll and comes
  back when you scroll up or tap it.
- Tabs with a grid of large cards: swipe the bar to switch to the next tab, swipe up for the grid,
  swipe a card away to close it. Your tabs come back after a restart.
- Tab groups, with group chips in the grid and the bar's swipes kept inside the current group.
- A long-press menu for links and images: open, open in a new or background tab, copy, share and
  save the image.
- Tracker blocking, with a shield that counts blocked trackers and a per-site switch.
- Private tabs that leave no history, are locked behind your phone's screen lock and show a blank
  card in recent apps.
- History, bookmarks with folders, and a Library screen for both.
- A start page on every new tab with a grid of your favorite sites and their real icons.
- A choice of search engine (Google, DuckDuckGo, Yandex, Bing, Startpage, Ecosia), search
  suggestions as you type, and completion of the address you start typing.
- Downloads with a confirmation sheet, progress notifications and a Downloads list in the Library.
- Lumi can be your default browser: links and web searches from other apps open in Lumi, and Back
  returns to the app you came from.
- Pull down to refresh the page; the end of every page stays reachable above the bar.
- A new app icon, whose themed version shows the flash alone, a Russian translation, and an About
  Lumi screen with what's new and the licenses of the libraries Lumi uses.
- On a page that sets a theme colour, or has a header stuck to the top of the screen, the status bar takes that
  colour, and its icons turn light or dark so they stay readable. This also works in private tabs.
- On a site with its own solid bar stuck to the bottom of the screen, the Compact bar gets a solid background, so
  that bar does not show through between Lumi's buttons; a see-through bar leaves the Compact bar see-through, as
  on any other page. The space under the Compact bar takes that bar's colour when Lumi can read a plain colour from
  it, and the system navigation buttons turn light or dark to stay readable on it; a solid bar whose colour Lumi
  cannot read (an image or a gradient) leaves that space in the theme colour.
- A page that ends in a colour such as yellow or red continues in that colour under the collapsed bar.
- Pages that follow the system light or dark theme switch with it at once, without restarting Lumi.
