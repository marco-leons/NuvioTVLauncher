# Settings: how they are ordered, grouped and marked

What every setting follows, and why. The look of the panel and the shared pieces are in `docs/THEME.md`; this is about
which setting stands where and what it tells you. The first part is the rules for a new setting, the second is what
changed in 1.3.0-beta.3 with the reason for each change.

## Rules

### 1. Where a setting stands
Sort by three questions, in this order:

1. **Do many people change it?** What a new TV needs or most people try comes first. What hardly anyone touches comes last.
2. **Can you see it happen?** On a TV the page stands beside its settings. In a group, what changes the page at once comes
   before what only matters later (a playback rule, a storage limit).
3. **Does it need another setting?** Then it stands right under that one, whatever its own importance is.

A group is one card with a name of one to three words. A group has one subject: "Info Bar", not "More". Eight rows is a
lot; split a longer group by subject.

### 2. A setting that needs another one: `SettingsUnder`
It stands under its parent, set in along a thin line, and is away while it would do nothing:

```kotlin
SettingsToggleRow(title = stringResource(R.string.parent), ...)
SettingsUnder(stringResource(R.string.parent), shown = parentIsOn) { SettingsToggleRow(...) }
```

`whileOn = false` for one that only counts while the parent is off, `null` for a parent with values. Hold OK on it and it
says "Only counts while Parent is on". Check in the code that it really needs the parent: Skip Commercials Automatically
does not need Find Commercials on This Device, because breaks can come from elsewhere.

### 3. Greyed out, or away?
Away if the parent is right above it (rule 2). Greyed out only if the reason is somewhere else, and then it says why under
its name: `LocalSettingNeed` for a whole page ("Only in Nuvio's own player"), or the row's own `subtitle`.

### 4. What stands at a row's end says what OK does

| At the end | OK |
|---|---|
| On or Off | turns it on or off |
| ‹ value › | goes to the next value; Left and Right go down and up (`PageChoice`, sliders: with a thin line for how far along) |
| two names in a pill, one lit | goes to the other (`PairMark`) |
| › | opens a page, a list or a dialog |
| ⌄ or ⌃ | folds its settings out under it, or in again (`foldIcon`) |
| nothing | does what the row says, at once (`RowEnd.NOTHING`) |

A few values you can step through get ‹ ›, never a window. A long list gets a window.

### 5. What a setting does
- `subtitle` says it in one sentence. Settings shows it under the name; the narrow panel says it once, at its bottom, for the
  highlighted row. Hold OK for the whole text, its value and what it needs.
- If the subtitle is only a hint, or there is none, the whole explanation goes in `ABOUTS` (`SettingAbout.kt`).
- A name is Title Case and says what happens when it's on. No "enable", no brackets. A shorter one for the panel goes in
  `PANEL_NAMES` (`PagePanelLinks.kt`).
- Feedback belongs in the row: "Checking…", "No update found". No pop-up for the result of a button.

### 6. Light up what it changes: `settingSpot`
While a row in the panel is highlighted, the part of the page it changes glows twice and keeps a quiet line round it. The
page marks its parts with `Modifier.settingSpot(SettingSpot.X)` (`ui/components/SettingSpotlight.kt`), and `SettingSpots.kt`
says which setting changes which. Give a setting a spot only if you can see the change there. It is read while drawing
only, so it costs the page nothing while Settings is closed.

### 7. Once
A setting is defined once (`...PageRows.kt`) and drawn small or large by the row itself. A page's own drop-down
(`PageSettingsPanels.kt`) may repeat the five or six people change most; the panel beside the page may not.

### 8. Which icon it is behind
The side menu's icons are the contents of Settings (`SettingsPopOutEntries.kt`):

- **Launcher** and **Appearance** first, then your pages in your own order. Their settings are a third of the screen wide
  and stand beside the page. Icons are a little smaller than the menu's own, so an arrow fits under them.
- Only pages that are in the side menu have an icon there.
- **The arrow** brings the other icons, for what isn't about a page you can see: accounts, playback, integrations, VPN
  and so on. Those settings have the whole screen and look as Settings always did. The pages that aren't in the menu are
  a group of their own there, each with Add to Sidebar.
- Search Settings is an icon above the arrow and the last one behind it.
- A page of settings without an icon is a `PopOutPart`: a row in Launcher, Appearance or Live TV opens it, Back goes to
  that row. Such rows come **first** on a page that has settings of its own, never under them.
- What is moved, shown and hidden has one page over the whole screen (`EditListPage`), and one row in the theme's color at
  the top that opens it: Edit Home, Edit Music Home, Edit nuTube, Edit Sidebar.
- **Reset This Page** is the round button at a page's top, and asks first. What it puts back is in `PageDefaults.kt`: add a
  new setting of a page there. What someone made or filled in (accounts, lists, rows, a PIN) is never put back.
