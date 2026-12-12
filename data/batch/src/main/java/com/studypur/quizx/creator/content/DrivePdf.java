package com.studypur.quizx.creator.content;

import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Convert Drive file shares, never folder/Docs or arbitrary redirect links. */
public final class DrivePdf {
    public static final String MARKER = "drive:pdf";
    private static final Pattern FILE = Pattern.compile("/file/(?:u/[0-9]+/)?d/([a-zA-Z0-9_-]{10,200})(?:/(?:view|preview|edit)?)?");
    private DrivePdf() {}

    public static String downloadUrl(String input) {
        if (input == null) return null;
        URI uri;
        try { uri = URI.create(input.trim()); }
        catch (IllegalArgumentException invalid) { return null; }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getUserInfo() != null || uri.getPort() != -1) return null;
        String path = uri.getRawPath();
        String id = null;
        String resource = null;
        if ("drive.google.com".equalsIgnoreCase(uri.getHost())) {
            Matcher file = FILE.matcher(path);
            if (file.matches()) id = file.group(1);
            else if (!path.equals("/open") && !path.equals("/uc")) return null;
        } else if (!"drive.usercontent.google.com".equalsIgnoreCase(uri.getHost()) || !path.equals("/download")) {
            return null;
        }
        if (uri.getRawQuery() != null) {
            for (String part : uri.getRawQuery().split("&")) {
                if (part.startsWith("id=")) {
                    if (id != null) return null;
                    id = part.substring(3);
                } else if (part.startsWith("resourcekey=")) {
                    if (resource != null) return null;
                    resource = part.substring(12);
                    if (!resource.matches("[a-zA-Z0-9_-]{1,200}")) return null;
                }
            }
        }
        if (id == null || !id.matches("[a-zA-Z0-9_-]{10,200}")) return null;
        return "https://drive.usercontent.google.com/download?export=download&id=" + id
                + (resource == null ? "" : "&resourcekey=" + resource);
    }
}
