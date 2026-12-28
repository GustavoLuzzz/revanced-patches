package app.morphe.extension.youtube.patches.shorts;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import app.morphe.extension.shared.utils.Utils;
import app.morphe.extension.youtube.patches.general.ChangeStartPagePatch;
import app.morphe.extension.youtube.shared.ShortsPlayerState;
import app.reseam.runtime.Reseam;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.time.Duration;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class YtFocoShortsHardLockTest {

    public static class FakeReelViewPager extends FrameLayout {
        public boolean userInputEnabled = true;

        public FakeReelViewPager(android.content.Context context) {
            super(context);
        }

        public void setUserInputEnabled(boolean enabled) {
            this.userInputEnabled = enabled;
        }
    }

    public static class TrackingActivity extends Activity {
        public int backPressCount = 0;

        @Override
        @SuppressWarnings("deprecation")
        public void onBackPressed() {
            backPressCount++;
        }
    }

    private android.app.Application app;

    @Before
    public void setUp() throws Exception {
        app = RuntimeEnvironment.getApplication();
        var assets = java.nio.file.Files.createTempFile("yt-foco-test-assets", ".apk");
        try (var zip = new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(assets));
             var schema = getClass().getClassLoader().getResourceAsStream("reseam/rvx-patches/settings.json")) {
            assertNotNull("Generated settings schema must be on the test classpath", schema);
            zip.putNextEntry(new java.util.zip.ZipEntry("assets/reseam/rvx-patches/settings.json"));
            schema.transferTo(zip);
            zip.closeEntry();
        }
        android.content.res.AssetManager.class.getMethod("addAssetPath", String.class)
                .invoke(app.getAssets(), assets.toString());
        Reseam.init(app);

        var contextField = Utils.class.getDeclaredField("context");
        contextField.setAccessible(true);
        contextField.set(null, app);

        Utils.setActivity(null);
        ShortsPatch.resetHardLockStateForTest();
        ShortsPlayerState.set(ShortsPlayerState.CLOSED);
    }

    @Test
    public void overrideBrowseIdAlwaysReturnsWatchLater() {
        assertEquals("VLWL", ChangeStartPagePatch.overrideBrowseId("FEwhat_to_watch"));
        assertEquals("VLWL", ChangeStartPagePatch.overrideBrowseId("FEsubscriptions"));
    }

    @Test
    public void externalLinksRewriteShortsToRegularVndSchemeAndBlockFeeds() {
        Intent shortsLink = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/shorts/abcDEF12345?feature=share"));
        ChangeStartPagePatch.overrideIntentAction(shortsLink);
        assertEquals("vnd.youtube://abcDEF12345?start=0", shortsLink.getDataString());

        Intent mobileShorts = new Intent(Intent.ACTION_VIEW, Uri.parse("https://m.youtube.com/shorts/xyz98765432/"));
        ChangeStartPagePatch.overrideIntentAction(mobileShorts);
        assertEquals("vnd.youtube://xyz98765432?start=0", mobileShorts.getDataString());

        Intent vndShorts = new Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube://shorts/abcDEF12345"));
        ChangeStartPagePatch.overrideIntentAction(vndShorts);
        assertEquals("vnd.youtube://abcDEF12345?start=0", vndShorts.getDataString());

        Intent youtuBe = new Intent(Intent.ACTION_VIEW, Uri.parse("https://youtu.be/abcDEF12345?t=42"));
        ChangeStartPagePatch.overrideIntentAction(youtuBe);
        assertEquals("vnd.youtube://abcDEF12345?start=42", youtuBe.getDataString());

        Intent watchSolo = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=abcDEF12345&t=15s"));
        ChangeStartPagePatch.overrideIntentAction(watchSolo);
        assertEquals("vnd.youtube://abcDEF12345?start=15", watchSolo.getDataString());

        Intent watchPlaylist = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=abcDEF12345&list=WL"));
        ChangeStartPagePatch.overrideIntentAction(watchPlaylist);
        assertEquals("https://www.youtube.com/watch?v=abcDEF12345&list=WL", watchPlaylist.getDataString());

        Intent wl = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/playlist?list=WL"));
        ChangeStartPagePatch.overrideIntentAction(wl);
        assertEquals("https://www.youtube.com/playlist?list=WL", wl.getDataString());

        for (String blocked : new String[]{
                "https://www.youtube.com/",
                "https://m.youtube.com/",
                "https://www.youtube.com/shorts",
                "https://www.youtube.com/feed/subscriptions",
                "https://www.youtube.com/feed/explore",
                "https://www.youtube.com/feed/trending",
        }) {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(blocked));
            ChangeStartPagePatch.overrideIntentAction(i);
            assertEquals("Blocked URL must redirect to WL: " + blocked,
                    "https://www.youtube.com/playlist?list=WL", i.getDataString());
        }

        Intent shortsShortcut = new Intent("com.google.android.youtube.action.open.shorts");
        ChangeStartPagePatch.overrideIntentAction(shortsShortcut);
        assertEquals(Intent.ACTION_VIEW, shortsShortcut.getAction());
        assertEquals("https://www.youtube.com/playlist?list=WL", shortsShortcut.getDataString());
    }

    @Test
    public void openShortInRegularPlayerAlwaysLaunchesVndStartZero() {
        assertTrue(ShortsPatch.openShortInRegularPlayer("dQw4w9WgXcQ"));
        Intent launched = Shadows.shadowOf(app).getNextStartedActivity();
        assertNotNull(launched);
        assertEquals("vnd.youtube://dQw4w9WgXcQ?start=0", launched.getDataString());
    }

    @Test
    public void searchOrNotificationShortBypassGetsEjectedAndBackPressedWithCooldown() {
        try (var controller = Robolectric.buildActivity(TrackingActivity.class).setup()) {
            TrackingActivity activity = controller.get();
            Utils.setActivity(activity);
            ShortsPlayerState.set(ShortsPlayerState.OPEN);

            // Simulate search Short bypassing openShortInRegularPlayer and firing newShortsVideoStarted + playerResponse
            ShortsPatch.onShortsVideoStarted("searchShort1");
            ShortsPatch.onPlayerResponseVideoId("searchShort1", true);

            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200));

            assertEquals("Shorts fragment must be popped with onBackPressed once", 1, activity.backPressCount);
            Intent first = Shadows.shadowOf(activity).getNextStartedActivity();
            assertNotNull("Must launch regular player intent", first);
            assertEquals("vnd.youtube://searchShort1?start=0", first.getDataString());
            assertNull("Cooldown must prevent duplicate launch loops", Shadows.shadowOf(activity).getNextStartedActivity());
        }
    }

    @Test
    public void lockDownShortsViewDisablesInfiniteScrollOnParentPager() {
        FakeReelViewPager pager = new FakeReelViewPager(app);
        View shortsPlayer = new View(app);
        pager.addView(shortsPlayer);

        ShortsPatch.lockDownShortsView(shortsPlayer);

        assertEquals(View.GONE, shortsPlayer.getVisibility());
        assertFalse(pager.userInputEnabled);
        assertFalse(pager.isNestedScrollingEnabled());
        MotionEvent swipe = MotionEvent.obtain(0, 0, MotionEvent.ACTION_MOVE, 100f, 300f, 0);
        assertTrue("Pager touch must be swallowed to prevent vertical scroll", pager.dispatchTouchEvent(swipe));
        swipe.recycle();
    }
}
