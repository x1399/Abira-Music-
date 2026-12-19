package com.abira.music;

import android.app.Activity;
import android.app.ProgressDialog;
import android.content.Intent;
import android.database.Cursor;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import android.graphics.Color;
import android.graphics.Typeface;

import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageMetadata;
import com.google.firebase.storage.StorageReference;

import java.util.Locale;
import java.util.UUID;

public class MainActivity extends Activity {
    private final int gold = Color.rgb(215,180,93);
    private final int black = Color.rgb(9,9,9);
    private static final int PICK_AUDIO = 100;
    private static final long MAX_UPLOAD_BYTES = 20L * 1024L * 1024L;

    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private FirebaseStorage storage;
    private TextView status, nowPlaying;
    private LinearLayout cloudList;
    private MediaPlayer player;
    private Uri selectedUri;
    private String selectedName;
    private Button uploadButton;

    private TextView label(String text, int size) {
        TextView t = new TextView(this);
        t.setText(text); t.setTextColor(gold); t.setTextSize(size);
        t.setGravity(Gravity.CENTER); t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(black);
        getWindow().setNavigationBarColor(black);
        buildScreen();
        try {
            FirebaseApp.initializeApp(this);
            auth = FirebaseAuth.getInstance();
            db = FirebaseFirestore.getInstance();
            storage = FirebaseStorage.getInstance();
            status.setText("جارٍ الاتصال بالخدمة...");
            signInAndLoad();
        } catch (Exception e) {
            status.setText("تعذر تهيئة Firebase. تحقق من إعدادات المشروع.");
        }
    }