- A page's own cards are in Appearance, under Cards on Each Page. Everything about Search is on Search.

## The sidebar with an arrow, and why

| Change | Reason |
|---|---|
| Settings without a page went behind an arrow and open over the whole screen | Asked for. Beside a page you can see what you change; a VPN or an account shows nothing there and needs the room. |
| Launcher is the first icon, with Sidebar, Quick Settings and Now Playing. Appearance is right under it | Asked for. |
| Edit Home stands alone at the top of Home, in the theme's color, with a few words. Collections are in Edit Home, under More | Asked for. It opens a page of its own; the rest of Home's settings don't. |
| Home: Layout is in Look, what the highlighted poster does is in Poster Card, the banner is the Homescreen Carousel, and names say "Movie & Series Labels" | Asked for. |
| Live TV's Setup, Guide, Watching, Home Screen and Parental Controls are the first rows of Live TV | They were tabs under sixty settings, where nobody found them. |
| Search has all of its settings, with Movies, Series and Other Types to leave out | Asked for. They were in Live TV, in Content & Addons and behind the page's own button. |
| Cards on Each Page is in Appearance | Asked for. The same two rows closed every page. |
| Library has no settings until the page itself is redone. Its place in the menu is in Launcher, Sidebar | Asked for. All it had were two rows about its cards. |
| Settings Theme is in Launcher, Sidebar | Asked for. The settings are part of the sidebar. |
| Music: Shuffle Playlists Automatically and Shuffle Albums Automatically | Asked for. |
| Above the arrow are only the pages in the menu, with Launcher and Appearance. The others have a group behind it, with Add to Sidebar | Asked for. |
| Live TV's Info Panel has a page of its own | Ten switches about one panel stood in the middle of the guide's. |
| Detail Page and Streams are one icon, Title Pages | Two icons for what you see after picking one title. |
| Sidebar and Quick Settings are only in Launcher, and where downloads are kept only in Downloads | Two ways to one place looked like two settings. |
| Playback starts with subtitles, audio and what plays next; the technical sections are folded under Advanced | Most people never need a buffer or a decoder. |
| The Home button is in Launcher, App Language in Appearance | Where you would look first. |
| Search Settings has an icon above the arrow too | It was the last of all icons. |
| Edit Music Home, Edit nuTube and Edit Sidebar work as Edit Home | One way to move and hide things. |
| Reset This Page | To try things without having to remember how they were. |

## What changed in 1.3.0-beta.3, and why

### The rows
| Change | Reason |
|---|---|
| Settings beside a page stand in cards, one per subject, with a short name over it | One long list of loose buttons gave no idea where a subject ended. |
| The mark at a row's end says what OK does: On or Off, ‹ value ›, two names in a pill, ›, or nothing | "On", "Large" and "Guide" looked the same, so you had to press to find out if a row was a switch, a list or a page. |
| On and Off are words, not drawn switches | Asked for: a page with twenty switches is busy. On has the theme's color, so you still see what is on. |
| Move and Hide are two round buttons beside the page's name | Asked for. They are not settings, and the first setting moves up a row. What they do stands at the bottom while one is highlighted. |
| Radio has no settings of its own. Its two settings are a group in Music | Asked for. Radio is a tab of Music, and most of its page repeated Music's settings. |
| Music: Autoplay, Skip Silence, Pin Your Library are switches, and a row you move has ‹ › | They went from On to Off like a list, and a › promised a page that isn't there. |
| A card ends after its last row | On Playback, Layout and Default Launcher it ran on to the bottom of the screen, empty. |
| A row that folds out has ⌄ (and ⌃ when it is open) | It had the same › as a row that opens another page. |
| Rows with a few values step with Left and Right, everywhere | Some went on with OK only, so passing the value you wanted meant going all the way round. Some opened a window for three choices. |
| Sliders have a thin line that shows how far along they are | "120%" doesn't say if there is more. |
| The theme color has a dot of the color beside its name | A color is quicker to see than to read. |
| The explanation of the highlighted setting stands at the bottom, always as high | It was a different number of lines each time, so the list moved. The long notes in the rows are gone: the same thing was said twice. |
| Hold OK on a setting for its whole explanation, its value and what it needs | Asked for. The bottom has room for three lines. |
| Page titles in the bold font | Asked for. A long one gets a little smaller beside a page, because "Account & Profiles" was cut off. |

