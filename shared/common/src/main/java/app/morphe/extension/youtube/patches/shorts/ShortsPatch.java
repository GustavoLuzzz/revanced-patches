package app.morphe.extension.youtube.patches.shorts;

import app.morphe.extension.youtube.settings.ShortsSettings;
import app.morphe.extension.youtube.settings.ShortsPlayerComponentsSettings;
import app.morphe.extension.youtube.settings.ShortsPlayerComponentsActionButtonsSettings;
import app.morphe.extension.youtube.settings.ShortsExperimentalFlagsSettings;
import app.morphe.extension.shared.settings.SettingValues;
import static app.morphe.extension.shared.utils.Utils.hideViewUnderCondition;

import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.google.android.libraries.youtube.rendering.ui.pivotbar.PivotBar;

import java.lang.ref.WeakReference;

import app.morphe.extension.shared.utils.Logger;
import app.morphe.extension.shared.utils.ResourceUtils;
import app.morphe.extension.youtube.patches.player.OpenVideosFullscreenHookPatch;
import app.morphe.extension.youtube.shared.NavigationBar.NavigationButton;
import app.morphe.extension.youtube.shared.ShortsPlayerState;
import app.morphe.extension.youtube.utils.VideoUtils;
import app.reseam.runtime.Export;
import kotlin.Unit;

@SuppressWarnings("unused")
public class ShortsPatch {
    public enum ShortsPlayerType {
        SHORTS_PLAYER,
        REGULAR_PLAYER,
        REGULAR_PLAYER_FULLSCREEN
    }

    private static final boolean ENABLE_SHORTS_TIME_STAMP =
            ShortsExperimentalFlagsSettings.enableShortsTimeStamp.getValue();
    private static final boolean ENABLE_SHORTS_CLEAR_MODE =
            ENABLE_SHORTS_TIME_STAMP && ShortsExperimentalFlagsSettings.enableShortsClearMode.getValue();
    public static final boolean HIDE_SHORTS_NAVIGATION_BAR =
            ShortsExperimentalFlagsSettings.hideShortsNavigationBar.getValue();
    private static final double NAVIGATION_BAR_HEIGHT_PERCENTAGE;
    private static int navigationBarHeight = -1;

    static {
        if (HIDE_SHORTS_NAVIGATION_BAR) {
            ShortsPlayerState.getOnChange().addObserver((ShortsPlayerState state) -> {
                setNavigationBarLayoutParams(state);
                return Unit.INSTANCE;
            });
        }

        final int heightPercentage = SettingValues.intValue(ShortsExperimentalFlagsSettings.shortsNavigationBarHeightPercentage);

        NAVIGATION_BAR_HEIGHT_PERCENTAGE = heightPercentage / 100d;
    }

    @Export
    public static boolean disableResumingStartupShortsPlayer() {
        return ShortsSettings.disableResumingShortsPlayer.getValue();
    }

    @Export(name = "disableResumingStartupShortsPlayerOverride")
    public static boolean disableResumingStartupShortsPlayer(boolean original) {
        return !ShortsSettings.disableResumingShortsPlayer.getValue() && original;
    }

    @Export
    public static boolean enableShortsTimeStamp(boolean original) {
        return ENABLE_SHORTS_TIME_STAMP || original;
    }

    // If this is not overridden, timestamps will not be enabled on Shorts played on the channel.
    @Export(name = "enableShortsTimeStampIndex")
    public static int enableShortsTimeStamp(int original) {
        return ENABLE_SHORTS_TIME_STAMP ? 10010 : original;
    }

    @Export
    public static boolean enableShortsTimeStampReverse(boolean original) {
        return !ENABLE_SHORTS_TIME_STAMP && original;
    }

    @Export
    public static boolean enableShortsClearMode(boolean original) {
        return ENABLE_SHORTS_CLEAR_MODE || original;
    }

    @Export
    public static void hideShortsCommentsButton(View view) {
        hideViewUnderCondition(ShortsPlayerComponentsActionButtonsSettings.hideShortsCommentsButton.getValue(), view);
    }

