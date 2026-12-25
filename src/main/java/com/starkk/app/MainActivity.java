package com.starkk.app;

import android.animation.ObjectAnimator;
import android.app.*;
import android.content.Intent;
import android.content.pm.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.Icon;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.view.*;
import android.view.animation.*;
import android.widget.*;
import java.io.*;
import java.util.*;

public class MainActivity extends Activity {
    private final List<File> files = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ArrayAdapter<String> adapter;
    private ListView list;
    private MediaPlayer player;
    private boolean ready;
    private File current;
    private TextView now;
    private SeekBar seek;
    private ImageView logo, background;
    private ObjectAnimator spin;

    private final Runnable tick = new Runnable() {
        public void run() {
            if (player != null && ready) seek.setProgress(player.getCurrentPosition());
            handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        FrameLayout screen = new FrameLayout(this);
        screen.setBackgroundColor(Color.rgb(18, 18, 24));
        background = new ImageView(this);
        background.setScaleType(ImageView.ScaleType.CENTER_CROP);
        background.setAlpha(0.3f);
        screen.addView(background, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 48, 32, 32);
        screen.addView(root);

        logo = new ImageView(this);
        logo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        logo.setImageResource(android.R.drawable.ic_media_play);
        logo.setOutlineProvider(new ViewOutlineProvider() {
            public void getOutline(View v, Outline o) {
                o.setOval(0, 0, v.getWidth(), v.getHeight());
            }
        });
        logo.setClipToOutline(true);
        logo.setOnClickListener(v -> pick("image/*", 2));
        LinearLayout.LayoutParams round = new LinearLayout.LayoutParams(320, 320);
        round.gravity = Gravity.CENTER_HORIZONTAL;
        root.addView(logo, round);

        spin = ObjectAnimator.ofFloat(logo, "rotation", 0f, 360f);
        spin.setDuration(8000);
        spin.setInterpolator(new LinearInterpolator());
        spin.setRepeatCount(ObjectAnimator.INFINITE);

        root.addView(button("+ Gaane add karein", v -> pick("audio/*", 1)));
        root.addView(button("Background photo badlein", v -> pick("image/*", 3)));
        root.addView(button("Logo ka home screen shortcut", v -> shortcut()));

        list = new ListView(this);
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1);
        list.setAdapter(adapter);
        list.setLayoutAnimation(new LayoutAnimationController(
            AnimationUtils.loadAnimation(this, android.R.anim.slide_in_left), 0.15f));
        list.setOnItemClickListener((p, v, i, id) -> play(i));
        list.setOnItemLongClickListener((p, v, i, id) -> {
            confirmDelete(files.get(i));
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));

        now = new TextView(this);
        now.setTextColor(Color.WHITE);
        now.setText("Koi gaana nahi chal raha");
        root.addView(now);

        seek = new SeekBar(this);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int value, boolean fromUser) {
                if (fromUser && player != null && ready) player.seekTo(value);
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { }
        });
        root.addView(seek);

        LinearLayout bar = new LinearLayout(this);
        LinearLayout.LayoutParams each = new LinearLayout.LayoutParams(0, -2, 1);
        bar.addView(button("Previous", v -> step(-1)), each);
        bar.addView(button("Play / Pause", v -> toggle()), each);
        bar.addView(button("Next", v -> step(1)), each);
        root.addView(bar);

        setContentView(screen);
        showImage("logo", logo);
        showImage("bg", background);
        refresh();
        handler.post(tick);
    }

    private Button button(String text, View.OnClickListener action) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(action);
        b.setOnTouchListener((v, e) -> {
            float size = e.getAction() == MotionEvent.ACTION_DOWN ? 0.93f : 1f;
            if (e.getAction() != MotionEvent.ACTION_MOVE)
                v.animate().scaleX(size).scaleY(size).setDuration(100);
            return false;
        });
        return b;
    }

    private File songDir() {
        File dir = new File(getFilesDir(), "songs");
        dir.mkdirs();
        return dir;
    }

    private void refresh() {
        files.clear();
        File[] all = songDir().listFiles();
        if (all != null) files.addAll(Arrays.asList(all));
        Collections.sort(files);
        adapter.clear();
        for (File f : files) adapter.add(f.getName());
        list.scheduleLayoutAnimation();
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
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        if (uris.isEmpty()) return;
        new Thread(() -> {
            if (request == 1) {
                for (Uri u : uris) copy(u, new File(songDir(), nameOf(u)));
            } else {
                copy(uris.get(0), new File(getFilesDir(), request == 2 ? "logo" : "bg"));
            }
            runOnUiThread(() -> {
                if (request == 1) refresh();
                else if (request == 2) showImage("logo", logo);
                else showImage("bg", background);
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
        File temp = new File(getCacheDir(), "incoming-" + System.nanoTime());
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

    private Bitmap load(File f) {
        if (!f.exists()) return null;
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                return ImageDecoder.decodeBitmap(ImageDecoder.createSource(f), (d, info, s) -> {
                    int big = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                    d.setTargetSampleSize(Math.max(1, big / 1080));
                    d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 4;
            return BitmapFactory.decodeFile(f.getPath(), o);
        } catch (Exception e) {
            return null;
        }
    }

    private void showImage(String name, ImageView view) {
        new Thread(() -> {
            Bitmap b = load(new File(getFilesDir(), name));
            if (b == null) return;
            runOnUiThread(() -> {
                float full = view == background ? 0.3f : 1f;
                view.setImageBitmap(b);
                view.setAlpha(0f);
                view.animate().alpha(full).setDuration(400);
            });
        }).start();
    }

    private void shortcut() {
        Bitmap b = load(new File(getFilesDir(), "logo"));
        if (b == null || Build.VERSION.SDK_INT < 26) {
            now.setText("Pehle logo lagayein (Android 8 ya naya chahiye)");
            return;
        }
        int side = Math.min(b.getWidth(), b.getHeight());
        Bitmap square = Bitmap.createBitmap(b, (b.getWidth() - side) / 2,
            (b.getHeight() - side) / 2, side, side);
        ShortcutInfo info = new ShortcutInfo.Builder(this, "s" + System.currentTimeMillis())
            .setShortLabel("Starkk")
            .setIcon(Icon.createWithBitmap(Bitmap.createScaledBitmap(square, 192, 192, true)))
            .setIntent(new Intent(this, MainActivity.class).setAction(Intent.ACTION_MAIN))
            .build();
        getSystemService(ShortcutManager.class).requestPinShortcut(info, null);
    }

    private void play(int i) {
        stop();
        current = files.get(i);
        try {
            player = new MediaPlayer();
            player.setDataSource(current.getPath());
            player.setOnPreparedListener(p -> {
                ready = true;
                seek.setMax(p.getDuration());
                p.start();
                spin.start();
            });
            player.setOnCompletionListener(p -> step(1));
            player.setOnErrorListener((p, what, extra) -> {
                stop();
                now.setText("Ye file play nahi ho payi");
                return true;
            });
            now.setText("Chal raha hai: " + current.getName());
            player.prepareAsync();
        } catch (Exception e) {
            stop();
            now.setText("Ye file play nahi ho payi");
        }
    }

    private void step(int direction) {
        if (files.isEmpty()) return;
        int i = files.indexOf(current) + direction;
        play((i + files.size()) % files.size());
    }

    private void toggle() {
        if (player == null) step(1);
        else if (!ready) return;
        else if (player.isPlaying()) {
            player.pause();
            spin.pause();
        } else {
            player.start();
            spin.resume();
        }
    }

    private void stop() {
        if (player != null) player.release();
        player = null;
        ready = false;
        spin.cancel();
        seek.setProgress(0);
    }

    private void confirmDelete(File f) {
        new AlertDialog.Builder(this)
            .setMessage(f.getName() + " delete karein?")
            .setPositiveButton("Haan", (d, w) -> {
                if (f.equals(current)) stop();
                f.delete();
                refresh();
            })
            .setNegativeButton("Nahi", null)
            .show();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(tick);
        stop();
        super.onDestroy();
    }
}