    private void buildScreen() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(22, 22, 22, 16);
        page.setBackgroundResource(R.drawable.music_background);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.music_logo);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams logoParams =
                new LinearLayout.LayoutParams(110, 110);
        logoParams.gravity = Gravity.CENTER;
        page.addView(logo, logoParams);

        page.addView(label("عابرة ميوزك", 28), new LinearLayout.LayoutParams(-1, 58));
        page.addView(label("ABIRA MUSIC  •  مكتبة موسيقية مشتركة", 13), new LinearLayout.LayoutParams(-1, 34));

        Button choose = new Button(this);
        choose.setText("＋  اختيار أغنية من الهاتف");
        styleGoldButton(choose);
        page.addView(choose, new LinearLayout.LayoutParams(-1, 54));
        choose.setOnClickListener(v -> pickAudio());

        status = label("سجّل الاتصال لعرض الأغاني المشتركة", 13);
        page.addView(status, new LinearLayout.LayoutParams(-1, 46));

        uploadButton = new Button(this);
        uploadButton.setText("رفع الأغنية ومشاركتها");
        styleGoldButton(uploadButton);
        uploadButton.setEnabled(false);
        page.addView(uploadButton, new LinearLayout.LayoutParams(-1, 54));
        uploadButton.setOnClickListener(v -> uploadSelectedSong());

        nowPlaying = label("اختر أغنية للاستماع", 15);
        page.addView(nowPlaying, new LinearLayout.LayoutParams(-1, 52));

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER);
        Button stop = new Button(this); stop.setText("إيقاف");
        Button refresh = new Button(this); refresh.setText("تحديث المكتبة");
        styleDarkButton(stop); styleDarkButton(refresh);
        actions.addView(stop, new LinearLayout.LayoutParams(0, 48, 1));
        actions.addView(refresh, new LinearLayout.LayoutParams(0, 48, 1));
        page.addView(actions);
        stop.setOnClickListener(v -> { if (player != null) { player.pause(); player.seekTo(0); } });
        refresh.setOnClickListener(v -> loadSharedSongs());

        page.addView(label("الأغاني المشتركة", 20), new LinearLayout.LayoutParams(-1, 56));
        ScrollView scroll = new ScrollView(this);
        cloudList = new LinearLayout(this); cloudList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(cloudList);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        TextView foot = new TextView(this);
        foot.setText("اختر أغنية ثم ارفعها لتصبح متاحة لجميع مستخدمي عابرة ميوزك. الحد الأقصى للملف 20 MB.");
        foot.setTextColor(Color.LTGRAY); foot.setTextSize(11); foot.setGravity(Gravity.CENTER);
        page.addView(foot);
        setContentView(page);
    }

    private void styleGoldButton(Button b) {
        b.setTextColor(black);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(gold));
    }

    private void styleDarkButton(Button b) {
        b.setTextColor(gold);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(35,30,22)));
    }

    private void signInAndLoad() {
        if (auth.getCurrentUser() != null) {
            status.setText("متصل بالمكتبة المشتركة");
            uploadButton.setEnabled(selectedUri != null);
            loadSharedSongs();
            return;
        }
        auth.signInAnonymously().addOnSuccessListener(result -> {
            status.setText("تم الاتصال بالمكتبة المشتركة");
            uploadButton.setEnabled(selectedUri != null);
            loadSharedSongs();
        }).addOnFailureListener(e -> status.setText("فشل تسجيل الدخول: " + safeMessage(e)));
    }

    private void pickAudio() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("audio/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, PICK_AUDIO);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_AUDIO || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        selectedUri = data.getData();
        try { getContentResolver().takePersistableUriPermission(selectedUri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch (Exception ignored) { }
        selectedName = getDisplayName(selectedUri);
        status.setText("الأغنية المختارة: " + selectedName);
        uploadButton.setEnabled(auth != null && auth.getCurrentUser() != null);
    }

    private String getDisplayName(Uri uri) {
        String result = "أغنية صوتية";
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) result = c.getString(i);
            }
        } catch (Exception ignored) { }
        return result;
    }

    private void uploadSelectedSong() {
        if (selectedUri == null) {
            Toast.makeText(this, "اختر أغنية أولاً", Toast.LENGTH_SHORT).show();
            return;
        }
        if (auth == null || auth.getCurrentUser() == null) {
            Toast.makeText(this, "انتظر الاتصال بـ Firebase", Toast.LENGTH_SHORT).show();
            return;
        }
        long size = -1;
        try (Cursor c = getContentResolver().query(selectedUri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.SIZE);
                if (i >= 0 && !c.isNull(i)) size = c.getLong(i);
            }
        } catch (Exception ignored) { }
        if (size > MAX_UPLOAD_BYTES) {
            Toast.makeText(this, "حجم الملف أكبر من 20 MB", Toast.LENGTH_LONG).show();
            return;
        }

        String songId = UUID.randomUUID().toString();
        String uid = auth.getCurrentUser().getUid();
        String path = "shared_songs/" + songId;
        String mime = getContentResolver().getType(selectedUri);
        if (mime == null || !mime.startsWith("audio/")) mime = "audio/mpeg";
        final String finalMime = mime;
        final String finalTitle = selectedName;
        StorageMetadata metadata = new StorageMetadata.Builder().setContentType(finalMime).build();
        StorageReference fileRef = storage.getReference().child(path);
        ProgressDialog progress = new ProgressDialog(this);
        progress.setTitle("رفع الأغنية");
        progress.setMessage("جارٍ رفع الملف...");
        progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        progress.setIndeterminate(false);
        progress.setMax(100);
        progress.setCancelable(false);
        progress.show();
        uploadButton.setEnabled(false);

        fileRef.putFile(selectedUri, metadata)
            .addOnProgressListener(snapshot -> {
                int percent = (int) (100.0 * snapshot.getBytesTransferred() / Math.max(1, snapshot.getTotalByteCount()));
                progress.setProgress(percent);
                progress.setMessage("جارٍ رفع الملف... " + percent + "%");
            })
            .addOnSuccessListener(snapshot -> {
                java.util.Map<String, Object> songData = new java.util.HashMap<>();
                songData.put("title", finalTitle);
                songData.put("storagePath", path);
                songData.put("ownerUid", uid);
                songData.put("contentType", finalMime);
                songData.put("createdAt", com.google.firebase.firestore.FieldValue.serverTimestamp());
                db.collection("shared_songs").document(songId).set(songData)
            .addOnSuccessListener(unused -> {
                progress.dismiss();
                uploadButton.setEnabled(true);
                selectedUri = null;
                status.setText("تم نشر الأغنية بنجاح للجميع: " + selectedName);
                Toast.makeText(this, "تم رفع الأغنية ومشاركتها", Toast.LENGTH_LONG).show();
                loadSharedSongs();
            }).addOnFailureListener(e -> {
                progress.dismiss(); uploadButton.setEnabled(true);
                status.setText("تم رفع الملف لكن تعذر حفظ بياناته: " + safeMessage(e));
            });
            })
            .addOnFailureListener(e -> {
                progress.dismiss(); uploadButton.setEnabled(true);
                status.setText("فشل رفع الأغنية: " + safeMessage(e));
            });
    }

    private void loadSharedSongs() {
        if (db == null || auth == null || auth.getCurrentUser() == null) return;
        db.collection("shared_songs").orderBy("createdAt", Query.Direction.DESCENDING).limit(100).get()
            .addOnSuccessListener(snapshot -> {
                cloudList.removeAllViews();
                if (snapshot.isEmpty()) {
                    cloudList.addView(label("لا توجد أغاني مشتركة حتى الآن", 14));
                    return;
                }
                for (com.google.firebase.firestore.DocumentSnapshot doc : snapshot.getDocuments()) {
                    String title = doc.getString("title");
                    String path = doc.getString("storagePath");
                    if (title == null) title = "أغنية بدون اسم";
                    if (path == null) continue;
                    addCloudSong(title, path);
                }
                status.setText("المكتبة المشتركة • " + snapshot.size() + " أغنية");
            })
            .addOnFailureListener(e -> status.setText("تعذر تحميل المكتبة: " + safeMessage(e)));
    }

    private void addCloudSong(String title, String path) {
        Button item = new Button(this);
        item.setText("♫  " + title + "\nاضغط للاستماع عبر الإنترنت");
        item.setTextColor(gold);
        item.setAllCaps(false);
        item.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(25,22,19)));
        cloudList.addView(item, new LinearLayout.LayoutParams(-1, 64));
        item.setOnClickListener(v -> streamSong(title, path));
    }

    private void streamSong(String title, String path) {
        nowPlaying.setText("جارٍ تجهيز: " + title);
        storage.getReference().child(path).getDownloadUrl()
            .addOnSuccessListener(uri -> playUrl(title, uri))
            .addOnFailureListener(e -> nowPlaying.setText("تعذر الحصول على رابط الأغنية: " + safeMessage(e)));
    }

    private void playUrl(String title, Uri uri) {
        try {
            if (player != null) { player.release(); player = null; }
            player = new MediaPlayer();
            player.setDataSource(uri.toString());
            player.setOnPreparedListener(mp -> {
                mp.start();
                nowPlaying.setText("يعمل الآن: " + title);
            });
            player.setOnErrorListener((mp, what, extra) -> {
                nowPlaying.setText("تعذر تشغيل الملف الصوتي");
                return true;
            });
            player.prepareAsync();
        } catch (Exception e) {
            nowPlaying.setText("تعذر تشغيل الأغنية: " + safeMessage(e));
        }
    }

    private String safeMessage(Exception e) {
        String m = e.getMessage();
        return m == null ? "تحقق من اتصال الإنترنت وإعدادات Firebase" : m;
    }

    @Override protected void onDestroy() {
        if (player != null) { player.release(); player = null; }
        super.onDestroy();
    }
}
