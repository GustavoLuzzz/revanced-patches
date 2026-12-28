package app.morphe.extension.youtube.patches.general;

import app.morphe.extension.youtube.settings.GeneralSettings;
import app.morphe.extension.shared.settings.SettingValues;
import static java.lang.Boolean.FALSE;
import static java.lang.Boolean.TRUE;

import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;


import app.morphe.extension.shared.utils.Logger;
import app.reseam.runtime.Export;

@SuppressWarnings("unused")
public final class ChangeStartPagePatch {

    public enum StartPage {
        /**
         * Unmodified type, and same as un-patched.
         */
        DEFAULT("", null),

        /**
         * BrowseId.
         */
        ALL_SUBSCRIPTIONS("FEchannels", TRUE),
        BROWSE("FEguide_builder", TRUE),
        HISTORY("FEhistory", TRUE),
        LIBRARY("FElibrary", TRUE),
        MOVIE("FEstorefront", TRUE),
        NOTIFICATIONS("FEactivity", TRUE),
        PLAYLISTS("FEplaylist_aggregation", TRUE),
        SUBSCRIPTIONS("FEsubscriptions", TRUE),
        TRENDING("FEtrending", TRUE),
        YOUR_CLIPS("FEclips", TRUE),

        /**
         * Channel ID, this can be used as a browseId.
         */
        COURSES("UCtFRv9O2AHqOZjjynzrv-xg", TRUE),
        FASHION("UCrpQ4p1Ql_hG8rKXIKM1MOQ", TRUE),
        GAMING("UCOpNcN46UbXVtpKMrmU4Abg", TRUE),
        LIVE("UC4R8DWoMoI7CAwX8_LjQHig", TRUE),
        MUSIC("UC-9-kyTW8ZkZNDHQJ6FgpwQ", TRUE),
        SPORTS("UCEgdi0XIXXZ-qJOFPf4JSKw", TRUE),
        VIRTUAL_REALITY("UCzuqhhs6NWbgTzMuM09WKDQ", TRUE),

        /**
         * Playlist ID, this can be used as a browseId.
         */
        LIKED_VIDEO("VLLL", TRUE),
        WATCH_LATER("VLWL", TRUE),

        /**
         * Intent action.
         */
        SEARCH("com.google.android.youtube.action.open.search", FALSE),
        SHORTS("com.google.android.youtube.action.open.shorts", FALSE);

        @NonNull
        final String id;

        @Nullable
        final Boolean isBrowseId;

        StartPage(@NonNull String id, @Nullable Boolean isBrowseId) {
            this.id = id;
            this.isBrowseId = isBrowseId;
        }

        private boolean isBrowseId() {
            return TRUE.equals(isBrowseId);
        }

        @SuppressWarnings("BooleanMethodIsAlwaysInverted")
        private boolean isIntentAction() {
            return FALSE.equals(isBrowseId);
        }
    }

    /**
     * Intent action when YouTube is cold started from the launcher.
     * <p>
     * If you don't check this, the hooking will also apply in the following cases:
     * Case 1. The user clicked Shorts button on the YouTube shortcut.
     * Case 2. The user clicked Shorts button on the YouTube widget.
     * In this case, instead of opening Shorts, the start page specified by the user is opened.
     */
    private static final String ACTION_MAIN = "android.intent.action.MAIN";

    private static final StartPage START_PAGE = SettingValues.enumValue(GeneralSettings.changeStartPage, StartPage.class);

    private static final boolean ALWAYS_CHANGE_START_PAGE = GeneralSettings.changeStartPageType.getValue();

    /**
     * There is an issue where the back button on the toolbar doesn't work properly.
     * As a workaround for this issue, instead of overriding the browserId multiple times, just override it once.
     */
    private static boolean appLaunched = false;

    private static final String ACTION_VIEW = "android.intent.action.VIEW";
    private static final String WATCH_LATER_BROWSE_ID = "VLWL";
    private static final String WATCH_LATER_URL = "https://www.youtube.com/playlist?list=WL";

    @Export
    public static String overrideBrowseId(@NonNull String original) {
        // YT Foco hard-lock: Home/Recommendations browseId ALWAYS redirects to Watch Later.
        Logger.printDebug(() -> "YT Foco hard-lock: overriding browseId " + original + " -> " + WATCH_LATER_BROWSE_ID);
        return WATCH_LATER_BROWSE_ID;
    }

    @Export
    public static void overrideIntentAction(@NonNull Intent intent) {
        final String action = intent.getAction();
        if (ACTION_VIEW.equals(action)) {
            rewriteBlockedViewIntent(intent);
            return;
        }

        if ("com.google.android.youtube.action.open.shorts".equals(action)) {
            intent.setAction(ACTION_VIEW);
            intent.setData(android.net.Uri.parse(WATCH_LATER_URL));
            return;
        }

        if (!START_PAGE.isIntentAction()) {
            return;
        }

        if (!ACTION_MAIN.equals(action)) {
            Logger.printDebug(() -> "Ignore override intent action" +
                    " as the current activity is not the entry point of the application");
            return;
        }

        if (!ALWAYS_CHANGE_START_PAGE && appLaunched) {
            Logger.printDebug(() -> "Ignore override intent action as the app already launched");
            return;
        }
        appLaunched = true;

        String intentAction = START_PAGE.id;
        Logger.printDebug(() -> "Changing intent action to: " + intentAction);
        intent.setAction(intentAction);
    }

