package org.opentenancy.app;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.MimeTypeMap;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.core.content.FileProvider;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import com.getcapacitor.Bridge;
import com.getcapacitor.BridgeActivity;
import com.getcapacitor.BridgeWebViewClient;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.json.JSONArray;

/**
 * The app's window (requirement 120): the bundled start page lists the installations; their pages load in this
 * window like in a browser. NavigationRules keeps other sites out, and the back button on the first page of an
 * installation leads back to the list. The installations hand files to the app through the channel
 * {@code opentenancyFiles}: PDFs and pictures open in a viewer, everything else in the share menu (decision 353).
 */
public class MainActivity extends BridgeActivity {

    /** Written by the start page through Capacitor's Preferences (src/start.ts, ALLOWED_KEY). */
    private static final String PREFERENCES = "CapacitorStorage";
    private static final String ALLOWED_KEY = "allowedOrigins";
    private static final String FILE_CHANNEL = "opentenancyFiles";

    /** The origins the file channel is offered to; renewed when the list of installations changes. */
    private Set<String> fileChannelOrigins = Set.of();

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        bridge.setWebViewClient(new InstallationClient(bridge));
        deleteRecursively(filesFolder());
        offerFileChannel();
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                WebView webView = bridge.getWebView();
                if (webView.canGoBack()) {
                    webView.goBack();
                } else if (!isStartPage(webView.getUrl())) {
                    webView.loadUrl(bridge.getLocalUrl());
                } else {
                    finish();
                }
            }
        });
    }

    private boolean isStartPage(String url) {
        return url == null || url.startsWith(bridge.getLocalUrl());
    }

    private List<String> allowedOrigins() {
        SharedPreferences preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE);
        List<String> origins = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(preferences.getString(ALLOWED_KEY, "[]"));
            for (int i = 0; i < array.length(); i++) {
                origins.add(array.getString(i));
            }
        } catch (Exception e) {
            // A damaged list allows nothing but the start page.
        }
        return origins;
    }

    private File filesFolder() {
        return new File(getCacheDir(), "files");
    }

    private static void deleteRecursively(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        if (file.exists() && !file.delete()) {
            file.deleteOnExit();
        }
    }

    /**
     * Offers {@code window.opentenancyFiles} to the pages of the saved installations only (WebView checks the origin);
     * called before an installation opens, so a new one gets it too.
     */
    private void offerFileChannel() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            return;
        }
        Set<String> origins = new HashSet<>(allowedOrigins());
        if (origins.equals(fileChannelOrigins)) {
            return;
        }
        WebView webView = bridge.getWebView();
        if (!fileChannelOrigins.isEmpty()) {
            WebViewCompat.removeWebMessageListener(webView, FILE_CHANNEL);
        }
        fileChannelOrigins = origins;
        if (origins.isEmpty()) {
            return;
        }
        WebViewCompat.addWebMessageListener(webView, FILE_CHANNEL, origins,
                (view, message, sourceOrigin, isMainFrame, replyProxy) -> {
                    String data = message.getData();
                    if (isMainFrame && data != null) {
                        new Thread(() -> receive(data)).start();
                    }
                });
    }

    /** Writes the file to the cache and hands it to the system (off the main thread). */
    private void receive(String message) {
        HandedFile file = HandedFile.parse(message);
        if (file == null) {
            return;
        }
        if (file.tooLarge()) {
            runOnUiThread(() -> toast(getString(R.string.file_too_large, file.name)));
            return;
        }
        String name = HandedFile.safeName(file.name, file.type,
                type -> MimeTypeMap.getSingleton().getExtensionFromMimeType(type));
        File folder = new File(filesFolder(), UUID.randomUUID().toString());
        File target = new File(folder, name);
        try {
            if (!folder.mkdirs()) {
                throw new IOException("no folder");
            }
            try (FileOutputStream out = new FileOutputStream(target)) {
                out.write(file.data);
            }
        } catch (IOException e) {
            runOnUiThread(() -> toast(getString(R.string.file_failed)));
            return;
        }
        String type = file.type.isEmpty() ? typeOf(name) : file.type;
        runOnUiThread(() -> show(target, type, HandedFile.preview(type, name)));
    }

    private static String typeOf(String name) {
        int dot = name.lastIndexOf('.');
        String type = dot < 0 ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(dot + 1));
        return type == null ? "application/octet-stream" : type;
    }

    private void show(File file, String type, boolean preview) {
        Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
        if (preview) {
            Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                startActivity(view);
                return;
            } catch (ActivityNotFoundException e) {
                // No viewer on the device: the share menu instead.
            }
        }
        Intent send = new Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri(file.getName(), uri));
        try {
            startActivity(Intent.createChooser(send, getString(R.string.file_share)));
        } catch (ActivityNotFoundException e) {
            toast(getString(R.string.file_failed));
        }
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private final class InstallationClient extends BridgeWebViewClient {

        InstallationClient(Bridge bridge) {
            super(bridge);
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            String url = request.getUrl().toString();
            if (url.startsWith(bridge.getLocalUrl())) {
                return super.shouldOverrideUrlLoading(view, request);
            }
            switch (NavigationRules.classify(url, allowedOrigins())) {
                case APP:
                    offerFileChannel();
                    return false;
                case EXTERNAL:
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                    } catch (ActivityNotFoundException e) {
                        // No app for this address: nothing happens, as in a browser without a handler.
                    }
                    return true;
                default:
                    return true;
            }
        }
    }
}
