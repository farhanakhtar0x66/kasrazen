# Kasrazen privacy

Kasrazen is a free beta. It has no accounts and no ads. Your training and food log stay on your phone.

## What leaves your phone, and only when you choose

**Gemini (optional).** If you add your own Gemini API key, plate photos you take in Food are sent to Google to be read: the photo shrunk to 768 px, and a list of food names. They go under your key, so Google's terms for your key apply. On free keys, Google may use what you send to improve its products. Remove the key in You → Settings → Reading photos and nothing more is sent.

**Help improve Kasrazen (opt-in, off by default).** If you turn on "Share anonymously" (in the first questions or in Settings), the app sends:

- each plate photo you log from the camera, shrunk to 768 px and re-encoded, which removes location and camera details;
- what the app read on that plate, what you logged, and what you typed in "Something wrong?";
- crash reports (where in the app it crashed);
- usage counts: the day you opened the app, how long plate reads took and how often the phone matched Gemini, and sessions finished (number of exercises, sets and minutes);
- with each: a random ID made on your phone, the app version, the phone model, Android version and RAM.

It never sends your name, your body measurements, your full food log, your training history, contacts or location. The random ID isn't linked to you or your Google account, and "New ID" in Settings replaces it.

The data goes to a Supabase database run by the developer, and is used only to retrain Kasrazen's food recognizer and fix bugs. It isn't sold or shared. The app can only add to it; it can't read anything back.

Turning sharing off stops it at once and deletes anything still waiting on your phone. To have what you already shared deleted, open an issue at [github.com/farhanakhtar0x66/kasrazen/issues](https://github.com/farhanakhtar0x66/kasrazen/issues) with the first 8 characters of your ID (You → Settings → Help improve Kasrazen).

## Permissions

- **Camera:** photos of plates, barcodes and nutrition labels.
- **Location (precise):** only while you run outside with it, from Start to Finish, also with the screen off. It draws your route and measures the distance on your phone. The route is gone when you leave the finish page; only the distance is kept, in your history. Say no and you can count laps instead.
- **Notifications:** training reminders, if you turn them on.
- **Internet:** Gemini (with your key), beta sharing (if you opt in), and exercise videos.

## Backups

You → Settings → Back up saves everything to a file you choose. Kasrazen never uploads it.

If Android's own backup is on, your phone may keep a copy of your training and food in your Google account, but only when it can encrypt it with your screen lock. Your Gemini key and sharing ID are never in it.
