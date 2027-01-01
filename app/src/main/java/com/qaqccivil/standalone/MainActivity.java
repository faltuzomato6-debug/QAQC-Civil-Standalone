package com.qaqccivil.standalone;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.content.ContentValues;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.graphics.Canvas;
import android.graphics.pdf.PdfDocument;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.content.Context;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.widget.Toast;
import java.io.FileOutputStream;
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

    Uri uri = null;
    ParcelFileDescriptor descriptor = null;
    try {
      ContentValues values = new ContentValues();
      values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
      values.put(MediaStore.Downloads.MIME_TYPE, "application/pdf");
      values.put(MediaStore.Downloads.RELATIVE_PATH, "Download/DQR CCPL");
      values.put(MediaStore.Downloads.IS_PENDING, 1);
      uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
      if (uri == null) throw new IOException("Could not create report file");

      descriptor = getContentResolver().openFileDescriptor(uri, "w");
      if (descriptor == null) throw new IOException("Could not open report file");

      // Render the complete WebView content into A4 PDF pages without using
      // PrintDocumentAdapter callbacks (their constructors are framework-only).
      final int pageWidth = 595;
      final int pageHeight = 842;
      int oldWidth = web.getWidth();
      int oldHeight = web.getHeight();
      int oldScrollX = web.getScrollX();
      int oldScrollY = web.getScrollY();

      web.measure(
          android.view.View.MeasureSpec.makeMeasureSpec(pageWidth, android.view.View.MeasureSpec.EXACTLY),
          android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED));
      int contentHeight = Math.max(web.getMeasuredHeight(), pageHeight);
      web.layout(0, 0, pageWidth, contentHeight);

      PdfDocument pdf = new PdfDocument();
      int pageCount = (contentHeight + pageHeight - 1) / pageHeight;
      for (int pageNumber = 0; pageNumber < pageCount; pageNumber++) {
        PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber + 1).create();
        PdfDocument.Page page = pdf.startPage(info);
        Canvas canvas = page.getCanvas();
        canvas.save();
        canvas.clipRect(0, 0, pageWidth, pageHeight);
        canvas.translate(0, -pageNumber * pageHeight);
        web.draw(canvas);
        canvas.restore();
        pdf.finishPage(page);
      }

      FileOutputStream output = new FileOutputStream(descriptor.getFileDescriptor());
      pdf.writeTo(output);
      output.flush();
      pdf.close();

      web.layout(0, 0, oldWidth, oldHeight);
      web.scrollTo(oldScrollX, oldScrollY);

      ContentValues done = new ContentValues();
      done.put(MediaStore.Downloads.IS_PENDING, 0);
      getContentResolver().update(uri, done, null, null);
      Toast.makeText(this, "Daily PDF saved in Downloads/DQR CCPL", Toast.LENGTH_LONG).show();
    } catch (Exception e) {
      if (uri != null) getContentResolver().delete(uri, null, null);
      Toast.makeText(this, "Could not save daily PDF: " + e.getMessage(), Toast.LENGTH_LONG).show();
    } finally {
      if (descriptor != null) {
        try { descriptor.close(); } catch (IOException ignored) {}
      }
    }
  }

  public class Bridge {
    @JavascriptInterface public void share(String subject, String body) {
      Intent i = new Intent(Intent.ACTION_SEND);
      i.setType("text/plain");
      i.putExtra(Intent.EXTRA_SUBJECT, subject);
      i.putExtra(Intent.EXTRA_TEXT, body);
      startActivity(Intent.createChooser(i, "Share QA/QC report"));
    }

    @JavascriptInterface public void saveDailyPdf(String fileName) {
      runOnUiThread(() -> savePdfToDownloads(fileName));
    }

    @JavascriptInterface public void printPage() {
      runOnUiThread(() -> {
        PrintManager pm = (PrintManager) getSystemService(Context.PRINT_SERVICE);
        pm.print("CCOPL-QAQC-Report", web.createPrintDocumentAdapter("CCOPL QAQC Report"),
            new PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setResolution(new PrintAttributes.Resolution("pdf", "PDF", 300, 300))
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS).build());
      });
    }
  }

  @Override public void onBackPressed() {
    if (web != null && web.canGoBack()) web.goBack();
    else super.onBackPressed();
  }
}
