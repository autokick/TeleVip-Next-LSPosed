# Chat bookmarks

An experimental, local reading checkpoint for Telegram-compatible clients. The current implementation is enabled only for **Nekogram** (`tw.nekomimi.nekogram`) and has been tested with Nekogram 13.4.1.

## Behavior

Enable **TeleVip Next → Messages → Chat Bookmarks**, then restart Nekogram. The switch is off by default.

- **Set bookmark:** tap a message and confirm it as the last forwarded item.
- **Jump to bookmark:** return to the saved message.
- **Status:** long-press to remove the checkpoint.
- **Album divider:** place the progress line after the bottom row of a grouped-media album. If the album boundary cannot be determined reliably, defer drawing it.

Checkpoints are stored locally in `nekobookmark_local_v2`, keyed by account, conversation, and topic. The file name and key format are unchanged from the standalone module. No Telegram traffic is modified or transmitted by this feature. Labels and dialogs use TeleVip Next's 42 language packs.

## Architecture

`ChatBookmarkFeature` owns the toolbar, message selection, local checkpoint storage, and progress-divider layout. It uses TeleVip Next's shared Xposed hooks and DEX-based message mapping.

Client integration is isolated behind four types:

| Type | Responsibility |
| --- | --- |
| `BookmarkClientAdapter` | Resolve the host chat and its message-navigation APIs |
| `BookmarkClientBinding` | Store the resolved reflection symbols |
| `BookmarkClientRegistry` | Explicitly enable tested clients |
| `NekogramBookmarkAdapter` | Discover Nekogram's chat list, fragment arguments, account, and jump method |

The registry currently contains **only Nekogram**. Being supported by TeleVip Next generally does not automatically enable this feature for another client.

## Compatibility and failure handling

- Class and method discovery use their runtime types and signatures. The chat list is identified by its reference to the enclosing chat, not a remembered obfuscated field name. Ambiguous view factories are rejected.
- Message ID and `grouped_id` are read through TeleVip Next's current DEX-derived mapping. Historical Nekogram class-name tables and fixed R8 aliases are not used.
- Conversation and topic identity come from the fragment's argument `Bundle`; the account comes from the mapped `UserConfig.selectedAccount` field. Unresolved identities prevent bookmark UI attachment to avoid writing a checkpoint under the wrong key.
- The album's last row is pinned by message IDs rather than visible-view coordinates. Scrolling through the viewport boundary does not trigger repeated list layouts.
- The RecyclerView item-decoration cache is reflective and may change in future AndroidX builds. A new client or Nekogram release requires runtime checks of selection, album placement, and scrolling.

The implementation deliberately does not claim automatic compatibility with all client versions. A failed mapping should leave the affected bookmark operation unavailable rather than guess an obfuscated symbol.

## Adding a client

Implement `BookmarkClientAdapter` for the target APK. Validate its chat class, chat-list ownership, conversation/topic/account identifiers, and jump signature. Add unit tests and confirm touch selection, ordinary-message bookmarks, grouped-media boundaries, scrolling, and language switching on a device. Only then register the adapter in `BookmarkClientRegistry`.

## Building and testing

From this branch:

```sh
ANDROID_HOME="$HOME/Android/Sdk" ./gradlew :app:assembleDebug :app:testDebugUnitTest -PbookmarkTest --console=plain
```

`-PbookmarkTest` builds an isolated test package (`com.magiii.televipnext.bookmarktest`) so it does not overwrite the installed stable TeleVip Next module. Scope that test module to Nekogram and avoid enabling the standalone bookmark module on the same process; both would register competing hooks.

**Verification status:** static analysis and unit tests cover the adapter contract and message-layout calculations. The final APK must be exercised on Nekogram before submitting an upstream pull request. Other clients are intentionally unregistered.