### What depends on what
| Change | Reason |
|---|---|
| A setting that needs another one stands under it along a thin line, and is away while it would do nothing | They stood anywhere on the page, and changing one with its parent off did nothing without saying so. |
| Whole groups went under their switch: Continue Watching, the guide's info panel, Skip Intro's kinds, Seek Thumbnails, TMDB, MDBList, SponsorBlock, Ambient Mode, Quiet Hours, Next Episode, Up Next's "still watching", the two Dolby Vision conversions, Downmix (needs the app's own decoder), Show Chapter Title | A page of ten greyed-out rows is ten rows to walk past. |
| Greyed-out rows say why ("Only in Nuvio's own player", "Import badges first", "Nothing is hidden. Hold OK on an app to hide it.") | A grey row looked broken. |
| Not put under each other, after checking the code: Skip Commercials Automatically (breaks can already be marked), How Early in Sports (counts for reminders you set by hand), Posters in the guide (the play bar uses them too) | They look related, but work without the other. |

### Order
| Change | Reason |
|---|---|
| Icons: Account & Profiles, Appearance, Playback, Content & Addons, Integrations. Then your pages. Then Layout, Side Menu, Default Launcher, Remote & Buttons, VPN, Watch Party, Advanced, About. A thin line between the three | First what a new TV needs, then your own pages in your own order, then what is changed once or never. Integrations stood near the bottom although Trakt and debrid are set up on the first day. |
| Within a page: first what changes the page while you look at it, then behaviour, then upkeep (storage, looking things up again) | You try what you can see. |
| Playback: Subtitles and Audio right after TV Setup. The player's engine, Video, Buffer & Network and P2P last | Languages are what most people change. An engine or a buffer is changed when something is wrong. |
| Every setting is on a page once | The quick rows at the top came back further down under another name, so "Show Info Panel" and "Info Panel" were the same switch. |
| Apps: size and tile shape went to App Tiles, away from Apps on Home | They change the Apps page too, also with Home's row off. |
| Discover: Your Thumbs stands with Your Taste in Words. On Demand: no empty heading Providers, and Show Hidden Categories is grey while nothing is hidden. Integrations: the card with the services is called Services | They were left over under a heading of their own, or had the name of the page. |
| Appearance: theme, color, black and font together; language, icon and the theme of Settings in "The App" | There were two rows called Theme. The second is now Settings Theme. |
| Live TV: the guide's parts are under Info Panel, and the info bar while watching has its own group. Channel Rows and Moving Around were split in five: Channel Rows, Shows in the Guide, In the Guide, Changing Channels, Lists Over the Video | "Info panel" and "info bar" stood mixed, and groups of ten and thirteen rows have no subject any more. |
| Sports: the page, the scores and watching are three groups | It was one group of thirteen. |
| Recordings: Recording Times, Commercials, Storage. Calendar: The Calendar, On Home, Where Your Shows Air. nuTube: The Page, What Shows Up, Playback, SponsorBlock, DeArrow | One subject per card. |

### See what it does
| Change | Reason |
|---|---|
| The part of the page a setting changes glows twice and keeps a quiet line round it while the setting is highlighted: banner, posters, row names, Continue Watching, info panel, preview window, channel rows, groups, times, app tiles, game cards, video window, episodes, nuTube's tabs and videos, the side menu | You see where to look before you press OK. It gets quiet because the change itself should stand out, not the line. |
| No line for settings you can't see there | A line round something that won't change is worse than none. |

### About
| Change | Reason |
|---|---|
| Order: Update Channel, Check for Updates, Install Updates Automatically, Update Banner under it (only while that is off), Optimize Updates During Install, Privacy Policy, Support Nuvio, Licenses & Attribution | Asked for. A banner that says "there is an update" has no use when updates install by themselves. |
| Update Channel is a pill with Stable and Beta | Asked for: no window for two choices. |
| Check for Updates answers in the button: Checking…, No update found, Update check failed, or New version found and then the banner | Asked for. The pop-up went away before you had read it. |
| "Automatic Update Banner" is "Update Banner" | Asked for. |

### Side Menu
| Change | Reason |
|---|---|
| Smaller pencil, eye and arrow buttons in the list | Asked for: they were larger than the names. |
| An app folder is called App Folder instead of "folder:b7c40f3c" | That is a code, not a name. Its own name comes with the App Folders branch. |

### Names
The names of settings, their groups and their lists of values are in Title Case now, also in Usenet, Debrid, VPN and the list for sharing settings. It was a mix, so the same page looked like two apps. Clearer ones: "Find Commercials on This Device" (Detect commercials… (BETA)), "Skip Commercials Automatically" (Auto-skip commercials (BETA)), "Switch Player on Startup Error" (Auto-switch engine on startup error), "Try the Next Matching Source on Failure" (Fallback to next matching source on failure), "Send Subtitles to External Player" (Forward…), "Leave Out CAM, Telesync and Screener Releases" (Exclude…). Only English: the translations keep their own words.

## The settings: how often they are changed, what they need, and where you see them

