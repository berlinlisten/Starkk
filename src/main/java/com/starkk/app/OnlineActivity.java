package com.starkk.app;

import android.app.*;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Html;
import android.view.View;
import android.webkit.*;
import android.widget.*;
import java.io.InputStream;
import java.net.*;
import java.util.*;
import org.json.*;

public class OnlineActivity extends Activity {
    private final List<String> ids = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    private WebView web;
    private TextView status;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(18, 18, 18));
        root.setPadding(24, 48, 24, 24);

        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        web.setWebChromeClient(new WebChromeClient());
        web.setVisibility(View.GONE);
        int height = Math.round(220 * getResources().getDisplayMetrics().density);
        root.addView(web, new LinearLayout.LayoutParams(-1, height));

        EditText box = new EditText(this);
        box.setHint("Search songs on YouTube");
        box.setSingleLine();
        root.addView(box);
        Button go = new Button(this);
        go.setText("Search");
        go.setOnClickListener(v -> search(box.getText().toString().trim()));
        root.addView(go);
        Button key = new Button(this);
        key.setText("Set API key");
        key.setOnClickListener(v -> askKey());
        root.addView(key);
        status = new TextView(this);
        root.addView(status);

        ListView list = new ListView(this);
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> play(ids.get(i)));
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        if (savedKey().isEmpty()) askKey();
    }

    private String savedKey() {
        return getSharedPreferences("starkk", MODE_PRIVATE).getString("ytkey", "");
    }

    private void askKey() {
        EditText input = new EditText(this);
        input.setText(savedKey());
        new AlertDialog.Builder(this).setTitle("YouTube API key").setView(input)
            .setPositiveButton("Save", (d, w) -> getSharedPreferences("starkk", MODE_PRIVATE)
                .edit().putString("ytkey", input.getText().toString().trim()).apply())
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void search(String words) {
        if (words.isEmpty()) return;
        status.setText("Searching...");
        new Thread(() -> {
            try {
                URL url = new URL("https://www.googleapis.com/youtube/v3/search?part=snippet&type=video"
                    + "&videoCategoryId=10&videoEmbeddable=true&maxResults=25&q="
                    + URLEncoder.encode(words, "UTF-8") + "&key=" + URLEncoder.encode(savedKey(), "UTF-8"));
                HttpURLConnection c = (HttpURLConnection) url.openConnection();
                int code = c.getResponseCode();
                InputStream in = code == 200 ? c.getInputStream() : c.getErrorStream();
                Scanner scanner = new Scanner(in, "UTF-8").useDelimiter("\\A");
                JSONObject reply = new JSONObject(scanner.hasNext() ? scanner.next() : "{}");
                in.close();
                if (code != 200) {
                    show(reply.getJSONObject("error").getString("message"));
                    return;
                }
                JSONArray items = reply.getJSONArray("items");
                List<String> newIds = new ArrayList<>(), titles = new ArrayList<>();
                for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.getJSONObject(i);
                    newIds.add(item.getJSONObject("id").getString("videoId"));
                    titles.add(Html.fromHtml(item.getJSONObject("snippet").getString("title"),
                        Html.FROM_HTML_MODE_LEGACY).toString());
                }
                runOnUiThread(() -> {
                    ids.clear();
                    ids.addAll(newIds);
                    adapter.clear();
                    adapter.addAll(titles);
                    status.setText(titles.isEmpty() ? "No results" : "");
                });
            } catch (Exception e) {
                show("Could not search. Check internet and API key.");
            }
        }).start();
    }

    private void show(String message) {
        runOnUiThread(() -> status.setText(message));
    }

    private void play(String videoId) {
        web.setVisibility(View.VISIBLE);
        String html = "<body style='margin:0;background:#000'><iframe width='100%' height='100%' "
            + "src='https://www.youtube.com/embed/" + videoId + "?autoplay=1&playsinline=1&fs=0' "
            + "frameborder='0' allow='autoplay; encrypted-media' "
            + "referrerpolicy='strict-origin-when-cross-origin'></iframe></body>";
        web.loadDataWithBaseURL("https://com.starkk.app", html, "text/html", "UTF-8", null);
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
        web.destroy();
        super.onDestroy();
    }
}
