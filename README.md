# My Notes

**A Samsung Notes style notes app for Android**, written from scratch with Kotlin and Jetpack Compose.
It looks and feels like the original, works fully offline and lets you take your notes with you.

> An unofficial, independent project. It is not made, approved or supported by Samsung, and contains
> none of Samsung's code. "Samsung Notes" is a trademark of Samsung Electronics.

**[⬇ Download the latest APK](https://github.com/softexq/mynotes/releases/latest)** · Android 10 or newer

## ✨ Features

**Writing**
- Bold, italic, underline, strikethrough, text colour, highlight and text size
- Checklists, numbered lists, bullets and indents
- Page templates: lines, grids and dots
- Search inside a note and across all notes
- Reading mode, clickable links, phone numbers and email addresses

**Handwriting**
- Pen, highlighter, eraser and selection tools, with S Pen support
- Optional finger drawing

**Organising**
- Folders and subfolders with colours
- Favourites, Recycle bin, and sorting by title, date created or date modified
- Grid and list views
- Pinch to zoom, from 75% to 600%

## 📤 Export and 📥 import

| | What you can do |
|---|---|
| **Back up** | Save all your notes to one encrypted file (AES-256), protected by a password or a recovery key. Backups go to `Download/NoteBackups`. |
| **Restore** | Open a backup on this or another phone. Importing the same backup twice does not duplicate notes. |
| **Share** | Send a note to other apps: typed text as text, handwriting as a picture, PDFs as PDF. |
| **Import PDF** | Add a PDF as a note and write on it. |
| **From Samsung Notes** | Bring your notes over, see below. |

### Moving your notes from Samsung Notes

1. In Samsung Notes, tap **⋮ → Edit** and tick **All**.
2. Tap **Share → Microsoft Word file**.
3. For handwriting, choose **Image only**.
4. Pick **My Notes**. If it is not shown, swipe the row of apps left and tap **More**.
5. My Notes asks which folder the notes go into. Choose one, create a new one, or pick **No folder**.

Text, formatting and drawings come across. Samsung Notes does not say which folder a note is in, so
**share one folder at a time** and pick a matching folder in My Notes to keep your folders the same.

Other Samsung share formats work too: **PDF file**, **Image file** (several pictures become one PDF note),
**Samsung Notes file** and **PowerPoint file** (text only), **Text file**, and plain text from any app.

### Pages

Imported notes are shown in pages like the original: an A4 page, a grey band between pages and the page
number (`1/4`) at the bottom right of each page. Searching from the list marks the word behind its letters.

## 🔒 Privacy

My Notes asks for **no permissions** and **cannot use the internet**. There are no accounts, ads or
tracking. Your notes stay on your phone, and leave it only when you share or export them.

## 🛠 Building

You need JDK 17, Android SDK 36 and Gradle 9.9.4.

```
gradle assembleRelease
```

The APK is written to `app/build/outputs/apk/release/`.

The release build is signed with the debug key of the computer that builds it. An update installs over
the app on a phone only when it is signed with the same key, so keep a safe copy of
`.android/debug.keystore` from your user folder, and never commit it.

## 📄 Licence

All rights reserved, see [LICENSE.txt](LICENSE.txt).