In the order they stand in. "Changed" is my estimate from what the setting does, not a measurement. "Lights up" is the part of
the page that gets the line round it; empty means the change can't be seen on that page (it is about playing, another page or later).
Not in the list: Account & Profiles, Side Menu, Remote & Buttons, VPN, Usenet, Debrid and Advanced, which kept their settings and got the new look and names.

### Playback

| Group | Setting | Changed | Needs | Lights up |
| --- | --- | --- | --- | --- |
| Subtitles | Preferred Language | Often |  |  |
| Subtitles | Secondary Preferred Language | Often |  |  |
| Subtitles | Use Forced Subtitles | Often |  |  |
| Subtitles | Show Only Preferred Languages | Often |  |  |
| Subtitles | Strip SDH Subtitles | Often |  |  |
| Subtitles | Subtitle Appearance | Often |  |  |
| Subtitles | Separate HDR / Dolby Vision Style | Often |  |  |
| Subtitles | HDR Brightness | Often | Separate HDR / Dolby Vision Style |  |
| Subtitles | Dim Player Controls on HDR | Often | Separate HDR / Dolby Vision Style |  |
| Subtitles | Use Libass for ASS/SSA Subtitles | Rarely |  |  |
| Subtitles | ASS Render Mode | Rarely | Use Libass for ASS/SSA Subtitles |  |
| Subtitles | Subtitle Render Resolution | Rarely | Use Libass for ASS/SSA Subtitles |  |
| Audio | Preferred Audio Language | Often |  |  |
| Audio | Secondary Preferred Language | Often |  |  |
| Audio | Skip Silence | Often |  |  |
| Audio | Night Mode | Often |  |  |
| Audio | Remember Audio Delay per Device | Often |  |  |
| Audio | Decoder Priority | Rarely |  |  |
| Audio | Enable Downmix | Rarely | Decoder Priority (some of its values) |  |
| Audio | Number of Channels | Rarely | Enable Downmix |  |
| Audio | Maintain Original Audio on Downmix | Rarely | Enable Downmix |  |
| Audio | LFE Level on Downmix | Rarely | Enable Downmix |  |
| Audio | Tunneled Playback | Rarely |  |  |
| Audio | Force AC-3 Transcoding (Optical/SPDIF) | Rarely |  |  |
| Stream Selection | Best Match | Often |  |  |
| Stream Selection | Load Before Play | Often | Best Match |  |
| Stream Selection | Auto Stream Selection | Often |  |  |
| Stream Selection | Regex Pattern | Rarely |  |  |
| Stream Selection | Switch Sources That Keep Stopping | Often |  |  |
| Stream Selection | Try the Next Matching Source on Failure | Often | Auto Stream Selection (some of its values) |  |
| Stream Selection | Sources to Try on Failure | Rarely | Try the Next Matching Source on Failure |  |
| Stream Selection | Time for a Source to Start | Rarely | Try the Next Matching Source on Failure |  |
| Stream Selection | Auto-play Source Scope | Rarely | Auto Stream Selection (some of its values) |  |
| Stream Selection | Allowed Addons | Often | Auto Stream Selection (some of its values) |  |
| Stream Selection | Allowed Plugins | Rarely | Auto Stream Selection (some of its values) |  |
| Stream Selection | Stream Selection Timeout | Rarely |  |  |
| Stream Selection | Preload Next Episode Sources | Often |  |  |
| Stream Selection | Reuse Last Link | Often |  |  |
| Stream Selection | Last Link Cache Duration | Rarely | Reuse Last Link |  |
| Up Next | Auto-play Next Episode | Often |  |  |
| Up Next | Fallback When Binge Group Fails | Rarely | Auto-play Next Episode |  |
| Up Next | Are You Still Watching? | Often | Auto-play Next Episode |  |
| Up Next | Episode Threshold | Often | Are You Still Watching? |  |
| Up Next | Next Episode Threshold Mode | Rarely |  |  |
| Up Next | Threshold Percentage | Rarely |  |  |
| Up Next | Threshold Minutes | Rarely |  |  |
| Up Next | Prefer Binge Group (Next Episode) | Often |  |  |
| Up Next | Reuse Binge Group | Rarely | Prefer Binge Group (Next Episode) |  |
| Up Next | Post-play Recommendations | Often |  |  |
| Up Next | Movie Recommendation Timing | Rarely | Post-play Recommendations |  |
| Up Next | Playback Order | Often |  |  |
| Skip Segments | Skip Intro, and which parts to skip | Sometimes |  |  |
| Player Interface | Loading Overlay | Sometimes |  |  |
| Player Interface | Show Loading Status | Sometimes |  |  |
| Player Interface | Pause Overlay | Sometimes |  |  |
| Player Interface | OSD Clock | Sometimes |  |  |
| Player Interface | Content Warnings | Sometimes |  |  |
| Player Interface | Show Chapters | Sometimes |  |  |
| Player Interface | Show Chapter Title | Sometimes | Show Chapters |  |
| Seek Thumbnails | Seek Thumbnails | Sometimes |  |  |
| Seek Thumbnails | Include 4K and HDR | Sometimes | Seek Thumbnails |  |
| Seek Thumbnails | When to Make Thumbnails | Sometimes | Seek Thumbnails |  |
| Seek Thumbnails | Storage Limit | Sometimes | Seek Thumbnails |  |
| Seek Thumbnails | Clear Saved Thumbnails | Sometimes |  |  |
| Player | Default Player | Rarely |  |  |
| Player | Internal Engine | Rarely |  |  |
| Player | Switch Player on Startup Error | Rarely |  |  |
| Player | Release Decoder in Background | Rarely |  |  |
| Player | Send Subtitles to External Player | Rarely |  |  |
| Player | Send Intro and Outro Timestamps | Rarely |  |  |
| Video | Remember Zoom for Each Show | Rarely |  |  |
| Video | Frame Rate Matching | Rarely |  |  |
| Video | Resolution Matching | Rarely |  |  |
| Video | Dolby Vision Handling | Rarely |  |  |
| Video | Preserve DV Mapping (DV7 to DV8.1) | Rarely | Dolby Vision Handling (some of its values) |  |
| Video | Convert DV5 to DV8.1 | Rarely | Dolby Vision Handling (some of its values) |  |
| Video | Ignore Dolby Vision Letterbox Metadata (L5) | Rarely |  |  |
| Video | Strip HDR10+ Metadata | Rarely |  |  |
| Video | True Black Bars | Rarely |  |  |
| Video | Hardware Decoding (MPV-only) | Rarely |  |  |
| Video | Hi10P G-NEXT SW Fallback (MPV-only) | Rarely |  |  |
| Buffer & Network | ExoPlayer Native Memory | Rarely |  |  |
| Buffer & Network | Custom Playback Buffers | Rarely |  |  |
| Buffer & Network | Adaptive Buffer Limit (Experimental) | Rarely |  |  |
| Buffer & Network | Custom Network | Rarely |  |  |
| P2P Streaming | Enable P2P | Rarely |  |  |
| P2P Streaming | Hide Torrent Stats | Rarely |  |  |
| P2P Streaming | Torrent Profile | Rarely |  |  |
| P2P Streaming | Torrent Cache Size | Rarely |  |  |
| P2P Streaming | Clear Torrent Cache | Rarely |  |  |

