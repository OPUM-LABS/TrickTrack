# Changelog

All notable changes to TrickTrack will be documented in this file.

---

## [3.0.0] - 2026-12-16

TrickTrack 3.0 is the biggest update yet: a fresh Material 3 Expressive design, password-protected backups, favourite places that decide the trip type, and a long list of fixes that make recording, odometer mode and backups more dependable.

---

# 🚀 New Features
* **Password-Protected Backups:** Manual and automatic backups can be protected with a password (AES-256). The password is kept encrypted on your phone so automatic backups keep running; older unprotected backups still restore as before.
* **Trip Type per Favourite Place:** Give a favourite place a trip type (Business or Personal). Trips that start or end there get that type automatically.
* **Approve from the Notification:** The review notification now offers Decline, Personal and Business, so you can approve a trip with the right type without opening the app.
* **Settings in Backups:** Backups now also contain your app settings, and restoring a backup applies them.
* **Tracking Restarts on Its Own:** Automatic tracking starts again after a reboot or an app update, and exactly when a tracking schedule begins or ends.

---

# 🎨 UI & Design
* **Material 3 Expressive:** A new look throughout the app. Backgrounds, cards and buttons are now built from your accent colour, in light and dark mode, with springy animations.
* **Trips:** Each day's trips form one connected group, and the actions for selected trips sit in a floating toolbar at the bottom.
* **Review:** Larger cards, a Business / Personal toggle and clearly labelled Discard and Approve buttons.
* **Settings & Favourites:** Settings groups form one connected block; Favourites switches between Places, Drivers, Companies and Vehicles with a connected toggle.
* **Clearer Dialogs:** Every dialog has labelled buttons that say what they do (Save, Apply, Merge, Delete…). Red is used only where data is lost.
* **Inline Help:** Help notes now look like handwritten annotations with a small arrow.
* **Winter Mode:** Snow now piles up on cards and bars and melts when you touch them. The expanded map opens from the bottom.

---

# ✨ Enhancements
* **Notifications:** Several trips waiting for review are grouped, "Still driving?" now makes a sound, and Decline offers Undo for 30 seconds.
* **Odometer Mode:** Readings stay exact (no more rounding when you open and save a trip), turning the mode on asks for each vehicle's current reading, and Review approves trips in the right order.
* **Miles:** The expense rate is shown and entered per mile in miles mode, and CSV exports use your distance unit.
* **Search:** The keyword filter also finds favourite place names.

---

# 🛠️ Fixes
* **Trips No Longer End Early:** Opening the app, changing a setting or a Bluetooth event no longer ends a running automatic trip.
* **GPS Loss:** When the GPS signal is lost while driving, the app asks "Still driving?" and ends the trip at its last position after 10 minutes without an answer.
* **Dates & Midnight:** The date picker keeps the trip's times, and trips over midnight can be saved.
* **Decimal Comma:** In German, French and Italian, trips with an unchanged distance can be saved again, and the expense rate no longer resets to 0. CSV files no longer break columns with decimal commas.
* **Vehicles:** Editing a vehicle in miles mode no longer changes its reading on every save.
* **Backups:** Restoring an older automatic backup no longer deletes vehicles, drivers and companies; clean-up deletes only TrickTrack's own backup files; a missed automatic backup runs at the next chance.
* **Smaller Fixes:** Filter dates cover the whole day, the battery-optimisation dialog is translated, and onboarding no longer jumps back to step 1 after rotating the phone.

---

# 🛡️ Reliability
* **Shutdown:** When the phone shuts down during a trip, the trip is saved to the phone first and completed with its addresses at the next start.
* **Only Real Shutdowns:** Only Android's own shutdown signal ends a running trip; other apps can no longer end it.

---

# ⚡ Performance
* **Faster Start:** A built-in startup profile makes the app open faster, also for APKs installed from GitHub.
* **Quieter Logs:** While driving, the log writes one progress line per kilometre or two minutes instead of a line for every GPS position.

---

## [2.7.2] - 2026-11-23

