package pt.mangastudio.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** O ecrã está em assets/index.html; esta classe dá-lhe rede, escolha de imagens e gravação de ficheiros. */
public class MainActivity extends Activity {

    /** Domínio reservado pela Google para páginas guardadas dentro da app: nada sai para a internet. */
    private static final String APP_HOST = "appassets.androidplatform.net";
    /** Únicos servidores com que a app fala. */
    private static final Set<String> HOSTS = Set.of("api.cloudflare.com", "generativelanguage.googleapis.com");
    private static final int PICK = 7;

    private final ExecutorService pool = Executors.newCachedThreadPool();
    private final Map<String, HttpURLConnection> active = new ConcurrentHashMap<>();
    private WebView web;
    private ValueCallback<Uri[]> picker;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setTextZoom(100);
        web.addJavascriptInterface(new Bridge(), "Native");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                openExternal(r.getUrl().toString());
                return true;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (!APP_HOST.equals(u.getHost())) return null;
                String path = String.valueOf(u.getPath()).substring(1);
                try {
                    return new WebResourceResponse(mime(path), path.endsWith(".woff2") ? null : "utf-8", getAssets().open(path));
                } catch (IOException e) {
                    return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null,
                            new ByteArrayInputStream(new byte[0]));
                }
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (picker != null) picker.onReceiveValue(null);
                picker = cb;
                String[] types = p.getAcceptTypes();
                boolean image = types.length > 0 && types[0].startsWith("image");
                Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType(image ? "image/*" : "*/*");
                try {
                    startActivityForResult(i, PICK);
                } catch (ActivityNotFoundException e) {
                    picker = null;
                    return false;
                }
                return true;
            }
        });

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF161616);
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
        // Ícones claros nas barras do sistema, porque o fundo delas é escuro.
        if (Build.VERSION.SDK_INT >= 30 && getWindow().getInsetsController() != null) {
            int light = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            getWindow().getInsetsController().setSystemBarsAppearance(0, light);
        }
        web.loadUrl("https://" + APP_HOST + "/index.html");
    }

    private static String mime(String path) {
        return path.endsWith(".html") ? "text/html" : path.endsWith(".js") ? "text/javascript"
                : path.endsWith(".css") ? "text/css" : path.endsWith(".woff2") ? "font/woff2" : "application/octet-stream";
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != PICK || picker == null) return;
        picker.onReceiveValue(result == RESULT_OK && data != null && data.getData() != null
                ? new Uri[]{data.getData()} : null);
        picker = null;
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
        web.destroy();
        super.onDestroy();
    }

    /** Responde ao JavaScript: window.onNative(id, tipo, dados). */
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

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[65536];
        int n;
        while ((n = in.read(b)) > 0) out.write(b, 0, n);
    }

    /** Campos de um formulário multipart: {name, value} ou {name, mime, data(base64)}. */
    private static byte[] multipart(JSONArray parts, String boundary) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (int i = 0; i < parts.length(); i++) {
            JSONObject p = parts.getJSONObject(i);
            String head = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + p.getString("name") + "\"";
            byte[] body;
            if (p.has("data")) {
                head += "; filename=\"" + p.getString("name") + ".jpg\"\r\nContent-Type: " + p.getString("mime");
                body = Base64.decode(p.getString("data"), Base64.DEFAULT);
            } else {
                body = p.getString("value").getBytes(StandardCharsets.UTF_8);
            }
            o.write((head + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            o.write(body);
            o.write("\r\n".getBytes(StandardCharsets.UTF_8));
        }
        o.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return o.toByteArray();
    }

    private File temp(String name) throws IOException {
        if (!name.matches("[a-z0-9]{1,40}")) throw new IOException("Nome inválido");
        return new File(getCacheDir(), "exp_" + name);
    }

    private class Bridge {
        private final SharedPreferences prefs = getSharedPreferences("mangastudio", MODE_PRIVATE);

        @JavascriptInterface
        public String get(String key) {
            return prefs.getString(key, "");
        }

        @JavascriptInterface
        public void set(String key, String value) {
            prefs.edit().putString(key, value).apply();
        }

        /** Pedido HTTP. Se parts não for vazio, envia um formulário multipart em vez de body. */
        @JavascriptInterface
        public void http(String id, String method, String url, String headers, String body, String parts) {
            pool.execute(() -> {
                HttpURLConnection c = null;
                try {
                    URL u = new URL(url);
                    if (!"https".equals(u.getProtocol()) || !HOSTS.contains(u.getHost())) {
                        throw new IOException("Endereço não permitido: " + u.getHost());
                    }
                    c = (HttpURLConnection) u.openConnection();
                    active.put(id, c);
                    c.setInstanceFollowRedirects(false);
                    c.setConnectTimeout(30_000);
                    c.setReadTimeout(300_000);
                    c.setRequestMethod(method);
                    JSONObject h = new JSONObject(headers);
                    for (Iterator<String> it = h.keys(); it.hasNext(); ) {
                        String k = it.next();
                        c.setRequestProperty(k, h.getString(k));
                    }
                    byte[] out = body.getBytes(StandardCharsets.UTF_8);
                    if (!parts.isEmpty()) {
                        String boundary = "ms" + UUID.randomUUID().toString().replace("-", "");
                        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
                        out = multipart(new JSONArray(parts), boundary);
                    }
                    if (out.length > 0) {
                        c.setDoOutput(true);
                        c.setFixedLengthStreamingMode(out.length);
                        try (OutputStream o = c.getOutputStream()) {
                            o.write(out);
                        }
                    }
                    int status = c.getResponseCode();
                    ByteArrayOutputStream all = new ByteArrayOutputStream();
                    try (InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream()) {
                        if (in != null) copy(in, all);
                    }
                    emit(id, "done", new JSONObject().put("status", status).put("body", all.toString("UTF-8")));
                } catch (Exception e) {
                    emit(id, "error", String.valueOf(e.getMessage()));
                } finally {
                    active.remove(id);
                    if (c != null) c.disconnect();
                }
            });
        }

        @JavascriptInterface
        public void cancel(String id) {
            HttpURLConnection c = active.get(id);
            if (c != null) pool.execute(c::disconnect);
        }

        /** Recebe um ficheiro às partes. first=true começa de novo. Devolve "" ou o erro. */
        @JavascriptInterface
        public String append(String name, String base64, boolean first) {
            try (OutputStream o = new FileOutputStream(temp(name), !first)) {
                o.write(Base64.decode(base64, Base64.DEFAULT));
                return "";
            } catch (Exception e) {
                return String.valueOf(e.getMessage());
            }
        }

        /** Passa o ficheiro recebido para Transferências/MangaStudio e, se pedido, abre a partilha. */
        @JavascriptInterface
        public void finish(String id, String name, String title, String type, boolean share) {
            pool.execute(() -> {
                ContentResolver r = getContentResolver();
                Uri uri = null;
                try {
                    File f = temp(name);
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.Downloads.DISPLAY_NAME, title);
                    v.put(MediaStore.Downloads.MIME_TYPE, type);
                    v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MangaStudio");
                    v.put(MediaStore.Downloads.IS_PENDING, 1);
                    uri = r.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
                    if (uri == null) throw new IOException("Não foi possível criar o ficheiro");
                    try (InputStream in = new FileInputStream(f); OutputStream out = r.openOutputStream(uri)) {
                        if (out == null) throw new IOException("Não foi possível gravar o ficheiro");
                        copy(in, out);
                    }
                    v.clear();
                    v.put(MediaStore.Downloads.IS_PENDING, 0);
                    r.update(uri, v, null, null);
                    f.delete();
                    if (share) {
                        Intent i = new Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        runOnUiThread(() -> startActivity(Intent.createChooser(i, title)));
                    }
                    emit(id, "done", new JSONObject().put("status", 200));
                } catch (Exception e) {
                    if (uri != null) r.delete(uri, null, null);
                    emit(id, "error", String.valueOf(e.getMessage()));
                }
            });
        }

        /** Enquanto desenha, mantém o ecrã ligado e a rede ativa em segundo plano. */
        @JavascriptInterface
        public void working(boolean on) {
            runOnUiThread(() -> {
                WorkService.set(MainActivity.this, on);
                if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            });
        }

        @JavascriptInterface
        public void open(String url) {
            runOnUiThread(() -> openExternal(url));
        }
    }
}