### Home

| Group | Setting | Changed | Needs | Lights up |
| --- | --- | --- | --- | --- |
| Look | Banner Fills the Screen | Often |  | banner |
| Look | Center the First Row | Often | Banner Fills the Screen | banner |
| Look | Fullscreen Backdrop | Often |  | banner |
| Look | Glow Behind Posters | Often |  | posters |
| Look | Big Banner | Often |  | banner |
| Rows | Poster Names | Often |  | posters |
| Rows | Hide Unreleased | Often |  |  |
| Rows | Ratings | Often |  | banner |
| Rows | Scroll Long Descriptions | Often |  | banner |
| Continue Watching | Show the Row | Often |  | Continue Watching |
| Continue Watching | Card Style | Often | Show the Row | Continue Watching |
| Continue Watching | Episode Pictures | Often | Show the Row | Continue Watching |
| Continue Watching | Blur Unwatched | Often | Episode Pictures | Continue Watching |
| Continue Watching | Follow the Last Episode | Often | Show the Row | Continue Watching |
| Continue Watching | Show Unaired Episodes | Often | Show the Row | Continue Watching |
| Continue Watching | Show Premieres | Often | Show the Row | Continue Watching |
| Continue Watching | OK Opens | Often | Show the Row | Continue Watching |
| Continue Watching | Sort Order | Often | Show the Row | Continue Watching |
| Focused Poster | Expand to Backdrop | Sometimes |  | posters |
| Focused Poster | Expand After | Sometimes | Expand to Backdrop | posters |
| Focused Poster | Autoplay Trailer | Sometimes |  |  |
| Focused Poster | Mute Trailers | Sometimes | Autoplay Trailer |  |
| Focused Poster | Keep Trailer Playing | Sometimes | Autoplay Trailer |  |
| Poster Card | Width | Sometimes |  | posters |
| Poster Card | Corner Radius | Sometimes |  | posters |
| Poster Card | Wide Posters | Sometimes |  | posters |
| Poster Card | Logo on Wide Posters | Sometimes |  | posters |
| Poster Card | In Library Badge | Sometimes |  | posters |

### Discover

