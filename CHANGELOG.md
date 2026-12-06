# v0.5.4

- After a device restart, switch away from an active hidden album to a visible album; hidden albums stay
  unused until selected again.
- Size-responsive Wallpaper controls widget, from a single next-image button to two rows of controls.
- Widget album switches skip hidden albums and lock hidden images when leaving a hidden album.
- Reveal hidden albums in the widget gallery picker by long-pressing its title; the eye button is removed.
- Open the editor directly on the canvas with Lock/Home and Front/Inner switches, a bottom tool bar,
  an options menu, and an unsaved-changes prompt.
- Redraw control, gallery, and toolbar icons as one set.
- Group Settings into cards of full-width rows; replace chip rows with single-choice lists.
- Restyle the landing page with a player-style active album card and image-led album cards;
  replace the activation switch with an Active badge and a Set active button.

- Replace the pair menu's Change now action with Copy setup and Paste setup; paste is disabled until a setup is copied.
- Copy all four image compositions and lock dimming without changing the destination's images.

- Prepare hidden-album previews after unlock and retain encrypted session thumbnails for widget and picker reuse.
- Decode each source once when warming its Home/Lock compositions for the known displays.
- Document the planned explicitly unlocked/locked vault model.

- Keep visible picker previews cached, cancel offscreen loads, and retain recently scrolled cells in cache order.
- Use finer thumbnail resolution steps so inner-screen grids retain more previews within the same memory budget.

- Add a per-image Slide toggle that overrides album defaults, including outside interval schedules.
- Make slide duration cover the entire configured range rather than multiplying it by image travel distance.
- Match slide frame pacing to its actual movement distance and duration.

- Retain more recent picker previews without evicting queued loads or creating duplicate decodes.
- Use provider thumbnails for gallery cells and retry visible cells when the bounded preview queue has capacity.

- Select existing album images for pair home/lock slots, including hidden and encrypted images.
- Add new slot images through the app picker and explicitly choose whether to move their originals.
- Preserve replaced images and their recovery metadata, including retained images in configuration exports.
- Add pinch resizing, half-size selection indicators, rounded thumbnails, and filename overlays to image pickers.

- Reserve slide travel within the scroll range on every home page, including the last page.
- Use resolution-independent slide durations with per-composition duration and direction overrides.
- Treat the interval as the maximum display duration; optionally advance at the slide endpoint or crossfade to its start.
- Add editor controls for shared slide/scroll ranges, reserved travel, and endpoint previews.
- Preserve the physical rotation direction of editor gestures when mirroring images.
- Add an in-app photo picker with long-press range selection, edge auto-scroll, folder access, and a system-picker fallback.
- Increase the image selection limit from 50 to 100.
- Migrate Room 13 to 14 and export configuration schema 9 while retaining legacy imports.

- Try the direct live wallpaper preview before system picker fallbacks, even when package queries hide it.
- Handle unavailable or restricted wallpaper pickers without crashing during setup or from Settings.

# v0.5.3

- Stop wallpaper loading, animation frames, and automatic rotation while invisible; apply one overdue change on return.
- Cancel service and engine work on destruction and reuse unchanged prepared wallpaper layers.
- Prepare rotation and blur outside drawing, serialize image decoding, and enforce a shared image memory budget.
- Add asynchronous composed previews, bounded caches, and temporary failure suppression.
- Serialize playback commands with bounded queueing and recoverable Room/DataStore commits.
- Replace wallpaper wakeup alarms with a timer owned by visible wallpaper engines.
- Add 30/60 FPS animation ceilings and an app-wide folder discovery interval.
- Default folder discovery to 15 minutes with provider notifications; preserve saved scan intervals.
- Cancel image preparation between rotation and blur, and avoid a redundant full-surface clear.
- Pace animation against display timestamps to avoid skipping vsyncs through rounded callback delays.
- Keep editor rendering independent of the wallpaper memory budget, at stable working resolution.
- Stream folder imports and scans; retain document identities and album-scoped duplicate results.
- Validate configuration replacements and protect encrypted assets, moved originals, and unfinished transfers.
- Journal file operations and add authenticated encryption format v2 while preserving v1 reads.
- Move PIN derivation off the UI thread and cap playback history.
- Migrate Room 12 to 13 and export configuration schema 8.

# v0.5.2

- Add a floating widget gallery picker with composed pair and album previews, matching directory-up cards,
  and authenticated hidden-album access.
- Add icon-based image and album controls, including previous/random albums and random images.
- Add the Wallpaper controls home-screen widget with album name and playback buttons.
- Avoid repeat authentication for revealed hidden albums and keep active hidden albums visible.
- Add one-time wallpaper setup, centered playback controls, larger album previews, and vertical activation switches.
- Add landing-page rename/delete actions and a replacement picker after deleting the active album.
- Move image, folder, and pair actions to the album toolbar.
- Standardize landing-page card heights and fill thumbnail strips to available width.
- Adapt album and wallpaper-pair grids to tablet and split-screen window widths.
- Stack pair thumbnails with Lock above Home in landscape.
- Show editor previews side by side on wide windows.
- Follow display rotation for single-screen wallpaper previews.

# v0.5.1

- Recover missing images from configuration imports by matching SHA-256 hashes against originals.
- Scan granted locations or choose an original folder, including its subfolders.
- Preserve image pairs, ordering, and all editing compositions during recovery.
- Report missing images and clarify that configuration exports do not include image files.
- Roll back database changes if importing a malformed configuration fails.

# v0.5.0

- Separate front/inner and home/lock image compositions, mirroring, and editing controls.
- Album-specific crossfade and continuous slide/zoom animation with speed in pixels per second.
- Album rotation toggles, pair ordering, album previews, and copying pairs between albums.
- Folder import and linking, optional source-file hiding, and encrypted private image storage.
- Hidden album authentication using biometrics, device credentials, or an optional custom PIN.
- Independent widget configuration and single/double-tap actions.
- Black editor canvas with transparent rotated image corners.
- Local diagnostics in debug builds only; release builds have no network permission.

## Installation

Install the attached signed APK. In Obtainium, add `https://github.com/Ashtowake/backgrounded`.

This release uses the project's release signing key. A build signed with an earlier debug key
cannot be updated in place with this APK. Export configuration before changing installations.