    public static ViewGroup hideShortsInfoPanel(ViewGroup viewGroup) {
        return ShortsPlayerComponentsSettings.hideShortsInfoPanel.getValue() ? null : viewGroup;
    }

    @Export
    public static boolean hideShortsLikeButton() {
        return ShortsPlayerComponentsActionButtonsSettings.hideShortsLikeButton.getValue();
    }

    @Export
    public static void hideShortsRemixButton(View view) {
        hideViewUnderCondition(ShortsPlayerComponentsActionButtonsSettings.hideShortsRemixButton.getValue(), view);
    }

    @Export
    public static void hideShortsShareButton(View view) {
        hideViewUnderCondition(ShortsPlayerComponentsActionButtonsSettings.hideShortsShareButton.getValue(), view);
    }

    @Export
    public static boolean hideShortsSoundButton() {
        return ShortsPlayerComponentsActionButtonsSettings.hideShortsSoundButton.getValue();
    }

    private static int zeroPaddingDimenId = -1;

    @Export
    public static int getShortsSoundButtonDimenId(int dimenId) {
        if (!ShortsPlayerComponentsActionButtonsSettings.hideShortsSoundButton.getValue()) {
            return dimenId;
        }
        if (zeroPaddingDimenId == -1) {
            zeroPaddingDimenId = ResourceUtils.getDimenIdentifier("revanced_zero_padding");
        }
        return zeroPaddingDimenId != 0 ? zeroPaddingDimenId : dimenId;
    }

    @Export
    public static int hideShortsSubscribeButton(int original) {
        return ShortsPlayerComponentsSettings.hideShortsSubscribeButton.getValue() ? 0 : original;
    }

    // YouTube 18.29.38 ~ YouTube 19.28.42
    @Export
    public static boolean hideShortsPausedHeader() {
        return ShortsPlayerComponentsSettings.hideShortsPausedHeader.getValue();
    }

    // YouTube 19.29.42 ~
    @Export(name = "hideShortsPausedHeaderOverride")
    public static boolean hideShortsPausedHeader(boolean original) {
        return ShortsPlayerComponentsSettings.hideShortsPausedHeader.getValue() || original;
    }

    @Export
    public static boolean hideShortsToolBar(boolean original) {
        return !ShortsExperimentalFlagsSettings.hideShortsToolbar.getValue() && original;
    }

    /**
     * BottomBarContainer is the parent view of {@link PivotBar},
     * And can be hidden using {@link View#setVisibility} only when it is initialized.
     * <p>
     * If it was not hidden with {@link View#setVisibility} when it was initialized,
     * it should be hidden with {@link FrameLayout.LayoutParams}.
     * <p>
     * When Shorts is opened, {@link FrameLayout.LayoutParams} should be changed to 0dp,
     * When Shorts is closed, {@link FrameLayout.LayoutParams} should be changed to the original.
     */
    private static WeakReference<View> bottomBarContainerRef = new WeakReference<>(null);

    private static FrameLayout.LayoutParams originalLayoutParams;
    private static final FrameLayout.LayoutParams zeroLayoutParams =
            new FrameLayout.LayoutParams(0, 0);

    @Export
    public static void setNavigationBar(View view) {
        if (!HIDE_SHORTS_NAVIGATION_BAR) {
            return;
        }
        bottomBarContainerRef = new WeakReference<>(view);
        if (!(view.getLayoutParams() instanceof FrameLayout.LayoutParams lp)) {
            return;
        }
        if (originalLayoutParams == null) {
            originalLayoutParams = lp;
        }
    }

    @Export
    public static int setNavigationBarHeight(int original) {
        if (HIDE_SHORTS_NAVIGATION_BAR) {
            if (navigationBarHeight == -1) {
                navigationBarHeight = (int) Math.round(original * NAVIGATION_BAR_HEIGHT_PERCENTAGE);
            }
            return navigationBarHeight;
        }
        return original;
    }