| Group | Setting | Changed | Needs | Lights up |
| --- | --- | --- | --- | --- |
| Tune | My Country | Often |  |  |
| Tune | Leave Out Genres | Often |  |  |
| Tune | Leave Out Languages | Often |  |  |
| On Home | Picked for You | Sometimes |  |  |
| On Home | Rows by Genre | Sometimes |  |  |
| On Home | Because You Watched | Sometimes |  |  |
| On Home | Hidden Gems | Sometimes |  |  |
| On Home | Discover Tiles | Sometimes |  |  |
| On Home | Channels | Sometimes |  |  |
| Ratings | Rate Titles | Sometimes |  |  |
| Ratings | Ask After a Film | Sometimes | Rate Titles |  |
| Ratings | Send to Trackers | Sometimes | Rate Titles |  |
| Ratings | Use Tracker Ratings | Sometimes | Rate Titles |  |

### Apps

| Group | Setting | Changed | Needs | Lights up |
| --- | --- | --- | --- | --- |
| App Tiles | Tiles on This Page | Often |  | app tiles |
| App Tiles | Tile Size | Often |  | app tiles |
| App Tiles | Tile Shape | Often |  | app tiles |
| Apps on Home | Show on Home | Often |  |  |
| Apps on Home | Tiles on Home | Often | Show on Home |  |
| Apps on Home | App Names | Often | Show on Home |  |
| Apps on Home | Background | Often | Show on Home |  |

### Calendar

| Group | Setting | Changed | Needs | Lights up |
| --- | --- | --- | --- | --- |
| The Calendar | Calendar View | Often |  | episodes |
| The Calendar | OK on an Episode | Often |  |  |
| The Calendar | Unwatched Only | Often |  | episodes |
| The Calendar | Hide Spoilers | Often |  | episodes |
| The Calendar | Your Teams' Games | Often |  | episodes |
| The Calendar | Leave Out News and Talk Shows | Often |  | episodes |
| On Home | New Episode Cards | Sometimes |  |  |
| On Home | Upcoming Row | Sometimes |  |  |
| Where Your Shows Air | Your Country | Rarely |  |  |
| Where Your Shows Air | Saved Channels | Rarely |  |  |
| Where Your Shows Air | Look Up Shows Again | Rarely |  |  |

### Live TV

| Group | Setting | Changed | Needs | Lights up |
| --- | --- | --- | --- | --- |
| Look | Interface Size | Often |  |  |
| Look | Background | Often |  |  |
| Look | 24-Hour Clock | Often |  | times |
| Look | Country Flags | Often |  | groups |
| Top of the Guide | Info Panel | Often |  | info panel |
| Top of the Guide | Channel Name and Logo | Often | Info Panel | info panel |
| Top of the Guide | LIVE and Catch-up Tags | Often | Info Panel | info panel |
| Top of the Guide | Title | Often | Info Panel | info panel |
| Top of the Guide | Start and End Time | Often | Info Panel | info panel |
| Top of the Guide | Time Left | Often | Info Panel | info panel |
| Top of the Guide | Category | Often | Info Panel | info panel |
| Top of the Guide | Progress Bar | Often | Info Panel | info panel |
| Top of the Guide | Description | Often | Info Panel | info panel |
| Top of the Guide | Playlist Name | Often | Info Panel | info panel |
| Top of the Guide | Preview Window | Often |  | preview window |
| Top of the Guide | Play Last Channel | Often | Preview Window | preview window |
| Top of the Guide | Posters | Often |  | info panel |
| Top of the Guide | Smaller Top | Often |  | info panel |
| Channel Rows | Channel Logos | Sometimes |  | channel rows |
| Channel Rows | Channel Names | Sometimes |  | channel rows |
| Channel Rows | Detailed Rows | Sometimes | Channel Names | channel rows |
| Channel Rows | Two-Line Names | Sometimes | Detailed Rows off | channel rows |
| Channel Rows | Channel Numbers | Sometimes |  | channel rows |
| Channel Rows | Quality Badges | Sometimes |  | channel rows |
| Channel Rows | Outline Playing Channel | Sometimes |  | channel rows |
| Shows in the Guide | Show Times | Sometimes |  | channel rows |
| Shows in the Guide | Episode Numbers | Sometimes |  | channel rows |
| Shows in the Guide | Now Line | Sometimes |  | channel rows |
| Opening Live TV | Opens On | Sometimes |  |  |
| Opening Live TV | Opens With | Sometimes |  |  |
| Opening Live TV | Start in Full Screen | Sometimes |  |  |
| In the Guide | Simple Live TV | Sometimes |  |  |
| In the Guide | OK Opens Full Screen | Sometimes |  |  |
| In the Guide | Start on Channel Names | Sometimes |  |  |
| In the Guide | Hold Left for Groups | Sometimes |  |  |
| Changing Channels | Channel Up and Down In | Sometimes |  |  |
| Changing Channels | Channel Surfing | Sometimes |  |  |
| Changing Channels | Reverse Up and Down | Sometimes |  |  |
| Changing Channels | Quick Channels | Sometimes |  |  |
| Changing Channels | Channel Order | Sometimes |  |  |
| Lists Over the Video | Overlay Mode | Rarely |  |  |
| Lists Over the Video | Schedule Beside the List | Rarely | Overlay Mode |  |
| Lists Over the Video | Keep Lists Open | Rarely |  |  |
| Info Bar | Full Screen Info Bar | Rarely |  |  |
| Info Bar | Play Bar Background | Rarely |  |  |
| Info Bar | Info Bar Stays For | Rarely |  |  |
| Info Bar | Frame Rate | Rarely |  |  |
| Live TV on Modern Home | Keep Playing on Home | Rarely |  |  |
| Live TV on Modern Home | Preview Channels | Rarely |  |  |
| Live TV on Modern Home | Mute the Preview | Rarely | Keep Playing on Home |  |
| Live TV on Modern Home | Stop the Preview After | Rarely | Keep Playing on Home |  |

