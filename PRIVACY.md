# Privacy Policy for TrickTrack

**Last updated:** November 23, 2026

This Privacy Policy describes the policies and procedures of **OPUM-Labs** ("We", "Us", or "Our") regarding the collection, use, and protection of Your information when You use the **TrickTrack** mobile application (the "Application").

---

### 1. On-Device Data Storage & Local Architecture

TrickTrack is designed with a privacy-first approach. All trip logs, route coordinates, vehicle information, category records, expense entries and exported logbook reports (PDF/CSV) are stored locally on Your device using an internal database.

* **No Server Uploads:** We do not operate remote application servers to collect, upload, or back up Your logbook records.

* **No Cloud Backup of Trip Data:** Your trip data (trips, routes, places, vehicles) is excluded from Android's automatic Google Drive backup; only app settings are included. Use the in-app backup function to save Your logbook. An in-app backup file holds Your logbook and Your app settings (including the Bluetooth devices You chose as trip triggers) and is saved only to the location You choose. You can protect backup files with a password: they are then encrypted (AES-256-GCM, key derived from the password with PBKDF2) and can't be read without it. So automatic backups work unattended, the password is stored on Your device, encrypted with a key from the Android Keystore that never leaves the device; it is not included in backups and is never sent anywhere. A forgotten password can't be recovered.

* **No User Accounts:** You are not required to create an account, register, or sign in to use the Application.

---

### 2. Location Data, Mapping & Address Lookup
To provide trip recording and logbook features, the Application requests permission to access Your Device's GPS location.

* **Local Storage:** GPS coordinates are saved directly to Your local device database to calculate driven distances and generate route maps.

* **Map Tiles:** Route maps are rendered using open-source mapping libraries (osmdroid / OpenStreetMap). Tile requests are fetched anonymously over HTTPS. (Self-hostable and customizable in the settings)

* **Address Conversion (Geocoding):** To convert coordinates into human-readable street addresses, and to look up addresses You type, the Application sends anonymous location queries to the Photon API (operated by Komoot, based on OpenStreetMap data). It does not use Google's or Android's built-in geocoding service. These requests contain only the coordinates or address query necessary to fetch location names. No personal identifiers, user accounts, or full trip histories are transmitted or stored by Komoot. (Self-hostable and customizable in the settings)

* **Permission Control:** You can enable or disable location permissions at any time in Your Device settings.

---

### 3. File Exports & Local Storage
   TrickTrack does not access Your device's camera or photo library. Local storage access is used exclusively when You are using the backup/ restore function, or You generate and save logbook reports (PDF/CSV) directly to Your device's local filesystem or Downloads folder.

---

### 4. App Store Purchases & Payment Processing
TrickTrack is distributed as a paid application through the Google Play Store and as a free release via GitHub. For Play Store purchases, all transactions, payment processing, and billing details are handled exclusively and securely by **Google LLC**. Downloads via GitHub require no payment processing whatsoever. OPUM-Labs does not collect, receive, or store credit card numbers, banking details, or financial accounts under any circumstances.

---

### 5. Data Retention & User Control

Because all personal data resides entirely on Your Device:

* You have full control to edit, export, or delete any trip records directly within the Application.
* Uninstalling the Application or clearing the Application data in Your Device settings will permanently erase all local logbook data.



---

### 6. Children's Privacy

The Application does not knowingly collect personal information from children under the age of 16. Since no personal data is transmitted off the Device, no child-identifying data is gathered or stored by Us.

---

### 7. Changes to This Privacy Policy

We may update Our Privacy Policy from time to time. Any changes will be posted within the Application or on Our official distribution page with an updated "Last updated" date.

---

### 8. Contact Us

If You have any questions regarding this Privacy Policy or the privacy practices of TrickTrack, You can contact Us:

* **By email:** app@opum.ch
* **Operating Entity:** OPUM-Labs, Switzerland