This update puts your privacy and your logbook first: address lookups no longer go through Google, trip data stays out of cloud backups, and several edge cases that could lose trips or data are now handled safely.

---

# 🛡️ Privacy
* **No More Google Geocoding:** Converting coordinates into street addresses (and looking up typed addresses) now uses Photon / OpenStreetMap — the same self-hostable server you can configure in the settings — instead of Android's built-in Google service.
* **Trip Data Stays Out of Cloud Backup:** Your trips, routes, places and logs are no longer included in Android's automatic Google Drive backup. Use the in-app backup to save your logbook.
* **No Location Data in System Logs:** Release builds no longer write coordinates, addresses or server requests to the Android system log.

---

# 🛠️ Fixes & Reliability
* **Safe Restore:** Restoring a backup is now all-or-nothing. If a backup file is damaged, your existing data is kept instead of being wiped.
* **Interrupted Trips Are Saved:** If tracking is stopped unexpectedly while you're driving, the trip is saved for review with an "interrupted" notice instead of being lost.
* **Server Check Fixed:** The Photon server check in the server settings works again, and all server requests now identify the app correctly.
* **Network Timeouts:** Route and address requests now time out properly instead of hanging on a bad connection.

---

# ⚡ Performance
* **Lighter Background Logging:** Log entries are written in the background, and routine "standing still" checks are summarised every 10 minutes, so the log keeps days of useful history instead of hours.
* **Diagnostics Logs:** Settings > Diagnostics > Logs now shows the app's own log file, exactly what you share when reporting a problem.

---

## [2.7.1] - 2026-10-22

This update focuses on significant power consumption optimizations for background tracking, refined motion detection, and visual polish across the app settings.

---

# ⚡ Performance & Battery
* **Smart GPS Wake-up:** Replaced continuous GPS polling with low-power sensor and displacement monitoring, automatically downgrading back to low-power standby if stationary.
* **Elevation Timeout & Indoor Failsafe:** Added automatic GPS elevation timeouts and indoor accuracy guards so high-accuracy location never drains battery indefinitely when indoors.
* **Graduated Movement Sensitivity:** Movement Sensitivity is now enabled by default and out of experimental status with user-configurable wake-up radiuses.

---

# 🎨 UI & Design
* **Color Picker Reset Icon:** Replaced the sparkling icon in the custom color picker with a recognizable reset/default icon for Material You / system colors.

---

# 🛠️ Fixes & Reliability
* **App Bundle Language Retention:** Disabled language splitting in app bundles to preserve all offline fallback translations across languages.
* **Inspection & Code Cleanliness:** Addressed lint checks, simplified call chains, and removed obsolete string resources.

---

## [2.7.0] - 2026-09-23

This release brings powerful new workflow enhancements to make managing your trips faster and more resilient than ever, including one-tap batch approvals and battery shutdown protection.

---

# 🚀 Features
* **Accept All Review Trips:** Approve all pending review trips at once directly from the top bar with a clean confirmation sheet.
* **Bulk Edit Selected Trips:** Select multiple logged trips to update their classification, vehicle, or description simultaneously with selective toggles.
* **Trip Merge:** Combine multiple consecutive legs into a single trip with combined route and distance.

---

# 🛡️ Reliability
* **Shutdown Protection & Trip Recovery:** If your phone runs out of battery or shuts down while driving, your active trip is safely cached and restored for review upon restarting.
* **Interrupted Trip Destination Editing:** Easily adjust the destination and recalculate route distance for any interrupted trip directly from the Review card.
* **Optimized Battery Life:** Movement Sensitivity is now enabled by default, putting GPS to sleep when stationary to significantly cut battery consumption.

---

# 🎨 UI & Design
* **Consistent Dialog Actions:** Unified circular accept and decline buttons across all confirmation dialogs.
* **Visual Polish:** Improved contrast, typography, and layout responsiveness across tracking and review cards.

---

# 🛠️ Fixes & Improvements
* **Odometer Chain of Trust:** Robust cascade handling when editing past odometer values or toggling tracking modes.
* **Localization Updates:** Full translations updated across English, German, French, and Italian.

---
