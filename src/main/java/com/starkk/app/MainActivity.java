package com.starkk.app;

import android.animation.ObjectAnimator;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.*;
import android.media.session.*;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.text.*;
import android.view.*;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.*;
import java.io.*;
import java.util.*;

public class MainActivity extends Activity {
    static final int GREEN = Color.rgb(30, 215, 96), DARK = Color.rgb(18, 18, 18), CARD = Color.rgb(45, 45, 45);
    private final List<File> shown = new ArrayList<>(), queue = new ArrayList<>();
    private final Set<String> liked = new HashSet<>();
    private final Map<String, Bitmap> thumbs = new HashMap<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private BaseAdapter adapter;
    private MediaPlayer player;
    private File current;
    private boolean ready, shuffle, repeat;
    private int swipe = 1;
    private int tab, slide, ticks;
    private String query = "";
    private TextView heading, miniTitle, bigTitle, time, heart, bannerTitle;
    private TextView[] nav = new TextView[3];
    private ImageView logo, background, banner, disc, blur, splashLogo;
    private Button playButton;
    private SeekBar seek;
    private EditText search;
    private ListView list;
    private ScrollView profile;
    private FrameLayout bannerBox, full;
    private ObjectAnimator spin;
    static MainActivity instance;
    private MediaSession session;
    private boolean serviceOn;
    private final AudioManager.OnAudioFocusChangeListener focus = change -> {
        if (change < 0 && playing()) toggle();
    };
    private ImageView webLogo, avatar;
    private TextView nameView, aboutView;

