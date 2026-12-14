# Kairo

Kairo is an Android day planner for people whose days are shaped by public transport. It reads your calendars and work roster, plans every trip with Transport for NSW, and fills the gaps around them with study, meals and rest.

## What it does

**Plans your day around fixed commitments.** Events come from your phone's calendar and from iCal feeds (work roster, college timetable, personal). Repeating events, cancelled sessions and all-day items are handled. Kairo adds a morning routine, meals, study blocks and wind-down around them, and shows the day as Morning, Afternoon and Evening.

**Plans the trips between them.** Each trip is planned with the TfNSW Trip Planner using live times: departure, platform, line and transfers. Trips show the way Google Maps and Opal do, with line badges and a stop-by-stop itinerary.

**Tells you when to leave.** Fifteen minutes before a trip, Kairo re-checks it with live data. If a delay moves your departure, you're told the new leave time. "Start trip" shows progress on the lock screen (a Live Update on Android 16).

**Keeps track of deadlines.** Assignments from your college calendar appear in Milestones. Starred milestones become the titles of your study blocks.

**Adapts when the day slips.** "Quick meal" and "Running late" adjust today only and reset at midnight.

**Syncs settings.** Signing in backs up your places, calendars and routine to Supabase. The newest copy wins when two devices disagree.

## Design

Every screen is built from the same pieces in `ui/theme`:

- `KairoPageHeader`: the mark and one Genos title, at the top of every page
- `KairoCard`, `KairoSectionTitle`, `KairoButton`, `KairoTextField`: one style each
- `KairoIcons`: Kairo's own icon set (`res/drawable/ic_k_*`, 24 grid, 2-unit round stroke)
- Colours by meaning: events cyan, trips gold, study violet, meals coral, routine mint, rest slate. Train, Metro, bus, light rail and ferry use Sydney's own line colours.
- Solid outlines are your commitments; dashed outlines are Kairo's suggestions.

## Built with

Kotlin, Jetpack Compose (Material 3), Coroutines and Flow, DataStore, Retrofit with Moshi, the TfNSW Trip Planner API, and Supabase (Auth and Postgrest).

## Getting started

Requirements: Android Studio (recent), JDK 17, Android SDK 37 (minimum API 24).

```bash
git clone https://github.com/ReD9541/Kairo.git
cd Kairo
```

Add your keys to `local.properties` in the project root:

```properties
sdk.dir=/path/to/your/Android/sdk

# Free key from https://opendata.transport.nsw.gov.au/
TFNSW_API_KEY=your_tfnsw_api_key

SUPABASE_URL=https://your-project-id.supabase.co
SUPABASE_ANON_KEY=your_supabase_anon_key
```

Without a TfNSW key, the schedule still builds but trips aren't planned.

```bash
./gradlew assembleDebug   # build
./gradlew test            # unit tests
```

## Permissions and data

| Permission | Why |
| --- | --- |
| `INTERNET` | Trip planning (TfNSW), calendar feeds, settings sync (Supabase) |
| `READ_CALENDAR` | Read events from calendars on your phone |
| `POST_NOTIFICATIONS` | Leave-now reminders and delay alerts |
| `SCHEDULE_EXACT_ALARM` | Fire the leave-now reminder on time |
| `POST_PROMOTED_NOTIFICATIONS` | Show trip progress on the lock screen (Android 16+) |

What leaves your phone: the places you plan trips between go to TfNSW. If you sign in, your settings (including your saved places and calendar feed links) are stored in your Supabase account. Calendar events themselves are read on the phone and not uploaded.

## Contributing

Issues and pull requests are welcome. Run `./gradlew test` before opening a pull request.
