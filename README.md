<p align="center"><img src="docs/logo.svg" width="110" alt="logo"></p>
<h1 align="center">SnapSift</h1>
<p align="center">Your screenshots, finally findable.</p>
<p align="center"><a href="https://github.com/akhil-rashed/SnapShift/releases"><b>Download SnapSift.apk</b></a> · Android 11 or newer</p>

SnapSift is an offline screenshot organizer for Android that turns a cluttered gallery into a searchable library. "Snap" stands for your screenshots, and "Sift" means to sort through and pick out what matters.

> The previews are illustrations of each screen, not device captures.

## Browse and organize

| | | |
|:-:|:-:|:-:|
| <img src="docs/home.svg" width="220" alt="home"> | <img src="docs/search.svg" width="220" alt="search"> | <img src="docs/collections.svg" width="220" alt="collections"> |
| **Home** | **Search** | **Collections** |
| <img src="docs/tags.svg" width="220" alt="tags"> |  |  |
| **Tag results** |  |  |

- Home shows your latest three screenshots and filter chips
- The bottom bar keeps Home, Search and Collections together, with Settings on its own
- Search reads text found in screenshots and your personal notes
- Collections can be folders or built from tags
- Tap any tag to see every screenshot with it

## Preview and edit

| | | |
|:-:|:-:|:-:|
| <img src="docs/preview.svg" width="220" alt="preview"> | <img src="docs/chat.svg" width="220" alt="chat"> | <img src="docs/fullscreen.svg" width="220" alt="fullscreen"> |
| **Preview** | **Chat and notes** | **Full screen** |
| <img src="docs/crop.svg" width="220" alt="crop"> | <img src="docs/more_menu.svg" width="220" alt="more_menu"> | <img src="docs/aspect_ratio.svg" width="220" alt="aspect_ratio"> |
| **Crop** | **More menu** | **Aspect ratio** |

- Title, date, tags, details, chat view and personal notes
- Tap the preview for full screen; pinch to zoom and drag
- Tap the left or right side of the preview for the previous or next screenshot
- Deleting keeps you on the preview, and lists keep their scroll position
- Perspective crop with corners and edges
- More: rotate, reset, and aspect ratios (Free, Original, 1:1, 4:3, 3:4, 16:9, 9:16)
- Crop, save, share and delete

| | | |
|:-:|:-:|:-:|
| <img src="docs/side_tap.svg" width="220" alt="side_tap"> |  |  |
| **Tap the sides** |  |  |

## Navigation bar and effects

| | | |
|:-:|:-:|:-:|
| <img src="docs/navigation_styles.svg" width="220" alt="navigation_styles"> | <img src="docs/lens_effect.svg" width="220" alt="lens_effect"> | <img src="docs/preview_sliders.svg" width="220" alt="preview_sliders"> |
| **Three styles** | **Lens** | **Sliders** |

Choose the style in **Settings > Navigation bar**. It applies to the main bar, preview bar, crop bar, menus, long press popup and preview size sliders.

| Style | Look |
|---|---|
| **Lens** (default) | Glass that blurs and bends what is behind it |
| **Liquid** | Glass with a draggable, stretching blob |
| **Classic** | The earlier simple glass look |

Bars show icons only; popups and menus show names. Settings also has a switch for blur and one for animations.

## Shortcuts and multi select

| | | |
|:-:|:-:|:-:|
| <img src="docs/shortcuts.svg" width="220" alt="shortcuts"> | <img src="docs/multiselect.svg" width="220" alt="multiselect"> |  |
| **Long press** | **Multi select** |  |

Long press a screenshot for Crop, More, Save, Share and Delete. Tap more screenshots to share or delete them together.

## Settings

| | | |
|:-:|:-:|:-:|
| <img src="docs/settings.svg" width="220" alt="settings"> | <img src="docs/settings_options.svg" width="220" alt="settings_options"> | <img src="docs/settings_more.svg" width="220" alt="settings_more"> |
| **Appearance** | **Options** | **More** |
| <img src="docs/about.svg" width="220" alt="about"> |  |  |
| **About** |  |  |

- Colors, light or dark, font and preview sizes
- Analysis on app open, in the background, and notifications
- Home stack, screen text, high quality previews, blur, animations and sort order
- Analyze again and clear notes
- Share the app, send feedback (wavoflo@gmail.com), privacy, terms and licenses

## Themes

<img src="docs/themes.svg" width="360" alt="themes">

Classic, Midnight, Ocean, Forest, Sakura and Sunset.

## Home screen widgets

<img src="docs/widgets.svg" width="360" alt="widgets">

Recent and search, Scan screenshots, SnapSift home, Latest code, Quick tags, Share latest, Latest screenshot, Search bar, Screenshot stats, Latest note.

## Permissions

- Photos: to find and read screenshots
- Notifications: to show analysis progress

## Limitations

- Bengali script and emojis are not recognized; romanized Bangla works
- Titles, tags and chat speakers are estimated, so they can be wrong
- Live blur needs Android 12 or newer
- Lens bending on bars and popups needs Android 13 or newer and blur turned on
- Battery savers can delay background analysis

## Build

1. Put `SnapSift.zip` in the repository root.
2. Put the workflow at `.github/workflows/build.yml`.
3. Add the secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.
4. Open **Actions**, choose **Build APK from zip** and press **Run workflow**. The release contains `SnapSift.apk`.

## Developer

Akhil Rashed · [@akhil-rashed](https://github.com/akhil-rashed)
