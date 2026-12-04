# Chat reading checkpoint bookmark (experimental)

This branch integrates an existing standalone Nekogram LSPosed bookmark module into **TeleVip Next** using its shared Xposed API 93/101/102 adapter. It does not patch either client APK and does not send bookmark data over the network.

## Why

Some clients occasionally reopen a conversation at the wrong scroll position. Bookmarking the last processed message and jumping back makes it easier to resume reviewing a chat, including lengthy media conversations.

## Client adapter architecture for upstream contributors

**Only Nekogram is enabled.** The public `BookmarkClientAdapter` contract isolates host-specific chat discovery, identity resolution and jump calling conventions from the shared `ChatBookmarkFeature` UI, message auto-mapping, touch selection, album border and pinned-row layout. `BookmarkClientBinding` is the immutable set of resolved Java reflection symbols. `NekogramBookmarkAdapter` contains the previously working strict structural heuristics and Bundle fallbacks, moved without changing their matching logic. `BookmarkClientRegistry` is the sole explicit allowlist; it currently registers only `tw.nekomimi.nekogram`. The bookmark switch in `ConfigManager` and the package-ready hook both query that registry.

To support a new client later: implement `BookmarkClientAdapter` for that client, validate host class and argument/jump signatures against its actual APK, add all required picker/album/jump tests, and **then** register it in `BookmarkClientRegistry`. A client being listed in TeleVip Next's general `ClientManager` does not automatically enable this feature. Forkgram remains unregistered and untested. No Nekogram R8 alias is shared with the other adapters. The unchanged 42-locale strings and local bookmark data format remain in the common feature.

## Setting and activation

**TeleVip Next > Messages > Chat Bookmarks** appears on Nekogram only. It is **OFF by default**. The structural hooks register at package-ready (as in the proven standalone module). ON enables their UI and behavior after target preferences load, and a restart is recommended to show the toolbar reliably. Turning it off immediately hides the existing toolbar and disables drawing/selection; restarting the client leaves the lightweight hooks present but inactive while OFF. Existing per-chat bookmarks are preserved. All 42 locale dictionaries now translate the setting, in-chat controls, confirmation dialog title/body/choices, deletion dialog, success toast and error notices. Message IDs use translated format templates rather than English word-order concatenation.

## Usage

After enabling Chat Bookmarks and restarting Nekogram, open a conversation:

1. Tap **Set bookmark** and then tap a message. Scrolling remains available while choosing.
2. Confirm **Mark forwarded**. A local progress divider appears below the selected message when visible.
3. Tap **Jump to bookmark** to return to the saved location.
4. Long-press the status label to remove the checkpoint.

All bookmark controls and confirmation/error dialogs follow TeleVip Next's chosen language across all 42 shipped locales; English is reserved for the English locale and unforeseen asset-loading failures. Bookmarks are per account/chat/topic and remain local to each client's `nekobookmark_local_v2` preferences. Because the original module and this integration use the same per-client SharedPreferences file (`nekobookmark_local_v2`) and key scheme, existing checkpoints should remain accessible in the same client installation; confirm this on-device before relying on them.

## Complete bookmark dialog localization

Previously, the dialog's `Message #%d selected` heading, confirmation body and **Choose again** action were absent from the localization key map, so non-Korean locales showed English except for the already-localized positive button. The confirmation/deletion/error/status strings now use nine additional translated keys in **all 42 languages**. `BookmarkConfirmTitle` and `BookmarkForwardedToast` contain a language-positioned `%d` placeholder so numbers can be inserted without concatenating English fragments. `LocalizationTest` verifies key parity, placeholders and absence of English-value fallbacks in all 41 non-English packs; the image-reported Japanese behavior is covered explicitly.

## Message selection on obfuscated Nekogram releases

For message-picker touch capture, the AndroidX RecyclerView item-touch listener API may be removed or rewritten by R8. Rather than hard-code `RecyclerListView` or `RecyclerView` aliases, the integration walks the live chat list's Java superclass chain and hooks the nearest app-owned `dispatchTouchEvent(MotionEvent)` override using the shared TeleVip Xposed backend. The hook filters by the active chat list and switch state, and is inert when the picker is closed. Tap selection sends a nonpersistent `ACTION_CANCEL` to the original view dispatch before consuming the selected tap so scroll gestures continue normally. An app without a custom dispatch override is deliberately unsupported by this fallback rather than hooking all platform `ViewGroup`s.