### Recordings

| Group | Setting | Changed | Needs | Lights up |
| --- | --- | --- | --- | --- |
| Recording Times | Start Recording Early | Often |  |  |
| Recording Times | Keep Recording After | Often |  |  |
| Commercials | Find Commercials | Sometimes |  |  |
| Commercials | Show Skip Commercials Button | Sometimes |  |  |
| Commercials | Skip Commercials Automatically | Sometimes |  |  |
| Storage | When Storage Runs Low | Rarely |  |  |
| Storage | Delete Recordings After | Rarely |  |  |
| Storage | Smaller Recordings | Rarely |  |  |

### Sports

| Group | Setting | Changed | Needs | Lights up |
| --- | --- | --- | --- | --- |
| Your Teams | Teams and Leagues | Often |  |  |
| Your Teams | Arrange My Sports | Often |  |  |
| Your Teams | Your Region | Often |  |  |
| The Page | Video Window in Sports | Often |  | video window |
| The Page | Game Cards | Often |  | game cards |
| The Page | Only Games on My Channels | Often |  | game cards |
| Scores | Hide Scores | Often |  | game cards |
| Scores | Score Delay | Often | Hide Scores off |  |
| Scores | Score Pop-ups | Often |  |  |
| Scores | Score on the Info Bar | Often |  |  |
| Scores | Game Card in the Guide | Often | Score on the Info Bar |  |
| Scores | Pinned Scoreboards | Often |  |  |
| Watching | Best Channel First | Sometimes |  |  |
| Watching | Include Hidden Groups | Sometimes |  |  |
| Watching | Game Autoplay | Sometimes |  |  |
| Watching | Streams to Check | Sometimes | Game Autoplay (some of its values) |  |
| Reminders | Remind Me About My Teams | Sometimes |  |  |
| Reminders | Remind Me | Sometimes |  |  |
| Reminders | Switch to the Game | Sometimes |  |  |
| Reminders | Scoring Alerts for My Teams | Sometimes |  |  |
| Channels | Channel Order | Rarely |  |  |
| Channels | Find Channels Again | Rarely |  |  |
| Channels | Channels From | Rarely |  |  |
| Channels | Preferred Groups | Rarely |  |  |
| Channels | Your Channel Links | Rarely |  |  |
| Channels | Forget Channel Fixes | Rarely |  |  |
| Replays & Highlights | Highlights | Rarely |  |  |
| Replays & Highlights | Condensed Games | Rarely |  |  |

### On Demand

| Group | Setting | Changed | Needs | Lights up |
| --- | --- | --- | --- | --- |
| Browsing | Default Sort Order | Often |  |  |
| Browsing | Posters From Add-ons | Often |  |  |
| Browsing | Merge Duplicates | Often |  |  |
| Browsing | Hide Non-English Titles | Often |  |  |
| Browsing | Play Straight from My Provider | Often |  |  |

### nuTube

| Group | Setting | Changed | Needs | Lights up |
| --- | --- | --- | --- | --- |
| The Page | Preview on Highlight | Often |  | videos |
| The Page | Card Size | Often |  | videos |
| The Page | Visible Tabs | Often |  | tabs |
| The Page | Reorder Tabs | Often |  | tabs |
| The Page | Reopen the Last Tab | Often |  |  |
| The Page | Continue Watching on Home | Often |  |  |
| What Shows Up | Hide Shorts | Often |  | videos |
| What Shows Up | Hide What You've Seen | Often |  | videos |
| What Shows Up | Hide Upcoming | Often |  | videos |
| What Shows Up | Country for Videos | Often |  |  |
| Playback | Play the Next Video | Sometimes |  |  |
| Playback | Starting Quality | Sometimes |  |  |
| Playback | Subtitles On | Sometimes |  |  |
| Playback | Audio Preference | Sometimes |  |  |
| Playback | Keep Playing on Back | Sometimes |  |  |
| Playback | Loudness | Sometimes |  |  |
| Playback | Codec | Sometimes |  |  |
| Playback | Playback Compatibility | Sometimes |  |  |
| SponsorBlock | Skip Segments | Sometimes |  |  |
| SponsorBlock | Segment Types | Sometimes | Skip Segments |  |
| SponsorBlock | Say What Was Skipped | Sometimes | Skip Segments |  |
| DeArrow | Honest Titles | Rarely |  | videos |
| DeArrow | Real Thumbnails | Rarely |  | videos |