    private static void setNavigationBarLayoutParams(@NonNull ShortsPlayerState shortsPlayerState) {
        final View navigationBar = bottomBarContainerRef.get();
        if (navigationBar == null) {
            return;
        }
        if (!(navigationBar.getLayoutParams() instanceof FrameLayout.LayoutParams lp)) {
            return;
        }
        navigationBar.setLayoutParams(
                shortsPlayerState.isClosed()
                        ? originalLayoutParams
                        : zeroLayoutParams
        );
    }

    @Export
    public static boolean restoreShortsOldPlayerLayout() {
        return !ShortsExperimentalFlagsSettings.restoreShortsOldPlayerLayout.getValue();
    }

    private static final long EJECT_COOLDOWN_MS = 1500L;
    private static volatile String lastOpeningShortVideoId = "";
    private static volatile long lastOpeningShortTimeMs = 0L;
    private static volatile String lastEjectedVideoId = "";
    private static volatile long lastEjectedTimeMs = 0L;

    @Export
    public static boolean openShortInRegularPlayer(String videoId) {
        try {
            if (videoId == null || videoId.isEmpty()) {
                Logger.printDebug(() -> "Ignoring Short with no videoId");
                return false;
            }

            // YT Foco hard-lock: never allow the infinite Shorts player from notifications,
            // deep links, search, channels, or navigation tabs. Always open as a regular video at start=0.
            lastOpeningShortVideoId = videoId;
            lastOpeningShortTimeMs = System.currentTimeMillis();
            OpenVideosFullscreenHookPatch.setOpenNextVideoFullscreen(false);
            launchRegularPlayerDirect(videoId);
            return true;
        } catch (Exception ex) {
            OpenVideosFullscreenHookPatch.setOpenNextVideoFullscreen(null);
            Logger.printException(() -> "openShortInRegularPlayer failure", ex);
            return false;
        }
    }

    /**
     * Layer 3a: Called from ShortsCustomActionsFilter.newPlayerResponseVideoId for every parsed
     * player response. Records opening Short IDs and immediately ejects if Shorts player is open.
     */
    public static void onPlayerResponseVideoId(@androidx.annotation.Nullable String videoId, boolean isShortAndOpeningOrPlaying) {
        try {
            if (!isShortAndOpeningOrPlaying || videoId == null || videoId.isEmpty()) {
                return;
            }
            lastOpeningShortVideoId = videoId;
            lastOpeningShortTimeMs = System.currentTimeMillis();
            if (ShortsPlayerState.getCurrent().isOpen()) {
                ejectShortsToRegularPlayer(videoId);
            }
        } catch (Exception ex) {
            Logger.printException(() -> "onPlayerResponseVideoId hard-lock failure", ex);
        }
    }

    /**
     * Layer 3b: Called unconditionally from ReturnYouTubeChannelNamePatch.newShortsVideoStarted
     * whenever any Short begins playing in the Shorts player (search, links, notifications, channels).
     */
    public static void onShortsVideoStarted(@androidx.annotation.Nullable String videoId) {
        try {
            if (videoId == null || videoId.isEmpty()) {
                return;
            }
            lastOpeningShortVideoId = videoId;
            lastOpeningShortTimeMs = System.currentTimeMillis();
            ejectShortsToRegularPlayer(videoId);
        } catch (Exception ex) {
            Logger.printException(() -> "onShortsVideoStarted hard-lock failure", ex);
        }
    }

    /**
     * Layer 4: Called whenever R.id.reel_watch_player is created or attached to the window.
     * Physically disables vertical swiping/scrolling on the Shorts container (killing infinite scroll)
     * and auto-ejects into the regular video player (or closes the Shorts fragment if no videoId arrives).
     */
    public static void onShortsViewAttached(@androidx.annotation.Nullable View view) {
        try {
            if (view != null) {
                lockDownShortsView(view);
            }
            scheduleShortsEjection(0);
        } catch (Exception ex) {
            Logger.printException(() -> "onShortsViewAttached hard-lock failure", ex);
        }
    }