The bookmark uses the existing TeleVip Next `AutoMappingResolver` to resolve each chat cell's `getMessageObject` method and the message owner's `id` field after startup. This avoids relying on obsolete un-obfuscated names or guessed R8 aliases. On Nekogram 13.4.1 the validated DEX chain is `ChatMessageCell p72.t() -> MessageObject w77.k -> TLRPC$Message ojb.a` (integer message ID); these actual aliases are discovered from the host mapping rather than hard-coded in Java. Grouping remains optional when the auto-mapper has not resolved a `grouped_id` field, so failure to resolve an album boundary cannot prevent regular message selection. The LSPosed module log reports picker registration, tap delivery, mapping readiness, and selection success/failure without logging personal chat contents or identifiers.

## Grouped media checkpoint boundary (regression prevention)

After the message-object `id` was made optional with respect to grouped media in an earlier integration fix, the plain-message fallback could draw a checkpoint inside an album when `grouped_id` had not been mapped. The shared TeleVip Next auto-mapper now resolves `TLRPC$Message.grouped_id` from the Telegram TL protocol's `flags & 0x20000` conditional and the immediately following 64-bit field assignment; **R8 aliases are never hard-coded**. The mapping cache schema is incremented so existing Nekogram clients rebuild the mapping on next app launch. The bookmarked chat/topic data is preserved. Until group metadata is available, the divider is deliberately hidden rather than positioned inside a media album. If the album bottom position is unknown and only one member is visible, the divider is deferred until additional members appear. On-screen native bottom-position flags are preferred when available.

## Stable grouped-media layout (jitter regression prevention)

An album is one logical checkpoint, not a different checkpoint every time one tile happens to have the largest measured `getBottom()`. The `onPreDraw` boundary refresh now keeps its prior album bottom row while **the same original message cells remain attached, visible, bound to the same message IDs and group, and the list width has not changed**. This avoids a feedback cycle in which the 39dp native RecyclerView decoration shifts album tiles, the next frame chooses a different lowest tile, and `requestLayout()` shifts them back. Grouped checkpoints use the saved message ID as the stable anchor identity, not whichever media tile was temporarily lowest. Scrolling tiles out of view, recycling a cell, changing the bookmark, or rotating the display releases the pin for rediscovery. The existing DEX-based grouped-ID auto-map is unchanged, and no obfuscated class or field name is hard-coded.

## Viewport-crossing jitter regression (second stabilization)

The first row-pin fix reduced jitter but mistakenly released the pin whenever a tile's `actualBottom()` crossed the viewport edge; subsequent `requestLayout()` changed that coordinate again. A second pass now pins an album row by its *semantic message IDs*, independently of View identity, viewport clipping and transient tile ordering. While those IDs/group and list width remain constant, native decoration applies to them even when their cells are being attached/recycled. `onPreDraw` redraws visible rows but never calls `requestLayout()` because of album scroll visibility changes; it only invalidates the native inset when a new row is first pinned. Partial rows do not draw their divider until all pinned tiles are attached, avoiding placing a marker above the rest of an album. This does not hard-code any obfuscated class/field names. UI runtime results still require a device test.

## Scope and limitations

- Currently enabled only on `tw.nekomimi.nekogram`. Forkgram was removed from the bookmark feature because full operation had not been confirmed. TeleVip Next retains independent support for Forkgram in its other features.
- Reads obfuscated chat/message types via structural inspection, loaded DEX, known mapping fallbacks and on-screen cells. Upstream updates can still break individual hooks. For Nekogram 13.4.1, the ChatActivity arguments are stored in a `Bundle` field on an obfuscated superclass (`md0.M`); reflection by type and number-type-aware ID retrieval avoids relying on the renamed `getArguments()` method or obsolete `G6` dialog-field alias.
- Experimental; verify selection, grouped media, native decoration, jump, and repeat-open behavior on a test account before submitting upstream.
- Original integration source: `NekoTopicBookmark-20261105/releases/v1.7/src/dev/autokick/nekobookmark/BookmarkModule.java` (local project, not shipped in this repository).
- No signing keys, personal ADB logs, private backups or built APKs are added to Git.

## Installable local test build

From this branch on Mint:

```sh
ANDROID_HOME="$HOME/Android/Sdk" ./gradlew :app:assembleDebug :app:testDebugUnitTest -PbookmarkTest --console=plain
```

`-PbookmarkTest` adds the temporary package suffix `.bookmarktest`, preventing an overwrite/signing conflict with installed TeleVip Next. Enable this package as an LSPosed module and scope it to Nekogram. Disable the standalone bookmark module in the same target before testing to avoid competing hooks.

To build the normal unsigned debug package without the suffix, omit `-PbookmarkTest`.
