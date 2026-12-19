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


    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void buildScreen() {
        ScrollView outer = new ScrollView(this);
        outer.setFillViewport(true);
        outer.setBackgroundColor(black);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18), dp(18), dp(18), dp(22));
        page.setBackgroundResource(R.drawable.music_background);
        outer.addView(page);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.music_logo);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams logoParams =
                new LinearLayout.LayoutParams(dp(105), dp(105));
        logoParams.gravity = Gravity.CENTER;
        logoParams.bottomMargin = dp(8);
        page.addView(logo, logoParams);

        TextView heading = label("عابرة ميوزك", 27);
        page.addView(heading, new LinearLayout.LayoutParams(-1, dp(48)));

        TextView subtitle = label("ABIRA MUSIC", 13);
        page.addView(subtitle, new LinearLayout.LayoutParams(-1, dp(30)));

        Button choose = new Button(this);
        choose.setText("اختيار أغنية من الهاتف");
        choose.setAllCaps(false);
        styleGoldButton(choose);
        addSpace(page, 8);
        page.addView(choose, new LinearLayout.LayoutParams(-1, dp(52)));
        choose.setOnClickListener(v -> pickAudio());

        status = label("جارٍ الاتصال بالمكتبة المشتركة...", 13);
        page.addView(status, new LinearLayout.LayoutParams(-1, dp(54)));

        uploadButton = new Button(this);
        uploadButton.setText("رفع الأغنية ومشاركتها");
        uploadButton.setAllCaps(false);
        styleGoldButton(uploadButton);
        uploadButton.setEnabled(false);
        page.addView(uploadButton, new LinearLayout.LayoutParams(-1, dp(52)));
        uploadButton.setOnClickListener(v -> uploadSelectedSong());

        nowPlaying = label("اختر أغنية للاستماع", 15);
        nowPlaying.setBackgroundColor(Color.rgb(25, 22, 19));
        LinearLayout.LayoutParams playingParams =
                new LinearLayout.LayoutParams(-1, dp(58));
        playingParams.topMargin = dp(16);
        page.addView(nowPlaying, playingParams);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams actionsParams =
                new LinearLayout.LayoutParams(-1, dp(50));
        actionsParams.topMargin = dp(10);
        page.addView(actions, actionsParams);

        Button pause = new Button(this);
        pause.setText("إيقاف مؤقت");
        pause.setAllCaps(false);
        styleDarkButton(pause);

        Button stop = new Button(this);
        stop.setText("إيقاف");
        stop.setAllCaps(false);
        styleDarkButton(stop);

        Button refresh = new Button(this);
        refresh.setText("تحديث");
        refresh.setAllCaps(false);
        styleDarkButton(refresh);

        LinearLayout.LayoutParams actionButtonParams =
                new LinearLayout.LayoutParams(0, -1, 1);
        actionButtonParams.setMargins(dp(3), 0, dp(3), 0);
        actions.addView(pause, actionButtonParams);
        actions.addView(stop, actionButtonParams);
        actions.addView(refresh, actionButtonParams);

        pause.setOnClickListener(v -> {
            if (player != null && player.isPlaying()) player.pause();
        });
        stop.setOnClickListener(v -> {
            if (player != null) {
                player.pause();
                player.seekTo(0);
                nowPlaying.setText("تم إيقاف التشغيل");
            }
        });
        refresh.setOnClickListener(v -> loadSharedSongs());

        TextView songsHeading = label("الأغاني المشتركة", 20);
        LinearLayout.LayoutParams songsHeadingParams =
                new LinearLayout.LayoutParams(-1, dp(55));
        songsHeadingParams.topMargin = dp(12);
        page.addView(songsHeading, songsHeadingParams);

        cloudList = new LinearLayout(this);
        cloudList.setOrientation(LinearLayout.VERTICAL);
        page.addView(cloudList, new LinearLayout.LayoutParams(-1, -2));

        TextView foot = new TextView(this);
        foot.setText("اختر أغنية من هاتفك ثم شاركها مع مستخدمي عابرة ميوزك. الحد الأقصى 20 MB.");
        foot.setTextColor(Color.LTGRAY);
        foot.setTextSize(12);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(dp(8), dp(16), dp(8), dp(12));
        page.addView(foot, new LinearLayout.LayoutParams(-1, -2));

        setContentView(outer);
    }

    private void addSpace(LinearLayout parent, int heightDp) {
        View space = new View(this);
        parent.addView(space, new LinearLayout.LayoutParams(-1, dp(heightDp)));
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
        LinearLayout.LayoutParams itemParams = new LinearLayout.LayoutParams(-1, dp(68));
        itemParams.bottomMargin = dp(8);
        cloudList.addView(item, itemParams);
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
