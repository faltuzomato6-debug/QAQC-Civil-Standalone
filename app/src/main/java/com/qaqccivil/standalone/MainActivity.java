package com.qaqccivil.standalone;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.content.ContentValues;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PageRange;
import android.print.PrintManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.content.Context;
import android.widget.Toast;
import java.io.IOException;

public class MainActivity extends Activity {
  private WebView web;
  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    web = new WebView(this);
    web.getSettings().setJavaScriptEnabled(true);
    web.getSettings().setDomStorageEnabled(true);
    web.getSettings().setAllowFileAccess(true);
    web.setWebChromeClient(new WebChromeClient());
    web.setWebViewClient(new WebViewClient());
    web.addJavascriptInterface(new Bridge(), "AndroidBridge");
    setContentView(web);
    web.loadUrl("file:///android_asset/index.html");
  }

  private void savePdfToDownloads(String fileName) {
    if (android.os.Build.VERSION.SDK_INT < 29) {
      Toast.makeText(this, "Automatic folder saving requires Android 10 or newer.", Toast.LENGTH_LONG).show();
      return;
    }
    try {
      ContentValues values = new ContentValues();
      values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
      values.put(MediaStore.Downloads.MIME_TYPE, "application/pdf");
      values.put(MediaStore.Downloads.RELATIVE_PATH, "Download/DQR CCPL");
      values.put(MediaStore.Downloads.IS_PENDING, 1);
      Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
      if (uri == null) throw new IOException("Could not create report file");
      ParcelFileDescriptor descriptor = getContentResolver().openFileDescriptor(uri, "w");
      if (descriptor == null) throw new IOException("Could not open report file");
      PrintDocumentAdapter adapter = web.createPrintDocumentAdapter("CCOPL QAQC Daily Report");
      PrintAttributes attributes = new PrintAttributes.Builder()
          .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
          .setResolution(new PrintAttributes.Resolution("pdf", "PDF", 300, 300))
          .setMinMargins(PrintAttributes.Margins.NO_MARGINS).build();
      adapter.onLayout(null, attributes, new CancellationSignal(), new PrintDocumentAdapter.LayoutResultCallback() {
        @Override public void onLayoutFinished(PrintDocumentInfo info, boolean changed) {
          adapter.onWrite(new PageRange[]{PageRange.ALL_PAGES}, descriptor, new CancellationSignal(), new PrintDocumentAdapter.WriteResultCallback() {
            @Override public void onWriteFinished(PageRange[] pages) {
              try {
                ContentValues done = new ContentValues();
                done.put(MediaStore.Downloads.IS_PENDING, 0);
                getContentResolver().update(uri, done, null, null);
                descriptor.close();
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "Daily PDF saved in Downloads/DQR CCPL", Toast.LENGTH_LONG).show());
              } catch (IOException e) {
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "PDF saved, but file finalization reported an issue.", Toast.LENGTH_LONG).show());
              }
            }
            @Override public void onWriteFailed(CharSequence error) {
              try { descriptor.close(); getContentResolver().delete(uri, null, null); } catch (Exception ignored) {}
              runOnUiThread(() -> Toast.makeText(MainActivity.this, "Could not save daily PDF.", Toast.LENGTH_LONG).show());
            }
          });
        }
        @Override public void onLayoutFailed(CharSequence error) {
          try { descriptor.close(); getContentResolver().delete(uri, null, null); } catch (Exception ignored) {}
          runOnUiThread(() -> Toast.makeText(MainActivity.this, "Could not prepare daily PDF.", Toast.LENGTH_LONG).show());
        }
      }, null);
    } catch (Exception e) {
      Toast.makeText(this, "Could not save daily PDF: " + e.getMessage(), Toast.LENGTH_LONG).show();
    }
  }

  public class Bridge {
    @JavascriptInterface public void share(String subject, String body) {
      Intent i = new Intent(Intent.ACTION_SEND); i.setType("text/plain");
      i.putExtra(Intent.EXTRA_SUBJECT, subject); i.putExtra(Intent.EXTRA_TEXT, body);
      startActivity(Intent.createChooser(i, "Share QA/QC report"));
    }
    @JavascriptInterface public void saveDailyPdf(String fileName) {
      runOnUiThread(() -> savePdfToDownloads(fileName));
    }
    @JavascriptInterface public void printPage() {
      runOnUiThread(() -> {
        PrintManager pm=(PrintManager)getSystemService(Context.PRINT_SERVICE);
        pm.print("CCOPL-QAQC-Report", web.createPrintDocumentAdapter("CCOPL QAQC Report"),
          new PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4)
          .setResolution(new PrintAttributes.Resolution("pdf","PDF",300,300))
          .setMinMargins(PrintAttributes.Margins.NO_MARGINS).build());
      });
    }
  }
  @Override public void onBackPressed() { if(web!=null && web.canGoBack()) web.goBack(); else super.onBackPressed(); }
}
