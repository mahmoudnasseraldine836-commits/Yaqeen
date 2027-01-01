# Yaqeen (يقين)

I built Yaqeen because I was tired of Islamic apps that are cluttered with ads, trackers, and unnecessary features. My goal was to make a single, lightweight Android app that works completely offline, stays out of your way, and actually gets Arabic text rendering right.

Everything runs locally on your phone with no accounts, no analytics, and no internet connection required.

## What's inside

* **Prayer Times:** Astronomical calculations done directly on device. Shows Fajr, Sunrise, Dhuhr, Sunset, Maghrib, Isha, and Islamic Midnight. Supports regional calculation methods (like Lebanon's Al-Mi'raj Calendar) and lets you tweak angles and minute offsets if you need exact alignment with your local mosque.
* **Rakaat Counter:** A minimal, full screen counter so you can focus during prayer (supports Fajr, Dhuhr, Asr, Maghrib, Isha, and Witr, plus resuming if you get interrupted).
* **Tasbeeh:** Includes both Tasbeeh al-Zahra (34/33/33) and an open counter with a simple progress ring.
* **Duas & Ziyarat:** Daily supplications (like Dua al-Sabah) and post prayer Taqibat, with search, favorites, and bookmarks.
* **Holy Quran:** Browse by Surah or Juz, search quickly, and pick up where you left off. Uses readable fonts (like `me_quran`) with sliders for font size, line spacing, and word spacing.
* **Khatma Tracker:** Keeps track of your progress by percentage, Juz, pages (out of 604), and ayahs (out of 6,236). Shows your daily average, days left, and how many ayahs you need per day to finish on time. Long press an ayah in Khatma mode to lock in your spot so casual reading does not mess up your progress. Also includes a custom daily Wird goal.
* **Hijri Calendar:** Dual Hijri/Gregorian view with Islamic occasions, adjusted according to your selected religious authority (Marja').
* **Themes:** Supports Light, Dark, True Black (OLED), and Liquid Glass. There is also a 16 bit Retro Pixel Art mode for the UI cards and buttons if you like that look, and it leaves Quran and Dua fonts untouched so reading stays comfortable.

## Built with

* **Android (Kotlin)**
* Full Arabic RTL layout
* 100% local storage (offline first)

## Running it locally

If you want to build or modify it yourself:

git clone https://github.com/mahmoudnasseraldine836-commits/Yaqeen.git

Open the folder in Android Studio, let Gradle sync, and hit run on your phone or emulator.

## Contributing

If you spot a bug (especially with Arabic rendering on specific Android versions) or have an idea to make the app better, feel free to open an issue or send a pull request.

## License

MIT License.
