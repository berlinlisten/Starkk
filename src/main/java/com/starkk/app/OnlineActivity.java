package com.starkk.app;

import android.app.*;
import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Html;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.*;
import android.widget.*;
import java.io.InputStream;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public class OnlineActivity extends Activity {
    private static final int GREEN = Color.rgb(30, 215, 96), CARD = Color.argb(60, 255, 255, 255);
    private final Map<String, Bitmap> images = new ConcurrentHashMap<>();
    private final Map<String, JSONArray> cache = new HashMap<>();
    private final ExecutorService loader = Executors.newFixedThreadPool(4);
    private SharedPreferences prefs;
    private LinearLayout content;
    private EditText box;
    private WebView web;
    private TextView songs, lists;
    private String type = "video";
    private boolean results, playing, shuffle, repeat;
    private FrameLayout full;
    private ImageView blur;
    private TextView nowTitle, mini;
    private Button playButton;
    private final List<JSONObject> queue = new ArrayList<>();
    private JSONArray shown = new JSONArray();
    private int position;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("starkk", MODE_PRIVATE);
        LinearLayout root = column();
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{Color.rgb(100, 30, 18), Color.rgb(40, 16, 12), Color.rgb(18, 18, 18)}));
        root.setPadding(dp(14), dp(30), dp(14), 0);

        LinearLayout top = row();
        box = new EditText(this);
        box.setHint("What do you want to listen to?");
        box.setHintTextColor(Color.LTGRAY);
        box.setTextColor(Color.WHITE);
        box.setTextSize(15);
        box.setSingleLine();
        box.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        box.setBackground(round(CARD, 10));
        box.setPadding(dp(14), dp(12), dp(14), dp(12));
        box.setOnEditorActionListener((v, action, event) -> {
            search(box.getText().toString().trim());
            return true;
        });
        top.addView(box, new LinearLayout.LayoutParams(0, -2, 1));
        TextView cancel = text("Cancel", 15, Color.WHITE);
        cancel.setPadding(dp(12), dp(10), dp(4), dp(10));
        cancel.setOnClickListener(v -> {
            box.setText("");
            home();
        });
        top.addView(cancel);
        root.addView(top);

        LinearLayout chips = row();
        songs = chip(chips, "Songs", () -> choose("video"));
        lists = chip(chips, "Playlists", () -> choose("playlist"));
        chip(chips, "API key", this::askKey);
        root.addView(chips);

        ScrollView scroll = new ScrollView(this);
        content = column();
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        mini = text("", 14, Color.WHITE);
        mini.setSingleLine();
        mini.setBackground(round(CARD, 10));
        mini.setPadding(dp(14), dp(14), dp(14), dp(14));
        mini.setVisibility(View.GONE);
        mini.setOnClickListener(v -> full.setVisibility(View.VISIBLE));
        root.addView(mini);
        FrameLayout screen = new FrameLayout(this);
        screen.addView(root);
        buildPlayer();
        screen.addView(full);
        setContentView(screen);
        choose("video");
        if (key().isEmpty()) askKey();
    }

    private void choose(String newType) {
        type = newType;
        songs.setBackground(round(type.equals("video") ? GREEN : CARD, 20));
        lists.setBackground(round(type.equals("playlist") ? GREEN : CARD, 20));
        String words = box.getText().toString().trim();
        if (words.isEmpty()) home();
        else search(words);
    }

    private void home() {
        results = false;
        content.removeAllViews();
        JSONArray played = saved("played"), searches = saved("searches");
        if (played.length() > 0) {
            content.addView(heading("Recently played"));
            HorizontalScrollView side = new HorizontalScrollView(this);
            LinearLayout cards = row();
            for (int i = 0; i < played.length(); i++) {
                JSONObject song = played.optJSONObject(i);
                LinearLayout card = column();
                card.addView(picture(song.optString("img")), new LinearLayout.LayoutParams(dp(130), dp(130)));
                TextView name = text(song.optString("title"), 13, Color.WHITE);
                name.setMaxLines(2);
                name.setEllipsize(TextUtils.TruncateAt.END);
                card.addView(name, new LinearLayout.LayoutParams(dp(130), -2));
                card.setPadding(0, 0, dp(12), 0);
                card.setOnClickListener(v -> play(song));
                cards.addView(card);
            }
            side.addView(cards);
            content.addView(side);
        }
        if (searches.length() > 0) {
            content.addView(heading("Recent searches"));
            for (int i = 0; i < searches.length(); i++) {
                String words = searches.optString(i);
                LinearLayout line = row();
                TextView label = text("🔍  " + words, 16, Color.WHITE);
                label.setPadding(0, dp(12), 0, dp(12));
                line.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
                line.setOnClickListener(v -> {
                    box.setText(words);
                    search(words);
                });
                TextView remove = text("✕", 18, Color.LTGRAY);
                remove.setPadding(dp(14), dp(10), dp(8), dp(10));
                remove.setOnClickListener(v -> {
                    JSONArray now = saved("searches");
                    JSONArray kept = new JSONArray();
                    for (int k = 0; k < now.length(); k++)
                        if (!now.optString(k).equals(words)) kept.put(now.optString(k));
                    prefs.edit().putString("searches", kept.toString()).apply();
                    home();
                });
                line.addView(remove);
                content.addView(line);
            }
        }
        if (content.getChildCount() == 0) content.addView(heading("Search your favourite song"));
    }

    private void search(String words) {
        if (words.isEmpty()) return;
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
            .hideSoftInputFromWindow(box.getWindowToken(), 0);
        remember("searches", words);
        results = true;
        String kind = type, id = kind + ":" + words.toLowerCase();
        if (cache.containsKey(id)) {
            showResults(cache.get(id));
            return;
        }
        content.removeAllViews();
        content.addView(heading("Searching..."));
        loader.execute(() -> {
            String problem = "Could not search. Check internet and API key.";
            try {
                String address = "https://www.googleapis.com/youtube/v3/search?part=snippet&maxResults=25&type="
                    + kind + (kind.equals("video") ? "&videoCategoryId=10&videoEmbeddable=true" : "")
                    + "&q=" + URLEncoder.encode(words, "UTF-8") + "&key=" + URLEncoder.encode(key(), "UTF-8");
                HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
                boolean ok = c.getResponseCode() == 200;
                JSONObject reply;
                try (InputStream in = ok ? c.getInputStream() : c.getErrorStream()) {
                    reply = new JSONObject(new Scanner(in, "UTF-8").useDelimiter("\\A").next());
                }
                if (!ok) {
                    problem = reply.getJSONObject("error").getString("message");
                    throw new Exception();
                }
                JSONArray items = reply.getJSONArray("items"), found = new JSONArray();
                for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.getJSONObject(i), info = item.getJSONObject("snippet");
                    found.put(new JSONObject()
                        .put("id", item.getJSONObject("id").getString(kind + "Id"))
                        .put("list", kind.equals("playlist"))
                        .put("title", clean(info.getString("title")))
                        .put("by", clean(info.getString("channelTitle")))
                        .put("img", info.getJSONObject("thumbnails").getJSONObject("medium").getString("url")));
                }
                runOnUiThread(() -> {
                    cache.put(id, found);
                    if (results && kind.equals(type)) showResults(found);
                });
            } catch (Exception e) {
                String message = problem;
                runOnUiThread(() -> {
                    content.removeAllViews();
                    content.addView(text(message, 15, Color.WHITE));
                });
            }
        });
    }

    private void showResults(JSONArray found) {
        shown = found;
        content.removeAllViews();
        if (found.length() == 0) content.addView(heading("No results"));
        for (int i = 0; i < found.length(); i++) {
            JSONObject song = found.optJSONObject(i);
            LinearLayout line = row();
            line.setPadding(0, dp(8), 0, dp(8));
            line.addView(picture(song.optString("img")), new LinearLayout.LayoutParams(dp(58), dp(58)));
            LinearLayout words = column();
            words.setPadding(dp(12), 0, dp(8), 0);
            TextView name = text(song.optString("title"), 15, Color.WHITE);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            words.addView(name);
            words.addView(text((song.optBoolean("list") ? "Playlist • " : "Song • ") + song.optString("by"),
                12, Color.LTGRAY));
            line.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
            line.addView(text("›", 26, Color.LTGRAY));
            line.setOnClickListener(v -> play(song));
            content.addView(line);
        }
    }

    private void buildPlayer() {
        full = new FrameLayout(this);
        full.setBackgroundColor(Color.rgb(18, 18, 18));
        full.setClickable(true);
        full.setVisibility(View.GONE);
        blur = new ImageView(this);
        blur.setScaleType(ImageView.ScaleType.CENTER_CROP);
        blur.setColorFilter(Color.argb(150, 0, 0, 0), PorterDuff.Mode.SRC_ATOP);
        full.addView(blur, new FrameLayout.LayoutParams(-1, -1));
        ScrollView scroll = new ScrollView(this);
        LinearLayout panel = column();
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setPadding(dp(16), dp(30), dp(16), dp(16));
        scroll.addView(panel);
        full.addView(scroll);

        panel.addView(pill("Close ⌄", v -> closePlayer()), new LinearLayout.LayoutParams(-2, -2));
        TextView brand = heading("♫ Starkk Songs Player");
        panel.addView(brand, new LinearLayout.LayoutParams(-2, -2));

        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Bridge(), "Starkk");
        panel.addView(web, new LinearLayout.LayoutParams(-1, dp(220)));

        panel.addView(new Bars(), new LinearLayout.LayoutParams(dp(180), dp(40)));
        nowTitle = text("", 19, Color.WHITE);
        nowTitle.setGravity(Gravity.CENTER);
        nowTitle.setMaxLines(2);
        nowTitle.setPadding(0, dp(10), 0, dp(14));
        panel.addView(nowTitle);

        LinearLayout controls = row();
        LinearLayout.LayoutParams each = new LinearLayout.LayoutParams(0, -2, 1);
        controls.addView(pill("⏮", v -> step(-1)), each);
        playButton = pill("⏸", v -> web.evaluateJavascript(
            "if(window.p){p.getPlayerState()==1?p.pauseVideo():p.playVideo()}", null));
        controls.addView(playButton, each);
        controls.addView(pill("⏭", v -> step(1)), each);
        panel.addView(controls, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout extra = row();
        extra.addView(pill("Shuffle: off", v -> {
            shuffle = !shuffle;
            ((Button) v).setText(shuffle ? "Shuffle: on" : "Shuffle: off");
        }), each);
        extra.addView(pill("Repeat: off", v -> {
            repeat = !repeat;
            ((Button) v).setText(repeat ? "Repeat: on" : "Repeat: off");
        }), each);
        panel.addView(extra, new LinearLayout.LayoutParams(-1, -2));
    }

    private void play(JSONObject song) {
        queue.clear();
        JSONArray source = results ? shown : saved("played");
        for (int i = 0; i < source.length(); i++) queue.add(source.optJSONObject(i));
        position = 0;
        for (int i = 0; i < queue.size(); i++)
            if (queue.get(i).optString("id").equals(song.optString("id"))) position = i;
        load(song);
    }

    private void load(JSONObject song) {
        String id = song.optString("id");
        boolean list = song.optBoolean("list");
        full.setVisibility(View.VISIBLE);
        nowTitle.setText(song.optString("title"));
        mini.setText("♪  " + song.optString("title"));
        mini.setVisibility(View.VISIBLE);
        blurFrom(song.optString("img"));
        String options = "playerVars:{autoplay:1,playsinline:1,fs:0"
            + (list ? ",listType:'playlist',list:'" + id + "'}" : "},videoId:'" + id + "'");
        web.loadDataWithBaseURL("https://com.starkk.app",
            "<meta name='referrer' content='strict-origin-when-cross-origin'>"
            + "<style>body{margin:0;background:#000}</style><div id='v'></div>"
            + "<script src='https://www.youtube.com/iframe_api'></script><script>var p;"
            + "function onYouTubeIframeAPIReady(){p=new YT.Player('v',{width:'100%',height:'220',"
            + options + ",events:{onStateChange:function(e){Starkk.state(e.data)}}})}</script>",
            "text/html", "UTF-8", null);
        JSONArray old = saved("played"), fresh = new JSONArray().put(song);
        for (int i = 0; i < old.length() && fresh.length() < 15; i++)
            if (!old.optJSONObject(i).optString("id").equals(id)) fresh.put(old.optJSONObject(i));
        prefs.edit().putString("played", fresh.toString()).apply();
        if (!results) home();
    }

    private void step(int direction) {
        if (queue.isEmpty()) return;
        if (queue.get(position).optBoolean("list")) {
            web.evaluateJavascript("if(window.p)p." + (direction > 0 ? "nextVideo()" : "previousVideo()"), null);
            return;
        }
        int size = queue.size();
        position = shuffle ? new Random().nextInt(size) : (position + direction + size) % size;
        load(queue.get(position));
    }

    private void closePlayer() {
        web.evaluateJavascript("if(window.p&&p.pauseVideo)p.pauseVideo()", null);
        full.setVisibility(View.GONE);
    }

    private void blurFrom(String address) {
        loader.execute(() -> {
            try (InputStream in = new URL(address).openStream()) {
                Bitmap b = BitmapFactory.decodeStream(in);
                if (b == null) return;
                Bitmap soft = Bitmap.createScaledBitmap(
                    Bitmap.createScaledBitmap(b, 20, 20, true), 200, 200, true);
                runOnUiThread(() -> blur.setImageBitmap(soft));
            } catch (Exception ignored) { }
        });
    }

    private Button pill(String label, View.OnClickListener action) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackground(round(Color.rgb(45, 45, 45), 24));
        b.setOnClickListener(action);
        return b;
    }

    public class Bridge {
        @JavascriptInterface
        public void state(int code) {
            runOnUiThread(() -> {
                playing = code == 1;
                playButton.setText(playing ? "⏸" : "▶");
                if (code != 0 || full.getVisibility() != View.VISIBLE) return;
                if (queue.get(position).optBoolean("list")) return;
                if (repeat) load(queue.get(position));
                else step(1);
            });
        }
    }

    class Bars extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Bars() {
            super(OnlineActivity.this);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float step = getWidth() / 15f;
            double t = android.os.SystemClock.uptimeMillis() / 160.0;
            paint.setColor(GREEN);
            for (int i = 0; i < 15; i++) {
                float level = playing ? (float) (0.2 + 0.8 * Math.abs(Math.sin(t + i * 1.7))) : 0.15f;
                canvas.drawRoundRect(i * step + step * 0.2f, getHeight() * (1 - level),
                    (i + 1) * step - step * 0.2f, getHeight(), step, step, paint);
            }
            postInvalidateOnAnimation();
        }
    }

    private void remember(String name, String value) {
        JSONArray old = saved(name), fresh = new JSONArray().put(value);
        for (int i = 0; i < old.length() && fresh.length() < 8; i++)
            if (!old.optString(i).equalsIgnoreCase(value)) fresh.put(old.optString(i));
        prefs.edit().putString(name, fresh.toString()).apply();
    }

    private JSONArray saved(String name) {
        try {
            return new JSONArray(prefs.getString(name, "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    private ImageView picture(String address) {
        ImageView view = new ImageView(this);
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        view.setBackground(round(CARD, 8));
        view.setClipToOutline(true);
        if (images.containsKey(address)) view.setImageBitmap(images.get(address));
        else loader.execute(() -> {
            try (InputStream in = new URL(address).openStream()) {
                Bitmap b = BitmapFactory.decodeStream(in);
                if (b == null) return;
                images.put(address, b);
                runOnUiThread(() -> view.setImageBitmap(b));
            } catch (Exception ignored) { }
        });
        return view;
    }

    private String key() { return prefs.getString("ytkey", ""); }

    private void askKey() {
        EditText input = new EditText(this);
        input.setText(key());
        new AlertDialog.Builder(this).setTitle("YouTube API key").setView(input)
            .setPositiveButton("Save", (d, w) ->
                prefs.edit().putString("ytkey", input.getText().toString().trim()).apply())
            .setNegativeButton("Cancel", null)
            .show();
    }

    private String clean(String s) {
        return Html.fromHtml(s, Html.FROM_HTML_MODE_LEGACY).toString();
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
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private TextView heading(String s) {
        TextView t = text(s, 20, Color.WHITE);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(16), 0, dp(10));
        return t;
    }

    private TextView chip(LinearLayout parent, String label, Runnable action) {
        TextView t = text(label, 14, Color.WHITE);
        t.setBackground(round(CARD, 20));
        t.setPadding(dp(18), dp(8), dp(18), dp(8));
        t.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.setMargins(0, dp(10), dp(8), dp(4));
        parent.addView(t, p);
        return t;
    }

    @Override
    public void onBackPressed() {
        if (full.getVisibility() == View.VISIBLE) closePlayer();
        else if (results) {
            box.setText("");
            home();
        } else super.onBackPressed();
    }

    @Override
    protected void onPause() {
        web.onPause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
    }

    @Override
    protected void onDestroy() {
        loader.shutdownNow();
        web.destroy();
        super.onDestroy();
    }
}
