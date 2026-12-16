package org.opentenancy.app;

import java.util.Base64;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * A file the page of an installation hands to the app (frontend core/files/app-files.ts, decision 353), and the rules
 * for it, kept apart from Android for the tests. The same cases as FileHandoffTests.swift.
 */
public final class HandedFile {

    private static final Set<String> PREVIEW_EXTENSIONS = Set.of("pdf", "png", "jpg", "jpeg", "gif", "webp", "heic");

    public final String name;
    public final String type;
    /** The content; null when the file was too large to be sent. */
    public final byte[] data;

    private HandedFile(String name, String type, byte[] data) {
        this.name = name;
        this.type = type;
        this.data = data;
    }

    public boolean tooLarge() {
        return data == null;
    }

    /** {@code {name, type, data}} with the content in Base64, or {@code {name, tooLarge: true}}; null otherwise. */
    public static HandedFile parse(String message) {
        try {
            JSONObject json = new JSONObject(message);
            String name = json.getString("name");
            if (json.optBoolean("tooLarge", false)) {
                return new HandedFile(name, "", null);
            }
            byte[] data = Base64.getDecoder().decode(json.getString("data"));
            return new HandedFile(name, json.optString("type", ""), data);
        } catch (JSONException | IllegalArgumentException | NullPointerException e) {
            return null;
        }
    }

    /** PDFs and pictures open in a viewer, everything else in the share menu. */
    public static boolean preview(String type, String name) {
        String lower = type == null ? "" : type.toLowerCase(Locale.ROOT);
        return lower.equals("application/pdf") || lower.startsWith("image/") || PREVIEW_EXTENSIONS.contains(extension(name));
    }

    /**
     * The last path component without control characters, with an extension for its type.
     *
     * @param extensionForType e.g. {@code MimeTypeMap::getExtensionFromMimeType}; may return null
     */
    public static String safeName(String name, String type, Function<String, String> extensionForType) {
        String base = name == null ? "" : name.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}:]", "").trim();
        if (base.isEmpty() || base.equals(".") || base.equals("..")) {
            base = "file";
        }
        if (extension(base).isEmpty() && type != null && !type.isEmpty()) {
            String ext = extensionForType.apply(type);
            if (ext != null && !ext.isEmpty()) {
                base += "." + ext;
            }
        }
        return base;
    }

    private static String extension(String name) {
        if (name == null) {
            return "";
        }
        int dot = name.lastIndexOf('.');
        return dot <= 0 || dot == name.length() - 1 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