### Appearance

| Group | Setting | Changed | Needs | Lights up |
| --- | --- | --- | --- | --- |
|  | Theme | Often |  |  |
|  | Color | Often |  |  |
|  | Custom Color | Often |  |  |
|  | Pure Black | Often |  |  |
|  | Black Cards Too | Often | Pure Black |  |
|  | App Font | Often |  |  |
|  | Your Themes | Often |  |  |
| The App | App Language | Sometimes |  |  |
| The App | App Icon | Sometimes |  |  |
| The App | Settings Theme | Sometimes |  |  |
| Ambient Mode | Ambient Mode | Sometimes |  |  |
| Ambient Mode | Screensaver During Music | Sometimes | Ambient Mode |  |
| Ambient Mode | Start After | Sometimes | Ambient Mode |  |
| Ambient Mode | Pictures From | Sometimes | Ambient Mode |  |
| Ambient Mode | Catalogs | Sometimes | Ambient Mode |  |
| Ambient Mode | Photo Album | Sometimes | Ambient Mode |  |
| Ambient Mode | Allow Access | Sometimes | Ambient Mode |  |

### Layout, the Detail Page

| Group | Setting | Changed | Needs | Lights up |
| --- | --- | --- | --- | --- |
| Detail Page | Episode Options Overlay | Sometimes |  |  |
| Detail Page | Season Posters | Sometimes |  |  |
| Detail Page | Blur Unwatched Episodes | Sometimes |  |  |
| Detail Page | Episode Ratings | Sometimes |  |  |
| Detail Page | Auto-play Trailers | Sometimes |  |  |
| Detail Page | Play in Background | Sometimes | Auto-play Trailers |  |
| Detail Page | Pause When Scrolling | Sometimes | Play in Background |  |
| Detail Page | Trailer Delay | Sometimes | Auto-play Trailers |  |
| Detail Page | 4K Trailers | Sometimes |  |  |
| Detail Page | Trailer Subtitles | Sometimes |  |  |
| Detail Page | Show Trailer Button | Sometimes |  |  |
| Detail Page | Prefer Meta from External Addon | Sometimes |  |  |
| Detail Page | Show Full Release Date | Sometimes |  |  |

### TMDB

| Group | Setting | Changed | Needs | Lights up |
| --- | --- | --- | --- | --- |
| TMDB | Enable TMDB Enrichment | Rarely |  |  |
| TMDB | Enable on Modern Home | Rarely | Enable TMDB Enrichment |  |
| TMDB | Enrich Continue Watching | Rarely | Enable TMDB Enrichment |  |
| TMDB | Language | Rarely | Enable TMDB Enrichment |  |
| TMDB | Artwork | Rarely | Enable TMDB Enrichment |  |
| TMDB | Basic Info | Rarely | Enable TMDB Enrichment |  |
| TMDB | Details | Rarely | Enable TMDB Enrichment |  |
| TMDB | Credits | Rarely | Enable TMDB Enrichment |  |
| TMDB | Productions | Rarely | Enable TMDB Enrichment |  |
| TMDB | Networks | Rarely | Enable TMDB Enrichment |  |
| TMDB | Episodes | Rarely | Enable TMDB Enrichment |  |
| TMDB | Season Posters | Rarely | Enable TMDB Enrichment |  |
| TMDB | Trailers | Rarely | Enable TMDB Enrichment |  |
| TMDB | More Like This | Rarely | Enable TMDB Enrichment |  |
| TMDB | Collections | Rarely | Enable TMDB Enrichment |  |

### About

| Group | Setting | Changed | Needs | Lights up |
| --- | --- | --- | --- | --- |
| Updates | Update Channel | Sometimes |  |  |
| Updates | Check for Updates | Sometimes |  |  |
| Updates | Install Updates Automatically | Sometimes |  |  |
| Updates | Notify After Automatic Updates | Sometimes | Install Updates Automatically |  |
| Updates | Update Banner | Sometimes | Install Updates Automatically off |  |
| Updates | Optimize Updates During Install | Sometimes |  |  |

