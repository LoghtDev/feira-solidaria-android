package br.com.feirasolidaria.pdv;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.print.PrintManager;
import android.webkit.*;
import android.widget.Toast;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
    private static final String HOME = "file:///android_asset/index.html";
    private static final int PICK = 100, SAVE = 101;
    private WebView web;
    private ValueCallback<Uri[]> picker;
    private String pendingText;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) pendingText = state.getString("pendingText");
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setBlockNetworkLoads(true);
        web.addJavascriptInterface(new NativeBridge(), "AndroidPDV");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !HOME.equals(request.getUrl().toString());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) { return !HOME.equals(url); }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (picker != null) picker.onReceiveValue(null);
                picker = callback;
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                try { startActivityForResult(intent, PICK); }
                catch (Exception e) { picker.onReceiveValue(null); picker = null; toast("Não foi possível abrir os arquivos."); }
                return true;
            }
        });
        web.loadUrl(HOME);
    }
    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }
    public class NativeBridge {
        @JavascriptInterface public void saveFile(String filename, String content, String type) {
            runOnUiThread(() -> {
                if (pendingText != null) { toast("Já existe uma exportação em andamento."); return; }
                pendingText = content;
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                String mime = type.split(";", 2)[0];
                i.setType(mime.isEmpty() ? "text/plain" : mime);
                i.putExtra(Intent.EXTRA_TITLE, filename.replaceAll("[^a-zA-Z0-9._-]", "_"));
                try { startActivityForResult(i, SAVE); }
                catch (Exception e) { pendingText = null; toast("Não foi possível abrir o seletor de destino."); }
            });
        }
        @JavascriptInterface public void copyText(String text) {
            runOnUiThread(() -> {
                ClipboardManager cm = (ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) { cm.setPrimaryClip(ClipData.newPlainText("Backup da feira", text)); toast("Backup copiado."); }
            });
        }
        @JavascriptInterface public void printReport() {
            runOnUiThread(() -> {
                PrintManager pm = (PrintManager)getSystemService(Context.PRINT_SERVICE);
                if (pm != null) pm.print("Fechamento da Feira", web.createPrintDocumentAdapter("Fechamento da Feira"), null);
            });
        }
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (pendingText != null && pendingText.length() < 100000) state.putString("pendingText", pendingText);
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == PICK) {
            if (picker != null) { picker.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result, data)); picker = null; }
        } else if (request == SAVE) {
            String payload = pendingText; pendingText = null;
            if (result == RESULT_OK && data != null && data.getData() != null) {
                if (payload == null) { toast("A exportação foi interrompida. Tente novamente."); return; }
                try (OutputStream out = getContentResolver().openOutputStream(data.getData(), "wt")) {
                    if (out == null) throw new IllegalStateException("Sem destino");
                    out.write(payload.getBytes(StandardCharsets.UTF_8));
                    toast("Arquivo salvo.");
                } catch (Exception e) { toast("Erro ao salvar. Exporte novamente."); }
            }
        }
    }
    @Override public void onBackPressed() {
        new android.app.AlertDialog.Builder(this).setTitle("Sair do PDV?")
            .setMessage("Os dados registrados permanecem no dispositivo. Faça backups regularmente.")
            .setNegativeButton("Continuar", null).setPositiveButton("Sair", (d,w) -> finish()).show();
    }
}
