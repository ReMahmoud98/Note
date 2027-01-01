package com.note.journal;

import android.Manifest;
import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.ClipData;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.provider.MediaStore;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.speech.RecognizerIntent;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.view.WindowManager;
import android.webkit.ValueCallback;
import androidx.fragment.app.FragmentActivity;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.exifinterface.media.ExifInterface;
import com.googlecode.tesseract.android.TessBaseAPI;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceResponse;
import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewClientCompat;
import android.print.PrintDocumentAdapter;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.security.SecureRandom;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public class MainActivity extends FragmentActivity {
    private static final int REQ_IMAGE = 4101;
    private static final int REQ_AUDIO = 4102;
    private static final int REQ_NOTIFICATIONS = 4103;
    private static final int REQ_FILE = 4104;
    private static final int REQ_EXPORT = 4105;
    private static final int REQ_DICTATION = 4106;
    private static final int REQ_SUBSCRIBER_SCAN = 4107;
    private static final int REQ_SUBSCRIBER_CAMERA = 4108;
    private static final String CHANNEL_ID = "note_reminders";
    private static final String DATA_KEY_ALIAS = "note_local_data_aes_gcm";
    private WebView web;
    private WebViewAssetLoader assetLoader;
    private MediaRecorder recorder;
    private File recordingFile;
    private boolean isRecording = false;
    private boolean pickerInProgress = false;
    private boolean nativeMigrationMode = false;
    private boolean nativeMigrationPinVerified = false;
    private boolean nativeMigrationResultSent = false;
    private ValueCallback<Uri[]> filePathCallback;
    private String pendingExportContent;
    private String pendingExportMime;
    private String pendingReminderNoteId;
    private String pendingSharedText;
    private boolean pendingNewNote;
    private final ArrayList<String> pendingSharedImages = new ArrayList<>();
    private Uri pendingSubscriberCameraUri;
    private File pendingSubscriberCameraFile;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        nativeMigrationMode = getIntent() != null && getIntent().getBooleanExtra("native_migration_mode", false);
        nativeMigrationPinVerified = getIntent() != null && getIntent().getBooleanExtra("native_pin_verified", false);
        captureIncomingIntent(getIntent());
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        if (getSharedPreferences("note_lock", MODE_PRIVATE).contains("salt")) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
        createNotificationChannel();
        web = new WebView(this);
        ViewCompat.setOnApplyWindowInsetsListener(web, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(true);
        web.getSettings().setBlockNetworkLoads(true);
        web.getSettings().setSafeBrowsingEnabled(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(true);
        WebView.setWebContentsDebuggingEnabled(false);
        web.getSettings().setJavaScriptCanOpenWindowsAutomatically(false);
        assetLoader = new WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
            .build();
        web.setWebViewClient(new WebViewClientCompat() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return assetLoader.shouldInterceptRequest(request.getUrl());
            }
            @Override public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (nativeMigrationMode) {
                    startNativeMigrationExport();
                } else {
                    deliverPendingReminderNote();
                }
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                return !("https".equals(uri.getScheme()) &&
                    "appassets.androidplatform.net".equals(uri.getHost()));
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                    FileChooserParams params) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = callback;
                pickerInProgress = true;
                try {
                    startActivityForResult(params.createIntent(), REQ_FILE);
                    return true;
                } catch (Exception e) {
                    if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                    filePathCallback = null;
                    pickerInProgress = false;
                    return false;
                }
            }
        });
        web.addJavascriptInterface(new NoteBridge(), "NoteDevice");
        setContentView(web);
        if (nativeMigrationMode &&
            (!getSharedPreferences("note_lock", MODE_PRIVATE).contains("salt") || nativeMigrationPinVerified)) {
            web.setAlpha(0f);
        }
        web.loadUrl("https://appassets.androidplatform.net/assets/index.html");
    }

    private void startNativeMigrationExport() {
        if (!nativeMigrationMode || web == null || nativeMigrationResultSent) return;
        String script = "(function pollLegacyStore() {" +
            "if (" + nativeMigrationPinVerified + " && typeof unlocked !== 'undefined') unlocked = true;" +
            "if (typeof storageReady === 'undefined' || !storageReady) { setTimeout(pollLegacyStore, 180); return; }" +
            "if (storageFailure) { NoteDevice.failNativeMigration('تعذّر فتح قاعدة بيانات الإصدار السابق. لم يتم تعديلها.'); return; }" +
            "if (typeof unlocked !== 'undefined' && !unlocked) { setTimeout(pollLegacyStore, 180); return; }" +
            "if (typeof data !== 'undefined') { NoteDevice.finishNativeMigration(JSON.stringify(data)); return; }" +
            "setTimeout(pollLegacyStore, 180);" +
            "})()";
        web.evaluateJavascript(script, null);
    }

    private void finishNativeMigration(String json, String error) {
        if (nativeMigrationResultSent || !nativeMigrationMode) return;
        nativeMigrationResultSent = true;
        new Thread(() -> {
            Intent result = new Intent();
            int resultCode = RESULT_CANCELED;
            if (json != null && !json.isEmpty() && error == null) {
                File exportFile = null;
                try {
                    String encrypted = new NoteBridge().encryptData(json);
                    if (encrypted == null || encrypted.isEmpty()) throw new IllegalStateException("Could not encrypt migration payload");
                    exportFile = File.createTempFile("note-native-migration-", ".enc", getCacheDir());
                    try (FileOutputStream output = new FileOutputStream(exportFile)) {
                        output.write(encrypted.getBytes(StandardCharsets.UTF_8));
                        output.flush();
                    }
                    result.putExtra("native_encrypted_export_path", exportFile.getAbsolutePath());
                    resultCode = RESULT_OK;
                } catch (Exception exception) {
                    if (exportFile != null) exportFile.delete();
                    result.putExtra("native_migration_error", "تعذّر تجهيز ملف نقل البيانات المشفّر.");
                }
            } else {
                result.putExtra("native_migration_error",
                    error == null ? "تعذّر نقل البيانات من الإصدار السابق." : error);
            }
            final int finalResultCode = resultCode;
            runOnUiThread(() -> {
                setResult(finalResultCode, result);
                finish();
            });
        }, "NoteLegacyMigrationExport").start();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, getString(R.string.reminder_channel_name), NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription(getString(R.string.reminder_channel_description));
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    private void captureIncomingIntent(Intent intent) {
        if (intent == null) return;
        pendingReminderNoteId = intent.getStringExtra("note_id");
        String action = intent.getAction();
        String mime = intent.getType();
        if ("com.note.journal.NEW_NOTE".equals(action)) pendingNewNote = true;
        if (Intent.ACTION_SEND.equals(action)) {
            CharSequence shared = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (shared != null) pendingSharedText = shared.toString();
            if (mime != null && mime.startsWith("image/")) {
                Uri stream = intent.getParcelableExtra(Intent.EXTRA_STREAM);
                if (stream != null) processSharedImages(java.util.Collections.singletonList(stream));
            }
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(action) && mime != null && mime.startsWith("image/")) {
            CharSequence shared = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (shared != null) pendingSharedText = shared.toString();
            ArrayList<Uri> streams = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (streams != null && !streams.isEmpty()) processSharedImages(streams);
        }
    }

    private void processSharedImages(java.util.List<Uri> uris) {
        new Thread(() -> {
            ArrayList<String> encodedImages = new ArrayList<>();
            int count = Math.min(uris.size(), 5);
            for (int i = 0; i < count; i++) {
                String encoded = readImageData(uris.get(i));
                if (encoded != null) encodedImages.add(encoded);
            }
            runOnUiThread(() -> {
                pendingSharedImages.addAll(encodedImages);
                deliverPendingReminderNote();
            });
        }, "NoteImageImport").start();
    }

    private String readImageData(Uri uri) {
        if (uri == null) return null;
        Bitmap bitmap = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) return null;
                BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) sample *= 2;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) return null;
                bitmap = BitmapFactory.decodeStream(in, null, options);
            }
            if (bitmap == null) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out);
            if (out.size() > 3 * 1024 * 1024) {
                out.reset();
                bitmap.compress(Bitmap.CompressFormat.JPEG, 65, out);
            }
            if (out.size() > 3 * 1024 * 1024) return null;
            return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        } catch (Exception e) {
            return null;
        } finally {
            if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
        }
    }

    private void deliverPendingReminderNote() {
        if (web == null) return;
        if (pendingReminderNoteId != null && !pendingReminderNoteId.isEmpty()) {
            String id = pendingReminderNoteId;
            pendingReminderNoteId = null;
            runJs("if(window.openNoteFromReminder){window.openNoteFromReminder(" +
                org.json.JSONObject.quote(id) + ")}else{window.pendingReminderNoteId=" +
                org.json.JSONObject.quote(id) + "}");
        }
        if (pendingSharedText != null) {
            String shared = pendingSharedText;
            pendingSharedText = null;
            runJs("if(window.receiveSharedText){window.receiveSharedText(" +
                org.json.JSONObject.quote(shared) + ")}else{window.pendingSharedText=" +
                org.json.JSONObject.quote(shared) + "}");
        }
        if (!pendingSharedImages.isEmpty()) {
            org.json.JSONArray array = new org.json.JSONArray();
            for (String image : pendingSharedImages) array.put(image);
            pendingSharedImages.clear();
            runJs("if(window.receiveSharedImages){window.receiveSharedImages(" +
                array.toString() + ")}else{window.pendingSharedImages=" + array.toString() + "}");
        }
        if (pendingNewNote) {
            pendingNewNote = false;
            runJs("if(window.receiveNewNote){window.receiveNewNote()}else{window.pendingNewNote=true}");
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        captureIncomingIntent(intent);
        deliverPendingReminderNote();
    }

    private void runJs(String script) {
        if (web != null) runOnUiThread(() -> web.evaluateJavascript(script, null));
    }

    public class NoteBridge {
        @JavascriptInterface public void finishNativeMigration(String json) {
            runOnUiThread(() -> MainActivity.this.finishNativeMigration(json, null));
        }

        @JavascriptInterface public void failNativeMigration(String reason) {
            runOnUiThread(() -> MainActivity.this.finishNativeMigration(null, reason));
        }

        @JavascriptInterface public void setSecureScreen(boolean secure) {
            runOnUiThread(() -> {
                if (secure) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
            });
        }

        @JavascriptInterface public boolean resetDataKey() {
            try {
                KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
                keyStore.load(null);
                if (keyStore.containsAlias(DATA_KEY_ALIAS)) keyStore.deleteEntry(DATA_KEY_ALIAS);
                return true;
            } catch (Exception e) { return false; }
        }

        @JavascriptInterface public String encryptData(String plainText) {
            if (plainText == null) return null;
            try {
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.ENCRYPT_MODE, getOrCreateDataKey());
                byte[] iv = cipher.getIV();
                byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
                byte[] payload = new byte[1 + iv.length + encrypted.length];
                payload[0] = 1;
                System.arraycopy(iv, 0, payload, 1, iv.length);
                System.arraycopy(encrypted, 0, payload, 1 + iv.length, encrypted.length);
                return Base64.encodeToString(payload, Base64.NO_WRAP);
            } catch (Exception e) { return null; }
        }

        @JavascriptInterface public String decryptData(String encodedPayload) {
            if (encodedPayload == null) return null;
            try {
                byte[] payload = Base64.decode(encodedPayload, Base64.NO_WRAP);
                if (payload.length < 1 + 12 + 16 || payload[0] != 1) return null;
                byte[] iv = new byte[12];
                System.arraycopy(payload, 1, iv, 0, iv.length);
                byte[] encrypted = new byte[payload.length - 1 - iv.length];
                System.arraycopy(payload, 1 + iv.length, encrypted, 0, encrypted.length);
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, getOrCreateDataKey(), new GCMParameterSpec(128, iv));
                byte[] plain = cipher.doFinal(encrypted);
                return new String(plain, StandardCharsets.UTF_8);
            } catch (Exception e) { return null; }
        }

        @JavascriptInterface public void setSystemBarTheme(boolean dark) {
            runOnUiThread(() -> {
                int color = Color.parseColor(dark ? "#131f1c" : "#f3f6f4");
                getWindow().setStatusBarColor(color);
                getWindow().setNavigationBarColor(color);
                WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(getWindow(), web);
                if (controller != null) {
                    controller.setAppearanceLightStatusBars(!dark);
                    controller.setAppearanceLightNavigationBars(!dark);
                }
            });
        }

        @JavascriptInterface public void share(String text) {
            runOnUiThread(() -> {
                Intent intent = new Intent(Intent.ACTION_SEND);
                intent.setType("text/plain");
                intent.putExtra(Intent.EXTRA_TEXT, text == null ? "" : text);
                startActivity(Intent.createChooser(intent, "Note"));
            });
        }

        @JavascriptInterface public void startDictation(String language) {
            runOnUiThread(() -> {
                try {
                    Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                    intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                    String locale = "en".equals(language) ? "en-US" : "ar";
                    intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale);
                    intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale);
                    intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Note");
                    pickerInProgress = true;
                    startActivityForResult(intent, REQ_DICTATION);
                } catch (Exception e) {
                    pickerInProgress = false;
                    runJs("window.onDictationResult && window.onDictationResult(null)");
                }
            });
        }

        @JavascriptInterface public void pickImage() {
            runOnUiThread(() -> {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("image/*");
                pickerInProgress = true;
                try { startActivityForResult(intent, REQ_IMAGE); }
                catch (Exception e) { pickerInProgress = false; runJs("window.onImageError && window.onImageError()"); }
            });
        }

        @JavascriptInterface public void dialNumber(String number) {
            runOnUiThread(() -> {
                String safeNumber = number == null ? "" : number.replaceAll("[^0-9+*#]", "");
                if (safeNumber.isEmpty()) return;
                try {
                    Intent intent = new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", safeNumber, null));
                    startActivity(intent);
                } catch (Exception ignored) {}
            });
        }

        @JavascriptInterface public void captureSubscriberScan() {
            runOnUiThread(() -> {
                try {
                    File directory = new File(getCacheDir(), "subscriber-scans");
                    if (!directory.exists() && !directory.mkdirs()) throw new IllegalStateException("scan cache unavailable");
                    pendingSubscriberCameraFile = File.createTempFile("subscriber_scan_", ".jpg", directory);
                    pendingSubscriberCameraUri = FileProvider.getUriForFile(
                        MainActivity.this, getPackageName() + ".fileprovider", pendingSubscriberCameraFile);
                    Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                    intent.putExtra(MediaStore.EXTRA_OUTPUT, pendingSubscriberCameraUri);
                    intent.setClipData(ClipData.newRawUri("subscriber-scan", pendingSubscriberCameraUri));
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    pickerInProgress = true;
                    startActivityForResult(intent, REQ_SUBSCRIBER_CAMERA);
                } catch (Exception e) {
                    pickerInProgress = false;
                    clearPendingSubscriberCamera();
                    runJs("window.onSubscriberOcrError && window.onSubscriberOcrError()");
                }
            });
        }

        @JavascriptInterface public void pickSubscriberScan() {
            runOnUiThread(() -> {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("image/*");
                pickerInProgress = true;
                try { startActivityForResult(intent, REQ_SUBSCRIBER_SCAN); }
                catch (Exception e) {
                    pickerInProgress = false;
                    runJs("window.onSubscriberOcrError && window.onSubscriberOcrError()");
                }
            });
        }

        @JavascriptInterface public void printNote(String title, String html) {
            runOnUiThread(() -> {
                WebView printView = new WebView(MainActivity.this);
                printView.setWebViewClient(new WebViewClient() {
                    @Override public void onPageFinished(WebView view, String url) {
                        PrintManager manager = (PrintManager) getSystemService(Context.PRINT_SERVICE);
                        if (manager != null) {
                            PrintDocumentAdapter adapter = printView.createPrintDocumentAdapter(
                                title == null || title.trim().isEmpty() ? "Note" : title);
                            PrintAttributes attributes = new PrintAttributes.Builder()
                                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                                .setResolution(new PrintAttributes.Resolution("note", "Note", 300, 300))
                                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                                .build();
                            manager.print("Note", adapter, attributes);
                        }
                    }
                });
                printView.loadDataWithBaseURL(null, html == null ? "" : html, "text/html", "UTF-8", null);
            });
        }

        @JavascriptInterface public boolean hasPin() {
            return getSharedPreferences("note_lock", MODE_PRIVATE).contains("salt")
                && getSharedPreferences("note_lock", MODE_PRIVATE).contains("hash");
        }

        @JavascriptInterface public boolean setPin(String pin) {
            if (pin == null || !pin.matches("[0-9]{4,12}")) return false;
            try {
                byte[] salt = new byte[16];
                new SecureRandom().nextBytes(salt);
                byte[] hash = derivePin(pin, salt);
                getSharedPreferences("note_lock", MODE_PRIVATE).edit()
                    .putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                    .putString("hash", Base64.encodeToString(hash, Base64.NO_WRAP))
                    .remove("failed_attempts").remove("blocked_until")
                    .apply();
                return true;
            } catch (Exception e) { return false; }
        }

        @JavascriptInterface public boolean verifyPin(String pin) {
            if (pin == null) return false;
            try {
                SharedPreferences prefs = getSharedPreferences("note_lock", MODE_PRIVATE);
                if (prefs.getLong("blocked_until", 0L) > System.currentTimeMillis()) return false;
                String saltText = prefs.getString("salt", null);
                String hashText = prefs.getString("hash", null);
                if (saltText == null || hashText == null) return false;
                byte[] salt = Base64.decode(saltText, Base64.NO_WRAP);
                byte[] expected = Base64.decode(hashText, Base64.NO_WRAP);
                byte[] actual = derivePin(pin, salt);
                if (constantTimeEquals(expected, actual)) {
                    prefs.edit().remove("failed_attempts").remove("blocked_until").apply();
                    return true;
                }
                int attempts = prefs.getInt("failed_attempts", 0) + 1;
                SharedPreferences.Editor editor = prefs.edit().putInt("failed_attempts", attempts);
                if (attempts >= 5) {
                    long delay = Math.min(300000L, 30000L * (attempts - 4));
                    editor.putLong("blocked_until", System.currentTimeMillis() + delay);
                }
                editor.apply();
                return false;
            } catch (Exception e) { return false; }
        }

        @JavascriptInterface public boolean clearPin() {
            getSharedPreferences("note_lock", MODE_PRIVATE).edit().clear().apply();
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
            return true;
        }

        @JavascriptInterface public void biometricUnlock() {
            runOnUiThread(() -> {
                int authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    authenticators |= BiometricManager.Authenticators.DEVICE_CREDENTIAL;
                }
                BiometricManager manager = BiometricManager.from(MainActivity.this);
                if (manager.canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
                    runJs("window.onBiometricResult && window.onBiometricResult(false)");
                    return;
                }
                BiometricPrompt prompt = new BiometricPrompt(
                    MainActivity.this,
                    ContextCompat.getMainExecutor(MainActivity.this),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                            runJs("window.onBiometricResult && window.onBiometricResult(true)");
                        }
                        @Override public void onAuthenticationError(int code, CharSequence message) {
                            if (code != BiometricPrompt.ERROR_USER_CANCELED && code != BiometricPrompt.ERROR_CANCELED) {
                                runJs("window.onBiometricResult && window.onBiometricResult(false)");
                            }
                        }
                    });
                BiometricPrompt.PromptInfo info = new BiometricPrompt.PromptInfo.Builder()
                    .setTitle("Unlock Note")
                    .setSubtitle("Authenticate to access your notes")
                    .setAllowedAuthenticators(authenticators)
                    .build();
                prompt.authenticate(info);
            });
        }

        @JavascriptInterface public void saveTextFile(String name, String mime, String content) {
            runOnUiThread(() -> {
                pendingExportContent = content == null ? "" : content;
                pickerInProgress = true;
                pendingExportMime = mime == null ? "text/plain" : mime;
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType(pendingExportMime);
                intent.putExtra(Intent.EXTRA_TITLE, name == null ? "Note-export.txt" : name);
                try { startActivityForResult(intent, REQ_EXPORT); }
                catch (Exception e) { pickerInProgress = false; pendingExportContent = null; pendingExportMime = null; runJs("window.onExportSaved && window.onExportSaved(false)"); }
            });
        }

        @JavascriptInterface public boolean notificationsEnabled() {
            NotificationManager manager = getSystemService(NotificationManager.class);
            boolean enabled = manager != null && manager.areNotificationsEnabled();
            return enabled && (Build.VERSION.SDK_INT < 33 ||
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED);
        }

        @JavascriptInterface public void requestNotifications() {
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                runOnUiThread(() -> { pickerInProgress = true; requestPermissions(
                    new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS); });
            } else {
                runJs("window.onNotificationPermissionResult && window.onNotificationPermissionResult(NoteDevice.notificationsEnabled())");
            }
        }

        @JavascriptInterface public boolean scheduleReminder(String id, String title, String message, long atMillis, String repeat) {
            if (id == null || atMillis <= System.currentTimeMillis()) return false;
            try {
                Intent intent = new Intent(MainActivity.this, ReminderReceiver.class);
                intent.putExtra("title", title == null ? "Note" : title);
                intent.putExtra("message", message == null ? "" : message);
                intent.putExtra("id", id);
                intent.putExtra("repeat", ReminderSchedule.validRepeat(repeat));
                intent.putExtra("atMillis", atMillis);
                int repeatDay = ReminderSchedule.dayOfMonth(atMillis);
                intent.putExtra("repeatDay", repeatDay);
                int requestCode = id.hashCode();
                PendingIntent pending = PendingIntent.getBroadcast(
                    MainActivity.this, requestCode, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                AlarmManager alarms = (AlarmManager) getSystemService(ALARM_SERVICE);
                if (alarms == null) return false;
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending);
                String savedTitle = Base64.encodeToString((title == null ? "Note" : title).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP | Base64.URL_SAFE);
                String savedMessage = Base64.encodeToString((message == null ? "" : message).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP | Base64.URL_SAFE);
                getSharedPreferences("note_reminders", MODE_PRIVATE).edit()
                    .putString(id, atMillis + "|" + savedTitle + "|" + savedMessage + "|" + ReminderSchedule.validRepeat(repeat) + "|" + repeatDay).apply();
                return true;
            } catch (Exception e) { return false; }
        }

        @JavascriptInterface public void cancelAllReminders() {
            SharedPreferences prefs = getSharedPreferences("note_reminders", MODE_PRIVATE);
            AlarmManager alarms = (AlarmManager) getSystemService(ALARM_SERVICE);
            for (String id : prefs.getAll().keySet()) {
                Intent intent = new Intent(MainActivity.this, ReminderReceiver.class);
                PendingIntent pending = PendingIntent.getBroadcast(
                    MainActivity.this, id.hashCode(), intent,
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
                if (pending != null) {
                    if (alarms != null) alarms.cancel(pending);
                    pending.cancel();
                }
            }
            prefs.edit().clear().apply();
        }

        @JavascriptInterface public long getReminderTime(String id) {
            if (id == null) return 0L;
            String stored = getSharedPreferences("note_reminders", MODE_PRIVATE).getString(id, null);
            if (stored == null) return 0L;
            try {
                String[] parts = stored.split("\\|", 4);
                return parts.length >= 3 ? Long.parseLong(parts[0]) : 0L;
            } catch (Exception e) { return 0L; }
        }

        @JavascriptInterface public void cancelReminder(String id) {
            if (id == null) return;
            Intent intent = new Intent(MainActivity.this, ReminderReceiver.class);
            PendingIntent pending = PendingIntent.getBroadcast(
                MainActivity.this, id.hashCode(), intent,
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
            if (pending != null) {
                AlarmManager alarms = (AlarmManager) getSystemService(ALARM_SERVICE);
                if (alarms != null) alarms.cancel(pending);
                pending.cancel();
            }
            getSharedPreferences("note_reminders", MODE_PRIVATE).edit().remove(id).apply();
        }

        @JavascriptInterface public void startRecording() {
            runOnUiThread(() -> {
                if (isRecording) return;
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    pickerInProgress = true;
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
                    return;
                }
                startRecorder();
            });
        }

        @JavascriptInterface public void stopRecording() {
            runOnUiThread(() -> finishRecorder());
        }
    }

    private void removeBluePenInk(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) return;
        int width = bitmap.getWidth();
        int[] row = new int[width];
        for (int y = 0; y < bitmap.getHeight(); y++) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1);
            for (int x = 0; x < width; x++) {
                int color = row[x];
                int red = Color.red(color);
                int green = Color.green(color);
                int blue = Color.blue(color);
                // The printed ledger is grayscale; blue/purple ballpoint ink is
                // chromatic and can be removed without erasing ordinary black print.
                if (blue > red + 18 && blue > green + 10 && blue - red > 18) {
                    row[x] = Color.WHITE;
                }
            }
            bitmap.setPixels(row, 0, width, 0, y, width, 1);
        }
    }

    private void recognizeSubscriberImage(Uri uri) {
        if (uri == null) {
            runJs("window.onSubscriberOcrError && window.onSubscriberOcrError()");
            return;
        }
        runJs("window.onSubscriberOcrStarted && window.onSubscriberOcrStarted()");
        new Thread(() -> {
            Bitmap bitmap = null;
            TessBaseAPI tess = null;
            String recognized = "";
            int confidence = 0;
            boolean success = false;
            try {
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new IllegalStateException("image unavailable");
                    BitmapFactory.decodeStream(in, null, bounds);
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new IllegalStateException("invalid image");
                int sample = 1;
                while (bounds.outWidth / sample > 2200 || bounds.outHeight / sample > 2200) sample *= 2;
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = sample;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new IllegalStateException("image unavailable");
                    bitmap = BitmapFactory.decodeStream(in, null, options);
                }
                if (bitmap == null) throw new IllegalStateException("image decode failed");

                int orientation = ExifInterface.ORIENTATION_NORMAL;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in != null) orientation = new ExifInterface(in).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                } catch (Exception ignored) {}
                float rotation = orientation == ExifInterface.ORIENTATION_ROTATE_90 ? 90f
                    : orientation == ExifInterface.ORIENTATION_ROTATE_180 ? 180f
                    : orientation == ExifInterface.ORIENTATION_ROTATE_270 ? 270f : 0f;
                // Subscriber registers are landscape tables. A page photographed upright
                // with a portrait phone often has no useful EXIF rotation, so normalize it.
                if (rotation == 0f && bitmap.getHeight() > bitmap.getWidth() * 1.08f) rotation = 90f;
                if (rotation != 0f) {
                    Matrix matrix = new Matrix();
                    matrix.postRotate(rotation);
                    Bitmap rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
                    if (rotated != bitmap) {
                        bitmap.recycle();
                        bitmap = rotated;
                    }
                }

                // Remove blue/purple pen strokes from the OCR copy before converting it
                // to grayscale. The stored camera photo is not modified or uploaded.
                removeBluePenInk(bitmap);
                // Normalize the printed page and gently increase contrast before OCR.
                Bitmap prepared = Bitmap.createBitmap(bitmap.getWidth(), bitmap.getHeight(), Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(prepared);
                Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
                ColorMatrix gray = new ColorMatrix();
                gray.setSaturation(0f);
                ColorMatrix contrast = new ColorMatrix(new float[] {
                    1.18f, 0, 0, 0, -23, 0, 1.18f, 0, 0, -23,
                    0, 0, 1.18f, 0, -23, 0, 0, 0, 1, 0
                });
                gray.postConcat(contrast);
                paint.setColorFilter(new ColorMatrixColorFilter(gray));
                canvas.drawBitmap(bitmap, 0, 0, paint);
                bitmap.recycle();
                bitmap = prepared;

                File root = new File(getFilesDir(), "note-tesseract");
                File tessdata = new File(root, "tessdata");
                if (!tessdata.exists() && !tessdata.mkdirs()) throw new IllegalStateException("OCR storage unavailable");
                for (String modelCode : new String[]{"ara", "eng"}) {
                    File model = new File(tessdata, modelCode + ".traineddata");
                    if (!model.exists() || model.length() < 500000L) {
                        try (InputStream in = getAssets().open("tessdata/" + modelCode + ".traineddata");
                             FileOutputStream out = new FileOutputStream(model)) {
                            byte[] buffer = new byte[32768];
                            int count;
                            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                            out.flush();
                        }
                    }
                }
                tess = new TessBaseAPI();
                if (!tess.init(root.getAbsolutePath(), "ara+eng")) {
                    throw new IllegalStateException("Arabic/English OCR models could not initialize");
                }
                // Use page layout analysis and keep word bounding boxes/confidence.
                // The app groups these words back into the printed ledger's table cells.
                tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK);
                tess.setVariable("preserve_interword_spaces", "1");
                tess.setImage(bitmap);
                recognized = tess.getHOCRText(0);
                if (recognized == null || !recognized.contains("ocrx_word")) {
                    recognized = tess.getUTF8Text();
                }
                confidence = tess.meanConfidence();
                success = recognized != null && !recognized.trim().isEmpty();
            } catch (Exception ignored) {
                success = false;
            } finally {
                if (tess != null) tess.recycle();
                if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
                final String resultText = recognized == null ? "" : recognized;
                final int resultConfidence = confidence;
                final boolean resultSuccess = success;
                runOnUiThread(() -> {
                    if (resultSuccess) {
                        runJs("window.onSubscriberOcrResult && window.onSubscriberOcrResult(" +
                            org.json.JSONObject.quote(resultText) + "," + resultConfidence + ")");
                    } else {
                        runJs("window.onSubscriberOcrError && window.onSubscriberOcrError()");
                    }
                });
                if ("content".equals(uri.getScheme()) && pendingSubscriberCameraUri != null &&
                    pendingSubscriberCameraUri.equals(uri)) clearPendingSubscriberCamera();
            }
        }, "NoteSubscriberOCR").start();
    }

    private void clearPendingSubscriberCamera() {
        if (pendingSubscriberCameraFile != null && pendingSubscriberCameraFile.exists()) {
            pendingSubscriberCameraFile.delete();
        }
        pendingSubscriberCameraFile = null;
        pendingSubscriberCameraUri = null;
    }

    private SecretKey getOrCreateDataKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (!keyStore.containsAlias(DATA_KEY_ALIAS)) {
            KeyGenerator generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                DATA_KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setKeySize(256)
                .build();
            generator.init(spec);
            generator.generateKey();
        }
        return (SecretKey) keyStore.getKey(DATA_KEY_ALIAS, null);
    }

    private byte[] derivePin(String pin, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, 120000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).getEncoded();
        } finally { spec.clearPassword(); }
    }

    private boolean constantTimeEquals(byte[] a, byte[] b) {
        if (a == null || b == null || a.length != b.length) return false;
        int result = 0;
        for (int i = 0; i < a.length; i++) result |= a[i] ^ b[i];
        return result == 0;
    }

    private void startRecorder() {
        try {
            recordingFile = new File(getCacheDir(), "note_audio_" + System.currentTimeMillis() + ".m4a");
            recorder = new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioEncodingBitRate(96000);
            recorder.setAudioSamplingRate(44100);
            recorder.setOutputFile(recordingFile.getAbsolutePath());
            recorder.prepare();
            recorder.start();
            isRecording = true;
            runJs("window.noteRecordingStarted && window.noteRecordingStarted()");
        } catch (Exception e) {
            releaseRecorder();
            runJs("window.onAudioError && window.onAudioError()");
        }
    }

    private void finishRecorder() {
        if (!isRecording || recorder == null) return;
        try {
            recorder.stop();
            isRecording = false;
            recorder.reset();
            recorder.release();
            recorder = null;
            if (recordingFile == null || !recordingFile.exists() || recordingFile.length() > 4L * 1024L * 1024L) {
                runJs("window.onAudioError && window.onAudioError()");
                return;
            }
            byte[] bytes = java.nio.file.Files.readAllBytes(recordingFile.toPath());
            String encoded = Base64.encodeToString(bytes, Base64.NO_WRAP);
            runJs("window.onAudioSaved && window.onAudioSaved(" + org.json.JSONObject.quote("data:audio/mp4;base64," + encoded) + ")");
        } catch (Exception e) {
            runJs("window.onAudioError && window.onAudioError()");
        } finally {
            if (recordingFile != null) recordingFile.delete();
            recordingFile = null;
        }
    }

    private void releaseRecorder() {
        isRecording = false;
        if (recorder != null) {
            try { recorder.reset(); } catch (Exception ignored) {}
            try { recorder.release(); } catch (Exception ignored) {}
            recorder = null;
        }
        if (recordingFile != null) recordingFile.delete();
        recordingFile = null;
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIFICATIONS) {
            pickerInProgress = false;
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            runJs("window.onNotificationPermissionResult && window.onNotificationPermissionResult(" + (granted ? "true" : "false") + ")");
            return;
        }
        if (requestCode == REQ_AUDIO) {
            pickerInProgress = false;
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) startRecorder();
            else runJs("window.onAudioError && window.onAudioError()");
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent result) {
        super.onActivityResult(requestCode, resultCode, result);
        if (requestCode == REQ_SUBSCRIBER_SCAN) {
            pickerInProgress = false;
            Uri selected = result == null ? null : result.getData();
            if (resultCode == RESULT_OK && selected != null) recognizeSubscriberImage(selected);
            else runJs("window.onSubscriberOcrError && window.onSubscriberOcrError()");
            return;
        }
        if (requestCode == REQ_SUBSCRIBER_CAMERA) {
            pickerInProgress = false;
            Uri captured = pendingSubscriberCameraUri;
            if (resultCode == RESULT_OK && captured != null && pendingSubscriberCameraFile != null &&
                pendingSubscriberCameraFile.exists() && pendingSubscriberCameraFile.length() > 0) {
                recognizeSubscriberImage(captured);
            } else {
                clearPendingSubscriberCamera();
                runJs("window.onSubscriberOcrError && window.onSubscriberOcrError()");
            }
            return;
        }
        if (requestCode == REQ_DICTATION) {
            pickerInProgress = false;
            String spoken = null;
            if (resultCode == RESULT_OK && result != null) {
                java.util.ArrayList<String> matches = result.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if (matches != null && !matches.isEmpty()) spoken = matches.get(0);
            }
            runJs("window.onDictationResult && window.onDictationResult(" + org.json.JSONObject.quote(spoken) + ")");
            return;
        }
        if (requestCode == REQ_EXPORT) {
            pickerInProgress = false;
            boolean saved = false;
            Uri uri = result == null ? null : result.getData();
            if (resultCode == RESULT_OK && uri != null && pendingExportContent != null) {
                try (java.io.OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out != null) {
                        out.write(pendingExportContent.getBytes(StandardCharsets.UTF_8));
                        out.flush();
                        saved = true;
                    }
                } catch (Exception ignored) {}
            }
            pendingExportContent = null;
            pendingExportMime = null;
            runJs("window.onExportSaved && window.onExportSaved(" + (saved ? "true" : "false") + ")");
            return;
        }
        if (requestCode == REQ_FILE) {
            pickerInProgress = false;
            if (filePathCallback != null) {
                Uri[] selected = WebChromeClient.FileChooserParams.parseResult(resultCode, result);
                filePathCallback.onReceiveValue(selected);
                filePathCallback = null;
            }
            return;
        }
        if (requestCode == REQ_IMAGE) pickerInProgress = false;
        if (requestCode != REQ_IMAGE || resultCode != RESULT_OK || result == null || result.getData() == null) return;
        String encoded = readImageData(result.getData());
        if (encoded != null) {
            runJs("window.onImagePicked && window.onImagePicked(" + org.json.JSONObject.quote(encoded) + ")");
        } else {
            runJs("window.onImageError && window.onImageError()");
        }
    }

    @Override protected void onResume() {
        super.onResume();
        runJs("window.activityResumed && window.activityResumed(); window.refreshReminders && window.refreshReminders()");
    }

    @Override protected void onStop() {
        if (isRecording) finishRecorder();
        runJs("window.flushPendingSave && window.flushPendingSave()");
        if (!pickerInProgress && web != null) {
            runJs("window.autoLock && window.autoLock()");
        }
        super.onStop();
    }

    @Override public void onBackPressed() {
        if (web == null) { super.onBackPressed(); return; }
        web.evaluateJavascript("window.handleBack ? window.handleBack() : false", result -> {
            if (!"true".equals(result)) finish();
        });
    }

    @Override protected void onDestroy() {
        releaseRecorder();
        if (filePathCallback != null) { filePathCallback.onReceiveValue(null); filePathCallback = null; }
        if (web != null) {
            web.removeJavascriptInterface("NoteDevice");
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
