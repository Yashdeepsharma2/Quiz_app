package com.studypur.quizx.creator.content;

import java.net.URI;
import java.util.Locale;

/** Only a provider marker belongs in the searchable content catalog. */
public final class YouTubeLive {
    public static final String MARKER = "youtube:live";
    private YouTubeLive() {}

    public static String videoId(String input) {
        if (input == null) return null;
        URI uri;
        try {
            uri = URI.create(input.trim());
        } catch (IllegalArgumentException invalid) {
            return null;
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || uri.getUserInfo() != null || uri.getPort() != -1) return null;
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getRawPath();
        String id = null;
        if (host.equals("youtu.be") && path.startsWith("/")) {
            id = path.substring(1);
        } else if (host.equals("youtube.com") || host.equals("www.youtube.com")
                || host.equals("m.youtube.com")) {
            if (path.startsWith("/live/") || path.startsWith("/embed/")) {
                id = path.substring(path.indexOf('/', 1) + 1);
            } else if (path.equals("/watch") && uri.getRawQuery() != null) {
                for (String pair : uri.getRawQuery().split("&")) {
                    if (pair.startsWith("v=")) {
                        if (id != null) return null;
                        id = pair.substring(2);
                    }
                }
            }
        }
        return id != null && id.matches("[a-zA-Z0-9_-]{11}") ? id : null;
    }

    public static String watchUrl(String id) {
        if (!id.matches("[a-zA-Z0-9_-]{11}")) throw new IllegalArgumentException("Invalid video ID");
        return "https://www.youtube.com/watch?v=" + id;
    }
}