    public static void lockDownShortsView(@NonNull View view) {
        view.setVisibility(View.GONE);
        view.setOnTouchListener((v, event) -> true);
        android.view.ViewParent parent = view.getParent();
        int depth = 0;
        while (parent instanceof View && depth < 8) {
            View pView = (View) parent;
            String clsName = pView.getClass().getName();
            if (clsName.contains("RecyclerView")
                    || clsName.contains("ViewPager")
                    || clsName.contains("Pager")
                    || clsName.contains("Reel")) {
                pView.setNestedScrollingEnabled(false);
                pView.setVerticalScrollBarEnabled(false);
                pView.setOnTouchListener((v, event) -> true);
                try {
                    java.lang.reflect.Method setUserInput = pView.getClass().getMethod("setUserInputEnabled", boolean.class);
                    setUserInput.invoke(pView, false);
                } catch (Exception ignored) {
                    // Not a ViewPager2.
                }
            }
            parent = pView.getParent();
            depth++;
        }
    }

    private static void scheduleShortsEjection(final int attempt) {
        app.morphe.extension.shared.utils.Utils.runOnMainThreadDelayed(() -> {
            if (!ShortsPlayerState.getCurrent().isOpen()) {
                return;
            }
            String videoId = resolveActiveShortVideoId();
            if (videoId != null && !videoId.isEmpty()) {
                ejectShortsToRegularPlayer(videoId);
                return;
            }
            if (attempt < 3) {
                scheduleShortsEjection(attempt + 1);
            } else {
                // Shorts player opened without any valid videoId: close it so user can never scroll Shorts.
                dismissShortsActivityBack();
            }
        }, attempt == 0 ? 30L : 180L);
    }

    @androidx.annotation.Nullable
    private static String resolveActiveShortVideoId() {
        long now = System.currentTimeMillis();
        if (lastOpeningShortVideoId != null
                && !lastOpeningShortVideoId.isEmpty()
                && (now - lastOpeningShortTimeMs) < 5000L) {
            return lastOpeningShortVideoId;
        }
        String customId = app.morphe.extension.youtube.patches.components.ShortsCustomActionsFilter.getShortsVideoId();
        if (customId != null && !customId.isEmpty()) {
            return customId;
        }
        String infoId = app.morphe.extension.youtube.shared.VideoInformation.getVideoId();
        if (infoId != null && !infoId.isEmpty()) {
            return infoId;
        }
        return null;
    }

    public static void ejectShortsToRegularPlayer(@NonNull String videoId) {
        if (videoId.isEmpty()) {
            return;
        }
        final long now = System.currentTimeMillis();
        synchronized (ShortsPatch.class) {
            if (videoId.equals(lastEjectedVideoId) && (now - lastEjectedTimeMs) < EJECT_COOLDOWN_MS) {
                return;
            }
            lastEjectedVideoId = videoId;
            lastEjectedTimeMs = now;
        }
        app.morphe.extension.shared.utils.Utils.runOnMainThreadNowOrLater(() -> {
            boolean shortsWasOpen = ShortsPlayerState.getCurrent().isOpen();
            if (shortsWasOpen) {
                dismissShortsActivityBack();
            }
            app.morphe.extension.shared.utils.Utils.runOnMainThreadDelayed(() -> {
                OpenVideosFullscreenHookPatch.setOpenNextVideoFullscreen(false);
                launchRegularPlayerDirect(videoId);
            }, shortsWasOpen ? 80L : 0L);
        });
    }

    private static void dismissShortsActivityBack() {
        try {
            android.app.Activity activity = app.morphe.extension.shared.utils.Utils.getActivity();
            if (activity != null && !activity.isFinishing()) {
                activity.onBackPressed();
            }
        } catch (Exception ex) {
            Logger.printException(() -> "dismissShortsActivityBack failure", ex);
        }
    }

    public static void launchRegularPlayerDirect(@NonNull String videoId) {
        android.content.Context ctx = app.morphe.extension.shared.utils.Utils.getContext();
        String pkg = ctx != null ? ctx.getPackageName() : null;
        app.morphe.extension.shared.utils.IntentUtils.launchView("vnd.youtube://" + videoId + "?start=0", pkg);
    }

    static void resetHardLockStateForTest() {
        lastOpeningShortVideoId = "";
        lastOpeningShortTimeMs = 0L;
        lastEjectedVideoId = "";
        lastEjectedTimeMs = 0L;
    }

}