    private static void rewriteBlockedViewIntent(@NonNull Intent intent) {
        android.net.Uri data = intent.getData();
        if (data == null) {
            return;
        }
        String scheme = data.getScheme();
        if (scheme != null) {
            String lowerScheme = scheme.toLowerCase(java.util.Locale.ROOT);
            if ("vnd.youtube".equals(lowerScheme) || "youtube".equals(lowerScheme)) {
                String schemeHost = data.getHost();
                String schemePath = data.getPath();
                if ("shorts".equalsIgnoreCase(schemeHost) && schemePath != null) {
                    String id = extractFirstPathSegment(schemePath);
                    if (!id.isEmpty()) {
                        intent.setData(android.net.Uri.parse("vnd.youtube://" + id + "?start=0"));
                    } else {
                        intent.setData(android.net.Uri.parse(WATCH_LATER_URL));
                    }
                }
                return;
            }
        }

        String host = data.getHost();
        if (host == null) {
            return;
        }
        String lowerHost = host.toLowerCase(java.util.Locale.ROOT);
        if (!lowerHost.endsWith("youtube.com") && !lowerHost.equals("youtu.be")) {
            return;
        }

        String path = data.getPath();
        if (path == null) {
            path = "/";
        }

        // Preserve playlists (including Watch Later list=WL) unless it's explicitly /shorts/<ID>.
        String listParam = data.getQueryParameter("list");
        long startSeconds = parseStartSeconds(data.getQueryParameter("t"));

        if (lowerHost.equals("youtu.be")) {
            String videoId = extractFirstPathSegment(path);
            if (videoId.isEmpty()) {
                intent.setData(android.net.Uri.parse(WATCH_LATER_URL));
                return;
            }
            if (listParam == null || listParam.isEmpty()) {
                intent.setData(android.net.Uri.parse("vnd.youtube://" + videoId + "?start=" + startSeconds));
            }
            return;
        }

        if (path.startsWith("/shorts/")) {
            String videoId = extractFirstPathSegment(path.substring("/shorts/".length()));
            if (!videoId.isEmpty()) {
                intent.setData(android.net.Uri.parse("vnd.youtube://" + videoId + "?start=" + startSeconds));
                return;
            }
            intent.setData(android.net.Uri.parse(WATCH_LATER_URL));
            return;
        }

        if (path.equals("/watch") && (listParam == null || listParam.isEmpty())) {
            String videoId = data.getQueryParameter("v");
            if (videoId != null && !videoId.isEmpty()) {
                intent.setData(android.net.Uri.parse("vnd.youtube://" + videoId + "?start=" + startSeconds));
                return;
            }
        }

        if (isBlockedYouTubePath(path)) {
            intent.setData(android.net.Uri.parse(WATCH_LATER_URL));
        }
    }

    @NonNull
    private static String extractFirstPathSegment(@NonNull String raw) {
        int start = 0;
        while (start < raw.length() && raw.charAt(start) == '/') {
            start++;
        }
        if (start >= raw.length()) {
            return "";
        }
        int end = raw.indexOf('/', start);
        String seg = end >= 0 ? raw.substring(start, end) : raw.substring(start);
        return seg.trim();
    }

    private static long parseStartSeconds(@Nullable String rawTime) {
        if (rawTime == null || rawTime.isEmpty()) {
            return 0L;
        }
        String s = rawTime.trim().toLowerCase(java.util.Locale.ROOT);
        try {
            if (s.matches("\\d+")) {
                return Long.parseLong(s);
            }
            if (s.endsWith("s") && s.substring(0, s.length() - 1).matches("\\d+")) {
                return Long.parseLong(s.substring(0, s.length() - 1));
            }
        } catch (NumberFormatException ignored) {
            return 0L;
        }
        return 0L;
    }

    private static boolean isBlockedYouTubePath(@NonNull String rawPath) {
        String path = rawPath.length() > 1 && rawPath.endsWith("/")
                ? rawPath.substring(0, rawPath.length() - 1)
                : rawPath;
        return path.isEmpty()
                || path.equals("/")
                || path.equals("/shorts")
                || path.equals("/feed/explore")
                || path.equals("/feed/trending")
                || path.equals("/feed/subscriptions")
                || path.equals("/feed/subscriptions/videos")
                || path.equals("/feed/guide_builder")
                || path.equals("/feed/channels")
                || path.equals("/feed/storefront")
                || path.equals("/gaming")
                || path.equals("/podcasts")
                || path.equals("/news")
                || path.equals("/sports")
                || path.equals("/fashion")
                || path.equals("/playables");
    }
}