    private final Runnable tick = new Runnable() {
        public void run() {
            if (ready) {
                seek.setProgress(player.getCurrentPosition());
                time.setText(clock(player.getCurrentPosition()) + " / " + clock(player.getDuration()));
            }
            if (++ticks % 6 == 0) nextSlide();
            handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        instance = this;
        setupSession();
        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 9);
        prefs = getSharedPreferences("starkk", MODE_PRIVATE);
        liked.addAll(prefs.getStringSet("liked", new HashSet<>()));
        FrameLayout screen = new FrameLayout(this);
        screen.setBackgroundColor(DARK);
        background = image();
        background.setAlpha(0.35f);
        screen.addView(background, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout root = column();
        screen.addView(root);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        logo = circle();
        header.addView(logo, new LinearLayout.LayoutParams(dp(44), dp(44)));
        heading = text("Starkk", 24, Color.WHITE);
        heading.setPadding(dp(12), 0, 0, 0);
        header.addView(heading);
        header.addView(button("Online", v -> startActivity(new Intent(this, OnlineActivity.class))), new LinearLayout.LayoutParams(-2, -2));
        root.addView(header);

        search = new EditText(this);
        search.setHint("Search songs");
        search.setSingleLine();
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(Color.GRAY);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                query = s.toString().toLowerCase();
                refresh();
            }
        });
        root.addView(search);

        bannerBox = new FrameLayout(this);
        banner = image();
        banner.setBackground(round(CARD, 14));
        banner.setClipToOutline(true);
        bannerBox.addView(banner, new FrameLayout.LayoutParams(-1, -1));
        bannerTitle = text("Add songs from My Profile", 18, Color.WHITE);
        bannerTitle.setShadowLayer(8, 0, 2, Color.BLACK);
        bannerTitle.setPadding(dp(14), 0, dp(14), dp(10));
        bannerBox.addView(bannerTitle, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        bannerBox.setOnClickListener(v -> {
            if (slide < shown.size()) start(shown.get(slide));
        });
        root.addView(bannerBox, new LinearLayout.LayoutParams(-1, dp(160)));

        list = new ListView(this);
        list.setDivider(null);
        adapter = new BaseAdapter() {
            public int getCount() { return shown.size(); }
            public Object getItem(int i) { return shown.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View old, ViewGroup parent) {
                File f = shown.get(i);
                LinearLayout line = new LinearLayout(MainActivity.this);
                line.setGravity(Gravity.CENTER_VERTICAL);
                line.setPadding(0, dp(8), 0, dp(8));
                ImageView thumb = image();
                thumb.setImageBitmap(thumb(f));
                thumb.setBackground(round(CARD, 8));
                thumb.setClipToOutline(true);
                line.addView(thumb, new LinearLayout.LayoutParams(dp(50), dp(50)));
                TextView name = text(title(f), 16, f.equals(current) ? GREEN : Color.WHITE);
                name.setSingleLine();
                name.setPadding(dp(12), 0, dp(8), 0);
                line.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
                TextView like = text(liked.contains(f.getName()) ? "♥" : "♡", 28, GREEN);
                like.setPadding(dp(10), 0, dp(4), 0);
                like.setOnClickListener(v -> like(f));
                line.addView(like);
                TextView edit = text("✎", 24, Color.LTGRAY);
                edit.setPadding(dp(10), 0, dp(4), 0);
                edit.setOnClickListener(v -> changeCover(f));
                line.addView(edit);
                line.setAlpha(0f);
                line.setTranslationX(dp(80));
                line.animate().alpha(1).translationX(0).setDuration(350);
                if (f.equals(current)) {
                    thumb.setBackground(round(GREEN, 100));
                    ObjectAnimator turn = ObjectAnimator.ofFloat(thumb, "rotation", 0f, 360f);
                    turn.setDuration(3000);
                    turn.setRepeatCount(ObjectAnimator.INFINITE);
                    turn.setInterpolator(new LinearInterpolator());
                    turn.start();
                }
                return line;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> start(shown.get(i)));
        list.setOnItemLongClickListener((p, v, i, id) -> { options(shown.get(i)); return true; });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));

        profile = new ScrollView(this);
        LinearLayout menu = column();
        TextView person = text("", 20, Color.WHITE);
        person.setGravity(Gravity.CENTER);
        person.setBackground(round(Color.rgb(90, 30, 65), 22));
        person.setPadding(dp(16), dp(18), dp(16), dp(18));
        person.setText("♥ My Favourite Person ♥\n" + prefs.getString("person", "Tap to add a name"));
        person.setOnClickListener(v -> {
            EditText input = new EditText(this);
            input.setHint("Write a name or message");
            input.setText(prefs.getString("person", ""));
            new AlertDialog.Builder(this).setTitle("My Favourite Person").setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    String value = input.getText().toString().trim();
                    if (value.isEmpty()) value = "Tap to add a name";
                    prefs.edit().putString("person", value).apply();
                    person.setText("♥ My Favourite Person ♥\n" + value);
                })
                .setNegativeButton("Cancel", null)
                .show();
        });
        LinearLayout.LayoutParams below = new LinearLayout.LayoutParams(-1, -2);
        below.bottomMargin = dp(14);
        menu.addView(person, below);
        Romantic web = new Romantic();
        web.setGravity(Gravity.CENTER_VERTICAL);
        web.setBackground(round(Color.rgb(70, 20, 50), 22));
        web.setPadding(dp(16), dp(18), dp(16), dp(18));
        webLogo = circle();
        web.addView(webLogo, new LinearLayout.LayoutParams(dp(58), dp(58)));
        TextView label = text("Our Website\nMade with love ♥", 18, Color.WHITE);
        label.setPadding(dp(14), 0, 0, 0);
        web.addView(label);
        web.setOnClickListener(v -> startActivity(new Intent(Intent.ACTION_VIEW,
            Uri.parse("https://berlinlisten.github.io/akanksha-this-is-for-youuu/"))));
        menu.addView(web, new LinearLayout.LayoutParams(-1, -2));
        for (String axis : new String[]{"scaleX", "scaleY"}) {
            ObjectAnimator beat = ObjectAnimator.ofFloat(webLogo, axis, 0.88f, 1.1f);
            beat.setDuration(650);
            beat.setRepeatCount(ObjectAnimator.INFINITE);
            beat.setRepeatMode(ObjectAnimator.REVERSE);
            beat.start();
        }
        avatar = circle();
        avatar.setOnClickListener(v -> pick("image/*", 6));
        LinearLayout.LayoutParams middle = new LinearLayout.LayoutParams(dp(110), dp(110));
        middle.gravity = Gravity.CENTER_HORIZONTAL;
        middle.topMargin = dp(24);
        menu.addView(avatar, middle);
        nameView = text("", 24, Color.WHITE);
        nameView.setGravity(Gravity.CENTER);
        nameView.setPadding(0, dp(10), 0, 0);
        menu.addView(nameView);
        aboutView = text("", 14, Color.LTGRAY);
        aboutView.setGravity(Gravity.CENTER);
        aboutView.setPadding(0, dp(4), 0, dp(12));
        menu.addView(aboutView);
        item(menu, "Edit name and about", v -> editProfile());
        item(menu, "Change profile photo", v -> pick("image/*", 6));
        item(menu, "+ Add songs", v -> pick("audio/*", 1));
        item(menu, "Change app logo", v -> pick("image/*", 2));
        item(menu, "Change background image", v -> pick("image/*", 3));
        item(menu, "Change opening image", v -> pick("image/*", 4));
        item(menu, "Add logo to home screen", v -> shortcut());
        TextView tip = text("Tap ✎ on any song to give it its own photo.", 14, Color.LTGRAY);
        tip.setPadding(0, dp(16), 0, dp(16));
        menu.addView(tip);
        profile.addView(menu);
        root.addView(profile, new LinearLayout.LayoutParams(-1, 0, 1));

        miniTitle = text("Choose a song", 15, Color.WHITE);
        miniTitle.setSingleLine();
        miniTitle.setBackground(round(CARD, 10));
        miniTitle.setPadding(dp(14), dp(14), dp(14), dp(14));
        miniTitle.setOnClickListener(v -> { if (current != null) openPlayer(); });
        root.addView(miniTitle);

        LinearLayout bar = new LinearLayout(this);
        String[] names = {"⌂\nHome", "♥\nFavourite", "☺\nMy Profile"};
        for (int i = 0; i < 3; i++) {
            final int n = i;
            nav[i] = text(names[i], 13, Color.WHITE);
            nav[i].setGravity(Gravity.CENTER);
            nav[i].setPadding(0, dp(8), 0, 0);
            nav[i].setOnClickListener(v -> show(n));
            bar.addView(nav[i], new LinearLayout.LayoutParams(0, -2, 1));
        }
        root.addView(bar);

        buildPlayer();
        screen.addView(full);

        FrameLayout splash = new FrameLayout(this);
        splash.setBackgroundColor(DARK);
        splash.setClickable(true);
        ImageView intro = image();
        splash.addView(intro, new FrameLayout.LayoutParams(-1, -1));
        splashLogo = circle();
        splash.addView(splashLogo, new FrameLayout.LayoutParams(dp(140), dp(140), Gravity.CENTER));
        screen.addView(splash);

        setContentView(screen);
        show(0);
        addBundledSongs();
        updateProfile();
        loadImages();
        show(intro, "intro");
        splashLogo.setScaleX(0.3f);
        splashLogo.setScaleY(0.3f);
        splashLogo.animate().scaleX(1).scaleY(1).setDuration(900);
        handler.postDelayed(() -> splash.animate().alpha(0).setDuration(500)
            .withEndAction(() -> splash.setVisibility(View.GONE)), 2200);
        handler.post(tick);
    }

    private void buildPlayer() {
        full = new FrameLayout(this);
        full.setBackgroundColor(DARK);
        full.setClickable(true);
        full.setVisibility(View.GONE);
        blur = image();
        blur.setColorFilter(Color.argb(130, 0, 0, 0), PorterDuff.Mode.SRC_ATOP);
        full.addView(blur, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout box = column();
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        full.addView(box);
        box.addView(button("Close ⌄", v -> closePlayer()), new LinearLayout.LayoutParams(-2, -2));
        disc = circle();
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(200), dp(200));
        size.setMargins(0, dp(16), 0, dp(16));
        box.addView(disc, size);
        box.addView(new Bars(), new LinearLayout.LayoutParams(dp(180), dp(32)));
        spin = ObjectAnimator.ofFloat(disc, "rotation", 0f, 360f);
        spin.setDuration(9000);
        spin.setRepeatCount(ObjectAnimator.INFINITE);
        spin.setInterpolator(new LinearInterpolator());
        bigTitle = text("", 20, Color.WHITE);
        bigTitle.setGravity(Gravity.CENTER);
        bigTitle.setMaxLines(2);
        box.addView(bigTitle);
        box.addView(button("Change song photo", v -> {
            if (current != null) changeCover(current);
        }), new LinearLayout.LayoutParams(-2, -2));
        heart = text("♡", 34, GREEN);
        heart.setOnClickListener(v -> { if (current != null) like(current); });
        box.addView(heart);
        seek = new SeekBar(this);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int value, boolean user) {
                if (user && ready) player.seekTo(value);
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { }
        });
        box.addView(seek, new LinearLayout.LayoutParams(-1, -2));
        time = text("0:00 / 0:00", 13, Color.LTGRAY);
        box.addView(time);
        LinearLayout controls = new LinearLayout(this);
        LinearLayout.LayoutParams each = new LinearLayout.LayoutParams(0, -2, 1);
        controls.addView(button("⏮", v -> step(-1)), each);
        playButton = button("▶", v -> toggle());
        controls.addView(playButton, each);
        controls.addView(button("⏭", v -> step(1)), each);
        box.addView(controls);
        LinearLayout extra = new LinearLayout(this);
        extra.addView(button("Shuffle: off", v -> {
            shuffle = !shuffle;
            ((Button) v).setText(shuffle ? "Shuffle: on" : "Shuffle: off");
        }), each);
        extra.addView(button("Repeat: off", v -> {
            repeat = !repeat;
            ((Button) v).setText(repeat ? "Repeat: on" : "Repeat: off");
        }), each);
        box.addView(extra);
    }

    private void show(int n) {
        tab = n;
        heading.setText(n == 0 ? "Starkk" : n == 1 ? "Favourite" : "My Profile");
        for (int i = 0; i < 3; i++) nav[i].setTextColor(i == n ? GREEN : Color.WHITE);
        search.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
        bannerBox.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
        list.setVisibility(n == 2 ? View.GONE : View.VISIBLE);
        profile.setVisibility(n == 2 ? View.VISIBLE : View.GONE);
        refresh();
    }

        private void addBundledSongs() {
        new Thread(() -> {
            try {
                for (String name : getAssets().list("songs")) {
                    if (prefs.getBoolean("added_" + name, false)) continue;
                    File temp = new File(getCacheDir(), "bundled");
                    try (InputStream in = getAssets().open("songs/" + name);
                         OutputStream out = new FileOutputStream(temp)) {
                        byte[] buffer = new byte[8192];
                        int n;
                        while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
                    }
                    if (temp.renameTo(new File(songDir(), name)))
                        prefs.edit().putBoolean("added_" + name, true).apply();
                }
                runOnUiThread(() -> refresh());
            } catch (IOException ignored) { }
        }).start();
    }
    private void refresh() {
        shown.clear();
        File[] all = songDir().listFiles();
        if (all != null) {
            Arrays.sort(all);
            for (File f : all) {
                boolean match = tab == 1 ? liked.contains(f.getName())
                    : f.getName().toLowerCase().contains(query);
                if (match) shown.add(f);
            }
        }
        adapter.notifyDataSetChanged();
        slide = -1;
        nextSlide();
    }

    private void nextSlide() {
        if (shown.isEmpty()) {
            banner.setImageDrawable(null);
            bannerTitle.setText("Add songs from My Profile");
            return;
        }
        slide = (slide + 1) % shown.size();
        banner.setImageBitmap(thumb(shown.get(slide)));
        bannerTitle.setText(title(shown.get(slide)));
        banner.setAlpha(0f);
        banner.animate().alpha(1f).setDuration(600);
    }

    private Bitmap decode(byte[] data, int max) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        o.inSampleSize = Math.max(1, Math.max(o.outWidth, o.outHeight) / max);
        o.inJustDecodeBounds = false;
        return BitmapFactory.decodeByteArray(data, 0, data.length, o);
    }

    private Bitmap load(File f, int max) {
        if (!f.exists()) return null;
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
            return decode(out.toByteArray(), max);
        } catch (Exception e) {
            return null;
        }
    }

    private Bitmap appLogo() {
        Bitmap b = load(new File(getFilesDir(), "logo"), 500);
        if (b != null) return b;
        int id = getResources().getIdentifier("logo", "drawable", getPackageName());
        return id == 0 ? null : BitmapFactory.decodeResource(getResources(), id);
    }

    private Bitmap cover(File song, int max) {
        Bitmap b = load(new File(coverDir(), song.getName()), max);
        if (b != null) return b;
        try {
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            r.setDataSource(song.getPath());
            byte[] picture = r.getEmbeddedPicture();
            r.release();
            if (picture != null) return decode(picture, max);
        } catch (Exception ignored) { }
        return appLogo();
    }

    private Bitmap thumb(File f) {
        Bitmap b = thumbs.get(f.getName());
        if (b == null) {
            b = cover(f, 400);
            if (b != null) thumbs.put(f.getName(), b);
        }
        return b;
    }

    private void loadImages() {
        Bitmap b = appLogo();
        if (b != null) {
            logo.setImageBitmap(b);
            splashLogo.setImageBitmap(b);
        }
        show(background, "bg");
        webLogo.setImageBitmap(b);
        avatar.setImageBitmap(b);
        show(avatar, "avatar");
    }

    private void show(ImageView view, String name) {
        Bitmap b = load(new File(getFilesDir(), name), 1080);
        if (b != null) view.setImageBitmap(b);
    }

    private void showCover() {
        Bitmap b = cover(current, 800);
        disc.setImageBitmap(b);
        if (b == null) blur.setImageDrawable(null);
        else blur.setImageBitmap(Bitmap.createScaledBitmap(
            Bitmap.createScaledBitmap(b, 24, 24, true), 240, 240, true));
    }

    private void start(File f) {
        queue.clear();
        queue.addAll(shown);
        play(f);
        openPlayer();
    }

    private void play(File f) {
        stop();
        current = f;
        miniTitle.setText("♪  " + title(f));
        bigTitle.setText(title(f));
        heart.setText(liked.contains(f.getName()) ? "♥" : "♡");
        showCover();
        animateSong();
        try {
            player = new MediaPlayer();
            player.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
            ((AudioManager) getSystemService(AUDIO_SERVICE)).requestAudioFocus(
                focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            player.setDataSource(f.getPath());
            player.setOnPreparedListener(p -> {
                ready = true;
                seek.setMax(p.getDuration());
                p.start();
                spin.start();
                playButton.setText("⏸");
                updateMedia();
            });
            player.setOnCompletionListener(p -> {
                if (repeat) p.start();
                else step(1);
            });
            player.setOnErrorListener((p, a, b) -> {
                stop();
                miniTitle.setText("This file cannot be played");
                return true;
            });
            player.prepareAsync();
        } catch (Exception e) {
            stop();
            miniTitle.setText("This file cannot be played");
        }
        adapter.notifyDataSetChanged();
    }

    private void step(int direction) {
        if (queue.isEmpty()) return;
        swipe = direction;
        int size = queue.size();
        int i = shuffle ? new Random().nextInt(size) : queue.indexOf(current) + direction;
        play(queue.get((i + size) % size));
    }

    private boolean playing() {
        return ready && player.isPlaying();
    }

    private void setupSession() {
        session = new MediaSession(this, "Starkk");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { if (ready && !player.isPlaying()) toggle(); }
            @Override public void onPause() { if (playing()) toggle(); }
            @Override public void onSkipToNext() { step(1); }
            @Override public void onSkipToPrevious() { step(-1); }
            @Override public void onSeekTo(long position) {
                if (ready) player.seekTo((int) position);
                updateMedia();
            }
        });
        session.setActive(true);
        if (Build.VERSION.SDK_INT >= 26)
            getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("play", "Music", NotificationManager.IMPORTANCE_LOW));
    }

    private PendingIntent action(String name) {
        return PendingIntent.getService(this, 0,
            new Intent(this, KeepAlive.class).setAction(name), PendingIntent.FLAG_IMMUTABLE);
    }

    Notification notification() {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(this, "play") : new Notification.Builder(this);
        return b.setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(current == null ? "Starkk" : title(current))
            .setLargeIcon(current == null ? null : thumb(current))
            .setContentIntent(PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_previous, "Previous", action("prev"))
            .addAction(playing() ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                "Play or pause", action("toggle"))
            .addAction(android.R.drawable.ic_media_next, "Next", action("next"))
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken())
                .setShowActionsInCompactView(0, 1, 2))
            .build();
    }

    private void updateMedia() {
        if (current == null || !ready) return;
        session.setMetadata(new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, title(current))
            .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, thumb(current))
            .putLong(MediaMetadata.METADATA_KEY_DURATION, player.getDuration())
            .build());
        session.setPlaybackState(new PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT
                | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO)
            .setState(player.isPlaying() ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                player.getCurrentPosition(), 1f)
            .build());
        if (serviceOn) {
            getSystemService(NotificationManager.class).notify(1, notification());
            return;
        }
        Intent keep = new Intent(this, KeepAlive.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(keep);
        else startService(keep);
        serviceOn = true;
    }

    private void endService() {
        stopService(new Intent(this, KeepAlive.class));
        serviceOn = false;
    }

    public static class KeepAlive extends Service {
        @Override
        public IBinder onBind(Intent intent) {
            return null;
        }

        @Override
        public int onStartCommand(Intent intent, int flags, int id) {
            MainActivity app = instance;
            String name = intent == null ? null : intent.getAction();
            if (app == null) stopSelf();
            else if ("prev".equals(name)) app.step(-1);
            else if ("next".equals(name)) app.step(1);
            else if ("toggle".equals(name)) app.toggle();
            else startForeground(1, app.notification());
            return START_NOT_STICKY;
        }
    }

    class Bars extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Bars() {
            super(MainActivity.this);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float step = getWidth() / 15f;
            double t = SystemClock.uptimeMillis() / 160.0;
            paint.setColor(GREEN);
            for (int i = 0; i < 15; i++) {
                float level = playing() ? (float) (0.2 + 0.8 * Math.abs(Math.sin(t + i * 1.7))) : 0.15f;
                canvas.drawRoundRect(i * step + step * 0.2f, getHeight() * (1 - level),
                    (i + 1) * step - step * 0.2f, getHeight(), step, step, paint);
            }
            postInvalidateOnAnimation();
        }
    }

    private void animateSong() {
        disc.animate().cancel();
        disc.setTranslationX(swipe * dp(320));
        disc.setScaleX(0.3f);
        disc.setScaleY(0.3f);
        disc.setAlpha(0f);
        disc.animate().translationX(0).scaleX(1).scaleY(1).alpha(1).setDuration(550)
            .setInterpolator(new OvershootInterpolator());
        bigTitle.setTranslationY(dp(40));
        bigTitle.setAlpha(0f);
        bigTitle.animate().translationY(0).alpha(1).setDuration(500);
        blur.setAlpha(0f);
        blur.animate().alpha(1).setDuration(700);
    }

    private void changeCover(File f) {
        prefs.edit().putString("coverFor", f.getName()).apply();
        pick("image/*", 5);
    }

    private void item(LinearLayout menu, String label, View.OnClickListener action) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(54));
        p.topMargin = dp(14);
        menu.addView(button(label, action), p);
    }

    private void updateProfile() {
        String name = prefs.getString("name", "Akanksha");
        nameView.setText(name);
        aboutView.setText(prefs.getString("about", "Music lover ♥"));
        search.setHint("Search " + name + "'s songs");
    }

    private void editProfile() {
        LinearLayout form = column();
        EditText name = new EditText(this);
        name.setHint("Name");
        name.setText(nameView.getText());
        EditText about = new EditText(this);
        about.setHint("About");
        about.setText(aboutView.getText());
        form.addView(name);
        form.addView(about);
        new AlertDialog.Builder(this).setTitle("Edit profile").setView(form)
            .setPositiveButton("Save", (d, w) -> {
                prefs.edit().putString("name", name.getText().toString())
                    .putString("about", about.getText().toString()).apply();
                updateProfile();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    class Romantic extends LinearLayout {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF area = new RectF();
        private final Matrix turn = new Matrix();

        Romantic() {
            super(MainActivity.this);
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            float w = getWidth(), h = getHeight();
            long t = SystemClock.uptimeMillis();
            SweepGradient colors = new SweepGradient(w / 2, h / 2, new int[]{
                Color.rgb(255, 80, 150), Color.rgb(170, 90, 255), Color.WHITE,
                Color.rgb(255, 60, 80), Color.rgb(255, 80, 150)}, null);
            turn.setRotate((t % 3000) * 0.12f, w / 2, h / 2);
            colors.setLocalMatrix(turn);
            paint.setShader(colors);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(4));
            area.set(dp(2), dp(2), w - dp(2), h - dp(2));
            canvas.drawRoundRect(area, dp(22), dp(22), paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setTextSize(dp(16));
            for (int i = 0; i < 6; i++) {
                float rise = ((t + i * 700) % 4200) / 4200f;
                paint.setColor(Color.argb((int) (220 * (1 - rise)), 255, 110, 180));
                canvas.drawText("♥", w * (0.45f + 0.09f * i), h * (1 - rise), paint);
            }
            postInvalidateOnAnimation();
        }
    }

    private void toggle() {
        if (!ready) return;
        if (player.isPlaying()) {
            player.pause();
            spin.pause();
            playButton.setText("▶");
        } else {
            player.start();
            spin.resume();
            playButton.setText("⏸");
        }
        updateMedia();
    }

    private void stop() {
        if (player != null) player.release();
        player = null;
        ready = false;
        spin.cancel();
        seek.setProgress(0);
        playButton.setText("▶");
    }

    private void like(File f) {
        if (!liked.remove(f.getName())) liked.add(f.getName());
        prefs.edit().putStringSet("liked", new HashSet<>(liked)).apply();
        if (f.equals(current)) heart.setText(liked.contains(f.getName()) ? "♥" : "♡");
        refresh();
    }

    private void options(File f) {
        new AlertDialog.Builder(this).setTitle(title(f))
            .setItems(new String[]{"Change photo", "Delete"}, (d, which) -> {
                if (which == 0) {
                    changeCover(f);
                    return;
                }
                if (f.equals(current)) {
                    stop();
                    current = null;
                    endService();
                    miniTitle.setText("Choose a song");
                }
                queue.remove(f);
                new File(coverDir(), f.getName()).delete();
                f.delete();
                refresh();
            }).show();
    }

    private void openPlayer() {
        full.setVisibility(View.VISIBLE);
        full.setTranslationY(getResources().getDisplayMetrics().heightPixels);
        full.animate().translationY(0).setDuration(300).withEndAction(null);
    }

    private void closePlayer() {
        full.animate().translationY(full.getHeight()).setDuration(250)
            .withEndAction(() -> full.setVisibility(View.GONE));
    }

    @Override
    public void onBackPressed() {
        if (full.getVisibility() == View.VISIBLE) closePlayer();
        else if (tab != 0) show(0);
        else moveTaskToBack(true);
    }

    private void pick(String type, int request) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(type);
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, request == 1);
        startActivityForResult(i, request);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK || data == null) return;
        List<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++)
                uris.add(data.getClipData().getItemAt(i).getUri());
        } else if (data.getData() != null) uris.add(data.getData());
        if (uris.isEmpty()) return;
        new Thread(() -> {
            if (request == 1) for (Uri u : uris) copy(u, new File(songDir(), nameOf(u)));
            else if (request == 5) copy(uris.get(0), new File(coverDir(), prefs.getString("coverFor", "")));
            else copy(uris.get(0), new File(getFilesDir(),
                request == 2 ? "logo" : request == 3 ? "bg" : request == 6 ? "avatar" : "intro"));
            runOnUiThread(() -> {
                thumbs.clear();
                loadImages();
                refresh();
                if (current != null) showCover();
                Toast.makeText(this, "Done", Toast.LENGTH_SHORT).show();
            });
        }).start();
    }

    private String nameOf(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int col = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (col >= 0) return c.getString(col).replace("/", "_");
            }
        } catch (Exception ignored) { }
        return "song-" + System.currentTimeMillis();
    }

    private void copy(Uri uri, File target) {
        File temp = new File(getCacheDir(), "in-" + System.nanoTime());
        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(temp)) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
        } catch (Exception e) {
            temp.delete();
            return;
        }
        temp.renameTo(target);
    }

    private void shortcut() {
        Bitmap b = appLogo();
        if (b == null || Build.VERSION.SDK_INT < 26) return;
        ShortcutInfo info = new ShortcutInfo.Builder(this, "s" + System.currentTimeMillis())
            .setShortLabel("Starkk")
            .setIcon(Icon.createWithBitmap(Bitmap.createScaledBitmap(b, 192, 192, true)))
            .setIntent(new Intent(this, MainActivity.class).setAction(Intent.ACTION_MAIN))
            .build();
        getSystemService(ShortcutManager.class).requestPinShortcut(info, null);
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(16), dp(24), dp(16), dp(10));
        return l;
    }

    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private Button button(String s, View.OnClickListener action) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackground(round(CARD, 24));
        b.setOnClickListener(action);
        return b;
    }

    private ImageView image() {
        ImageView v = new ImageView(this);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        return v;
    }

    private ImageView circle() {
        ImageView v = image();
        v.setBackground(round(GREEN, 200));
        v.setClipToOutline(true);
        return v;
    }

    private String title(File f) { return f.getName().replaceFirst("\\.[^.]+$", ""); }

    private String clock(int ms) {
        return String.format(Locale.US, "%d:%02d", ms / 60000, ms / 1000 % 60);
    }

    private File songDir() { return folder("songs"); }

    private File coverDir() { return folder("covers"); }

    private File folder(String name) {
        File dir = new File(getFilesDir(), name);
        dir.mkdirs();
        return dir;
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(tick);
        stop();
        endService();
        session.release();
        instance = null;
        super.onDestroy();
    }
}
