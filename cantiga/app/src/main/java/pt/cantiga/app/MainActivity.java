package pt.cantiga.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** O ecrã está em assets/index.html; esta classe dá-lhe rede, ficheiros e leitor de áudio. */
public class MainActivity extends Activity {

    /** Únicos servidores com que a app fala. */
    private static final Set<String> HOSTS = Set.of(
            "blursed-ace-step-v1-5.hf.space",
            "victor-ace-step-jam.hf.space",
            "ace-music-ace-step-v1-5.hf.space",
            "ace-music-ace-step.hf.space",
            "generativelanguage.googleapis.com",
            "musicbrainz.org");

    private final ExecutorService pool = Executors.newCachedThreadPool();
    private final Map<String, HttpURLConnection> active = new ConcurrentHashMap<>();
    private final Set<String> cancelled = ConcurrentHashMap.newKeySet();
    private WebView web;
    private MediaPlayer player;
    private String playing = "";

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowContentAccess(false);
        web.setBackgroundColor(0);
        web.addJavascriptInterface(new Bridge(), "Native");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                openExternal(r.getUrl().toString());
                return true;
            }
        });

        FrameLayout root = new FrameLayout(this);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        root.setOnApplyWindowInsetsListener((v, in) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets i = in.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return WindowInsets.CONSUMED;
            }
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(),
                    in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in.consumeSystemWindowInsets();
        });
        setContentView(root);
        web.loadUrl("file:///android_asset/index.html");
    }

    @SuppressLint("GestureBackNavigation")
    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.onBack && window.onBack()", handled -> {
            if (!"true".equals(handled)) moveTaskToBack(true);
        });
    }

    @Override
    protected void onDestroy() {
        WorkService.set(this, false);
        for (HttpURLConnection c : active.values()) pool.execute(c::disconnect);
        pool.shutdown();
        if (player != null) player.release();
        web.destroy();
        super.onDestroy();
    }

    /** Envia um evento para o JavaScript: window.onNative(id, tipo, dados). */
    private void emit(String id, String type, Object data) {
        String js = "window.onNative(" + JSONObject.quote(id) + "," + JSONObject.quote(type) + ","
                + (data instanceof JSONObject ? data.toString() : JSONObject.quote(String.valueOf(data))) + ")";
        runOnUiThread(() -> {
            if (!isDestroyed()) web.evaluateJavascript(js, null);
        });
    }

    private void openExternal(String url) {
        if (!url.startsWith("https://")) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException ignored) {
        }
    }

    private HttpURLConnection connect(String url, String headers) throws Exception {
        URL u = new URL(url);
        if (!"https".equals(u.getProtocol()) || !HOSTS.contains(u.getHost())) {
            throw new IOException("Endereço não permitido: " + u.getHost());
        }
        HttpURLConnection c = (HttpURLConnection) u.openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(30_000);
        c.setReadTimeout(180_000);
        c.setRequestProperty("User-Agent", "Cantiga/1.0 (https://github.com/drpaulog-ai/Claude-Code)");
        JSONObject h = new JSONObject(headers);
        for (Iterator<String> it = h.keys(); it.hasNext(); ) {
            String k = it.next();
            c.setRequestProperty(k, h.getString(k));
        }
        return c;
    }

    private File song(String name) throws IOException {
        if (!name.matches("[A-Za-z0-9_-]+\\.(mp3|flac|wav)")) throw new IOException("Nome inválido");
        File dir = new File(getFilesDir(), "songs");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Sem espaço");
        return new File(dir, name);
    }

    /** Alguns servidores mandam o áudio em base64 na resposta: guarda-o e deixa só o nome do ficheiro. */
    private String saveInlineAudio(String line) throws IOException {
        int start = line.indexOf("data:audio/");
        if (start < 0) return line;
        int from = line.indexOf(',', start) + 1;
        int end = from;
        while (end < line.length() && line.charAt(end) != '"' && line.charAt(end) != '\\') end++;
        String name = "w" + System.currentTimeMillis() + ".wav";
        try (OutputStream o = new FileOutputStream(song(name))) {
            // Por partes (múltiplos de 4) para não duplicar a música toda em memória.
            for (int i = from; i < end; i += 65536) {
                o.write(Base64.decode(line.substring(i, Math.min(end, i + 65536)), Base64.DEFAULT));
            }
        } catch (IllegalArgumentException e) {
            throw new IOException("Áudio inválido");
        }
        return line.substring(0, start) + "saved:" + name + line.substring(end);
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[65536];
        int n;
        while ((n = in.read(b)) > 0) out.write(b, 0, n);
    }

    private static String mime(String file) {
        return file.endsWith(".flac") ? "audio/flac" : file.endsWith(".wav") ? "audio/wav" : "audio/mpeg";
    }

    /** Copia a música para a pasta pública Música/Cantiga e devolve o endereço dela. */
    private Uri export(String file, String title) throws IOException {
        String ext = file.substring(file.lastIndexOf('.'));
        String clean = title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").trim();
        if (clean.isEmpty()) clean = "Cantiga";
        ContentResolver r = getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.Audio.Media.DISPLAY_NAME, clean + ext);
        v.put(MediaStore.Audio.Media.TITLE, clean);
        v.put(MediaStore.Audio.Media.MIME_TYPE, mime(file));
        v.put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/Cantiga");
        v.put(MediaStore.Audio.Media.IS_PENDING, 1);
        Uri uri = r.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
        if (uri == null) throw new IOException("Não foi possível criar o ficheiro");
        try (InputStream in = new FileInputStream(song(file)); OutputStream out = r.openOutputStream(uri)) {
            if (out == null) throw new IOException("Não foi possível gravar o ficheiro");
            copy(in, out);
        } catch (IOException e) {
            r.delete(uri, null, null);
            throw e;
        }
        v.clear();
        v.put(MediaStore.Audio.Media.IS_PENDING, 0);
        r.update(uri, v, null, null);
        return uri;
    }

    private void stopPlayer() {
        if (player != null) player.release();
        player = null;
        playing = "";
    }

    private class Bridge {
        private final SharedPreferences prefs = getSharedPreferences("cantiga", MODE_PRIVATE);

        @JavascriptInterface
        public String get(String key) {
            return prefs.getString(key, "");
        }

        @JavascriptInterface
        public void set(String key, String value) {
            prefs.edit().putString(key, value).apply();
        }

        /** Pedido HTTP. Com stream=true cada linha é enviada logo que chega. */
        @JavascriptInterface
        public void http(String id, String method, String url, String headers, String body, boolean stream) {
            pool.execute(() -> {
                HttpURLConnection c = null;
                try {
                    c = connect(url, headers);
                    active.put(id, c);
                    c.setRequestMethod(method);
                    if (!body.isEmpty()) {
                        c.setDoOutput(true);
                        try (OutputStream o = c.getOutputStream()) {
                            o.write(body.getBytes(StandardCharsets.UTF_8));
                        }
                    }
                    int status = c.getResponseCode();
                    InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
                    StringBuilder all = new StringBuilder();
                    if (in != null) {
                        try (BufferedReader rd = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                            String line;
                            while (!cancelled.contains(id) && (line = rd.readLine()) != null) {
                                if (stream && status < 400) {
                                    if (!line.isEmpty()) emit(id, "line", saveInlineAudio(line));
                                } else {
                                    all.append(line).append('\n');
                                }
                            }
                        }
                    }
                    emit(id, "done", new JSONObject().put("status", status).put("body", all.toString()));
                } catch (Exception e) {
                    emit(id, "error", String.valueOf(e.getMessage()));
                } finally {
                    active.remove(id);
                    cancelled.remove(id);
                    if (c != null) c.disconnect();
                }
            });
        }

        @JavascriptInterface
        public void cancel(String id) {
            HttpURLConnection c = active.get(id);
            if (c == null) return;
            cancelled.add(id);
            pool.execute(c::disconnect);
        }

        /** Guarda o áudio criado dentro da app. */
        @JavascriptInterface
        public void fetchSong(String id, String url, String headers, String file) {
            pool.execute(() -> {
                HttpURLConnection c = null;
                File tmp = null;
                try {
                    File out = song(file);
                    tmp = new File(out.getPath() + ".part");
                    c = connect(url, headers);
                    int status = c.getResponseCode();
                    // O ficheiro pode estar noutro servidor do Hugging Face: segue para lá sem enviar a chave.
                    for (int hop = 0; hop < 3 && status >= 300 && status < 400; hop++) {
                        URL next = new URL(c.getURL(), String.valueOf(c.getHeaderField("Location")));
                        String h = next.getHost();
                        if (!"https".equals(next.getProtocol())
                                || !(h.endsWith(".hf.space") || h.endsWith(".hf.co") || h.endsWith(".huggingface.co"))) {
                            throw new IOException("Endereço não permitido: " + h);
                        }
                        c.disconnect();
                        c = (HttpURLConnection) next.openConnection();
                        c.setInstanceFollowRedirects(false);
                        c.setConnectTimeout(30_000);
                        c.setReadTimeout(180_000);
                        status = c.getResponseCode();
                    }
                    if (status != 200) throw new IOException("HTTP " + status);
                    try (InputStream in = c.getInputStream(); OutputStream o = new FileOutputStream(tmp)) {
                        copy(in, o);
                    }
                    if (tmp.length() < 1000 || !tmp.renameTo(out)) throw new IOException("Áudio incompleto");
                    emit(id, "done", new JSONObject().put("status", 200).put("bytes", out.length()));
                } catch (Exception e) {
                    if (tmp != null) tmp.delete();
                    emit(id, "error", String.valueOf(e.getMessage()));
                } finally {
                    if (c != null) c.disconnect();
                }
            });
        }

        @JavascriptInterface
        public void save(String id, String file, String title, boolean share) {
            pool.execute(() -> {
                try {
                    Uri uri = export(file, title);
                    if (share) {
                        Intent i = new Intent(Intent.ACTION_SEND).setType(mime(file))
                                .putExtra(Intent.EXTRA_STREAM, uri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        runOnUiThread(() -> startActivity(Intent.createChooser(i, title)));
                    }
                    emit(id, "done", new JSONObject().put("status", 200));
                } catch (Exception e) {
                    emit(id, "error", String.valueOf(e.getMessage()));
                }
            });
        }

        @JavascriptInterface
        public void remove(String file) {
            runOnUiThread(() -> {
                if (file.equals(playing)) stopPlayer();
                try {
                    song(file).delete();
                } catch (IOException ignored) {
                }
            });
        }

        @JavascriptInterface
        public void play(String file) {
            runOnUiThread(() -> {
                stopPlayer();
                try {
                    MediaPlayer p = new MediaPlayer();
                    player = p;
                    playing = file;
                    p.setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
                    p.setDataSource(song(file).getPath());
                    p.setOnCompletionListener(m -> emit("player", "ended", file));
                    p.prepare();
                    p.start();
                } catch (Exception e) {
                    stopPlayer();
                    emit("player", "error", String.valueOf(e.getMessage()));
                }
            });
        }

        @JavascriptInterface
        public void toggle() {
            runOnUiThread(() -> {
                if (player == null) return;
                if (player.isPlaying()) player.pause();
                else player.start();
            });
        }

        @JavascriptInterface
        public void seek(int ms) {
            runOnUiThread(() -> {
                if (player != null) player.seekTo(ms);
            });
        }

        /** Pede a posição do leitor; a resposta chega como evento "state". */
        @JavascriptInterface
        public void poll() {
            runOnUiThread(() -> {
                if (player == null) return;
                try {
                    emit("player", "state", new JSONObject().put("file", playing)
                            .put("on", player.isPlaying())
                            .put("pos", player.getCurrentPosition())
                            .put("dur", player.getDuration()));
                } catch (Exception ignored) {
                }
            });
        }

        @JavascriptInterface
        public void keepScreen(boolean on) {
            runOnUiThread(() -> {
                WorkService.set(MainActivity.this, on);
                if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            });
        }

        /** Copia o pedido e abre a app Gemini (ou o site, se não estiver instalada). */
        @JavascriptInterface
        public void toGemini(String prompt) {
            runOnUiThread(() -> {
                ClipboardManager cb = getSystemService(ClipboardManager.class);
                cb.setPrimaryClip(ClipData.newPlainText("Cantiga", prompt));
                Intent i = getPackageManager().getLaunchIntentForPackage("com.google.android.apps.bard");
                if (i != null) startActivity(i);
                else openExternal("https://gemini.google.com/app");
            });
        }

        @JavascriptInterface
        public void open(String url) {
            runOnUiThread(() -> openExternal(url));
        }
    }
}
