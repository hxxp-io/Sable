# The Sable guide

These pages are the source of the [wiki](https://github.com/hxxp-io/Sable/wiki). Edit them here, not on GitHub: the
next publish overwrites the wiki. When a screen or its wording changes, change its page in the same commit.

Write for someone who isn't good with technology and may be worried. Use short sentences and everyday words. Only
describe what the app does today. Every health statement needs a source, either on the page or in the app.

## Publish

GitHub only makes the wiki's repository once a first page has been saved on the website, so `git clone` fails before
that.

```bash
{ [ -d ../Sable.wiki/.git ] || git clone https://github.com/hxxp-io/Sable.wiki.git ../Sable.wiki; } &&
git -C ../Sable.wiki pull &&
git -C ../Sable.wiki rm -rq --ignore-unmatch . &&
cp -r docs/wiki/. ../Sable.wiki/ && rm ../Sable.wiki/README.md &&
git -C ../Sable.wiki add -A && git -C ../Sable.wiki commit -m "Update the guide" && git -C ../Sable.wiki push
```

## Retake the pictures

The app blocks screenshots, so `DocsScreenshots` (in `app/src/androidTest`) draws the real screens in a test window.
Use an emulator with demo data only, **never a phone with someone's real entries**: the seeder erases what's there, and the pictures are
published.

```bash
./gradlew :app:installDebug :app:installDebugAndroidTest
adb shell am instrument -w -e class com.hxxp.sable.devtools.DemoDataSeeder -e seedDemo true \
  com.hxxp.sable.debug.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -e class com.hxxp.sable.devtools.DocsScreenshots -e docsScreenshots true \
  com.hxxp.sable.debug.test/androidx.test.runner.AndroidJUnitRunner
MSYS_NO_PATHCONV=1 adb pull /sdcard/Android/data/com.hxxp.sable.debug/files/docs-screenshots
```

Shrink them to 540 pixels wide and put them in `images/`. The current ones were taken with the emulator's date set to
10 December 2026 and `-e windowEnd 2026-11-30` for the seeder, which puts the demo person on day 12.
