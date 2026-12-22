# Design

Scroll the phone's gallery in random order and keep or remove each item.
Main goal: free up space. Target phone: Galaxy S23, Android 17.

"Gallery Scroll" is a working name.

## Feed

- The app opens straight into the feed.
- Swipe left: move to Android's trash. No review step, no prompt.
- Swipe right: keep. The item stays hidden until kept items are reset.
- Swipe up: skip. The item returns in a later session. No nagging.
- A new session starts after 30 minutes away.
- Undo: restores the last swipe; tap again to step further back.
- The item follows the finger and tilts, with a red or green tint and a light
  vibration when the swipe commits.
- On screen: date, file size, undo, menu. Tap the item to hide or show them.
- Videos autoplay and loop with sound, even in silent mode. Other audio pauses
  and then resumes.
- Hold a video for 2x speed. Long videos get a scrubber.

## Order

- Shuffle, weighted so larger files come up more often.
- Biggest first, as a separate mode.

## Clusters

- Shots taken seconds apart are shown together.
- The sharpest shot is preselected as the one to keep. Tap to change.
- Nothing is removed until confirmed.
- Swipe left removes all, right keeps all, up skips all.

## Menu

One scrolling page:

- Stats
- Mode: Shuffle, Biggest first
- Filter: everything, photos, videos, screenshots
- Reset kept items
- Settings

## Stats

- Items removed
- Space saved, in MB or GB
- Gallery progress
- Keep rate for photos, videos and screenshots
- Space saved expressed as a number of photos

## Look

Pure black and minimal.

## Trash

Removals are sent to Android's trash after a one second pause in touches, because
Android briefly takes over the screen for each request. If the app closes first,
they are sent the next time it opens. The media management permission removes
Android's confirmation popup.

The app never empties the trash. That is done by hand in the gallery app.

## Open

- App name
- Check that items trashed by the app show up in Samsung Gallery's trash
