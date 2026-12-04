# Chat reading checkpoint bookmark (experimental)

This branch integrates an existing standalone Nekogram/Forkgram LSPosed bookmark module into **TeleVip Next** using its shared Xposed API 93/101/102 adapter. It does not patch either client APK and does not send bookmark data over the network.

## Why

Some clients occasionally reopen a conversation at the wrong scroll position. Bookmarking the last processed message and jumping back makes it easier to resume reviewing a chat, including lengthy media conversations.

## Setting and activation

**TeleVip Next > Messages > Chat Bookmarks** appears on Nekogram/Forkgram only. It is **OFF by default**. Turning it on registers the bookmark hooks and displays a restart-required prompt. Turning it off immediately hides the existing toolbar and disables drawing/selection; restarting the client completely removes the hooks. Existing per-chat bookmarks are preserved. All 42 locale dictionaries include this setting; Korean has a native Korean string and other languages use an English fallback.

## Usage

After enabling Chat Bookmarks and restarting Nekogram or Forkgram, open a conversation:

1. Tap **Set bookmark** and then tap a message. Scrolling remains available while choosing.
2. Confirm **Mark forwarded**. A local progress divider appears below the selected message when visible.
3. Tap **Jump to bookmark** to return to the saved location.
4. Long-press the status label to remove the checkpoint.

English is the default for non-Korean locales; Korean labels are retained for Korean UI. Bookmarks are per account/chat/topic and remain local to each client's `nekobookmark_local_v2` preferences. Because the original module and this integration use the same per-client SharedPreferences file (`nekobookmark_local_v2`) and key scheme, existing checkpoints should remain accessible in the same client installation; confirm this on-device before relying on them.

## Scope and limitations

- Currently enabled only on `tw.nekomimi.nekogram` and `org.forkgram.messenger`, rather than claiming compatibility with every supported TeleVip Next client.
- Reads obfuscated chat/message types via structural inspection, loaded DEX, known mapping fallbacks and on-screen cells. Upstream updates can still break individual hooks.
- Experimental; verify selection, grouped media, native decoration, jump, and repeat-open behavior on a test account before submitting upstream.
- Original integration source: `NekoTopicBookmark-20261105/releases/v1.7/src/dev/autokick/nekobookmark/BookmarkModule.java` (local project, not shipped in this repository).
- No signing keys, personal ADB logs, private backups or built APKs are added to Git.

## Installable local test build

From this branch on Mint:

```sh
ANDROID_HOME="$HOME/Android/Sdk" ./gradlew :app:assembleDebug :app:testDebugUnitTest -PbookmarkTest --console=plain
```

`-PbookmarkTest` adds the temporary package suffix `.bookmarktest`, preventing an overwrite/signing conflict with installed TeleVip Next. Enable this package as an LSPosed module and scope it to Nekogram (and optionally Forkgram). Disable the standalone bookmark module in the same target before testing to avoid competing hooks.

To build the normal unsigned debug package without the suffix, omit `-PbookmarkTest`.
