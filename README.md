# Velto

[![CI](https://github.com/Sukanth19/velto/actions/workflows/ci.yml/badge.svg)](https://github.com/Sukanth19/velto/actions/workflows/ci.yml)

**Stop deciding, start doing.** Velto is an Android productivity app that picks your next task and starts a focus timer, so you spend your energy on the work instead of the to-do list.

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1_home.png" width="200" alt="Home" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2_focus.png" width="200" alt="Focus timer" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4_habits.png" width="200" alt="Habits" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5_review.png" width="200" alt="Week in review" />
</p>

## Features

- **Quick add in plain English**: type "call mom tomorrow 6pm #personal" or "essay due friday urgent 2h" and Velto picks out the date, alarm time, repeat, category, priority and length, worked out on the phone
- **Just Start**: one tap ranks your tasks by urgency, importance, effort and energy, and starts a focus session on the best one
- **Pick for me**: say how long you've got and how much energy you have, and Velto spins up the best fit
- **Knows your day**: hard tasks in your best focus hours, easy ones in slow stretches or on low-energy days
- **Shrink it**: dodge a task three times and Velto offers to make it tiny: name a first step and do just two minutes
- **Learns your estimates**: guess how long a task takes and Velto learns how your guesses really turn out ("you usually take 1.6× your estimate")
- **Planning**: due dates that raise urgency as they get close, steps you tick off while focusing, repeating tasks, and a priority matrix
- **Focus**: a Material 3 Expressive wavy timer, +5 minutes, Do Not Disturb while focusing, and a Quick Settings tile
- **Live timer**: counts down on the lock screen and, on Android 16+, as a Live Update chip in the status bar
- **Focus sounds**: brown noise, rain or a café, generated on the phone with nothing to download
- **Habits**: daily check-ins, streaks and a 12-week grid
- **Task alarms**: give a task an alarm time and it rings on the due date like a clock alarm, full screen over the lock screen, until you slide to mark it done, snooze it for 10 minutes or dismiss it. The alarm follows the task: it moves with a repeating task, and goes when the task is finished or deleted
- **Place reminders**: save a place while you're there (Home, Work, the gym) and tie tasks to it, and Velto reminds you when you arrive, through the phone's own location service with no Google services. Places stay on the phone. "Water plants when I get home" works in quick add too
- **Google Calendar**: link a calendar and tasks with a due date go on it as all-day events (or at the alarm time, for a task with an alarm) with a reminder (the evening before, the day before, two days or a week ahead). The event moves when the task does and goes when it's deleted. Without linking, any task can still be opened in the calendar app
- **Works with pupdr**: link [pupdr](https://github.com/Sukanth19/pupdr), the gym tracker, and creatine, water and workout habits tick off in both apps. Log creatine or finish your water in pupdr and the Velto habit is checked. Tick it in Velto and pupdr follows. Habits are created or matched by name the first time, and you can turn this off in Settings → Connected apps. Only pupdr and Midas, signed with their known certificates, can talk to Velto
- **App limits**: give the apps that eat your day a daily limit. Once it's used up the app locks, and you earn 10 more minutes by focusing for a few minutes on your next task (any focus time counts) or by sitting through a short breather (15, 20 or 30 seconds). Each unlock after that on the same day is worth half the last (10, then 5, then 2 minutes), which can be turned off. For the last 5 minutes a small countdown floats at the top of the app (turning red for the final minute), and everything resets at midnight. Limits can be different on weekends, and quiet hours (say 11 PM to 7 AM) lock limited apps completely, with no unlocking. Each app's last 7 days show as a chart against its limit, and the screen says how this week compares with last. Needs usage access and "display over other apps", and what you use never leaves the phone
- **Inbox**: capture a thought in a tap, sort it into a task or habit later
- **Journal**: mood and energy check-ins, a year in pixels, and how energy relates to your focus
- **Week in review**: wins, trends against last week, your best focus hours and one suggestion, shareable as an image
- **Progress**: XP, levels, achievements and a plant that grows as you level up. Levelling up unlocks new colour palettes and plants (sunflower, cactus, bonsai)
- **Themes**: wallpaper colours or six built-in palettes (unlocked as you level up), light, dark or system, and a pure black mode for OLED screens
- **Widgets**: next task, focus timer, today, top tasks, habits, mood, quick capture and level, in Velto's palette with expressive shapes, tick circles and proper previews in the widget picker
- **Private**: no account, no tracking. Calendar events go through the phone's own calendar, so there's no Google sign-in in the app. Data stays on the phone, with export/import and Android backup. See the [privacy policy](docs/PRIVACY.md)

## Tech

Kotlin, Jetpack Compose with Material 3 Expressive, MVVM with a domain layer of use cases, Room, DataStore, WorkManager, Hilt and Glance widgets.

```
app/src/main/java/com/decisionexecution/app/
├── data/          Room entities and DAOs, repositories, backup, WorkManager workers
├── domain/        Models, repository interfaces, scoring and other pure logic, use cases
├── presentation/  One package per screen, plus widgets, navigation, theme and shared components
└── di/            Hilt modules
```

## Building

Needs JDK 17 and the Android SDK with platform 37. Open the project in Android Studio, or:

```bash
./gradlew assembleDebug        # debug APK in app/build/outputs/apk/debug
./gradlew assembleRelease      # signed if keystore.properties points at a keystore
```

Minimum Android version is 8.0 (API 26).

## Tests

```bash
./gradlew testDebugUnitTest
```

Unit and property tests (Kotest), Room migration tests against the exported schemas in `app/schemas`, and Robolectric tests that render every screen and save PNGs to `app/build/screenshots`. CI runs them on every push and pull request.

`-PpropIterations=500` runs the property tests with more iterations.

## Play Store assets

The listing text and images live in `fastlane/metadata/android/en-US`. The images are rendered from the app itself:

```bash
./gradlew testDebugUnitTest --tests '*StoreAssetsTest*' -PstoreAssets=true
```

The widget icons, shapes and picker thumbnails are generated the same way:

```bash
./gradlew testDebugUnitTest --tests '*WidgetIconsTest*' --tests '*WidgetThumbnailsTest*' -PwidgetAssets=true
```
